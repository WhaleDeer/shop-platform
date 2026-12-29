# shop-platform · 多商户电商交易平台

多商户电商交易平台，4 端：用户端（响应式商城）、商家端、ERP 端、平台管理端；支付全程模拟（模拟网关 + HMAC 签名 + 重试幂等 + 虚拟钱包 + 结算/提现/对账）。

## 技术栈

- 后端：Java 21 + Spring Boot 3.5.6 + MyBatis-Plus 3.5.6 + Flyway + PostgreSQL 16 + Redis 7 + jjwt 0.12.6
- 前端：Vue 3 + TypeScript + Vite + Pinia + Vue Router + Element Plus + axios（pnpm workspace）
- 部署：Docker Compose（postgres / redis / server / nginx）

## 仓库结构

```text
shop-platform/
  server/                 Spring Boot 后端（按业务域分包，modular monolith）
    src/main/java/com/shopplatform/
      common/ config/ security/ auth/ user/ merchant/ catalog/ cart/
      marketing/ trade/ payment/ erp/ admin/ file/ job/
    src/main/resources/db/migration/V1__init.sql ~ V5__transfer_movement.sql
    src/test/java/com/shopplatform/  集成测试（连 shop_test + Redis）
  web/
    packages/shared/      共享 http（401 单飞 refresh）、token 存取、格式化、常量、类型
    apps/web-user/        用户端商城（端口 5173，base /，京东风 UI：tokens.css + components/）
    apps/web-admin/       管理后台（端口 5174，base /admin/，按角色渲染商家/ERP/平台菜单）
    e2e/                  Playwright 端到端测试（下单 / 售后 / 结算 三条主链路）
  .github/workflows/ci.yml  GitHub Actions：后端 mvn test + 前端构建 + Playwright E2E
  deploy/                 Dockerfile、Nginx 配置、deploy.sh、postgres 初始化脚本
  docs/deploy.md          服务器上线步骤（域名、HTTPS、备份、升级）
  docs/UI-SPEC.md         用户端 UI 令牌、共享组件与页面规范
  docs/FLOWS.md           全业务流程（用户/售后/商家/商品/ERP/财务/平台/定时任务）
  docker-compose.yml      整栈编排
```

## 本地启动（开发）

前置：PostgreSQL 16 与 Redis 7。推荐 `docker compose up -d postgres redis`；无 Docker 时用便携进程（见 `docs/deploy.md` 第 8 节，本地端口 5433）。

```bash
# 1. 数据库与缓存（或按 docs/deploy.md 用便携进程）
docker compose up -d postgres redis

# 2. 后端（dev profile，默认 app.demo-seed=true 自动写入演示数据）
cd server
mvn -DskipTests package
java -jar target/shop-server.jar --spring.profiles.active=dev

# 3. 前端
cd web
pnpm install
pnpm dev:user    # http://localhost:5173
pnpm dev:admin   # http://localhost:5174/admin/
```

健康检查：`curl http://localhost:8080/api/health`

## 演示账号（本地 dev 与云端演示环境）

云端演示环境：用户端 `https://sunshine261925.top/`，管理后台 `https://sunshine261925.top/admin/`。
除平台超管外，本地 dev 与云端使用同一套演示账号和密码（已逐账号实测云端登录）。

