# 部署文档（Linux 服务器 + 域名上线）

> 本地开发环境见根目录 `README.md`。本文档用于交付到 Linux 服务器后，用 Docker Compose 一键起整栈（PostgreSQL 16 + Redis 7 + Spring Boot 后端 + Nginx 前端/反代 + Caddy 自动 HTTPS）。

## 1. 服务器前置要求

- Linux x86_64（Ubuntu 22.04/24.04 或同类发行版），2C4G 起步，20GB+ 磁盘
- 若为 2C2G 小内存机器：先添加 2G swap 并持久化，顺序执行 `docker compose build server`、`docker compose build nginx`，Compose 已为后端设置 `JAVA_TOOL_OPTIONS` 内存上限（`-Xmx512m`）
- 已安装 Docker Engine 24+ 与 Docker Compose v2（`docker compose version` 可用）
- 域名 A 记录已解析到服务器公网 IP（例如 `shop.example.com`）
- 安全组/防火墙放行 80、443 端口

## 2. 配置环境变量

```bash
git clone <repo-url> shop-platform
cd shop-platform
cp .env.example .env
```

编辑 `.env`，**必须**填写以下值为强随机串（可用 `openssl rand -hex 32` 生成）；任一必填项留空时 `docker compose` 会直接拒绝启动：

| 变量 | 说明 |
|---|---|
| `SHOP_DOMAIN` | 对外域名（必填，如 `shop.example.com`；需 A 记录解析到服务器，Caddy 自动申请 HTTPS 证书） |
| `DB_PASSWORD` | PostgreSQL 密码（必填） |
| `REDIS_PASSWORD` | Redis 密码（必填） |
| `SHOP_JWT_SECRET` | JWT HS256 签名密钥，至少 32 字节（必填） |
| `SHOP_SIM_SECRET` | 模拟支付网关 HMAC 密钥（必填） |
| `SHOP_ADMIN_USERNAME` / `SHOP_ADMIN_PASSWORD` | 平台超级管理员初始账号（首次启动自动创建，仅存 BCrypt 哈希；密码为空时后端拒绝启动） |
| `DEMO_SEED` | 默认 `false`：不写入任何演示账号/演示商品。仅演示环境可显式设为 `true` |
| `EXPOSE_DEV_CODE` | 默认 `false`：注册/重置验证码不返回 `devCode`。演示/联调环境可设为 `true`，验证码接口回传 `devCode` 并由注册页自动填入（生产接真实短信通道后保持 `false`） |
| `APP_CORS_ORIGINS` | 同域反代填 `https://<SHOP_DOMAIN>`；跨域部署时填前端来源（逗号分隔） |

`.env` 已在 `.gitignore` 中，不会进仓库。生产 profile 不含任何默认口令/密钥，缺项即启动失败。

> 上线前须知：短信验证码目前尚未接入真实通道；演示/联调部署可在 `.env` 设 `EXPOSE_DEV_CODE=true`，注册页获取验证码后会自动填入并显示 `devCode`。生产环境保持 `EXPOSE_DEV_CODE=false`，接短信服务商后用户才可自助注册。商家可由管理员创建或由已有账号申请入驻。

## 3. 启动整栈

```bash
bash deploy/deploy.sh
```

脚本执行 `docker compose up -d --build`，等待 Caddy 自动签发证书后轮询 `https://<SHOP_DOMAIN>/api/health`，成功后输出 `部署成功`。

手动等价命令：

```bash
docker compose up -d --build
curl -fsS https://<SHOP_DOMAIN>/api/health
```

服务说明：

| 容器 | 说明 | 端口 |
|---|---|---|
| `shop-postgres` | PostgreSQL 16，数据卷 `pgdata`，初始化脚本创建 `shop` 与 `shop_test` 库 | 仅本机 `127.0.0.1:5432` |
| `shop-redis` | Redis 7，密码来自 `REDIS_PASSWORD`，数据卷 `redisdata` | 仅本机 `127.0.0.1:6379` |
| `shop-server` | Spring Boot 后端（`prod` profile，Flyway 自动迁移建表，Swagger 关闭，演示数据默认关闭），上传目录卷 `uploads` | 内网 8080 |
| `shop-nginx` | Nginx 1.27：`/` 用户端、`/admin/` 管理后台、`/api/` 反代后端、`/uploads/` 直出上传卷 | 仅容器内 80（不映射宿主机） |
| `shop-caddy` | Caddy 2：监听公网 80/443，自动申请并续期 Let's Encrypt 证书，HTTP 自动跳转 HTTPS | 公网 80、443 |

启动后访问：

- 用户端：`https://<SHOP_DOMAIN>/`
- 管理后台：`https://<SHOP_DOMAIN>/admin/`
- 健康检查：`https://<SHOP_DOMAIN>/api/health`
- 证书数据保存在 `caddy_data` 卷；容器重建或升级时不要删除该卷，否则会重新申请证书。

