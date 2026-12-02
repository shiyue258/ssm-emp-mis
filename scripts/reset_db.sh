#!/usr/bin/env bash
# 把数据库恢复成回归基线（sql/init.sql）。演示数据会一并清空。
# 用途：跑 verify_*.sh 或 UI 回归前，确保条数回到文档里写的 12 条员工等固定值。
set -o pipefail

cd "$(cd "$(dirname "$0")/.." && pwd)" || exit 9

if ! docker ps --format '{{.Names}}' | grep -qx dev-mysql; then
  echo "容器 dev-mysql 未运行" >&2
  exit 1
fi

echo "=== 导入 sql/init.sql（DROP + 重建）==="
docker exec -i dev-mysql mysql --default-character-set=utf8mb4 -uroot -p123456 < sql/init.sql || exit 1

echo "=== 基线核对 ==="
docker exec dev-mysql mysql --default-character-set=utf8mb4 -uroot -p123456 -t ssm_emp -e "
select 'dept'           as 表, count(*) as 行数 from dept
union all select 'emp(未删)',   count(*) from emp where deleted = 0
union all select 'category',    count(*) from category
union all select 'article(未删)', count(*) from article where deleted = 0
union all select 'sys_user',    count(*) from sys_user
union all select 'role',        count(*) from role
union all select 'permission',  count(*) from permission
union all select 'attendance',  count(*) from attendance
union all select 'salary_record',   count(*) from salary_record
union all select 'salary_standard', count(*) from salary_standard
union all select 'op_log',      count(*) from op_log;" 2>/dev/null

echo "已恢复到回归基线。演示数据需要再执行 scripts/load_demo.sh。"
