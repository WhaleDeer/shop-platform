# shop-platform — 多商户电商交易平台

## 结构
- `server/` — Spring Boot 3.5.6 + MyBatis-Plus 3.5.6 + Flyway，单 Maven 工程，按业务域分包（modular monolith）
  - `common/`（ApiResponse/PageResult/ErrorCode/BizException/GlobalExceptionHandler/Audit+Aspect/OrderNoGenerator/MoneyUtils/Db）
  - `config/`（Security/MybatisPlus/Jackson/WebMvc/ConfigService）、`security/`（JwtService/JwtAuthFilter/AuthContext/AuthPrincipal）
  - 业务包：`auth` `user` `merchant` `catalog` `cart` `marketing` `trade` `payment` `erp` `admin` `file` `job`
- `web/` — pnpm workspace：`packages/shared` + `apps/web-user`（5173，base `/`，京东风 UI：`styles/tokens.css` + `components/`）+ `apps/web-admin`（5174，base `/admin/`）
- `deploy/` — `server.Dockerfile`、`web.Dockerfile`、`nginx/default.conf`、`deploy.sh`、`postgres/init/`
- `docs/deploy.md` — 上线步骤；`docs/UI-SPEC.md` — 用户端 UI 令牌/组件/页面规范；`docs/FLOWS.md` — 全业务流程与状态机；`docker-compose.yml` — 整栈编排

## 技术栈
- Java 21（`JAVA_HOME` 指向 JDK 21）、Maven 3.9+
- PostgreSQL 16 + Redis 7；本地开发无 Docker Desktop，用便携进程：PG16 安装目录 `<pg16-install>`、数据目录 `<pg16-data>` 跑 `127.0.0.1:5433`（5432 被本机 PG18 服务占用），Redis 安装目录 `<redis-install>` 跑 `127.0.0.1:6379` 密码 `shop_dev_pw`。`docker-compose.yml` 仍按 5432/6379 + 服务名 postgres/redis 交付服务器
- Vue 3 + TS + Vite + Pinia + Vue Router + Element Plus + axios

## 命令
- 后端构建：`cd server && mvn -DskipTests package`
- 后端 dev：`java -jar target/shop-server.jar --spring.profiles.active=dev`（demo-seed=true，自动种子演示数据）
- 后端测试：`cd server && mvn test`（profile=test，连 `shop_test` @5433 + Redis；`BaseIntegrationTest` 每用例 TRUNCATE 业务表 + FLUSHDB；SimNotifyJob 在测试中回调地址为 `http://127.0.0.1:1`，回调通过直接签名调用 `/api/pay/callback/*` 验证）
- 前端：`cd web && pnpm install`（若 lockfile 变更用 `--no-frozen-lockfile`）；`pnpm dev:user` / `pnpm dev:admin`；`pnpm -r build`；`pnpm typecheck`；`pnpm e2e:typecheck`
- E2E（`web/e2e`，Playwright）：`pnpm e2e` 需先起 dev 后端（独立 `shop_e2e` 库）+ 两端 Vite；本地复用系统 Chrome 用 `PW_CHANNEL=chrome`；3 条主链路 `order` / `aftersale` / `settlement`；结算用例会把成交账本回拨 1 天（测试夹具），不要指向 dev 库
- CI：`.github/workflows/ci.yml`（backend-test: `mvn -B test`；e2e: `pnpm -r build` + Playwright Chromium，Postgres16 5433 + Redis7 6379，`TZ=Asia/Shanghai`）；改 E2E 或 workflow 后本地先跑 `pnpm -r build` + `pnpm e2e:typecheck` + `pnpm e2e`，推送后看 `gh run watch`
- 整栈：`docker compose up -d --build`（本机无 Docker 未执行，交付服务器验证）

