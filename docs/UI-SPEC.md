# 用户端 UI 规范（web-user）

鲸鹿商城用户端采用「京东风」多商户综合商城视觉：电商红主色、浅灰背景、白色卡片、高信息密度、强促销标签。样式全部走 `src/styles/tokens.css` 的 CSS 变量，裸 hex 只允许出现在该文件。

## 1. 令牌

源文件：`web/apps/web-user/src/styles/tokens.css`

| 类别 | 变量 | 值 / 用途 |
| --- | --- | --- |
| 品牌 | `--brand` / `--brand-dark` | `#e1251b` / `#c81623`，主按钮、价格、选中态、链接 |
| 浅底 | `--brand-light` / `--brand-soft` | `#fff1f0` / `#fff7f6`，标签、券面、价格区 |
| 促销 | `--promo` | `#ff9500`，加入购物车、秒杀进度 |
| 倒计时 | `--countdown-bg` / `--countdown-fg` / `--countdown-sep` | `#e1251b` / `#ffffff` / `#c81623`，秒杀倒计时红底白字数字块与分隔符（独立语义令牌，不依赖 `--surface`） |
| 背景 | `--color-bg` / `--surface` / `--surface-muted` | `#f4f4f4` / `#ffffff` / `#f7f8fa` |
| 文字 | `--color-text` / `--text-2` / `--color-muted` | `#222` / `#555` / `#888` |
| 边框 | `--color-border` / `--color-border-strong` | `#f0f0f0` / `#e3e3e3` |
| 圆角 | `--radius-sm` / `--radius-md` / `--radius-pill` | `2px` / `6px` / `999px` |
| 字号 | `--font-xs` … `--font-xxl` | `12 / 13 / 14 / 16 / 20 / 28px` |
| 阴影 | `--shadow-card` / `--shadow-bar` | 卡片 hover、底部吸底栏 |
| 布局 | `--wrap` / `--tabbar-height` | `1200px` / `54px` |

Element Plus 主题在 `:root` 映射为 `--el-color-primary` 等变量（主色、圆角、边框、文字色），页面中的 `el-button` / `el-input` / `el-tabs` / `el-pagination` 自动继承红色主题。

## 2. 共享组件

目录：`web/apps/web-user/src/components/`

| 组件 | 用途与约定 |
| --- | --- |
| `AppIcon.vue` | 内联 SVG 图标（`name` 取 `search/cart/user/home/grid/heart/chev/ticket/clock/tag/list/shop/loc/shield/check/star`），颜色继承 `currentColor`，不引入图标库 |
| `SearchSuggest.vue` | 搜索联想：`v-model` 关键词 + `@search`；空输入展示 localStorage 搜索历史（最多 8 条）与热门词，输入 200ms 防抖请求 `/catalog/spus` 返回 6 条商品建议，支持 ↑/↓/Enter/Escape、点击外部关闭与请求失败提示 |
| `ProductCard.vue` | 商品卡：1:1 主图、秒杀/已售罄角标、`券` 标签、两行标题、红色价格 + 划线原价、销量；主图/标题/价格链接 `/product/:id`，店铺名独立链接 `/shop/:merchantId`；可选 `seckill-price`、`coupon-eligible`、`action-text` |
| `ProductCardSkeleton.vue` | 商品卡骨架屏，与 `.product-grid` 搭配使用 |
| `QuantityStepper.vue` | 数量步进器，`v-model` 绑定数字，自动处理 min/max 与按钮禁用 |
| `ImageUploader.vue` | 通用图片上传（头像/评价/售后凭证/营业执照/店铺 Logo/商品主图与 SKU 图）；`v-model` 支持单图 string 或多图 string[]，上传至 `POST /api/files`，校验 jpg/png/webp 与 5MB 上限 |

通用样式约定：

- `.product-grid`：桌面 4 列、移动端 2 列。
- `.sec-head` / `.section-title`：标题左侧 4px 红色竖条；`.section-title` 用于旧页面卡片标题。
- `.tag-red`（券/秒杀）、`.tag-orange`（满减）。
- 页面根容器用 `.page`；移动端底部留给固定 Tabbar 或吸底栏。

## 3. 页面结构

