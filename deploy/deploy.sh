#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

if [ ! -f .env ]; then
  echo "缺少 .env，请先复制 .env.example 为 .env 并填写生产密钥" >&2
  exit 1
fi

DOMAIN=$(grep -E '^SHOP_DOMAIN=' .env | tail -1 | cut -d= -f2- | tr -d '\r')
if [ -z "$DOMAIN" ]; then
  echo "缺少 SHOP_DOMAIN，请在 .env 填写对外域名" >&2
  exit 1
fi

docker compose up -d --build

echo "等待服务就绪..."
for _ in $(seq 1 60); do
  if curl -fsS --resolve "${DOMAIN}:443:127.0.0.1" "https://${DOMAIN}/api/health" >/dev/null 2>&1; then
    echo "部署成功：https://${DOMAIN}/api/health"
    exit 0
  fi
  sleep 3
done

echo "健康检查超时，请查看 docker compose logs" >&2
exit 1