## 演示账号（dev）
- 管理员 `admin / Admin@123456`（SUPER）
- 用户 `13800000001 / User@123456`（钱包 500）
- 商家 owner `merchant1 / Merchant@123456`（数码优选）、`merchant2 / Merchant@123456`（服饰小铺）、`merchant3 / Merchant@123456`（居家生活馆）
- 员工：`merchant1` 下 `erp_wh`（WAREHOUSE）、`erp_buy`（PURCHASER）、`erp_fin`（FINANCE）、`mer_ops`（MERCHANT OPERATOR）；`merchant3` 下 `erp_wh3`（WAREHOUSE），密码均为 `Staff@123456`
- 演示数据：26 个商品（4 个一级类目 / 13 个二级类目）、3 个秒杀；商品主图在 `server/src/main/resources/static/demo/*.svg`，URL 为 `/demo/<slug>.svg`（`SecurityConfig` 放行 `/demo/**`，vite/nginx 已代理 `/demo`）
- 登录页为纯登录卡片（不展示角色/演示账号）；登录后侧边栏按平台运营端（靛蓝）/ 商家中心（墨绿）/ ERP 仓储端（海蓝）分组换色
- 开发模式短信验证码：`dev`/`test` profile `expose-dev-code: true`，注册接口回传 `devCode` 并记录到 Redis 列表；管理后台「数据与系统 → 短信验证码(开发)」（`/admin/platform/dev-sms-codes`，仅 DEV 构建且 SUPER 可见）调用 `/api/admin/dev/sms-codes`；`prod` 默认 `APP_EXPOSE_DEV_CODE=false`（接口不返回 `devCode`、dev 接口 404），演示/联调部署可在 `.env` 设 `EXPOSE_DEV_CODE=true` 让注册页自动填入验证码
- 短信验证码语义：发送后 5 分钟内有效，期间可重复校验使用（校验成功不删除 Redis，仅重新发送覆盖或到期失效）；同一手机号 60 秒发送冷却

