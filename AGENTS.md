# shop-platform — 多商户电商交易平台

## 结构
- `server/` — Spring Boot 3.5.6 + MyBatis-Plus 3.5.6 + Flyway，单 Maven 工程，按业务域分包（modular monolith）
  - `common/`（ApiResponse/PageResult/ErrorCode/BizException/GlobalExceptionHandler/Audit+Aspect/OrderNoGenerator/MoneyUtils/Db）
  - `config/`（Security/MybatisPlus/Jackson/WebMvc/ConfigService）、`security/`（JwtService/JwtAuthFilter/AuthContext/AuthPrincipal）
  - 业务包：`auth` `user` `merchant` `catalog` `cart` `marketing` `trade` `payment` `erp` `admin` `file` `job`
- `web/` — pnpm workspace：`packages/shared` + `apps/web-user`（5173，base `/`，京东风 UI：`styles/tokens.css` + `components/`）+ `apps/web-admin`（5174，base `/admin/`）
- `deploy/` — `server.Dockerfile`、`web.Dockerfile`、`nginx/default.conf`、`deploy.sh`、`postgres/init/`
- `docs/deploy.md` — 上线步骤；`docs/UI-SPEC.md` — 用户端 UI 令牌/组件/页面规范；`docker-compose.yml` — 整栈编排

## 技术栈
- Java 21（`JAVA_HOME=D:\code\jdk21`）、Maven 3.9.16（`D:\code\maven\bin\mvn.cmd`）
- PostgreSQL 16 + Redis 7；本地开发无 Docker Desktop，用便携进程：PG16 `D:\code\pg16` 数据 `D:\code\pg16data` 跑 `127.0.0.1:5433`（5432 被本机 PG18 服务占用），Redis `D:\code\redis` 跑 `127.0.0.1:6379` 密码 `shop_dev_pw`。`docker-compose.yml` 仍按 5432/6379 + 服务名 postgres/redis 交付服务器
- Vue 3 + TS + Vite + Pinia + Vue Router + Element Plus + axios

## 命令
- 后端构建：`cd server && D:\code\maven\bin\mvn.cmd -DskipTests package`
- 后端 dev：`D:\code\jdk21\bin\java.exe -jar target\shop-server.jar --spring.profiles.active=dev`（demo-seed=true，自动种子演示数据）
- 后端测试：`cd server && D:\code\maven\bin\mvn.cmd test`（profile=test，连 `shop_test` @5433 + Redis；`BaseIntegrationTest` 每用例 TRUNCATE 业务表 + FLUSHDB；SimNotifyJob 在测试中回调地址为 `http://127.0.0.1:1`，回调通过直接签名调用 `/api/pay/callback/*` 验证）
- 前端：`cd web && pnpm install`（若 lockfile 变更用 `--no-frozen-lockfile`）；`pnpm dev:user` / `pnpm dev:admin`；`pnpm -r build`；`pnpm typecheck`
- 整栈：`docker compose up -d --build`（本机无 Docker 未执行，交付服务器验证）

## 演示账号（dev）
- 管理员 `admin / Admin@123456`（SUPER）
- 用户 `13800000001 / User@123456`（钱包 500）
- 商家 owner `merchant1 / Merchant@123456`（数码优选）、`merchant2 / Merchant@123456`（服饰小铺）、`merchant3 / Merchant@123456`（居家生活馆）
- 员工：`merchant1` 下 `erp_wh`（WAREHOUSE）、`erp_buy`（PURCHASER）、`erp_fin`（FINANCE）、`mer_ops`（MERCHANT OPERATOR）；`merchant3` 下 `erp_wh3`（WAREHOUSE），密码均为 `Staff@123456`
- 演示数据：26 个商品（4 个一级类目 / 13 个二级类目）、3 个秒杀；商品主图在 `server/src/main/resources/static/demo/*.svg`，URL 为 `/demo/<slug>.svg`（`SecurityConfig` 放行 `/demo/**`，vite/nginx 已代理 `/demo`）
- 登录页为纯登录卡片（不展示角色/演示账号）；登录后侧边栏按平台运营端（靛蓝）/ 商家中心（墨绿）/ ERP 仓储端（海蓝）分组换色
- 开发模式短信验证码：`dev` profile `expose-dev-code: true`，注册接口回传 `devCode` 并记录到 Redis 列表；管理后台「数据与系统 → 短信验证码(开发)」（`/admin/platform/dev-sms-codes`，仅 DEV 构建且 SUPER 可见）调用 `/api/admin/dev/sms-codes`；生产 `expose-dev-code: false` 时该接口 404
- 短信验证码语义：发送后 5 分钟内有效，期间可重复校验使用（校验成功不删除 Redis，仅重新发送覆盖或到期失效）；同一手机号 60 秒发送冷却

