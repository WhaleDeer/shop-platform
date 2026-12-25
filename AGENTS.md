# shop-platform — 多商户电商交易平台

## 结构
- `server/` — Spring Boot 3.5.6 + MyBatis-Plus 3.5.6 + Flyway，单 Maven 工程，按业务域分包（modular monolith）
- `web/` — pnpm workspace：`packages/shared` + `apps/web-user`（端口 5173，base `/`）+ `apps/web-admin`（端口 5174，base `/admin/`）
- `deploy/` — 服务器 Dockerfile / Nginx 配置 / deploy.sh
- `docs/deploy.md` — 上线步骤

## 技术栈
- Java 21（`JAVA_HOME=D:\code\jdk21`）、Maven 3.9.16（`D:\code\maven\bin\mvn.cmd`）
- PostgreSQL 16 + Redis 7（本地开发：Docker Compose 或便携进程，端口/凭据一致）
- Vue 3 + TS + Vite + Pinia + Vue Router + Element Plus + axios
- 支付全程模拟（模拟网关 + HMAC 签名 + 重试幂等 + 虚拟钱包 + 结算/提现/对账）

## 命令
- 依赖：`docker compose up -d postgres redis`（或便携 PG/Redis，见 `docs/deploy.md`）
- 后端：`cd server && D:\code\maven\bin\mvn.cmd -DskipTests package`；dev 启动 `D:\code\jdk21\bin\java -jar target/shop-server.jar --spring.profiles.active=dev`
- 测试：`cd server && D:\code\maven\bin\mvn.cmd test`（连 `shop_test` 库 + Redis，测试前清表）
- 前端：`cd web && pnpm install && pnpm dev:user` / `pnpm dev:admin`；构建 `pnpm -r build`；类型检查 `pnpm typecheck`
- 整栈：`docker compose up -d --build`

## 演示账号（dev 默认，`app.demo-seed=true`）
- 管理员 `admin / Admin@123456`（`admin_level=SUPER`）
- 用户 `13800000001 / User@123456`（钱包初始 500.00）
- 商家 owner `merchant1 / Merchant@123456`（数码优选）、`merchant2 / Merchant@123456`（服饰小铺）
- 员工（merchant1）：`erp_wh`、`erp_buy`、`erp_fin`、`mer_ops`，密码 `Staff@123456`

## 约定
- 统一响应 `{"code":0,"errorCode":"OK","message":"ok","data":...}`；失败走 HTTP 状态码 + errorCode
- 金额 `NUMERIC(14,2)` / `BigDecimal`（HALF_UP），JSON 一律字符串两位小数
- 时间 `timestamptz` / `OffsetDateTime` ISO-8601；业务时区 `Asia/Shanghai`
- 权限：`AuthContext.requireLogin/requireAdmin/requireStaff/requireMerchantOwner`，不用 `@PreAuthorize` 角色串
- 商家域查询强制 `merchant_id = principal.merchantId`；跨租户返回 404
- 单号 `OrderNoGenerator`：`ORD/PAY/RFD/AS/RC/ST/WD/SM/PO/STK` + 时间 + 4 随机
- 写接口统一 `@Audit(module, action)`
- 数据库结构以 `server/src/main/resources/db/migration/V1__init.sql` 为准；改字段需同步迁移
- 禁止：`account_type` 列（员工看 `merchant_staff`，管理员看 `admin_level`）、真实支付渠道、用户余额提现、Tailwind/图表库
