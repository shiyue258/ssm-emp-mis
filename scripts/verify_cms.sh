#!/usr/bin/env bash
# 内容模块回归：分类树、文章状态机、乐观锁、批量操作、权限分档、注册。
# 自建自删，可重复执行；不修改种子里的 6 个分类与 8 篇文章。
export no_proxy='*'
export NO_PROXY='*'
B="http://127.0.0.1:8080"
MYSQL="docker exec -i dev-mysql mysql --default-character-set=utf8mb4 -uroot -p123456 -N"
ADM=/tmp/cms_adm.txt
EDT=/tmp/cms_edt.txt
REV=/tmp/cms_rev.txt
VW=/tmp/cms_vw.txt
NEW=/tmp/cms_new.txt
rm -f "$ADM" "$EDT" "$REV" "$VW" "$NEW"
for i in $(seq 1 30); do c=$(curl -sS -o /dev/null -w '%{http_code}' --max-time 3 "$B/health" 2>/dev/null); [ "$c" = "200" ] && break; sleep 2; done
echo "服务就绪 HTTP $c"

login() { curl -sS -c "$2" -X POST "$B/login" -H 'Content-Type: application/json' -d "{\"username\":\"$1\",\"password\":\"123456\"}" >/dev/null; }
login admin "$ADM"; login editor01 "$EDT"; login reviewer01 "$REV"; login viewer01 "$VW"

cleanup() {
  $MYSQL -e "
  delete from ssm_emp.article where title like 'QA-%';
  delete from ssm_emp.user_role where user_id in (select user_id from ssm_emp.sys_user where username like 'qa_cms%');
  delete from ssm_emp.sys_user where username like 'qa_cms%';
  " 2>/dev/null
  # 分类自底向上删，避免外键/子节点阻塞
  for i in 1 2 3; do
    $MYSQL -e "delete from ssm_emp.category where category_name like 'QA-%'
               and category_id not in (select parent_id from (select distinct parent_id from ssm_emp.category where parent_id is not null) t);" 2>/dev/null
  done
}

echo
echo "=== 0. 清理上次残留 ==="
cleanup
# 不假设具体条数：本脚本的断言都是相对的（新增后 +1、清理后回到初值），
# 因此在 init.sql 的回归基线与 demo-data.sql 的演示数据下都能跑。
printf "  基线（分类/文章/账号）: "
$MYSQL -e "select concat((select count(*) from ssm_emp.category),'/',(select count(*) from ssm_emp.article),'/',(select count(*) from ssm_emp.sys_user));" 2>/dev/null

echo
echo "=== 1. 分类树 ==="
printf "  GET /categories    : "; curl -sS -b "$ADM" "$B/categories" | jq -c '{code,roots:(.data|length),firstRoot:.data[0].categoryName,children:(.data[0].children|length)}'
printf "  GET /categories/all: "; curl -sS -b "$ADM" "$B/categories/all" | jq -c '{code,total:(.data|length)}'

echo
echo "=== 2. 分类维护 ==="
printf "  新增根分类 QA-根 : "; curl -sS -b "$ADM" -X POST "$B/categories" -H 'Content-Type: application/json' \
  -d '{"categoryName":"QA-根","parentId":null,"sortNo":50,"status":1}' | jq -c '{code,message}'
ROOT=$($MYSQL -e "select category_id from ssm_emp.category where category_name='QA-根' limit 1;" 2>/dev/null | tr -d ' ')
printf "  根层重名         : "; curl -sS -b "$ADM" -X POST "$B/categories" -H 'Content-Type: application/json' \
  -d '{"categoryName":"QA-根","parentId":null,"sortNo":51,"status":1}' | jq -c '{code,message}'
printf "  新增子分类       : "; curl -sS -b "$ADM" -X POST "$B/categories" -H 'Content-Type: application/json' \
  -d "{\"categoryName\":\"QA-子\",\"parentId\":$ROOT,\"sortNo\":1,\"status\":1}" | jq -c '{code}'
