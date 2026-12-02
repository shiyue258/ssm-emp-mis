#!/usr/bin/env bash
# 加载演示数据（sql/demo-data.sql）：在 init.sql 基线之上追加一批体量更大的数据。
# 只追加、不改种子行，可重复执行；恢复基线用 scripts/reset_db.sh。
set -o pipefail

cd "$(cd "$(dirname "$0")/.." && pwd)" || exit 9

if ! docker ps --format '{{.Names}}' | grep -qx dev-mysql; then
  echo "容器 dev-mysql 未运行" >&2
  exit 1
fi

echo "=== 导入 sql/demo-data.sql ==="
docker exec -i dev-mysql mysql --default-character-set=utf8mb4 -uroot -p123456 < sql/demo-data.sql || exit 1

echo
echo "提示：本数据下 verify_*.sh 与 UI 回归仍可正常执行（脚本内的判定都是相对的，不写死条数），"
echo "      只是打印出来的条数与文档里按基线写的数字不同。"
echo "      需要与文档一致时执行 scripts/reset_db.sh。"