| 角色 | 账号 | 密码 | 说明 |
|---|---|---|---|
| 平台超管 | `admin` | 本地 dev：`Admin@123456`；云端：`ShopAdmin-95fd2778d8c0` | `adminLevel=SUPER`，`/admin/platform/*`；云端密码来自 `.env` 的 `SHOP_ADMIN_PASSWORD`，非 dev 默认值 |
| 用户（演示为主） | `13800000001` | `User@123456` | 演示用户，14 笔订单覆盖全部状态 |
| 其他演示用户 | `13800000002` / `13800000003` / `13800000004` / `13800000005` / `13800000006` | `User@123456` | 李小明 / 王芳 / 张伟 / 陈静 / 赵磊 |
| 商家店主 | `merchant1` / `merchant2` / `merchant3` | `Merchant@123456` | 数码优选 / 服饰小铺 / 居家生活馆 |
| 待审核申请者 | `apply_pending` | `Merchant@123456` | 星河申请者，星河数码旗舰店（PENDING） |
| 已拒绝申请者 | `apply_rejected` | `Merchant@123456` | 悦读店主，悦读书屋（REJECTED） |
| ERP 仓管 | `erp_wh` / `erp_wh2` / `erp_wh3` | `Staff@123456` | 数码优选 / 服饰小铺 / 居家生活馆 |
| ERP 采购 | `erp_buy` | `Staff@123456` | 数码优选（merchant1），供应商/采购单 |
| ERP 财务 | `erp_fin` | `Staff@123456` | 数码优选（merchant1），采购审批 + 财务页（对账仅平台管理员） |
| 商家运营 | `mer_ops` / `mer2_ops` / `mer3_ops` | `Staff@123456` | 数码优选 / 服饰小铺 / 居家生活馆的运营专员 |

> 云端超管密码由部署 `.env` 管理；如更换部署或修改 `.env`，同步更新本表。演示账号共 20 个，均已列在上表。

- 基础数据：4 个一级类目 / 13 个二级类目、26 个 SPU（多数为多规格组合）、7 个满减活动、11 张券（统一每人限领 1 张）、9 个秒杀活动（含审核中/已拒绝/已停止）、6 个用户账号、5 家商家（3 家营业 + 1 待审核 + 1 已拒绝）。
- 展示型数据（`DemoShowcaseSeeder`，空库首次启动自动生成一次）：38 笔订单（待支付/已支付/已发货/已完成/已取消/已退款）、10 条售后（申请中/退货中/已退款/已拒绝/已撤销）、11 条商品评价与商家回复、余额充值/支付/退款流水、24 张用户优惠券；三家商家各配 2 个仓库、供应商、14 张采购单（全状态）、7 张盘点单、3 条仓间调拨、低库存预警 SKU；12 张结算单（待确认/已确认/已打款）、5 笔提现（审核中/已打款/已拒绝）、27 条审计日志、2 个对账批次（MATCH）。

## 功能范围

- 认证：账号密码登录 + 短信验证码（dev/test 返回 `devCode` 并写日志；演示部署可用 `.env` 的 `EXPOSE_DEV_CODE=true` 开启并自动填入注册页）、JWT access 2h / refresh 7d 旋转、登录失败 5 次锁定 429、禁用账号立即失效
- 商品与搜索：两级类目、SPU/SKU、`pg_trgm` 模糊搜索、价格区间与排序、收藏、评价与商家回复
- 营销：商家券/平台券（行锁防超发、每人每券限领 1 张、领券中心已领置灰）、满减自动取最优、秒杀（活动审核、库存原子扣减、限购、取消回补）、过期任务
- 交易：购物车、多商家拆单、满减 + 券叠加与金额分摊（尾差吸收）、库存锁定、超时关单、确认收货与自动确认、商家账本（收入/佣金）
- 支付：余额钱包、模拟支付宝/微信、HMAC 回调验签 + 时间戳 + nonce 防重放 + 幂等、失败重试（指数退避 10 次）、晚到支付自动补偿退款、余额充值
- 售后：仅退款（未发货即时退）/ 退货退款（同意 → 用户填物流 → 商家确认收货 → 入库 + 退款；未填物流不可确认收货）、拒绝、撤销、7 天窗口
- ERP：仓库与默认仓（切默认仓校验可售库存、仓库停用）、库存变动唯一入口（流水）、仓间调拨、预警、盘点（快照/实盘/盈亏）、供应商、采购单（草稿/提交/审批/部分收货/全收/关闭剩余）、发货（原子出库 + 物流单）
- 财务：日终结算（仅净额 > 0 生成，负额结转；手动补跑仅限已结束自然日）、确认/打款、提现申请冻结/通过/拒绝、7 项对账（支付/充值/订单/退款/钱包/结算/库存全量一致性快照）与批次重跑、销售日报/库存/销量 Top 报表（按账本入账日）
- 平台：用户管理、商家入驻审核/佣金率（`<1`）/冻结解冻、类目管理（停用即对商品生效）、平台券、秒杀审核与停止、订单只读、结算/提现/对账/模拟交易、操作日志（AOP 审计）、平台配置（仅 SUPER 可读写）、概览报表