SUB=$($MYSQL -e "select category_id from ssm_emp.category where category_name='QA-子' limit 1;" 2>/dev/null | tr -d ' ')
printf "  新增孙分类       : "; curl -sS -b "$ADM" -X POST "$B/categories" -H 'Content-Type: application/json' \
  -d "{\"categoryName\":\"QA-孙\",\"parentId\":$SUB,\"sortNo\":1,\"status\":1}" | jq -c '{code}'
GRAND=$($MYSQL -e "select category_id from ssm_emp.category where category_name='QA-孙' limit 1;" 2>/dev/null | tr -d ' ')
printf "  第 4 层超限      : "; curl -sS -b "$ADM" -X POST "$B/categories" -H 'Content-Type: application/json' \
  -d "{\"categoryName\":\"QA-曾孙\",\"parentId\":$GRAND,\"sortNo\":1,\"status\":1}" | jq -c '{code,message}'
printf "  父级设成子孙(环) : "; curl -sS -b "$ADM" -X PUT "$B/categories" -H 'Content-Type: application/json' \
  -d "{\"categoryId\":$ROOT,\"categoryName\":\"QA-根\",\"parentId\":$GRAND,\"sortNo\":50,\"status\":1}" | jq -c '{code,message}'
printf "  停用 QA-子       : "; curl -sS -b "$ADM" -X PUT "$B/categories/$SUB/status?status=0" | jq -c '{code}'
printf "  挂文章到停用分类 : "; curl -sS -b "$ADM" -X POST "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"title\":\"QA-停用分类稿\",\"categoryId\":$SUB,\"content\":\"x\"}" | jq -c '{code,message}'
printf "  恢复启用         : "; curl -sS -b "$ADM" -X PUT "$B/categories/$SUB/status?status=1" | jq -c '{code}'
printf "  非法状态值       : "; curl -sS -b "$ADM" -X PUT "$B/categories/$SUB/status?status=9" | jq -c '{code,message}'
printf "  删有子分类的根   : "; curl -sS -b "$ADM" -X DELETE "$B/categories/$ROOT" | jq -c '{code,message}'

echo
echo "=== 3. 文章 CRUD 与多条件 ==="
printf "  新建草稿         : "; curl -sS -b "$ADM" -X POST "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"title\":\"QA-状态机\",\"categoryId\":$SUB,\"content\":\"第一版正文\"}" | jq -c '{code}'
A1=$($MYSQL -e "select article_id from ssm_emp.article where title='QA-状态机' order by article_id desc limit 1;" 2>/dev/null | tr -d ' ')
printf "  入库（状态/作者）: "; $MYSQL -e "select concat('status=',status,' author=',author,' version=',version) from ssm_emp.article where article_id=$A1;" 2>/dev/null
printf "  列表含正文？     : "; curl -sS -b "$ADM" "$B/articles?size=50" | jq -c '{content:.data.records[0].content}'
printf "  标题模糊命中     : "; curl -sS -b "$ADM" --get "$B/articles" --data-urlencode "title=QA-状态机" | jq -c '{total:.data.total}'
printf "  分类筛选命中     : "; curl -sS -b "$ADM" "$B/articles?categoryId=$SUB" | jq -c '{total:.data.total}'
printf "  状态筛选(草稿)   : "; curl -sS -b "$ADM" "$B/articles?status=0&size=100" | jq -c '{total:.data.total}'
printf "  空标题校验       : "; curl -sS -b "$ADM" -X POST "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"title\":\"\",\"categoryId\":$SUB,\"content\":\"x\"}" | jq -c '{code,message}'
printf "  不存在的分类     : "; curl -sS -b "$ADM" -X POST "$B/articles" -H 'Content-Type: application/json' \
  -d '{"title":"QA-坏分类","categoryId":9999,"content":"x"}' | jq -c '{code,message}'