## 约定
- 数据访问：`account/merchant/merchant_staff` 用 MyBatis-Plus（`@Mapper` + `@MapperScan(annotationClass=Mapper.class)`）；其余业务 SQL 统一用 `common.Db`（JdbcTemplate 封装：行键转 camelCase、JSONB→对象、timestamptz→OffsetDateTime、`insert` 返回 id）。原子更新/行锁 SQL 直接写在 Service。
- 统一响应 `{"code":0,"errorCode":"OK","message":"ok","data":...}`；失败走 HTTP 状态码 + errorCode；金额 JSON 一律字符串两位小数（JacksonConfig 全局序列化 BigDecimal）
- 时间 `timestamptz` / `OffsetDateTime`；业务时区 `Asia/Shanghai`
- 权限：`AuthContext.requireLogin/requireAdmin(superOnly)/requireStaff(dept, roles...)/requireMerchantOwner/requireFinance`，不用 `@PreAuthorize`
- 商家域查询强制 `merchant_id = principal.merchantId`；跨租户返回 404
- 写接口统一 `@Audit(module, action)`（AOP 落 `audit_log`，密码/token 字段脱敏）
- 库存变动唯一入口 `erp.InventoryService.applyMovement` / `shipOut`（保证 `stock_movement` 与 `inventory` 一致；对账 STOCK 校验依赖 `stock = Σ stock_movement.quantity`，任何初始库存都必须写 INIT 流水）
- 钱包变更一律 `SELECT ... FOR UPDATE` 后写 `wallet_transaction`（余额 = Σ 流水）；提现冻结额 = Σ APPLYING 提现
- 支付幂等：回调按 payment 状态机处理（PENDING/CLOSED → SUCCESS，SUCCESS/FAILED 忽略），订单 CAS 失败或晚到支付走 `CANCEL_COMPENSATE` 退款入用户钱包
- 定时任务（`job/`）：全部先 `JobLock.tryLock` Redis SET NX，执行后 `unlock`；SimNotifyJob 每 2s 投递模拟回调，重试 5·2^(n-1) 秒封顶 120s，10 次失败置 FAILED
- 数据库结构以 `server/src/main/resources/db/migration/` 为准（V1 全量 + V2 after_sale）；改字段需新增迁移
- 生产安全：prod profile 无任何默认口令/密钥（`SPRING_DATASOURCE_PASSWORD`/`SPRING_DATA_REDIS_PASSWORD`/`SHOP_JWT_SECRET`/`SHOP_SIM_SECRET`/`SHOP_ADMIN_PASSWORD` 必填，缺失即启动失败）；`.env.example` 必填项留空时 compose 拒绝启动；`DEMO_SEED` 默认 false；`application-dev.yml`/`application-test.yml` 才有本地默认口令
- 密码：所有账号口令仅存 BCrypt 哈希（`account.password_hash`，60 字符 `$2a$10$...`，Spring `BCryptPasswordEncoder` 默认强度 10），登录 `matches` 校验；登录失败 5 次/10 分钟用 Redis 计数锁定；JWT 仅存浏览器 localStorage（access 2h + refresh 7d，refresh 以 jti 存 Redis 支持登出吊销）；短信验证码仅 dev/test 走 `expose-dev-code` 回传与日志，生产不写验证码日志，但真实短信通道尚未接入（上线注册前需接服务商）
- 用户端 UI：京东风电商视觉；页面与组件只引用 `apps/web-user/src/styles/tokens.css` 变量（裸 hex 仅允许在该文件），通用商品卡/步进器/图标用 `apps/web-user/src/components/`，改动同步 `docs/UI-SPEC.md`
- 禁止：`account_type` 列、真实支付渠道、用户余额提现、Tailwind/图表库