## 测试与构建

```bash
# 后端测试（连 jdbc:postgresql://localhost:5433/shop_test + Redis localhost:6379）
cd server
mvn test

# 前端构建与类型检查
cd web
pnpm -r build

# E2E 类型检查
pnpm e2e:typecheck

# Playwright E2E（需要后端 dev profile + 5173/5174 dev server 已启动；使用独立 shop_e2e 库）
# 本地复用系统 Chrome：PW_CHANNEL=chrome pnpm e2e（CI 使用 Playwright Chromium）
pnpm e2e
```

**E2E 说明**

- 用例：`order.spec.ts`（登录 → 立即购买 → 新增地址 → 提交订单 → 余额支付）、`aftersale.spec.ts`（申请仅退款 → 商家同意 → 退款完成）、`settlement.spec.ts`（支付 → ERP 发货 → 确认收货 → 平台补跑昨日结算 → 确认 → 打款 → 商家侧可见）、`storefront.spec.ts`（搜索联想、订单店铺/商品链接、收藏切换、秒杀规格提示/数量与加购）。
- 默认连接：用户端 `localhost:5173`、后台 `localhost:5174/admin`、接口 `localhost:8080`（须用 `localhost`，后端 CORS 白名单默认只允许 `http://localhost:5173/5174`）、数据库 `postgresql://shop:shop_dev_pw@127.0.0.1:5433/shop_e2e`（可用 `E2E_USER_URL` / `E2E_ADMIN_URL` / `E2E_API_URL` / `E2E_DB_URL` 覆盖）。
- 结算用例会将本次成交账本 `created_at` 回拨 1 天（仅测试夹具），使平台端可按昨天补跑；请使用全新 `shop_e2e` 库，避免与旧结算单冲突。
- 浏览器安装（CI 用）：`cd web && pnpm --filter e2e exec playwright install --with-deps chromium`。

**CI**：`.github/workflows/ci.yml` 在 push main / PR 时并行运行 `backend-test`（Postgres 16 + Redis 7 服务容器，`mvn -B test`）与 `e2e`（`pnpm install --frozen-lockfile`、`pnpm -r build`、打包后端、启动 dev 后端与两端 Vite、运行 Playwright 主链路）。

测试类：`AuthRbacTest`、`OrderConcurrencyTest`、`OrderFlowTest`、`CouponTest`、`CouponSeckillTest`、`PaymentCallbackTest`、`AfterSaleFlowTest`、`SettlementWithdrawTest`、`ReconciliationTest`、`SecuritySimTest`（每用例前 TRUNCATE 业务表 + Redis FLUSHDB）。

## 上线部署

见 `docs/deploy.md`：配置 `.env` → `bash deploy/deploy.sh` → 域名与 HTTPS。

## 约定

- 金额：数据库 `NUMERIC(14,2)`，Java `BigDecimal`（HALF_UP），JSON 一律字符串两位小数
- 时间：`timestamptz` / `OffsetDateTime`，业务时区 `Asia/Shanghai`
- 响应：`{"code":0,"errorCode":"OK","message":"ok","data":...}`；失败走 HTTP 状态码 + errorCode
- 权限：`AuthContext.requireLogin / requireAdmin / requireStaff / requireMerchantOwner / requireFinance`
- 单号：`ORD/PAY/RFD/AS/RC/ST/WD/SM/PO/STK` + 时间 + 4 位随机
- 写接口统一 `@Audit(module, action)` 落 `audit_log`（密码/token 脱敏）