echo
echo "=== 4. 状态机与乐观锁 ==="
printf "  提交审核         : "; curl -sS -b "$ADM" -X PUT "$B/articles/$A1/submit" | jq -c '{code}'
printf "  重复提交         : "; curl -sS -b "$ADM" -X PUT "$B/articles/$A1/submit" | jq -c '{code,message}'
printf "  待审不能下架     : "; curl -sS -b "$ADM" -X PUT "$B/articles/$A1/offline" | jq -c '{code,message}'
printf "  发布             : "; curl -sS -b "$ADM" -X PUT "$B/articles/$A1/publish" | jq -c '{code}'
printf "  发布时间已写     : "; $MYSQL -e "select concat('publish=',if(publish_time is null,'NULL','SET'),' version=',version) from ssm_emp.article where article_id=$A1;" 2>/dev/null
printf "  已发布直接改     : "; V=$($MYSQL -e "select version from ssm_emp.article where article_id=$A1;" 2>/dev/null | tr -d ' ')
curl -sS -b "$ADM" -X PUT "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"articleId\":$A1,\"title\":\"QA-状态机\",\"categoryId\":$SUB,\"content\":\"改\",\"version\":$V}" | jq -c '{code,message}'
printf "  下架             : "; curl -sS -b "$ADM" -X PUT "$B/articles/$A1/offline" | jq -c '{code}'
printf "  已下架再改       : "; V=$($MYSQL -e "select version from ssm_emp.article where article_id=$A1;" 2>/dev/null | tr -d ' ')
curl -sS -b "$ADM" -X PUT "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"articleId\":$A1,\"title\":\"QA-状态机\",\"categoryId\":$SUB,\"content\":\"改\",\"version\":$V}" | jq -c '{code,message}'
printf "  删除（逻辑）     : "; curl -sS -b "$ADM" -X DELETE "$B/articles/$A1" | jq -c '{code}'
printf "  物理行保留       : "; $MYSQL -e "select concat('deleted=',deleted) from ssm_emp.article where article_id=$A1;" 2>/dev/null

printf "  新建 QA-乐观锁   : "; curl -sS -b "$ADM" -X POST "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"title\":\"QA-乐观锁\",\"categoryId\":$SUB,\"content\":\"v1\"}" | jq -c '{code}'
LK=$($MYSQL -e "select article_id from ssm_emp.article where title='QA-乐观锁' order by article_id desc limit 1;" 2>/dev/null | tr -d ' ')
LV=$($MYSQL -e "select version from ssm_emp.article where article_id=$LK;" 2>/dev/null | tr -d ' ')
printf "  草稿直接发布     : "; curl -sS -b "$ADM" -X PUT "$B/articles/$LK/publish" | jq -c '{code,message}'
printf "  首改(v=%s)      : " "$LV"; curl -sS -b "$ADM" -X PUT "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"articleId\":$LK,\"title\":\"QA-乐观锁\",\"categoryId\":$SUB,\"content\":\"v2\",\"version\":$LV}" | jq -c '{code}'
printf "  再改(同 v)      : "; curl -sS -b "$ADM" -X PUT "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"articleId\":$LK,\"title\":\"QA-乐观锁\",\"categoryId\":$SUB,\"content\":\"v3\",\"version\":$LV}" | jq -c '{code,message}'
printf "  版本与正文       : "; $MYSQL -e "select concat('version=',version,' content=',content) from ssm_emp.article where article_id=$LK;" 2>/dev/null

echo
echo "=== 5. 批量发布 / 下架 ==="
for n in 1 2; do
  curl -sS -b "$ADM" -X POST "$B/articles" -H 'Content-Type: application/json' \
    -d "{\"title\":\"QA-批量$n\",\"categoryId\":$SUB,\"content\":\"x\"}" >/dev/null
done
IDS=$($MYSQL -e "select group_concat(article_id) from ssm_emp.article where title like 'QA-批量%' and deleted=0;" 2>/dev/null | tr -d ' ')
for id in $(echo "$IDS" | tr ',' ' '); do curl -sS -b "$ADM" -X PUT "$B/articles/$id/submit" >/dev/null; done
printf "  批量发布 [%s]  : " "$IDS"; curl -sS -b "$ADM" -X PUT "$B/articles/batch/publish" -H 'Content-Type: application/json' -d "[$IDS]" | jq -c '{code,data}'
printf "  重复批量发布     : "; curl -sS -b "$ADM" -X PUT "$B/articles/batch/publish" -H 'Content-Type: application/json' -d "[$IDS]" | jq -c '{code,message}'
printf "  批量下架         : "; curl -sS -b "$ADM" -X PUT "$B/articles/batch/offline" -H 'Content-Type: application/json' -d "[$IDS]" | jq -c '{code,data}'
printf "  空列表           : "; curl -sS -b "$ADM" -X PUT "$B/articles/batch/offline" -H 'Content-Type: application/json' -d '[]' | jq -c '{code,message}'