## 约定
- 数据访问：`account/merchant/merchant_staff` 用 MyBatis-Plus（`@Mapper` + `@MapperScan(annotationClass=Mapper.class)`）；其余业务 SQL 统一用 `common.Db`（JdbcTemplate 封装：行键转 camelCase、JSONB→对象、timestamptz→OffsetDateTime、`insert` 返回 id）。原子更新/行锁 SQL 直接写在 Service。
- 统一响应 `{"code":0,"errorCode":"OK","message":"ok","data":...}`；失败走 HTTP 状态码 + errorCode；金额 JSON 一律字符串两位小数（JacksonConfig 全局序列化 BigDecimal）
- 时间 `timestamptz` / `OffsetDateTime`；业务时区 `Asia/Shanghai`
- 权限：`AuthContext.requireLogin/requireAdmin(superOnly)/requireStaff(dept, roles...)/requireActiveStaff(dept, roles...)/requireFinance`，不用 `@PreAuthorize`。`PENDING/REJECTED` 商家一律 409 `MERCHANT_STATUS_INVALID` 且 `profile.staff` 隐藏；`FROZEN` 仅允许履约/财务/查看类（requireStaff/requireFinance），经营管理写操作走 requireActiveStaff；商家审核通过自动建默认仓（MAIN）
- ERP 角色分离：`WAREHOUSE` 负责库存调整/货位/预警/盘点/仓库/发货/采购收货；`PURCHASER` 负责供应商与采购单创建/提交/取消（含重复 SKU、停用供应商/仓库/SKU 校验）；`FINANCE` 只负责采购审批与财务页（结算/提现/钱包/账本/报表）；对账批次/明细仅平台管理员可访问（`/api/admin/finance/reconciliation*`），原 `/api/finance/reconciliation*` 已移除；前端路由 `meta.erpRoles` 与菜单按角色隐藏
- ERP 选项接口：`GET /api/erp/skus` 返回商家全部 SKU，`GET /api/erp/inventory/options?warehouseId=` 返回仓库全 SKU 及库存，供采购单/盘点下拉不受分页限制；新建 SKU 自动在默认仓建 0 库存行（`V4__ensure_default_inventory.sql` 回填历史缺失）
- 商家域查询强制 `merchant_id = principal.merchantId`；跨租户返回 404
- 写接口统一 `@Audit(module, action)`（AOP 落 `audit_log`，密码/token 字段脱敏）
- 库存变动唯一入口 `erp.InventoryService.applyMovement` / `shipOut`（保证 `stock_movement` 与 `inventory` 一致；对账 STOCK 校验依赖 `stock = Σ stock_movement.quantity`，任何初始库存都必须写 INIT 流水）
- 钱包变更一律 `SELECT ... FOR UPDATE` 后写 `wallet_transaction`（余额 = Σ 流水）；提现冻结额 = Σ APPLYING 提现
- 支付幂等：回调按 payment 状态机处理（PENDING/CLOSED → SUCCESS，SUCCESS/FAILED 忽略），订单 CAS 失败或晚到支付走 `CANCEL_COMPENSATE` 退款入用户钱包；回调 nonce 仅处理成功后写入；同一订单存在已 SUCCESS 渠道交易时禁止再发起支付/关闭旧支付单；发起/回调/取消统一先锁订单再锁支付单；SimNotifyJob 每次重试前重新生成 timestamp/nonce 并重签 payload
- 订单状态：PENDING_PAY → PAID → SHIPPED → COMPLETED；PENDING_PAY → CANCELLED；售后退款把剩余可发项退完时 PAID/SHIPPED → REFUNDED（web 端 ORDER_STATUS 标签待补）；发货只发 `refunded_amount < pay_amount` 的订单项；PAID 仅退款释放 locked_stock（不走 stock_movement），退款全部完成关闭订单与 PENDING 支付；售后申请锁订单+订单项并有部分唯一索引
- 账本口径：仅订单 COMPLETED 确认 SALE_INCOME + 负 COMMISSION；未完成订单售后退款不写账本，完成时跳过全退项；已完成订单售后退款写 REFUND_DEDUCT -pay 并冲回 COMMISSION（正数）使商品净额为 0；结算对未结算账本 `FOR UPDATE` 锁定后聚合并按 id 绑定 settlement_id
- 定时任务（`job/`）：全部先 `JobLock.tryLock` Redis SET NX，执行后 `unlock`；SimNotifyJob 每 2s 投递模拟回调，重试 5·2^(n-1) 秒封顶 120s，10 次失败置 FAILED
- 数据库结构以 `server/src/main/resources/db/migration/` 为准（V1 全量 + V2 after_sale + V3 REFUNDED 状态与售后活跃唯一索引 + V4 默认仓库存行回填 + V5 调拨流水类型）；改字段需新增迁移
- 数据一致性：折扣分摊用“分”最大余数法（每项非负且≤商品小计）；满减 reduce 必须 < threshold，预览与下单共用 0.01 保底口径；盘点完成按当前库存算差异流水并去重 SKU；采购收货锁采购单；对账 STOCK 统计 PENDING_PAY 与未退款 PAID 的 locked_stock；数据源会话时区 `Asia/Shanghai`，默认日期用 `LocalDate.now(ZoneId.of("Asia/Shanghai"))`
- 会话与验证码：refresh 仅存 Redis jti 并登记 `auth:account-refresh:<accountId>`，refresh 用 Lua 原子消费；改密/员工重置/禁用账号/登出吊销对应 refresh；`/api/auth/logout` 允许只凭 refresh token；短信验证码 5 分钟可复用但错 5 次即作废（失败计数 `auth:sms:try:*`）
- 审计：`AuditAspect` 脱敏 password/token/secret/accountNo/phone/receiver/contactPhone/accountName/address detail/businessLicenseUrl；detail 超 4000 字符落合法 JSON 摘要（`truncated=true` + `argsPreview`）而非裸截断；提现审核响应 account_no 掩码
- 生产安全：prod profile 无任何默认口令/密钥（`SPRING_DATASOURCE_PASSWORD`/`SPRING_DATA_REDIS_PASSWORD`/`SHOP_JWT_SECRET`/`SHOP_SIM_SECRET`/`SHOP_ADMIN_PASSWORD` 必填，缺失即启动失败）；`.env.example` 必填项留空时 compose 拒绝启动；`DEMO_SEED` 与 `EXPOSE_DEV_CODE` 默认 false；`application-dev.yml`/`application-test.yml` 才有本地默认口令
- 密码：所有账号口令仅存 BCrypt 哈希（`account.password_hash`，60 字符 `$2a$10$...`，Spring `BCryptPasswordEncoder` 默认强度 10），登录 `matches` 校验；登录失败 5 次/10 分钟用 Redis 计数锁定；JWT 仅存浏览器 localStorage（access 2h + refresh 7d，refresh 以 jti 存 Redis 支持登出吊销）；短信验证码默认仅 dev/test 走 `expose-dev-code` 回传与日志，演示部署需显式开启 `EXPOSE_DEV_CODE=true`；生产关闭且真实短信通道尚未接入（上线注册前需接服务商）
- 用户端 UI：京东风电商视觉；页面与组件只引用 `apps/web-user/src/styles/tokens.css` 变量（裸 hex 仅允许在该文件），通用商品卡/步进器/图标/搜索联想/地址弹窗用 `apps/web-user/src/components/`（`AddressFormDialog.vue` 省市区三级下拉供结算、个人中心、秒杀弹窗复用；`SearchSuggest.vue` 用于桌面头部与列表页），改动同步 `docs/UI-SPEC.md`
- 用户端页面与流程：`/shop/:id` 店铺页（`GET /api/catalog/shops/{id}` 仅 APPROVED+OPEN，404 空态）；目录 `GET /api/catalog/spus` 支持 `merchantId` 过滤并返回汇总默认仓可售库存 `availableStock`，售罄商品保留展示“已售罄/暂时缺货”；`/seckills/active` 保留售罄活动并返回 `soldOut`（首页显示已抢光）；结算多商家拆单直达 `/pay?orderNos=A,B` 批量收银台（余额逐笔支付/模拟渠道逐笔模拟，全部成功回订单列表）；商品详情规格按 `spec_def` 展示可点击规格值，缺货/不可售选项可选中并给出原因，秒杀提示仅对应 SKU 参与且加购按日常价；管理后台 `AdminLayout` 按平台/商家/ERP 三端分组，商家冻结复用同一 `buildMerchantGroups` helper
- 优惠券：平台统一每人每券限领 1 张——`CouponService.claim` 按 `user_coupon` 累计领取数 ≥ 1 拒绝（COUPON_LIMIT），建券接口 `CouponReq` 不再收 `perUserLimit`（DB 列固定写 1）；`GET /api/coupons/claimable` 返回 `claimed_count`（未登录为 0），用户端已领按钮置灰「已领取」
- 商品规格：`spu.spec_def` 存 `[{"name":"颜色","values":["黑","白"]}]`，`sku.specs` 为 `{规格名:规格值}`；商家后台商品编辑按「规格名 + 逗号分隔规格值」录入并自动笛卡尔积生成 SKU 行（不再手写 JSON），旧数据无 spec_def 时由 SKU specs 归纳
- 演示数据（DemoDataSeeder）：商品多为多规格组合（颜色×尺码/内存×存储等），幂等策略——已有 SPU 会补齐缺失 SKU、回填 spec_def 并重算 min/max_price；演示券 per_user_limit 统一 1
- 库存口径：默认仓可售库存（`stock - locked_stock`）是唯一「可买库存」——商品详情/列表、购物车（列表/加购/改数量）、结算预览、下单锁库、上架校验均按默认仓统计；仓间调拨 `POST /api/erp/inventory/transfer`（`TRANSFER_OUT/TRANSFER_IN` 流水）；切换默认仓需目标仓 `ENABLE` 且有可售库存；仓库可停用（默认仓或有库存的仓不可停用）
- 商品规格变更：编辑商品时未随请求提交的旧 SKU 自动置 `DISABLE`；旧 SKU 有库存/锁定库存时返回 409，提示先在 ERP 清零或调拨
- 类目停用：`VISIBLE_JOIN`、商品详情、上架、下单 `loadSaleableSku` 均校验本级与父类目 `ENABLE`；停用类目下商品不可见、不可下单、不可上架
- 售后：`confirm-received` 要求买家已填写退货物流（`return_shipped_at` 非空），前端未填时按钮不出；退货入库 `operator_id` 为操作账号 id
- 入驻：被拒后 `POST /api/user/merchant-applies/retry` 可携带 `ApplyReq` 更新资料再置 `PENDING`
- 结算/对账：手动补跑结算仅允许已结束自然日（默认昨天，`job:settlement` 锁，今天/未来 400）；对账为当前全量一致性快照（`biz_date` 为批次日期，定时/手动共用 `job:reconciliation` 锁）；`JobLock` 值为持有令牌、Lua 校验后删除，TTL 300s
- 财务口径：销售日报按 `merchant_ledger` 入账日聚合（SALE_INCOME/COMMISSION/REFUND_DEDUCT），Top 商品按账本销售额；佣金率 `0 ≤ r < 1`（上限 0.9999）
- 采购/盘点/发货：采购 `submit`/`approve` 重跑引用校验（供应商/仓库/SKU 启用），新增 `POST /api/erp/purchase-orders/{id}/close`（APPROVED/PARTIAL_RECEIVED→CANCELLED，保留已收）；盘点 `diff` 按完成时实时库存差额（与流水一致）；待发货明细过滤已退款商品，订单存在 `APPLYING` 售后时禁止发货
- 冻结商家（FROZEN）：商家门户裁剪菜单并提示；ERP 端显示警示横幅；采购审批/收货、发货（`requireStaff`）可继续，新建采购/库存调整/盘点/仓库维护仍走 `requireActiveStaff` 拒绝
- 秒杀/券：创建秒杀要求 SPU 在售且结束时间晚于当前，平台审核复验（未结束/在售/启用/价差）并可 `POST /api/admin/seckills/{id}/stop`；秒杀限购统计排除已退款订单；券/秒杀结束时间须晚于当前，停止仅允许 `ACTIVE`
- 配置：`/api/admin/configs` 读/写均仅 SUPER；`GET /api/config/public` 返回 `siteName`，前端标题/品牌/登录页从该接口读取
- 禁止：`account_type` 列、真实支付渠道、用户余额提现、Tailwind/图表库