- **桌面外壳**（`layouts/UserLayout.vue`）：顶部工具条（登录态展示昵称/个人中心/退出，未登录展示登录/注册；另有我的订单/购物车/领券/入驻）→ Logo + `SearchSuggest` 搜索联想（红色搜索按钮、历史/热门词、商品建议）+ 我的订单/我的收藏快捷入口 + 购物车角标（窄屏隐藏文字）→ 分类导航栏（红底白字：全部商品分类深红块 + 首页/限时秒杀/领券中心/全部商品，激活项白色下划线）。
- **移动外壳**：红色顶栏（Logo + 搜索胶囊 + 购物车角标）+ 固定底部 4 项 Tabbar（首页/分类/购物车/我的）；个人中心、订单、售后、钱包、优惠券、收藏、商家入驻均在“我的”高亮；底部栏与 `.page` 预留 `env(safe-area-inset-bottom)`。`/product/*` 与 `/checkout` 不显示 Tabbar。
- **首页**：分类面板 + 红色渐变 Banner + 用户/快捷入口；移动端快捷图标网格；限时秒杀（倒计时、进度、真实秒杀价）；领券中心（4 张可领券）；服务保障条；4/2 列推荐流。
- **列表/搜索**：面包屑、`SearchSuggest` 搜索联想、分类/价格筛选（移动端横向滑动）、排序条（综合/销量/价格/新品）、骨架屏、空态（热门词快捷入口 + 重置筛选）。
- **详情**：图集 + 右侧价格区（现价、秒杀/多规格标签、促销、适用优惠券、配送、服务、秒杀参与规格提示 `.seckill-notice`）、规格组（`specDef` 优先，缺失由 SKU specs 归纳；规格值可点击、缺货/不可售以 `.unavailable` + `title/aria-label` 标明并展示 `.spec-reason`）、数量、加入购物车（始终可见，秒杀 SKU 提示按日常价结算）/立即购买或立即抢购/收藏（防重复，toast 成功/失败回滚）、店铺卡（链接店铺页）、Tab（介绍/规格/评价/售后）；秒杀弹窗带只读规格与限购/库存截断提示；移动端吸底购买栏；商品下架/不存在时展示空态 + 返回首页；售罄仍可进入详情并显示暂时缺货。
- **购物车**：店铺分组（店铺名链接 `/shop/:merchantId`）、全选、失效提示、数量步进、吸底结算栏（移动端位于 Tabbar 上方）。
- **结算**：地址卡（页内「新增 / 编辑地址」弹窗，省市区三级下拉，保存后自动选中并刷新列表）+ 店铺分组（店铺名链接）金额明细（满减、优惠券、应付）+ 桌面右侧订单摘要 / 移动端吸底提交栏；提交成功后单订单直达 `/pay/:orderNo`，多商家拆单直达 `/pay?orderNos=A,B` 批量收银台。
- **订单**：状态 Tabs、订单卡（店铺名链接 `/shop/:id`、商品项缩略图/名称链接 `/product/:id` 与独立「查看订单」、实付、操作；「去支付」直达 `/pay/:orderNo`）；详情页含状态、物流、地址、金额、售后、动态时间线（商品缩略图/名称链接商品详情，店铺名链接店铺页），底部提供「再次购买」（按 SKU 加购，下架/售罄项跳过）。
- **店铺页**（`Shop.vue`，`/shop/:id`）：店铺头部（Logo/名称/公告/简介）、本店搜索、综合/销量/价格排序、商品网格与分页；店铺不存在或已关闭展示空态 + 返回首页。
- **分类**：左侧一级类目 + 右侧二级网格，移动端一级类目横向滑动。
- **次级页**：个人中心（两栏账户中心：左侧导航 + 顶部用户卡、订单状态快捷入口及数量、钱包/优惠券/收藏资产卡、收货地址、个人资料、登录密码、退出登录；个人资料与密码默认只展示信息，点击“编辑”/“修改密码”打开弹窗再保存，地址列表自带新增/编辑/删除按钮；移动端单列 + 横向 tab）、优惠券/领券中心、钱包、收银台、售后、商家入驻、收藏、登录/注册统一使用令牌与卡片样式；登录/注册为品牌红渐变小卡片。
- **收银台**（`Pay.vue`）：单订单模式（`/pay/:orderNo`）展示待支付金额与倒计时卡片、支付方式卡片（余额不足禁用余额支付）、订单商品明细与合计、模拟收银台（轮询支付结果）；批量模式（`/pay?orderNos=A,B`）过滤待支付订单，展示订单笔数/合计/最早截止倒计时、订单清单与支付方式；余额支付逐笔扣款并刷新订单状态，模拟渠道逐笔创建支付单并在批量模拟收银台逐笔模拟/重试，全部成功后返回订单列表；超时订单禁用支付。
- **售后**（`AfterSales.vue` / `AfterSaleDetail.vue`）：状态标签与售后卡片列表、处理步骤条、商品与金额信息、说明/凭证图片预览、撤销与填写/修改退货物流；被拒或已撤销的售后提供「重新申请售后」入口；已填退货物流时标题显示「商品已寄回，等待商家确认收货」。
- **商家入驻**（`MerchantApply.vue`）：申请状态步骤条（提交资料/平台审核/开通店铺）、拒绝原因提示、被拒后可编辑资料再重新提交、申请资料与营业执照预览、入驻表单（含营业执照上传）。
- **收藏**：我的收藏分页加载（每页 20），自动提示已下架/不可购买商品数量，可取消收藏；卡片店铺名可跳转店铺页。
- **购物车角标**：顶部/移动端/底部 Tabbar 共用 `stores/cart.ts`，加购、改数量、删除、结算清理与退出登录同步更新角标。
- **地址快捷新增 / 编辑**：`components/AddressFormDialog.vue` 统一校验并提交收货地址（新增 POST / 编辑 PUT，`:editing` 传入待编辑地址）；省市区使用 `element-china-area-data` 三级下拉（改省清空市/区、改市清空区，编辑旧地址保留数据集外历史值，缺失提示“请选择完整的省/市/区”），结算页、个人中心、商品详情秒杀弹窗直接打开弹窗并自动选中新地址，无需跳转个人中心。
- **站点名称**：登录/注册页标题、用户端顶部工具条与移动端 Logo 文字、管理后台品牌与登录页从 `GET /api/config/public` 读取 `siteName`（失败回退默认「鲸鹿商城」），`document.title` 同步替换。
- **后台体验**：管理后台 `AdminLayout` 菜单按端口分组——平台（概览/商家与用户/商品与营销/交易管理/财务中心/系统管理）、商家（概览/商品与店铺/营销活动/订单与服务/财务中心，冻结商家复用同一构造 helper 隐藏经营菜单）、ERP（概览/仓储作业/采购管理/财务中心）；三个 Dashboard 提供“常用入口”快捷卡片；`page-card`/`toolbar`/表头背景统一令牌；角色冻结时显示提示横幅；ERP 仓库页提供库存调拨与仓库停用；采购单详情提供「关闭剩余」；平台秒杀审核提供「停止活动」；平台结算补跑日期默认昨天并禁止选择今天及未来。