echo
echo "=== 6. 权限分档（editor / reviewer / viewer）==="
printf "  editor  新建文章       : "; curl -sS -b "$EDT" -X POST "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"title\":\"QA-编辑稿\",\"categoryId\":$SUB,\"content\":\"x\"}" | jq -c '{code}'
E1=$($MYSQL -e "select article_id from ssm_emp.article where title='QA-编辑稿' order by article_id desc limit 1;" 2>/dev/null | tr -d ' ')
printf "  editor  提交审核       : "; curl -sS -b "$EDT" -X PUT "$B/articles/$E1/submit" | jq -c '{code}'
printf "  editor  发布（应 403） : "; curl -sS -o /dev/null -w "HTTP %{http_code}\n" -b "$EDT" -X PUT "$B/articles/$E1/publish"
printf "  reviewer 发布          : "; curl -sS -b "$REV" -X PUT "$B/articles/$E1/publish" | jq -c '{code}'
printf "  reviewer 新建（应 403）: "; curl -sS -o /dev/null -w "HTTP %{http_code}\n" -b "$REV" -X POST "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"title\":\"x\",\"categoryId\":$SUB,\"content\":\"x\"}"
printf "  viewer   读文章        : "; curl -sS -o /dev/null -w "HTTP %{http_code}\n" -b "$VW" "$B/articles?size=1"
printf "  viewer   写文章（应 403）: "; curl -sS -o /dev/null -w "HTTP %{http_code}\n" -b "$VW" -X POST "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"title\":\"x\",\"categoryId\":$SUB,\"content\":\"x\"}"
printf "  viewer   改分类（应 403）: "; curl -sS -o /dev/null -w "HTTP %{http_code}\n" -b "$VW" -X PUT "$B/categories/$SUB/status?status=1"

echo
echo "=== 7. 注册 ==="
printf "  注册 qa_cms01   : "; curl -sS -X POST "$B/register" -H 'Content-Type: application/json' \
  -d '{"username":"qa_cms01","password":"qa123456","displayName":"注册验收"}' | jq -c '{code}'
printf "  重复注册        : "; curl -sS -X POST "$B/register" -H 'Content-Type: application/json' \
  -d '{"username":"qa_cms01","password":"qa123456"}' | jq -c '{code,message}'
printf "  弱口令          : "; curl -sS -X POST "$B/register" -H 'Content-Type: application/json' \
  -d '{"username":"qa_cms02","password":"123"}' | jq -c '{code,message}'
printf "  非法用户名      : "; curl -sS -X POST "$B/register" -H 'Content-Type: application/json' \
  -d '{"username":"a!","password":"qa123456"}' | jq -c '{code,message}'
printf "  新账号登录      : "; curl -sS -c "$NEW" -X POST "$B/login" -H 'Content-Type: application/json' \
  -d '{"username":"qa_cms01","password":"qa123456"}' | jq -c '{code,user:.data.username}'
printf "  新账号权限      : "; curl -sS -b "$NEW" "$B/me" | jq -c '{n:(.data.permissions|length),has:(.data.permissions|sort)}'
printf "  新账号写文章    : "; curl -sS -o /dev/null -w "HTTP %{http_code}\n" -b "$NEW" -X POST "$B/articles" -H 'Content-Type: application/json' \
  -d "{\"title\":\"x\",\"categoryId\":$SUB,\"content\":\"x\"}"

echo
echo "=== 8. 审计留痕（内容模块）==="
curl -sS -b "$ADM" "$B/op-logs?size=6" | jq -r '.data.records[] | "  \(.operator) \(.action) \(.target) result=\(.result) \(.detail)"'

echo
echo "=== 9. 收尾清理与基线核对 ==="
cleanup
printf "  清理后（分类/文章/账号）: "
$MYSQL -e "select concat((select count(*) from ssm_emp.category),'/',(select count(*) from ssm_emp.article),'/',(select count(*) from ssm_emp.sys_user));" 2>/dev/null
