#!/usr/bin/env bash
# 并发压力与并发正确性。两件事分开看：
#   1) 并发读：50 并发下查询的 P50/P95/P99 与失败数（回答「能扛多少人同时点」）
#   2) 并发写：同一月份并发生成薪资，结果必须幂等且全部 200（回答「点两次会怎样」）
#
# 用法：bash scripts/verify_load.sh [并发度=50] [每人次数=20]
set -o pipefail

B=http://127.0.0.1:8080
J=/tmp/load_cookie.txt
CONC=${1:-50}
ROUNDS=${2:-20}
TOTAL=$((CONC * ROUNDS))
GEN_MONTH=2027-07   # 专用月份，避免与真实或种子数据重叠

MYSQL="docker exec dev-mysql mysql --default-character-set=utf8mb4 -uroot -p123456 -N ssm_emp"

for i in $(seq 1 30); do
  code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 3 "$B/health" 2>/dev/null)
  [ "$code" = "200" ] && break
  sleep 1
done
[ "$code" = "200" ] || { echo "服务未就绪" >&2; exit 1; }

rm -f "$J"
curl -s -c "$J" -X POST "$B/login" -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"123456"}' >/dev/null

echo "===== 1. 并发读：${CONC} 并发 × ${ROUNDS} 次 = ${TOTAL} 次 /emps 查询 ====="
TMP=$(mktemp)
START=$(date +%s.%N)
seq 1 "$TOTAL" | xargs -P "$CONC" -I{} \
  curl -s -o /dev/null -w "%{http_code} %{time_total}\n" -b "$J" \
  "$B/emps?page=1&size=10" >> "$TMP"
END=$(date +%s.%N)

FAILED=$(awk '$1 != 200' "$TMP" | wc -l | tr -d ' ')
ELAPSED=$(awk -v s="$START" -v e="$END" 'BEGIN{printf "%.2f", e-s}')
QPS=$(awk -v n="$TOTAL" -v e="$ELAPSED" 'BEGIN{printf "%.0f", n/e}')

echo "  失败请求: ${FAILED}"
echo "  总耗时  : ${ELAPSED}s（约 ${QPS} req/s）"
sort -k2 -n "$TMP" | awk '{a[NR]=$2*1000}
END{
  n=NR
  printf "  P50  %6.1f ms\n", a[int((n-1)*0.50)+1]
  printf "  P95  %6.1f ms\n", a[int((n-1)*0.95)+1]
  printf "  P99  %6.1f ms\n", a[int((n-1)*0.99)+1]
  printf "  Max  %6.1f ms\n", a[n]
}'
rm -f "$TMP"

echo
echo "===== 2. 并发写：8 个请求同时生成 ${GEN_MONTH} ====="
ON_DUTY=$($MYSQL -e "select count(*) from emp where deleted = 0 and status = 1;" 2>/dev/null)
$MYSQL -e "delete from salary_record where month = '$GEN_MONTH';" 2>/dev/null
rm -f /tmp/genresp_*.txt
seq 1 8 | xargs -P 8 -I{} curl -s -b "$J" -X POST \
  "$B/salaries/generate?month=${GEN_MONTH}" -o /tmp/genresp_{}.txt

OK=0
ERR=0
for i in $(seq 1 8); do
  if grep -q '"code":200' "/tmp/genresp_$i.txt" 2>/dev/null; then
    OK=$((OK + 1))
  else
    ERR=$((ERR + 1))
    printf "  失败响应: %s\n" "$(head -c 120 "/tmp/genresp_$i.txt" 2>/dev/null)"
  fi
done
ROWS=$($MYSQL -e "select count(*) from salary_record where month = '$GEN_MONTH';" 2>/dev/null)
DUP=$($MYSQL -e "select count(*) from (select emp_id from salary_record where month = '$GEN_MONTH' group by emp_id having count(*) > 1) t;" 2>/dev/null)

echo "  在职人数: ${ON_DUTY}  实际写入: ${ROWS}  重复员工: ${DUP}"
echo "  200 响应: ${OK}/8   非 200: ${ERR}"

$MYSQL -e "delete from salary_record where month = '$GEN_MONTH';" 2>/dev/null
rm -f /tmp/genresp_*.txt

echo
echo "===== 判定 ====="
FAIL=0
[ "$FAILED" -gt 0 ] && { echo "  ✗ 并发读有失败请求"; FAIL=1; }
[ "$OK" -ne 8 ] && { echo "  ✗ 并发生成未全部返回 200（幂等被破坏）"; FAIL=1; }
[ "$ROWS" != "$ON_DUTY" ] && { echo "  ✗ 写入条数($ROWS) != 在职人数($ON_DUTY)"; FAIL=1; }
[ "$DUP" != "0" ] && { echo "  ✗ 出现重复记录"; FAIL=1; }
[ "$FAIL" = "0" ] && echo "  ✓ 并发读无失败；并发生成全部 200 且结果幂等"
exit "$FAIL"