## 4. 数据边界

- 秒杀角标/秒杀价来自 `GET /seckills/active` 匹配 `spuId`；售罄活动保留到结束时间并带 `soldOut`，首页显示“已抢光”。
- 商品卡 `券` 标签来自 `GET /coupons/claimable` 的门槛与商家匹配；不伪造满减。
- 满减活动无公开列表接口，仅在结算页按 `/orders/preview` 返回展示。
- 商品销量取 `salesCount`，为 0 时不显示；订单缩略图使用订单项 `skuImage`，缺图时回退商品名首字；列表/详情库存取默认仓可售库存（目录为汇总各启用 SKU 的 `availableStock`），售罄商品不下架。
- 店铺页数据来自 `GET /catalog/shops/{id}`（仅 APPROVED + OPEN）与 `GET /catalog/spus?merchantId={id}` 过滤。
- 地址弹窗复用 `GET/POST /user/addresses`；不引入新的 UI 组件库。

## 5. 验证清单

1. `cd web && pnpm --filter web-user exec vue-tsc --noEmit`
2. `cd web && pnpm --filter web-user build`
3. 根级 `pnpm typecheck` 因 `packages/shared` 无 tsconfig 会在 shared 阶段失败（既有配置问题，与用户端改动无关）；以 web-user 定向检查为准。
4. 真实 dev 数据走查：首页 → 列表 → 详情 → 加购 → 购物车 → 结算 → 订单；375/390 与 1360 宽度无横向滚动；详情与结算页隐藏底部 Tabbar；吸底栏不遮挡末屏内容。