## 4. 域名与 HTTPS

项目默认内置 `shop-caddy` 容器，负责公网 80/443 与自动 HTTPS（Let's Encrypt / ZeroSSL），配置在 `deploy/caddy/Caddyfile`：

```text
{$SHOP_DOMAIN} {
	encode zstd gzip
	reverse_proxy nginx:80
}
```

前置条件与说明：

1. `SHOP_DOMAIN` 的 A 记录已指向服务器公网 IP，云安全组和 ufw 放行 80、443。
2. 首次启动 Caddy 会自动完成 ACME HTTP-01/TLS-ALPN 挑战并签发证书，通常数秒到数十秒；期间 `https://<SHOP_DOMAIN>` 可能短暂不可用。
3. 证书与续期由 Caddy 自动完成，无需 cron；证书保存在 `caddy_data` 卷，请勿执行 `docker compose down -v`。
4. 如果改用宿主机 Caddy/Nginx 终止 TLS，可去掉 `shop-caddy`，将 `shop-nginx` 端口改为 `127.0.0.1:8088:80` 后由宿主机反代；本项目默认路径不需要。
5. 修改域名后更新 `.env` 的 `SHOP_DOMAIN`、`APP_CORS_ORIGINS`，执行 `docker compose up -d --force-recreate caddy server`。

> 注意：模拟支付网关回调地址为 `APP_BASE_URL`（容器内为 `http://server:8080`），不依赖公网域名；用户浏览器访问统一走 `https://<SHOP_DOMAIN>`。

## 5. 数据备份与恢复

### 备份（建议每日 cron）

```bash
docker compose exec -T postgres pg_dump -U shop -d shop -F c -f /tmp/shop.dump
docker cp shop-postgres:/tmp/shop.dump ./backup-shop-$(date +%F).dump
```

上传文件卷备份：

```bash
docker run --rm -v shop-platform_uploads:/data -v "$PWD":/backup alpine \
  tar czf /backup/uploads-$(date +%F).tar.gz -C /data .
```

### 恢复

```bash
docker cp ./backup-shop-2026-01-01.dump shop-postgres:/tmp/shop.dump
docker compose exec -T postgres pg_restore -U shop -d shop --clean --if-exists /tmp/shop.dump
```

## 6. 升级

```bash
git pull
docker compose up -d --build
curl -s http://localhost/api/health
```

- 后端启动时 Flyway 自动执行 `server/src/main/resources/db/migration/` 下的新迁移。
- 前端构建产物内嵌在 Nginx 镜像中，`--build` 会重新构建。

## 7. 运维与排错

- 查看日志：`docker compose logs -f server` / `docker compose logs -f nginx`
- 重启：`docker compose restart server`
- 查看容器状态：`docker compose ps`
- 定时任务（订单超时关单、自动确认收货、模拟回调投递、优惠券过期、日终结算、日终对账）都在 `shop-server` 内运行，使用 Redis `SET NX` 锁避免重复执行；**请保持单实例部署**。
- 数据库迁移状态：`docker compose exec postgres psql -U shop -d shop -c "select version, description, success from flyway_schema_history order by installed_rank"`

## 8. 本地开发环境说明（与服务器差异）

本机开发时无 Docker Desktop，采用便携进程方式运行依赖（与 compose 端口/凭据对齐）：

| 组件 | 本地位置 | 本地端口 | 说明 |
|---|---|---|---|
| PostgreSQL 16 | 便携版 PG16 安装目录 `<pg16-install>`（数据目录 `<pg16-data>`） | `127.0.0.1:5433` | 本机已有 PostgreSQL 18 服务占用 5432，故本地用 5433；`application-dev.yml` / `application-test.yml` 指向 5433 |
| Redis | 便携版 Redis 安装目录 `<redis-install>` | `127.0.0.1:6379` | 密码 `shop_dev_pw` |
| 后端 | `server/` | `8080` | `--spring.profiles.active=dev` |
| web-user | `web/apps/web-user` | `5173` | Vite 代理 `/api`、`/uploads` → 8080 |
| web-admin | `web/apps/web-admin` | `5174` | base `/admin/` |

启动命令：

```powershell
# PostgreSQL（PowerShell / CMD）
<pg16-install>\bin\postgres.exe -D <pg16-data> -p 5433 -c listen_addresses=127.0.0.1
# Redis
<redis-install>\redis-server.exe --requirepass shop_dev_pw --port 6379 --save "" --appendonly no
# 后端
cd server; java -jar target\shop-server.jar --spring.profiles.active=dev
# 前端
cd web; pnpm install; pnpm dev:user   # 或 pnpm dev:admin
```

> 交付的 `docker-compose.yml` 仍按 `5432`/`6379` 标准端口与 `postgres`/`redis` 服务名编排，未在本机执行 `docker compose up --build`（本机无 Docker），需在具备 Docker 的 Linux 服务器上按第 3 节验证整栈。
