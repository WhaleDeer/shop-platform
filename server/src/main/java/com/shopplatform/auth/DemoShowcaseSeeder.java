package com.shopplatform.auth;

import com.shopplatform.common.Db;
import com.shopplatform.common.MoneyUtils;
import com.shopplatform.payment.ReconciliationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 展示型演示数据：在基础种子（DemoDataSeeder）之上补齐用户、商品评价、售后、采购、盘点、调拨、
 * 结算、提现、审计与对账等全链路样例。仅 app.demo-seed=true 且库中尚无展示订单时执行一次。
 */
@Component
@Order(3)
public class DemoShowcaseSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoShowcaseSeeder.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String USER_PASSWORD = "User@123456";
    private static final String STAFF_PASSWORD = "Staff@123456";
    private static final String MERCHANT_PASSWORD = "Merchant@123456";
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final Db db;
    private final PasswordEncoder passwordEncoder;
    private final ReconciliationService reconciliationService;
    private final boolean demoSeed;

    private OffsetDateTime now;
    private int orderSeq;
    private int paymentSeq;
    private int refundSeq;
    private int afterSaleSeq;
    private int movementSeq;
    private int txnSeq;
    private int settlementSeq;
    private int withdrawalSeq;
    private int purchaseSeq;
    private int stocktakeSeq;
    private int rechargeSeq;

    public DemoShowcaseSeeder(Db db, PasswordEncoder passwordEncoder,
                              ReconciliationService reconciliationService,
                              @Value("${app.demo-seed:false}") boolean demoSeed) {
        this.db = db;
        this.passwordEncoder = passwordEncoder;
        this.reconciliationService = reconciliationService;
        this.demoSeed = demoSeed;
    }

    private record SkuInfo(long id, long spuId, long merchantId, String spuName, String skuName,
                           String specsJson, String imageUrl, BigDecimal price) {
    }

    private record LineSpec(String skuCode, int quantity) {
    }

    private record ItemInfo(long id, long spuId, long skuId, String spuName, String skuName, String skuSpecsJson,
                            String skuImage, BigDecimal unitPrice, int quantity, BigDecimal itemAmount, BigDecimal payAmount) {
    }

    private record OrderInfo(long id, String orderNo, long userId, long merchantId, long warehouseId,
                             BigDecimal payAmount, Long userCouponId, List<ItemInfo> items) {
        ItemInfo item(int index) {
            return items.get(index);
        }
    }

    private record PurchaseItemSeed(String skuCode, int quantity, int receivedQuantity, String unitCost) {
    }

    private record StocktakeItemSeed(String skuCode, Integer actualDelta) {
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        if (!demoSeed) {
            return;
        }
        if (db.count("SELECT count(*) FROM trade_order WHERE order_no LIKE 'ORDDEMO%'") > 0) {
            return;
        }
        now = OffsetDateTime.now(ZONE);
        LocalDate today = now.toLocalDate();
        log.info("开始补充展示型演示数据（全端链路样例）...");

        seedPlatformUsers();
        seedMarketing();

        seedOrdersAndAfterSales();
        seedErpData();
        settleAllLedgers(today);
        seedWithdrawals();
        seedAuditLogs();

        Map<String, Object> rec = reconciliationService.runForDate(today.minusDays(1));
        int mismatch = ((Number) rec.get("mismatchCount")).intValue();
        if (mismatch > 0) {
            throw new IllegalStateException("演示数据对账不一致，mismatchCount=" + mismatch + "，请检查种子数据");
        }
        reconciliationService.runForDate(today.minusDays(2));

        log.info("展示型演示数据就绪：订单 {} 个、售后 {} 个、评价 {} 条、结算 {} 张、提现 {} 笔、采购 {} 单、盘点 {} 单",
                db.count("SELECT count(*) FROM trade_order"), db.count("SELECT count(*) FROM after_sale"),
                db.count("SELECT count(*) FROM product_review"), db.count("SELECT count(*) FROM settlement"),
                db.count("SELECT count(*) FROM withdrawal"), db.count("SELECT count(*) FROM purchase_order"),
                db.count("SELECT count(*) FROM stocktake"));
    }

    // ============ 用户 / 钱包 / 地址 / 收藏 / 购物车 ============

    private void seedPlatformUsers() {
        // 基础演示用户 13800000001 已有 500 元初始余额；补一笔充值让钱包流水更完整
        long u1 = accountId("13800000001");
        walletOf("USER", u1);
        OffsetDateTime rechargeAt = now.minusDays(15);
        String rcNo = nextRechargeNo();
        String channelTradeNo = "SIM" + rcNo;
        db.insert("INSERT INTO recharge (recharge_no, user_id, amount, channel, status, channel_trade_no, paid_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'SIM_ALIPAY', 'SUCCESS', ?, ?, ?, ?)",
                rcNo, u1, MoneyUtils.scale(new BigDecimal("1000.00")), channelTradeNo, rechargeAt, rechargeAt, rechargeAt);
        db.insert("INSERT INTO sim_channel_trade (channel, biz_type, out_trade_no, channel_trade_no, amount, status, created_at) "
                        + "VALUES ('SIM_ALIPAY', 'RECHARGE', ?, ?, ?, 'SUCCESS', ?)",
                rcNo, channelTradeNo, MoneyUtils.scale(new BigDecimal("1000.00")), rechargeAt);
        applyWalletTxn(walletOf("USER", u1), "RECHARGE", new BigDecimal("1000.00"), "RECHARGE", rcNo, "余额充值", rechargeAt);
        db.update("UPDATE wallet_transaction SET created_at = ? WHERE txn_no = 'WTINITUSERDEMO'", now.minusDays(20));

        ensureUser("13800000002", "李小明", "3000.00");
        ensureUser("13800000003", "王芳", "3500.00");
        ensureUser("13800000004", "张伟", "2000.00");
        ensureUser("13800000005", "陈静", "1200.00");
        ensureUser("13800000006", "赵磊", "800.00");

        long u2 = accountId("13800000002");
        long u3 = accountId("13800000003");
        long u4 = accountId("13800000004");
        long u5 = accountId("13800000005");
        long u6 = accountId("13800000006");

        ensureAddress(u1, "演示用户", "13800000001", "浙江省", "杭州市", "西湖区",
                "文三路 478 号华星时代广场 8 楼", true, now.minusDays(18));
        ensureAddress(u1, "演示用户（公司）", "13800000001", "上海市", "上海市", "浦东新区",
                "张江高科技园区科苑路 88 号", false, now.minusDays(10));
        ensureAddress(u2, "李小明", "13800000002", "北京市", "北京市", "朝阳区",
                "建国路 93 号万达广场 12 层", true, now.minusDays(16));
        ensureAddress(u2, "李小明（家）", "13800000002", "北京市", "北京市", "海淀区",
                "中关村大街 27 号院 3 号楼", false, now.minusDays(8));
        ensureAddress(u3, "王芳", "13800000003", "广东省", "深圳市", "南山区",
                "科技园科发路 8 号金融科技大厦", true, now.minusDays(14));
        ensureAddress(u4, "张伟", "13800000004", "江苏省", "南京市", "鼓楼区",
                "中山北路 200 号虹桥中心", true, now.minusDays(12));
        ensureAddress(u5, "陈静", "13800000005", "四川省", "成都市", "武侯区",
                "天府大道北段 1700 号环球中心", true, now.minusDays(11));
        ensureAddress(u6, "赵磊", "13800000006", "湖北省", "武汉市", "洪山区",
                "光谷大道 77 号金融港", true, now.minusDays(9));

        ensureFavorite(u1, "SPK-PORT-BLU", now.minusDays(9));
        ensureFavorite(u1, "GT5-46-BLK", now.minusDays(8));
        ensureFavorite(u1, "FRY-5L-BLK", now.minusDays(7));
        ensureFavorite(u1, "CARD-BLU-M", now.minusDays(6));
        ensureFavorite(u2, "MATE70-16-512", now.minusDays(10));
        ensureFavorite(u2, "SHOES-RUN-42", now.minusDays(7));
        ensureFavorite(u3, "PURIFY-WHT", now.minusDays(8));
        ensureFavorite(u3, "DRESS-PNK-L", now.minusDays(6));
        ensureFavorite(u4, "MI15PRO-16-512", now.minusDays(5));
        ensureFavorite(u5, "COFFEE-10", now.minusDays(4));
        ensureFavorite(u6, "KETTLE-15-WHT", now.minusDays(5));

        ensureCartItem(u1, "SODA-PEACH-12", 2, true, now.minusHours(6));
        ensureCartItem(u1, "COFFEE-20", 1, true, now.minusHours(4));
        ensureCartItem(u1, "PB-20000-WHT", 1, false, now.minusHours(2));
        ensureCartItem(u2, "BAND9-BLK", 1, true, now.minusHours(1));
        ensureCartItem(u3, "MANGO-500", 2, true, now.minusHours(5));
        ensureCartItem(u4, "NUTS-GIFT-1000", 1, true, now.minusHours(7));
        ensureCartItem(u5, "HUMID-WHT", 1, true, now.minusHours(2));
        ensureCartItem(u6, "TEE-WHT-XL", 1, true, now.minusHours(1));

        // 平台用户（含待审核 / 已拒绝商家申请者，让平台用户与商家列表更真实）
        long applyPending = ensureAccount("apply_pending", null, MERCHANT_PASSWORD, "星河申请者", null);
        ensureMerchantRecord(applyPending, "星河数码旗舰店", "新锐数码集合店，主营手机与智能穿戴",
                "赵星河", "13900001001", "PENDING", null, now.minusDays(2));
        long applyRejected = ensureAccount("apply_rejected", null, MERCHANT_PASSWORD, "悦读店主", null);
        ensureMerchantRecord(applyRejected, "悦读书屋", "精选图书与文创周边",
                "林悦", "13900001002", "REJECTED", "营业执照照片不清晰，请重新上传后再次提交", now.minusDays(5));

        // 商家员工补充（让员工管理/ERP 各角色展示更完整）
        long m2 = merchantId("服饰小铺");
        ensureStaff(m2, "mer2_ops", "服饰运营专员", "MERCHANT", "OPERATOR");
        ensureStaff(m2, "erp_wh2", "服饰仓管", "ERP", "WAREHOUSE");
        long m3 = merchantId("居家生活馆");
        ensureStaff(m3, "mer3_ops", "居家运营专员", "MERCHANT", "OPERATOR");
    }

    private void ensureUser(String loginName, String nickname, String initialBalance) {
        long accountId = ensureAccount(loginName, loginName, USER_PASSWORD, nickname, null);
        Map<String, Object> wallet = db.row("SELECT id FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", accountId);
        if (wallet == null) {
            long wid = db.insert("INSERT INTO wallet (owner_type, owner_id, balance, frozen) VALUES ('USER', ?, 0, 0)", accountId);
            applyWalletTxn(wid, "RECHARGE", new BigDecimal(initialBalance), "INIT", null, "演示数据初始余额", now.minusDays(20));
        }
    }

    private void ensureAddress(long userId, String receiver, String phone, String province, String city, String district,
                               String detail, boolean isDefault, OffsetDateTime at) {
        if (db.count("SELECT count(*) FROM user_address WHERE user_id = ? AND detail = ?", userId, detail) > 0) {
            return;
        }
        if (isDefault) {
            db.update("UPDATE user_address SET is_default = false WHERE user_id = ?", userId);
        }
        db.insert("INSERT INTO user_address (user_id, receiver, phone, province, city, district, detail, is_default, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                userId, receiver, phone, province, city, district, detail, isDefault, at, at);
    }

    private void ensureFavorite(long userId, String skuCode, OffsetDateTime at) {
        SkuInfo sku = sku(skuCode);
        db.update("INSERT INTO user_favorite (user_id, spu_id, created_at) VALUES (?, ?, ?) ON CONFLICT (user_id, spu_id) DO NOTHING",
                userId, sku.spuId(), at);
    }

    private void ensureCartItem(long userId, String skuCode, int qty, boolean checked, OffsetDateTime at) {
        if (qty <= 0) {
            return;
        }
        Map<String, Object> sku = db.row("SELECT id FROM sku WHERE sku_code = ?", skuCode);
        if (sku == null) {
            return;
        }
        db.update("INSERT INTO cart_item (user_id, sku_id, quantity, checked, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT (user_id, sku_id) DO NOTHING",
                userId, ((Number) sku.get("id")).longValue(), qty, checked, at, at);
    }


    // ============ 营销：优惠券 / 用户领券 / 满减 / 秒杀 ============

    private void seedMarketing() {
        long m1 = merchantId("数码优选");
        long m2 = merchantId("服饰小铺");
        long m3 = merchantId("居家生活馆");
        long u1 = accountId("13800000001");
        long u2 = accountId("13800000002");
        long u3 = accountId("13800000003");
        long u4 = accountId("13800000004");
        long u5 = accountId("13800000005");
        long u6 = accountId("13800000006");

        ensureExtraPromotion(m1, "满500减60", "500.00", "60.00", now.minusDays(20), now.plusDays(30), "ACTIVE");
        ensureExtraPromotion(m2, "满300减30", "300.00", "30.00", now.minusDays(20), now.plusDays(30), "ACTIVE");
        ensureExtraPromotion(m3, "满800减80", "800.00", "80.00", now.minusDays(20), now.plusDays(30), "ACTIVE");
        ensureExtraPromotion(m1, "满1000减100（已停止）", "1000.00", "100.00", now.minusDays(60), now.minusDays(10), "STOPPED");

        long plat15 = ensureExtraCoupon(null, "平台 满100减15", "100.00", "15.00", 200,
                now.minusDays(10), now.plusDays(30), "ACTIVE");
        long plat30 = ensureExtraCoupon(null, "平台 满200减30", "200.00", "30.00", 150,
                now.minusDays(8), now.plusDays(30), "ACTIVE");
        long m1Coupon30 = ensureExtraCoupon(m1, "数码优选 满300减30", "300.00", "30.00", 100,
                now.minusDays(8), now.plusDays(30), "ACTIVE");
        long m2Coupon10 = ensureExtraCoupon(m2, "服饰小铺 满100减10", "100.00", "10.00", 100,
                now.minusDays(8), now.plusDays(30), "ACTIVE");
        long m3Coupon20 = ensureExtraCoupon(m3, "居家生活馆 满200减20", "200.00", "20.00", 100,
                now.minusDays(8), now.plusDays(30), "ACTIVE");
        long expiredCoupon = ensureExtraCoupon(null, "平台 满50减8（已过期）", "50.00", "8.00", 50,
                now.minusDays(30), now.minusDays(3), "ACTIVE");
        ensureExtraCoupon(m1, "数码优选 满200减25（已停止）", "200.00", "25.00", 100,
                now.minusDays(30), now.plusDays(30), "STOPPED");

        long c1 = findCoupon("数码优选 满50减5", m1);
        long cPlat3 = findCoupon("平台 满30减3", null);
        long cM2 = findCoupon("服饰小铺 满200减20", m2);
        long cM3 = findCoupon("居家生活馆 满300减30", m3);

        // 先用掉两张券的订单需要提前把券领到对应用户名下
        claimCoupon(u1, c1, "UNUSED", couponEndTime(c1), now.minusDays(12));
        claimCoupon(u1, cPlat3, "UNUSED", couponEndTime(cPlat3), now.minusDays(11));
        claimCoupon(u1, cM2, "UNUSED", couponEndTime(cM2), now.minusDays(10));
        claimCoupon(u1, cM3, "UNUSED", couponEndTime(cM3), now.minusDays(10));
        claimCoupon(u1, plat15, "UNUSED", couponEndTime(plat15), now.minusDays(6));
        claimCoupon(u1, m1Coupon30, "UNUSED", couponEndTime(m1Coupon30), now.minusDays(6));
        claimCoupon(u1, expiredCoupon, "EXPIRED", now.minusDays(3), now.minusDays(25));

        claimCoupon(u2, c1, "UNUSED", couponEndTime(c1), now.minusDays(8));
        claimCoupon(u2, plat15, "UNUSED", couponEndTime(plat15), now.minusDays(7));
        claimCoupon(u2, m2Coupon10, "UNUSED", couponEndTime(m2Coupon10), now.minusDays(7));
        claimCoupon(u2, m3Coupon20, "UNUSED", couponEndTime(m3Coupon20), now.minusDays(6));

        claimCoupon(u3, cPlat3, "UNUSED", couponEndTime(cPlat3), now.minusDays(9));
        claimCoupon(u3, cM2, "UNUSED", couponEndTime(cM2), now.minusDays(9));
        claimCoupon(u3, m1Coupon30, "UNUSED", couponEndTime(m1Coupon30), now.minusDays(7));
        claimCoupon(u3, cM3, "UNUSED", couponEndTime(cM3), now.minusDays(7));

        claimCoupon(u4, plat15, "UNUSED", couponEndTime(plat15), now.minusDays(5));
        claimCoupon(u4, plat30, "UNUSED", couponEndTime(plat30), now.minusDays(5));
        claimCoupon(u4, c1, "UNUSED", couponEndTime(c1), now.minusDays(5));
        claimCoupon(u4, m2Coupon10, "UNUSED", couponEndTime(m2Coupon10), now.minusDays(4));

        claimCoupon(u5, m3Coupon20, "UNUSED", couponEndTime(m3Coupon20), now.minusDays(6));
        claimCoupon(u5, cPlat3, "UNUSED", couponEndTime(cPlat3), now.minusDays(6));
        claimCoupon(u5, c1, "UNUSED", couponEndTime(c1), now.minusDays(5));

        claimCoupon(u6, m1Coupon30, "UNUSED", couponEndTime(m1Coupon30), now.minusDays(4));
        claimCoupon(u6, plat15, "UNUSED", couponEndTime(plat15), now.minusDays(4));

        // 秒杀：基础活动补充已抢数量，另增审核中/已拒绝/已停止活动与更多进行中活动
        updateSeckillSold("XMEAR-PRO-BLK", 2);
        updateSeckillSold("DRESS-PNK-M", 5);
        updateSeckillSold("FRY-5L-BLK", 3);
        ensureExtraSeckill(m1, "SONY-XM5-BLK", "1999.00", 10, 3, 1,
                now.minusHours(2), now.plusDays(5), "APPROVED", null);
        ensureExtraSeckill(m2, "SHOES-BLK-42", "199.00", 30, 7, 2,
                now.minusHours(1), now.plusDays(7), "APPROVED", null);
        ensureExtraSeckill(m3, "PURIFY-GRY", "699.00", 8, 2, 1,
                now.minusMinutes(30), now.plusDays(3), "APPROVED", null);
        ensureExtraSeckill(m1, "MI15PRO-16-512", "4999.00", 5, 0, 1,
                now.plusDays(1), now.plusDays(7), "PENDING", null);
        ensureExtraSeckill(m2, "CARD-GRY-L", "99.00", 10, 0, 1,
                now.plusDays(1), now.plusDays(5), "REJECTED", "活动价格低于成本价，请调整后重新提交");
        ensureExtraSeckill(m1, "BAND9-BLK", "199.00", 20, 5, 1,
                now.minusDays(10), now.minusDays(3), "STOPPED", null);
    }

    private void ensureExtraPromotion(long merchantId, String name, String threshold, String reduce,
                                      OffsetDateTime start, OffsetDateTime end, String status) {
        if (db.count("SELECT count(*) FROM promotion WHERE merchant_id = ? AND name = ?", merchantId, name) > 0) {
            return;
        }
        db.insert("INSERT INTO promotion (merchant_id, name, threshold_amount, reduce_amount, start_time, end_time, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                merchantId, name, new BigDecimal(threshold), new BigDecimal(reduce), start, end, status, start, start);
    }

    private long ensureExtraCoupon(Long merchantId, String name, String threshold, String discount, int totalCount,
                                   OffsetDateTime start, OffsetDateTime end, String status) {
        Map<String, Object> existing = merchantId == null
                ? db.row("SELECT id FROM coupon WHERE name = ? AND merchant_id IS NULL", name)
                : db.row("SELECT id FROM coupon WHERE name = ? AND merchant_id = ?", name, merchantId);
        if (existing != null) {
            return ((Number) existing.get("id")).longValue();
        }
        return db.insert("INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, total_count, issued_count, used_count, "
                        + "per_user_limit, start_time, end_time, status, created_at, updated_at) "
                        + "VALUES (?, ?, 'FIXED', ?, ?, ?, 0, 0, 1, ?, ?, ?, ?, ?)",
                merchantId, name, new BigDecimal(threshold), new BigDecimal(discount), totalCount, start, end, status, start, start);
    }

    private long findCoupon(String name, Long merchantId) {
        Map<String, Object> row = merchantId == null
                ? db.row("SELECT id, end_time FROM coupon WHERE name = ? AND merchant_id IS NULL", name)
                : db.row("SELECT id, end_time FROM coupon WHERE name = ? AND merchant_id = ?", name, merchantId);
        if (row == null) {
            throw new IllegalStateException("演示优惠券不存在: " + name);
        }
        return ((Number) row.get("id")).longValue();
    }

    private OffsetDateTime couponEndTime(long couponId) {
        Map<String, Object> row = db.row("SELECT end_time FROM coupon WHERE id = ?", couponId);
        return (OffsetDateTime) row.get("endTime");
    }

    private long claimCoupon(long userId, long couponId, String status, OffsetDateTime expireAt, OffsetDateTime receivedAt) {
        Map<String, Object> existing = db.row("SELECT id FROM user_coupon WHERE user_id = ? AND coupon_id = ?", userId, couponId);
        if (existing != null) {
            return ((Number) existing.get("id")).longValue();
        }
        long id = db.insert("INSERT INTO user_coupon (user_id, coupon_id, status, received_at, expire_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                userId, couponId, status, receivedAt, expireAt, receivedAt, receivedAt);
        db.update("UPDATE coupon SET issued_count = issued_count + 1, updated_at = ? WHERE id = ?", receivedAt, couponId);
        return id;
    }

    private void updateSeckillSold(String skuCode, int sold) {
        SkuInfo sku = sku(skuCode);
        db.update("UPDATE seckill_activity SET sold_count = ? WHERE sku_id = ? AND status = 'APPROVED'", sold, sku.id());
    }

    private void ensureExtraSeckill(long merchantId, String skuCode, String price, int stock, int sold, int perUserLimit,
                                    OffsetDateTime start, OffsetDateTime end, String status, String rejectReason) {
        SkuInfo sku = sku(skuCode);
        if (db.count("SELECT count(*) FROM seckill_activity WHERE sku_id = ? AND start_time = ?", sku.id(), start) > 0) {
            return;
        }
        db.insert("INSERT INTO seckill_activity (merchant_id, spu_id, sku_id, seckill_price, seckill_stock, sold_count, per_user_limit, "
                        + "start_time, end_time, status, reject_reason, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                merchantId, sku.spuId(), sku.id(), new BigDecimal(price), stock, sold, perUserLimit,
                start, end, status, rejectReason, start.minusHours(3), start.minusHours(3));
    }

    // ============ 订单 / 支付 / 发货 / 完成 / 售后 / 评价 ============

    private void seedOrdersAndAfterSales() {
        long u1 = accountId("13800000001");
        long u2 = accountId("13800000002");
        long u3 = accountId("13800000003");
        long u4 = accountId("13800000004");
        long u5 = accountId("13800000005");
        long u6 = accountId("13800000006");
        long m1 = merchantId("数码优选");
        long m2 = merchantId("服饰小铺");
        long m3 = merchantId("居家生活馆");
        long c1 = findCoupon("数码优选 满50减5", m1);
        long cPlat3 = findCoupon("平台 满30减3", null);
        long plat15 = findCoupon("平台 满100减15", null);
        long ucU1M1 = userCouponId(u1, c1);
        long ucU1Plat3 = userCouponId(u1, cPlat3);
        long ucU4Plat15 = userCouponId(u4, plat15);

        // ---- 已完成订单（历史销售 + 评价 + 账本） ----
        OrderInfo o1 = completedOrder(u1, list("EDF-X2-WHT:1"), 12, "BALANCE", null);
        addReview(o1, 0, 5, "音质清晰，佩戴舒适，性价比很高。", "感谢支持，欢迎再次购买！", false, completeTime(o1));

        OrderInfo o2 = completedOrder(u1, list("TEE-WHT-L:1"), 9, "SIM_ALIPAY", null);
        addReview(o2, 0, 4, "面料舒服，尺码标准，日常通勤很好穿。", "感谢好评，我们会继续打磨品质。", false, completeTime(o2));

        OrderInfo o3 = completedOrder(u1, list("SODA-PEACH-12:1", "MANGO-200:1"), 6, "BALANCE", null);
        addReview(o3, 0, 5, "气泡水白桃味很清爽，冰箱里常备。", null, false, completeTime(o3));
        OffsetDateTime o3RefundAt = completeTime(o3).plusDays(1);
        refundAfterSale(o3, 1, "RETURN_REFUND", "芒果干口感偏酸，申请退货退款",
                "包装完整，已按原包装寄回", "SF", "SF100020030001", o3RefundAt.minusHours(2), o3RefundAt.minusHours(1), o3RefundAt);

        OrderInfo o4 = completedOrder(u1, list("PB-20000-BLK:1"), 4, "BALANCE", ucU1M1);
        addReview(o4, 0, 5, "充电速度很快，20000mAh 出差很安心。", "感谢选择数码优选！", false, completeTime(o4));

        OrderInfo o5 = completedOrder(u1, list("KETTLE-17-WHT:1"), 2, "SIM_WECHAT", ucU1Plat3);
        OrderInfo o13 = completedOrder(u1, list("BAND9-BLK:1"), 5, "BALANCE", null);
        rejectedAfterSale(o13, 0, "RETURN_REFUND", "手环屏幕有划痕，申请退货退款",
                "商品已拆封使用，影响二次销售，无法退货退款", completeTime(o13).plusDays(1));

        OrderInfo o15 = completedOrder(u2, list("MATE70-16-512:1"), 10, "SIM_WECHAT", null);
        addReview(o15, 0, 5, "影像旗舰，系统流畅，信号非常好。", "感谢选择数码优选，祝您使用愉快！", false, completeTime(o15));

        OrderInfo o20 = completedOrder(u3, list("CARD-GRY-M:1", "BAG-BLU:1"), 7, "SIM_ALIPAY", null);
        addReview(o20, 1, 5, "双肩包容量大，做工也不错。", null, false, completeTime(o20));
        OrderInfo o21 = completedOrder(u3, list("PURIFY-WHT:1"), 4, "SIM_ALIPAY", null);
        addReview(o21, 0, 5, "净化效果明显，睡眠模式很安静。", "感谢认可，滤芯记得定期更换哦。", false, completeTime(o21));

        OrderInfo o25 = completedOrder(u4, list("MI15PRO-12-256:1"), 8, "SIM_ALIPAY", null);
        addReview(o25, 0, 5, "徕卡影像名不虚传，手感也很好。", ".", false, completeTime(o25));
        OrderInfo o26 = completedOrder(u4, list("NUTS-GIFT-1000:1"), 5, "SIM_WECHAT", ucU4Plat15);
        addReview(o26, 0, 4, "坚果新鲜，包装很精致。", null, true, completeTime(o26));

        OrderInfo o30 = completedOrder(u5, list("COFFEE-10:1", "MANGO-500:1"), 5, "SIM_ALIPAY", null);
        addReview(o30, 0, 4, "冷萃咖啡口感顺滑，早上来一杯很提神。", null, false, completeTime(o30));

        OrderInfo o35 = completedOrder(u6, list("KETTLE-15-WHT:1"), 11, "BALANCE", null);
        addReview(o35, 0, 4, "烧水快，颜值也不错。", null, false, completeTime(o35));

        // ---- 已发货订单（含售后进行中 / 已完成退款 / 已取消） ----
        OrderInfo o6 = shippedOrder(u1, list("XMEAR-PRO-BLK:1"), 1, "SIM_WECHAT");
        OrderInfo o7 = shippedOrder(u1, list("DRESS-PNK-M:1"), 2, "BALANCE");
        returningAfterSale(o7, 0, "RETURN_REFUND", "尺码不合适，申请退货退款",
                "SF", "SF100020020007", now.minusDays(2).plusHours(3));
        OrderInfo o14 = shippedOrder(u1, list("CARD-BLU-M:1"), 2, "BALANCE");
        cancelledAfterSale(o14, 0, "RETURN_REFUND", "暂时不想退了，撤销申请", now.minusDays(2).plusHours(2));

        OrderInfo o16 = shippedOrder(u2, list("SHOES-RUN-42:1"), 2, "SIM_ALIPAY");
        OrderInfo o22 = shippedOrder(u3, list("GT5-46-BLK:1"), 1, "SIM_WECHAT");
        applyingAfterSale(o22, 0, "RETURN_REFUND", "表盘有轻微划痕，申请退货退款", now.minusDays(1).plusHours(1));

        OrderInfo o23 = shippedOrder(u3, list("DRESS-PNK-L:1"), 2, "BALANCE");
        OffsetDateTime o23RefundAt = now.minusDays(1).minusHours(2);
        refundAfterSale(o23, 0, "RETURN_REFUND", "颜色与预期不符，申请退货退款",
                "已寄回，请查收", "YTO", "YTO100020020023", o23RefundAt.minusHours(4), o23RefundAt.minusHours(2), o23RefundAt);

        OrderInfo o29 = shippedOrder(u4, list("HUMID-WHT:1"), 2, "BALANCE");
        OrderInfo o31 = shippedOrder(u5, list("LAMP-BLK:1"), 2, "BALANCE");

        OrderInfo o32 = shippedOrder(u5, list("HUMID-PNK:1"), 3, "BALANCE");
        OffsetDateTime o32RefundAt = now.minusDays(2);
        refundAfterSale(o32, 0, "RETURN_REFUND", "加湿器有异味，申请退货退款",
                "已寄回原包装", "ZTO", "ZTO100020020032", o32RefundAt.minusHours(4), o32RefundAt.minusHours(2), o32RefundAt);

        OrderInfo o36 = shippedOrder(u6, list("TEE-BLK-XL:1"), 1, "SIM_ALIPAY");
        returningAfterSale(o36, 0, "RETURN_REFUND", "尺码偏小，申请退货退款",
                null, null, null);

        OrderInfo o12 = shippedOrder(u1, list("LAMP-WHT:1"), 3, "BALANCE");
        OffsetDateTime o12RefundAt = now.minusDays(2).minusHours(1);
        refundAfterSale(o12, 0, "RETURN_REFUND", "台灯亮度不习惯，申请退货退款",
                "已寄回，物流单号如下", "JD", "JD100020020012", o12RefundAt.minusHours(4), o12RefundAt.minusHours(2), o12RefundAt);

        // ---- 已支付待发货订单 ----
        OrderInfo o8 = paidOrder(u1, list("FRY-5L-BLK:1"), 3, "SIM_ALIPAY");
        applyingAfterSale(o8, 0, "REFUND_ONLY", "下单后发现尺寸不合适，申请仅退款", now.minusHours(3).plusMinutes(20));
        OrderInfo o9 = paidOrder(u1, list("PB-20000-WHT:2"), 5, "SIM_ALIPAY");
        OrderInfo o17 = paidOrder(u2, list("RICE-5L-WHT:1"), 2, "BALANCE");
        OrderInfo o24 = paidOrder(u3, list("MATEPAD-8-256:1"), 4, "SIM_ALIPAY");
        OrderInfo o27 = paidOrder(u4, list("RICE-4L-WHT:1", "KETTLE-15-SLV:1"), 1, "SIM_WECHAT");
        OrderInfo o33 = paidOrder(u5, list("PB-20000-WHT:1"), 5, "SIM_ALIPAY");
        OrderInfo o37 = paidOrder(u6, list("SPK-PORT-BLK:1"), 6, "SIM_ALIPAY");

        // ---- 待支付订单（锁定库存） ----
        OrderInfo o10 = pendingOrder(u1, list("JEANS-BLU-32:1"), 10);
        OrderInfo o19 = pendingOrder(u2, list("HUMID-PNK:1"), 15);
        OrderInfo o34 = pendingOrder(u5, list("SODA-LIME-6:1"), 20);

        // ---- 已取消订单（未支付，释放锁定） ----
        cancelledOrder(u1, list("SPK-PORT-BLU:1"), 2, "USER_CANCEL", "USER", u1, "用户取消订单");
        cancelledOrder(u2, list("SONY-XM5-BLK:1"), 1, "TIMEOUT", "SYSTEM", null, "超时未支付自动取消");
        cancelledOrder(u4, list("COFFEE-10:1"), 1, "USER_CANCEL", "USER", u4, "用户取消订单");
        cancelledOrder(u6, list("RICE-4L-BLK:1"), 3, "USER_CANCEL", "USER", u6, "用户取消订单");

    }

    private long userCouponId(long userId, long couponId) {
        Map<String, Object> row = db.row("SELECT id FROM user_coupon WHERE user_id = ? AND coupon_id = ?", userId, couponId);
        if (row == null) {
            throw new IllegalStateException("演示用户未领取指定优惠券: user=" + userId + ", coupon=" + couponId);
        }
        return ((Number) row.get("id")).longValue();
    }

    private OffsetDateTime completeTime(OrderInfo info) {
        Map<String, Object> row = db.row("SELECT complete_time FROM trade_order WHERE id = ?", info.id());
        return (OffsetDateTime) row.get("completeTime");
    }

    private OrderInfo completedOrder(long userId, List<LineSpec> lines, int completedDaysAgo, String channel, Long userCouponId) {
        OffsetDateTime completeAt = now.minusDays(completedDaysAgo).minusHours(1);
        OffsetDateTime createdAt = completeAt.minusDays(2);
        OffsetDateTime paidAt = createdAt.plusMinutes(5);
        OffsetDateTime shipAt = createdAt.plusHours(8);
        OrderInfo info = baseOrder(userId, lines, createdAt, userCouponId);
        payOrder(info, channel, paidAt);
        shipOrder(info, shipAt);
        completeOrder(info, completeAt, "USER", userId, "用户确认收货");
        return info;
    }

    private OrderInfo shippedOrder(long userId, List<LineSpec> lines, int shippedDaysAgo, String channel) {
        OffsetDateTime shipAt = now.minusDays(shippedDaysAgo).minusHours(2);
        OffsetDateTime createdAt = shipAt.minusDays(1);
        OffsetDateTime paidAt = createdAt.plusMinutes(5);
        OrderInfo info = baseOrder(userId, lines, createdAt, null);
        payOrder(info, channel, paidAt);
        shipOrder(info, shipAt);
        return info;
    }

    private OrderInfo paidOrder(long userId, List<LineSpec> lines, int paidHoursAgo, String channel) {
        OffsetDateTime paidAt = now.minusHours(paidHoursAgo);
        OffsetDateTime createdAt = paidAt.minusMinutes(5);
        OrderInfo info = baseOrder(userId, lines, createdAt, null);
        payOrder(info, channel, paidAt);
        return info;
    }

    private OrderInfo pendingOrder(long userId, List<LineSpec> lines, int minutesAgo) {
        return baseOrder(userId, lines, now.minusMinutes(minutesAgo), null);
    }

    private void cancelledOrder(long userId, List<LineSpec> lines, int daysAgo, String cancelReason,
                                String operatorType, Long operatorId, String remark) {
        OffsetDateTime createdAt = now.minusDays(daysAgo).minusHours(1);
        OrderInfo info = baseOrder(userId, lines, createdAt, null);
        cancelOrder(info, createdAt.plusMinutes(8), cancelReason, operatorType, operatorId, remark);
    }

    private OrderInfo baseOrder(long userId, List<LineSpec> lines, OffsetDateTime createdAt, Long userCouponId) {
        if (lines.isEmpty()) {
            throw new IllegalStateException("订单行不能为空");
        }
        Map<String, Object> address = db.row(
                "SELECT * FROM user_address WHERE user_id = ? ORDER BY is_default DESC, id DESC LIMIT 1", userId);
        if (address == null) {
            throw new IllegalStateException("用户无默认收货地址: " + userId);
        }
        List<SkuInfo> skus = new ArrayList<>();
        for (LineSpec line : lines) {
            skus.add(sku(line.skuCode()));
        }
        long merchantId = skus.get(0).merchantId();
        for (SkuInfo s : skus) {
            if (s.merchantId() != merchantId) {
                throw new IllegalStateException("同一订单不能跨店铺");
            }
        }
        Map<String, Object> wh = db.row("SELECT id FROM warehouse WHERE merchant_id = ? AND is_default = true LIMIT 1", merchantId);
        if (wh == null) {
            throw new IllegalStateException("商家缺少默认仓: " + merchantId);
        }
        long warehouseId = ((Number) wh.get("id")).longValue();

        BigDecimal itemAmount = ZERO;
        for (int i = 0; i < skus.size(); i++) {
            BigDecimal lineAmount = MoneyUtils.scale(skus.get(i).price().multiply(BigDecimal.valueOf(lines.get(i).quantity())));
            itemAmount = MoneyUtils.scale(itemAmount.add(lineAmount));
        }

        Map<String, Object> promo = db.row(
                "SELECT id, reduce_amount FROM promotion WHERE merchant_id = ? AND status = 'ACTIVE' "
                        + "AND start_time <= ? AND end_time >= ? AND threshold_amount <= ? ORDER BY reduce_amount DESC, id ASC LIMIT 1",
                merchantId, createdAt, createdAt, itemAmount);
        Long promotionId = null;
        BigDecimal promoReduce = ZERO;
        if (promo != null) {
            promotionId = ((Number) promo.get("id")).longValue();
            promoReduce = MoneyUtils.scale((BigDecimal) promo.get("reduceAmount"));
            BigDecimal cap = MoneyUtils.scale(itemAmount.subtract(new BigDecimal("0.01")));
            if (cap.compareTo(BigDecimal.ZERO) < 0) {
                cap = ZERO;
            }
            if (promoReduce.compareTo(cap) > 0) {
                promoReduce = cap;
            }
        }

        BigDecimal couponDiscount = ZERO;
        if (userCouponId != null) {
            Map<String, Object> uc = db.row(
                    "SELECT uc.id, uc.status, c.merchant_id AS coupon_merchant_id, c.type, c.threshold_amount, c.discount_amount, "
                            + "c.discount_rate, c.max_discount_amount, c.status AS coupon_status "
                            + "FROM user_coupon uc JOIN coupon c ON c.id = uc.coupon_id WHERE uc.id = ? AND uc.user_id = ?",
                    userCouponId, userId);
            if (uc == null || !"UNUSED".equals(uc.get("status")) || !"ACTIVE".equals(uc.get("couponStatus"))) {
                throw new IllegalStateException("演示优惠券不可用: " + userCouponId);
            }
            Object couponMerchant = uc.get("couponMerchantId");
            if (couponMerchant != null && ((Number) couponMerchant).longValue() != merchantId) {
                throw new IllegalStateException("优惠券不适用于当前店铺");
            }
            BigDecimal threshold = MoneyUtils.nz((BigDecimal) uc.get("thresholdAmount"));
            if (itemAmount.compareTo(threshold) < 0) {
                throw new IllegalStateException("演示优惠券未达门槛");
            }
            if ("FIXED".equals(uc.get("type"))) {
                couponDiscount = MoneyUtils.scale((BigDecimal) uc.get("discountAmount"));
            } else {
                BigDecimal rate = (BigDecimal) uc.get("discountRate");
                couponDiscount = MoneyUtils.scale(itemAmount.multiply(BigDecimal.ONE.subtract(rate)));
                BigDecimal max = (BigDecimal) uc.get("maxDiscountAmount");
                if (max != null && couponDiscount.compareTo(max) > 0) {
                    couponDiscount = MoneyUtils.scale(max);
                }
            }
        }

        BigDecimal maxDiscount = MoneyUtils.scale(itemAmount.subtract(new BigDecimal("0.01")));
        if (maxDiscount.compareTo(BigDecimal.ZERO) < 0) {
            maxDiscount = ZERO;
        }
        BigDecimal totalDiscount = MoneyUtils.scale(promoReduce.add(couponDiscount));
        if (totalDiscount.compareTo(maxDiscount) > 0) {
            totalDiscount = maxDiscount;
        }
        BigDecimal orderCouponDiscount = MoneyUtils.scale(totalDiscount.subtract(promoReduce));
        if (orderCouponDiscount.compareTo(BigDecimal.ZERO) < 0) {
            orderCouponDiscount = ZERO;
        }
        BigDecimal payAmount = MoneyUtils.scale(itemAmount.subtract(totalDiscount));
        BigDecimal remainingDiscount = totalDiscount;

        String orderNo = nextOrderNo();
        long orderId = db.insert(
                "INSERT INTO trade_order (order_no, user_id, merchant_id, warehouse_id, status, item_amount, promotion_id, promotion_reduce, "
                        + "user_coupon_id, coupon_discount, discount_amount, pay_amount, receiver_name, receiver_phone, receiver_province, "
                        + "receiver_city, receiver_district, receiver_detail, user_remark, version, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, 'PENDING_PAY', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)",
                orderNo, userId, merchantId, warehouseId, itemAmount, promotionId, promoReduce,
                userCouponId, orderCouponDiscount, totalDiscount, payAmount,
                address.get("receiver"), address.get("phone"), address.get("province"), address.get("city"),
                address.get("district"), address.get("detail"), null, createdAt, createdAt);

        List<ItemInfo> items = new ArrayList<>();
        for (int i = 0; i < skus.size(); i++) {
            SkuInfo s = skus.get(i);
            int qty = lines.get(i).quantity();
            BigDecimal lineAmount = MoneyUtils.scale(s.price().multiply(BigDecimal.valueOf(qty)));
            BigDecimal allocation = remainingDiscount.min(lineAmount);
            if (i == skus.size() - 1 && remainingDiscount.compareTo(ZERO) > 0) {
                allocation = remainingDiscount.min(lineAmount);
            }
            remainingDiscount = MoneyUtils.scale(remainingDiscount.subtract(allocation));
            BigDecimal itemPay = MoneyUtils.scale(lineAmount.subtract(allocation));
            long itemId = db.insert(
                    "INSERT INTO trade_order_item (order_id, spu_id, sku_id, merchant_id, spu_name, sku_name, sku_specs, sku_image, "
                            + "unit_price, quantity, item_amount, discount_amount, pay_amount, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?)",
                    orderId, s.spuId(), s.id(), merchantId, s.spuName(), s.skuName(), s.specsJson(), s.imageUrl(),
                    s.price(), qty, lineAmount, allocation, itemPay, createdAt);
            items.add(new ItemInfo(itemId, s.spuId(), s.id(), s.spuName(), s.skuName(), s.specsJson(), s.imageUrl(),
                    s.price(), qty, lineAmount, itemPay));
            int locked = db.update("UPDATE inventory SET locked_stock = locked_stock + ?, updated_at = ? "
                            + "WHERE warehouse_id = ? AND sku_id = ? AND stock - locked_stock >= ?",
                    qty, createdAt, warehouseId, s.id(), qty);
            if (locked == 0) {
                throw new IllegalStateException("演示库存不足: " + lines.get(i).skuCode());
            }
        }
        OrderInfo info = new OrderInfo(orderId, orderNo, userId, merchantId, warehouseId, payAmount, userCouponId, items);
        if (userCouponId != null) {
            db.update("UPDATE user_coupon SET status = 'LOCKED', order_id = ?, updated_at = ? WHERE id = ? AND status = 'UNUSED'",
                    orderId, createdAt, userCouponId);
        }
        logOrder(orderId, null, "PENDING_PAY", "USER", userId, "创建订单", createdAt);
        return info;
    }

    private void payOrder(OrderInfo info, String channel, OffsetDateTime paidAt) {
        if (!"BALANCE".equals(channel) && !"SIM_ALIPAY".equals(channel) && !"SIM_WECHAT".equals(channel)) {
            throw new IllegalStateException("未知支付渠道: " + channel);
        }
        String paymentNo = nextPaymentNo();
        String channelTradeNo = "BALANCE".equals(channel) ? null : "SIM" + paymentNo;
        if ("BALANCE".equals(channel)) {
            long walletId = walletOf("USER", info.userId());
            Map<String, Object> wallet = db.row("SELECT balance FROM wallet WHERE id = ? FOR UPDATE", walletId);
            BigDecimal balance = MoneyUtils.nz((BigDecimal) wallet.get("balance"));
            if (balance.compareTo(info.payAmount()) < 0) {
                throw new IllegalStateException("演示用户余额不足: " + info.userId());
            }
            applyWalletTxn(walletId, "PAY", info.payAmount().negate(), "PAYMENT", paymentNo,
                    "订单 " + info.orderNo() + " 余额支付", paidAt);
        } else {
            db.insert("INSERT INTO sim_channel_trade (channel, biz_type, out_trade_no, channel_trade_no, amount, status, created_at) "
                            + "VALUES (?, 'PAYMENT', ?, ?, ?, 'SUCCESS', ?)",
                    channel, paymentNo, channelTradeNo, info.payAmount(), paidAt);
        }
        db.insert("INSERT INTO payment (payment_no, order_id, user_id, amount, channel, status, channel_trade_no, paid_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'SUCCESS', ?, ?, ?, ?)",
                paymentNo, info.id(), info.userId(), info.payAmount(), channel, channelTradeNo, paidAt, paidAt.minusMinutes(1), paidAt);
        db.update("UPDATE trade_order SET status = 'PAID', paid_amount = pay_amount, pay_time = ?, version = version + 1, updated_at = ? "
                + "WHERE id = ? AND status = 'PENDING_PAY'", paidAt, paidAt, info.id());
        for (ItemInfo item : info.items()) {
            db.update("UPDATE spu SET sales_count = sales_count + ?, updated_at = ? WHERE id = ?", item.quantity(), paidAt, item.spuId());
        }
        if (info.userCouponId() != null) {
            db.update("UPDATE user_coupon SET status = 'USED', used_at = ?, updated_at = ? WHERE id = ? AND status = 'LOCKED'",
                    paidAt, paidAt, info.userCouponId());
            Map<String, Object> uc = db.row("SELECT coupon_id FROM user_coupon WHERE id = ?", info.userCouponId());
            db.update("UPDATE coupon SET used_count = used_count + 1, updated_at = ? WHERE id = ?", paidAt, uc.get("couponId"));
        }
        logOrder(info.id(), "PENDING_PAY", "PAID", "SYSTEM", null, "支付成功", paidAt);
    }

    private void shipOrder(OrderInfo info, OffsetDateTime shipAt) {
        String[] companies = {"SF", "YTO", "ZTO", "JD"};
        String[] names = {"顺丰速运", "圆通速递", "中通快递", "京东物流"};
        int idx = Math.floorMod(info.id(), companies.length);
        String code = companies[idx];
        String name = names[idx];
        String trackingNo = code + "DEMO" + String.format("%06d", info.id());
        long operatorId = accountId("erp_wh");
        int updated = db.update("UPDATE trade_order SET status = 'SHIPPED', ship_time = ?, version = version + 1, updated_at = ? "
                + "WHERE id = ? AND status = 'PAID'", shipAt, shipAt, info.id());
        if (updated == 0) {
            throw new IllegalStateException("演示发货状态异常: " + info.orderNo());
        }
        db.insert("INSERT INTO shipment (order_id, order_no, merchant_id, warehouse_id, logistics_company_code, logistics_company_name, "
                        + "tracking_no, shipped_by, shipped_at, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                info.id(), info.orderNo(), info.merchantId(), info.warehouseId(), code, name, trackingNo, operatorId, shipAt, shipAt);
        for (ItemInfo item : info.items()) {
            Map<String, Object> inv = db.row("SELECT id, stock FROM inventory WHERE warehouse_id = ? AND sku_id = ? FOR UPDATE",
                    info.warehouseId(), item.skuId());
            int before = ((Number) inv.get("stock")).intValue();
            int after = before - item.quantity();
            int changed = db.update("UPDATE inventory SET stock = stock - ?, locked_stock = locked_stock - ?, updated_at = ? "
                            + "WHERE warehouse_id = ? AND sku_id = ? AND stock >= ? AND locked_stock >= ?",
                    item.quantity(), item.quantity(), shipAt, info.warehouseId(), item.skuId(), item.quantity(), item.quantity());
            if (changed == 0) {
                throw new IllegalStateException("演示发货扣减库存失败: " + item.skuId());
            }
            db.insert("INSERT INTO stock_movement (movement_no, merchant_id, warehouse_id, sku_id, type, quantity, before_stock, after_stock, "
                            + "ref_type, ref_id, operator_id, remark, created_at) VALUES (?, ?, ?, ?, 'SALE_OUT', ?, ?, ?, 'ORDER', ?, ?, ?, ?)",
                    nextMovementNo(), info.merchantId(), info.warehouseId(), item.skuId(), -item.quantity(), before, after,
                    info.orderNo(), operatorId, "订单发货出库", shipAt);
        }
        logOrder(info.id(), "PAID", "SHIPPED", "ERP", operatorId, "商家发货：" + name + " " + trackingNo, shipAt);
    }

    private void completeOrder(OrderInfo info, OffsetDateTime completeAt, String operatorType, Long operatorId, String remark) {
        int updated = db.update("UPDATE trade_order SET status = 'COMPLETED', receive_time = ?, complete_time = ?, version = version + 1, updated_at = ? "
                + "WHERE id = ? AND status = 'SHIPPED'", completeAt, completeAt, completeAt, info.id());
        if (updated == 0) {
            throw new IllegalStateException("演示完成订单状态异常: " + info.orderNo());
        }
        Map<String, Object> merchant = db.row("SELECT commission_rate FROM merchant WHERE id = ?", info.merchantId());
        BigDecimal rate = MoneyUtils.nz((BigDecimal) merchant.get("commissionRate"));
        for (ItemInfo item : info.items()) {
            if (item.payAmount().compareTo(ZERO) <= 0) {
                continue;
            }
            db.insert("INSERT INTO merchant_ledger (merchant_id, type, amount, order_id, order_item_id, remark, created_at) "
                            + "VALUES (?, 'SALE_INCOME', ?, ?, ?, '订单完成销售收入', ?)",
                    info.merchantId(), item.payAmount(), info.id(), item.id(), completeAt);
            BigDecimal commission = MoneyUtils.scale(item.payAmount().multiply(rate));
            db.insert("INSERT INTO merchant_ledger (merchant_id, type, amount, order_id, order_item_id, remark, created_at) "
                            + "VALUES (?, 'COMMISSION', ?, ?, ?, '平台佣金', ?)",
                    info.merchantId(), commission.negate(), info.id(), item.id(), completeAt);
        }
        logOrder(info.id(), "SHIPPED", "COMPLETED", operatorType, operatorId, remark, completeAt);
    }

    private void cancelOrder(OrderInfo info, OffsetDateTime cancelAt, String reason, String operatorType,
                             Long operatorId, String remark) {
        int updated = db.update("UPDATE trade_order SET status = 'CANCELLED', cancel_time = ?, cancel_reason = ?, version = version + 1, updated_at = ? "
                + "WHERE id = ? AND status = 'PENDING_PAY'", cancelAt, reason, cancelAt, info.id());
        if (updated == 0) {
            throw new IllegalStateException("演示取消订单状态异常: " + info.orderNo());
        }
        for (ItemInfo item : info.items()) {
            db.update("UPDATE inventory SET locked_stock = locked_stock - ?, updated_at = ? "
                            + "WHERE warehouse_id = ? AND sku_id = ? AND locked_stock >= ?",
                    item.quantity(), cancelAt, info.warehouseId(), item.skuId(), item.quantity());
        }
        if (info.userCouponId() != null) {
            db.update("UPDATE user_coupon SET status = 'UNUSED', order_id = NULL, updated_at = ? WHERE id = ? AND order_id = ?",
                    cancelAt, info.userCouponId(), info.id());
        }
        logOrder(info.id(), "PENDING_PAY", "CANCELLED", operatorType, operatorId, remark, cancelAt);
    }

    private void applyingAfterSale(OrderInfo info, int itemIndex, String type, String reason, OffsetDateTime appliedAt) {
        ItemInfo item = info.item(itemIndex);
        db.insert("INSERT INTO after_sale (after_sale_no, order_id, order_item_id, user_id, merchant_id, type, reason, description, images, "
                        + "refund_amount, status, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, '[]'::jsonb, ?, 'APPLYING', ?, ?)",
                nextAfterSaleNo(), info.id(), item.id(), info.userId(), info.merchantId(), type, reason,
                "演示售后申请：" + reason, item.payAmount(), appliedAt, appliedAt);
    }

    private void returningAfterSale(OrderInfo info, int itemIndex, String type, String reason,
                                    String returnCompany, String returnTrackingNo, OffsetDateTime returnShippedAt) {
        ItemInfo item = info.item(itemIndex);
        OffsetDateTime appliedAt = returnShippedAt != null ? returnShippedAt.minusHours(6) : now.minusDays(1).plusHours(2);
        String afterSaleNo = nextAfterSaleNo();
        db.insert("INSERT INTO after_sale (after_sale_no, order_id, order_item_id, user_id, merchant_id, type, reason, description, images, "
                        + "refund_amount, status, return_company, return_tracking_no, return_shipped_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, '[]'::jsonb, ?, 'RETURNING', ?, ?, ?, ?, ?)",
                afterSaleNo, info.id(), item.id(), info.userId(), info.merchantId(), type, reason,
                "演示售后服务：商家已同意退货，等待买家寄回", item.payAmount(),
                returnCompany, returnTrackingNo, returnShippedAt, appliedAt, now.minusHours(1));
    }

    private void rejectedAfterSale(OrderInfo info, int itemIndex, String type, String reason, String rejectReason,
                                   OffsetDateTime happenedAt) {
        ItemInfo item = info.item(itemIndex);
        db.insert("INSERT INTO after_sale (after_sale_no, order_id, order_item_id, user_id, merchant_id, type, reason, description, images, "
                        + "refund_amount, status, reject_reason, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, '[]'::jsonb, ?, 'REJECTED', ?, ?, ?)",
                nextAfterSaleNo(), info.id(), item.id(), info.userId(), info.merchantId(), type, reason,
                "演示售后申请：" + reason, item.payAmount(), rejectReason, happenedAt.minusHours(5), happenedAt);
    }

    private void cancelledAfterSale(OrderInfo info, int itemIndex, String type, String reason, OffsetDateTime cancelledAt) {
        ItemInfo item = info.item(itemIndex);
        db.insert("INSERT INTO after_sale (after_sale_no, order_id, order_item_id, user_id, merchant_id, type, reason, description, images, "
                        + "refund_amount, status, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, '[]'::jsonb, ?, 'CANCELLED', ?, ?)",
                nextAfterSaleNo(), info.id(), item.id(), info.userId(), info.merchantId(), type, reason,
                "演示售后申请：" + reason, item.payAmount(), cancelledAt.minusHours(1), cancelledAt);
    }

    private void refundAfterSale(OrderInfo info, int itemIndex, String type, String reason, String description,
                                 String returnCompany, String returnTrackingNo, OffsetDateTime returnShippedAt,
                                 OffsetDateTime merchantReceivedAt, OffsetDateTime refundedAt) {
        ItemInfo item = info.item(itemIndex);
        String afterSaleNo = nextAfterSaleNo();
        long afterSaleId = db.insert(
                "INSERT INTO after_sale (after_sale_no, order_id, order_item_id, user_id, merchant_id, type, reason, description, images, "
                        + "refund_amount, status, return_company, return_tracking_no, return_shipped_at, merchant_received_at, refunded_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, '[]'::jsonb, ?, 'REFUNDED', ?, ?, ?, ?, ?, ?, ?)",
                afterSaleNo, info.id(), item.id(), info.userId(), info.merchantId(), type, reason, description,
                item.payAmount(), returnCompany, returnTrackingNo, returnShippedAt, merchantReceivedAt, refundedAt,
                refundedAt.minusDays(1), refundedAt);

        Map<String, Object> order = db.row("SELECT status, warehouse_id FROM trade_order WHERE id = ? FOR UPDATE", info.id());
        String orderStatus = String.valueOf(order.get("status"));
        long warehouseId = ((Number) order.get("warehouseId")).longValue();
        Map<String, Object> payment = db.row(
                "SELECT * FROM payment WHERE order_id = ? AND status = 'SUCCESS' AND refunded_amount < amount ORDER BY id LIMIT 1 FOR UPDATE",
                info.id());
        if (payment == null) {
            throw new IllegalStateException("演示售后退款找不到支付单: " + info.orderNo());
        }
        long paymentId = ((Number) payment.get("id")).longValue();
        BigDecimal amount = item.payAmount();
        String refundNo = nextRefundNo();
        db.insert("INSERT INTO refund (refund_no, payment_id, order_id, order_item_id, after_sale_id, user_id, merchant_id, amount, type, reason, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'AFTER_SALE', ?, ?)",
                refundNo, paymentId, info.id(), item.id(), afterSaleId, info.userId(), info.merchantId(), amount, "售后退款：" + reason, refundedAt);
        db.update("UPDATE payment SET refunded_amount = refunded_amount + ?, updated_at = ? WHERE id = ?", amount, refundedAt, paymentId);
        db.update("UPDATE trade_order SET refund_amount = refund_amount + ?, updated_at = ? WHERE id = ?", amount, refundedAt, info.id());
        db.update("UPDATE trade_order_item SET refunded_amount = refunded_amount + ? WHERE id = ?", amount, item.id());
        long userWallet = walletOf("USER", info.userId());
        applyWalletTxn(userWallet, "REFUND", amount, "REFUND", refundNo, "退款入账（原支付单 " + payment.get("paymentNo") + "）", refundedAt);

        if ("COMPLETED".equals(orderStatus)) {
            if ("RETURN_REFUND".equals(type)) {
                adjustStock(warehouseId, info.merchantId(), item.skuId(), item.quantity(), "RETURN_IN", "AFTER_SALE",
                        afterSaleNo, accountId("erp_wh"), "售后退货入库", refundedAt);
            }
            db.insert("INSERT INTO merchant_ledger (merchant_id, type, amount, order_id, order_item_id, after_sale_id, remark, created_at) "
                            + "VALUES (?, 'REFUND_DEDUCT', ?, ?, ?, ?, '售后退款扣减', ?)",
                    info.merchantId(), amount.negate(), info.id(), item.id(), afterSaleId, refundedAt);
            Map<String, Object> comm = db.row(
                    "SELECT COALESCE(sum(amount), 0) AS s FROM merchant_ledger WHERE order_item_id = ? AND type = 'COMMISSION'", item.id());
            BigDecimal commissionSum = MoneyUtils.nz((BigDecimal) comm.get("s"));
            if (commissionSum.compareTo(BigDecimal.ZERO) < 0) {
                db.insert("INSERT INTO merchant_ledger (merchant_id, type, amount, order_id, order_item_id, after_sale_id, remark, created_at) "
                                + "VALUES (?, 'COMMISSION', ?, ?, ?, ?, '售后退款冲回平台佣金', ?)",
                        info.merchantId(), commissionSum.negate(), info.id(), item.id(), afterSaleId, refundedAt);
            }
        } else if ("SHIPPED".equals(orderStatus)) {
            if ("RETURN_REFUND".equals(type)) {
                adjustStock(warehouseId, info.merchantId(), item.skuId(), item.quantity(), "RETURN_IN", "AFTER_SALE",
                        afterSaleNo, accountId("erp_wh"), "售后退货入库", refundedAt);
            }
        } else if ("PAID".equals(orderStatus)) {
            db.update("UPDATE inventory SET locked_stock = locked_stock - ?, updated_at = ? "
                            + "WHERE warehouse_id = ? AND sku_id = ? AND locked_stock >= ?",
                    item.quantity(), refundedAt, warehouseId, item.skuId(), item.quantity());
        }

        long remaining = db.count("SELECT count(*) FROM trade_order_item WHERE order_id = ? AND COALESCE(refunded_amount, 0) < pay_amount", info.id());
        if (remaining == 0 && ("PAID".equals(orderStatus) || "SHIPPED".equals(orderStatus))) {
            long ownerAccount = merchantOwnerAccountId(info.merchantId());
            db.update("UPDATE trade_order SET status = 'REFUNDED', version = version + 1, updated_at = ? WHERE id = ?", refundedAt, info.id());
            logOrder(info.id(), orderStatus, "REFUNDED", "MERCHANT", ownerAccount, "售后退款完成，订单关闭", refundedAt);
        }
    }

    private void addReview(OrderInfo info, int itemIndex, int rating, String content, String reply,
                           boolean anonymous, OffsetDateTime createdAt) {
        ItemInfo item = info.item(itemIndex);
        db.insert("INSERT INTO product_review (order_item_id, order_id, spu_id, sku_id, user_id, merchant_id, rating, content, images, "
                        + "anonymous, reply_content, reply_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, '[]'::jsonb, ?, ?, ?, ?, ?)",
                item.id(), info.id(), item.spuId(), item.skuId(), info.userId(), info.merchantId(),
                rating, content, anonymous, reply, reply == null ? null : createdAt.plusHours(3), createdAt, createdAt);
        db.update("UPDATE trade_order_item SET reviewed = true WHERE id = ?", item.id());
    }

    private void logOrder(long orderId, String from, String to, String operatorType, Long operatorId,
                          String remark, OffsetDateTime at) {
        db.insert("INSERT INTO trade_order_log (order_id, from_status, to_status, operator_type, operator_id, remark, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                orderId, from, to, operatorType, operatorId, remark, at);
    }

    private long merchantOwnerAccountId(long merchantId) {
        Map<String, Object> row = db.row("SELECT owner_account_id FROM merchant WHERE id = ?", merchantId);
        return ((Number) row.get("ownerAccountId")).longValue();
    }

    private List<LineSpec> list(String... specs) {
        List<LineSpec> result = new ArrayList<>();
        for (String spec : specs) {
            String[] parts = spec.split(":");
            result.add(new LineSpec(parts[0], Integer.parseInt(parts[1])));
        }
        return result;
    }

    // ============ ERP：分仓 / 调拨 / 供应商 / 采购 / 盘点 / 低库存 ============

    private void seedErpData() {
        long m1 = merchantId("数码优选");
        long m2 = merchantId("服饰小铺");
        long m3 = merchantId("居家生活馆");
        long wh1 = defaultWarehouseId(m1);
        long wh2 = defaultWarehouseId(m2);
        long wh3 = defaultWarehouseId(m3);
        long east1 = ensureSecondWarehouse(m1, "华东分仓", "EAST", "上海市浦东新区张江仓储园 3 号库", "周仓管", "13800138011");
        long east2 = ensureSecondWarehouse(m2, "华东分仓", "EAST", "杭州市余杭区仓储物流中心 6 号库", "吴仓管", "13800138012");
        long south3 = ensureSecondWarehouse(m3, "华南分仓", "SOUTH", "广州市白云区空港物流园 2 号库", "郑仓管", "13800138013");

        long buyer1 = accountId("erp_buy");
        long fin1 = accountId("erp_fin");
        long whOp1 = accountId("erp_wh");
        long owner2 = accountId("merchant2");
        long whOp2 = accountId("erp_wh2");
        long owner3 = accountId("merchant3");
        long whOp3 = accountId("erp_wh3");

        // 分仓初始库存（带 OTHER_IN 流水，保证库存与流水一致）
        initInventory(east1, m1, sku("MATE70-12-256").id(), 30, now.minusDays(12), whOp1, "分仓初始库存");
        initInventory(east1, m1, sku("XMEAR-PRO-WHT").id(), 50, now.minusDays(12), whOp1, "分仓初始库存");
        initInventory(east1, m1, sku("PB-20000-BLK").id(), 40, now.minusDays(12), whOp1, "分仓初始库存");
        transferStock(m1, wh1, east1, sku("MATE70-12-256").id(), 10, now.minusDays(2), whOp1, "TRDEMO0001");

        initInventory(east2, m2, sku("DRESS-NVY-M").id(), 30, now.minusDays(11), whOp2, "分仓初始库存");
        initInventory(east2, m2, sku("TEE-GRY-L").id(), 40, now.minusDays(11), whOp2, "分仓初始库存");
        transferStock(m2, wh2, east2, sku("DRESS-NVY-M").id(), 8, now.minusDays(2), whOp2, "TRDEMO0002");

        initInventory(south3, m3, sku("FRY-6L-WHT").id(), 20, now.minusDays(10), whOp3, "分仓初始库存");
        initInventory(south3, m3, sku("KETTLE-17-WHT").id(), 30, now.minusDays(10), whOp3, "分仓初始库存");
        transferStock(m3, wh3, south3, sku("KETTLE-17-WHT").id(), 10, now.minusDays(2), whOp3, "TRDEMO0003");

        // 供应商
        long sup1a = ensureSupplier(m1, "华强北数码供应链", "陈经理", "13800138001", "深圳市福田区华强北电子市场", "ENABLE");
        long sup1b = ensureSupplier(m1, "深南电子元器件", "李工", "13800138002", "深圳市南山区科技园", "ENABLE");
        long sup1c = ensureSupplier(m1, "旧合作供应商", "王主管", "13800138003", "广州市天河区", "DISABLE");
        long sup2a = ensureSupplier(m2, "杭州织造工厂", "林经理", "13800138004", "杭州市萧山区纺织工业园", "ENABLE");
        long sup2b = ensureSupplier(m2, "义乌轻纺批发", "周老板", "13800138005", "浙江省义乌市国际商贸城", "ENABLE");
        long sup3a = ensureSupplier(m3, "佛山智造家电", "黄经理", "13800138006", "佛山市顺德区家电产业园", "ENABLE");
        long sup3b = ensureSupplier(m3, "宁波小家电供应链", "孙主管", "13800138007", "宁波市慈溪市小家电城", "ENABLE");

        // 采购单：覆盖 DRAFT / SUBMITTED / APPROVED / PARTIAL_RECEIVED / RECEIVED / CANCELLED
        purchaseOrder(m1, sup1a, wh1, "DRAFT", "本月补货计划（手机与电源）", buyer1, null, now.minusDays(1), null,
                List.of(new PurchaseItemSeed("MATE70-12-256", 20, 0, "4500.00"),
                        new PurchaseItemSeed("PB-20000-BLK", 100, 0, "80.00")));
        purchaseOrder(m1, sup1b, wh1, "SUBMITTED", "耳机补货申请", buyer1, null, now.minusDays(2), null,
                List.of(new PurchaseItemSeed("XMEAR-PRO-BLK", 50, 0, "180.00")));
        purchaseOrder(m1, sup1a, wh1, "APPROVED", "Mate70 高配备货", buyer1, fin1, now.minusDays(5), now.minusDays(4),
                List.of(new PurchaseItemSeed("MATE70-16-256", 15, 0, "4900.00")));
        purchaseOrder(m1, sup1b, wh1, "PARTIAL_RECEIVED", "漫步者耳机补货（分批到货）", buyer1, fin1, now.minusDays(6), now.minusDays(5),
                List.of(new PurchaseItemSeed("EDF-X2-WHT", 80, 40, "100.00"),
                        new PurchaseItemSeed("EDF-X2-BLK", 80, 80, "100.00")));
        purchaseOrder(m1, sup1a, east1, "RECEIVED", "华东分仓首批备货", buyer1, fin1, now.minusDays(9), now.minusDays(8),
                List.of(new PurchaseItemSeed("SONY-XM5-BLK", 30, 30, "1600.00"),
                        new PurchaseItemSeed("PB-20000-WHT", 60, 60, "80.00")));
        purchaseOrder(m1, sup1c, wh1, "CANCELLED", "供应商已停用，取消采购", buyer1, null, now.minusDays(7), null,
                List.of(new PurchaseItemSeed("GT5-46-BLK", 10, 0, "1100.00")));

        purchaseOrder(m2, sup2a, wh2, "RECEIVED", "T 恤秋季备货", owner2, owner2, now.minusDays(8), now.minusDays(7),
                List.of(new PurchaseItemSeed("TEE-WHT-L", 100, 100, "35.00"),
                        new PurchaseItemSeed("TEE-BLK-L", 100, 100, "35.00")));
        purchaseOrder(m2, sup2b, wh2, "SUBMITTED", "连衣裙补货申请", owner2, null, now.minusDays(2), null,
                List.of(new PurchaseItemSeed("DRESS-PNK-M", 60, 0, "110.00")));
        purchaseOrder(m2, sup2a, east2, "APPROVED", "跑步鞋分仓备货", owner2, owner2, now.minusDays(5), now.minusDays(4),
                List.of(new PurchaseItemSeed("SHOES-BLK-42", 40, 0, "160.00")));
        purchaseOrder(m2, sup2b, wh2, "DRAFT", "零食饮品补货草稿", owner2, null, now.minusDays(1), null,
                List.of(new PurchaseItemSeed("COFFEE-10", 200, 0, "28.00"),
                        new PurchaseItemSeed("MANGO-200", 200, 0, "15.00")));

        purchaseOrder(m3, sup3a, wh3, "RECEIVED", "厨房电器首批备货", owner3, owner3, now.minusDays(9), now.minusDays(8),
                List.of(new PurchaseItemSeed("KETTLE-17-WHT", 80, 80, "45.00"),
                        new PurchaseItemSeed("FRY-5L-BLK", 40, 40, "240.00")));
        purchaseOrder(m3, sup3b, wh3, "PARTIAL_RECEIVED", "净化器/加湿器补货", owner3, owner3, now.minusDays(6), now.minusDays(5),
                List.of(new PurchaseItemSeed("PURIFY-WHT", 10, 5, "600.00"),
                        new PurchaseItemSeed("HUMID-WHT", 60, 60, "70.00")));
        purchaseOrder(m3, sup3a, south3, "APPROVED", "台灯华南分仓备货", owner3, owner3, now.minusDays(4), now.minusDays(3),
                List.of(new PurchaseItemSeed("LAMP-WHT", 100, 0, "60.00")));
        purchaseOrder(m3, sup3b, wh3, "CANCELLED", "促销调整取消采购", owner3, null, now.minusDays(7), null,
                List.of(new PurchaseItemSeed("RICE-5L-WHT", 20, 0, "180.00")));

        // 盘点：已完成（有盈有亏流水）/ 草稿 / 已取消
        completedStocktake(m1, wh1, "季度盘点（主仓）", now.minusDays(3), whOp1,
                List.of(new StocktakeItemSeed("SPK-PORT-PNK", 3), new StocktakeItemSeed("BAND9-PNK", -2)));
        draftStocktake(m1, wh1, "临时抽盘（蓝牙相关）", now.minusHours(3), whOp1,
                List.of("SPK-PORT-BLK", "GT5-41-GLD"));
        cancelledStocktake(m1, wh1, "重复盘点，已取消", now.minusDays(2), whOp1, List.of("MI15PRO-16-256"));

        completedStocktake(m2, wh2, "服饰库存盘点", now.minusDays(3), whOp2,
                List.of(new StocktakeItemSeed("BAG-BLK", 2), new StocktakeItemSeed("CARD-BLU-M", -1)));
        draftStocktake(m2, wh2, "包袋与饮品抽盘", now.minusHours(2), whOp2,
                List.of("BAG-BLU", "SODA-LIME-12"));

        completedStocktake(m3, wh3, "家电库存盘点", now.minusDays(4), whOp3,
                List.of(new StocktakeItemSeed("RICE-4L-BLK", 2), new StocktakeItemSeed("HUMID-WHT", -1)));
        cancelledStocktake(m3, wh3, "仓库装修盘点取消", now.minusDays(2), whOp3, List.of("LAMP-BLK"));

        // 低库存样例（制造预警，且库存与流水一致）
        reduceToLowStock(m1, wh1, "SPK-PORT-BLU", 4, whOp1, now.minusHours(1));
        reduceToLowStock(m2, wh2, "SODA-LIME-6", 3, whOp2, now.minusHours(1));
        reduceToLowStock(m3, wh3, "LAMP-WHT", 5, whOp3, now.minusHours(1));
    }

    private void initInventory(long warehouseId, long merchantId, long skuId, int qty,
                               OffsetDateTime at, Long operatorId, String remark) {
        if (db.count("SELECT count(*) FROM inventory WHERE warehouse_id = ? AND sku_id = ?", warehouseId, skuId) > 0) {
            return;
        }
        db.insert("INSERT INTO inventory (warehouse_id, merchant_id, sku_id, stock, locked_stock, bin_code) VALUES (?, ?, ?, 0, 0, 'B-01')",
                warehouseId, merchantId, skuId);
        adjustStock(warehouseId, merchantId, skuId, qty, "OTHER_IN", "INIT", null, operatorId, remark, at);
    }

    private void transferStock(long merchantId, long fromWh, long toWh, long skuId, int qty,
                               OffsetDateTime at, Long operatorId, String refId) {
        adjustStock(fromWh, merchantId, skuId, -qty, "TRANSFER_OUT", "TRANSFER", refId, operatorId, "仓间调拨出库", at);
        adjustStock(toWh, merchantId, skuId, qty, "TRANSFER_IN", "TRANSFER", refId, operatorId, "仓间调拨入库", at);
    }

    private void reduceToLowStock(long merchantId, long warehouseId, String skuCode, int target,
                                  Long operatorId, OffsetDateTime at) {
        SkuInfo sku = sku(skuCode);
        Map<String, Object> inv = db.row("SELECT stock, locked_stock FROM inventory WHERE warehouse_id = ? AND sku_id = ?",
                warehouseId, sku.id());
        int current = ((Number) inv.get("stock")).intValue();
        int delta = target - current;
        if (delta == 0) {
            return;
        }
        adjustStock(warehouseId, merchantId, sku.id(), delta, "OTHER_OUT", "ADJUST", null, operatorId, "演示低库存调整", at);
    }

    private long ensureSecondWarehouse(long merchantId, String name, String code, String address, String contact, String phone) {
        Map<String, Object> existing = db.row("SELECT id FROM warehouse WHERE merchant_id = ? AND code = ?", merchantId, code);
        if (existing != null) {
            return ((Number) existing.get("id")).longValue();
        }
        return db.insert("INSERT INTO warehouse (merchant_id, name, code, address, contact, phone, is_default, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, false, 'ENABLE', ?, ?)",
                merchantId, name, code, address, contact, phone, now.minusDays(12), now.minusDays(12));
    }

    private long ensureSupplier(long merchantId, String name, String contact, String phone, String address, String status) {
        Map<String, Object> existing = db.row("SELECT id FROM supplier WHERE merchant_id = ? AND name = ?", merchantId, name);
        if (existing != null) {
            return ((Number) existing.get("id")).longValue();
        }
        return db.insert("INSERT INTO supplier (merchant_id, name, contact_name, phone, address, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                merchantId, name, contact, phone, address, status, now.minusDays(20), now.minusDays(20));
    }

    private void purchaseOrder(long merchantId, long supplierId, long warehouseId, String status, String remark,
                               Long createdBy, Long approvedBy, OffsetDateTime createdAt, OffsetDateTime approvedAt,
                               List<PurchaseItemSeed> items) {
        String poNo = nextPurchaseNo();
        BigDecimal total = ZERO;
        for (PurchaseItemSeed item : items) {
            BigDecimal amount = MoneyUtils.scale(new BigDecimal(item.unitCost()).multiply(BigDecimal.valueOf(item.quantity())));
            total = MoneyUtils.scale(total.add(amount));
        }
        long poId = db.insert("INSERT INTO purchase_order (po_no, merchant_id, supplier_id, warehouse_id, status, total_amount, remark, "
                        + "created_by, approved_by, approved_at, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                poNo, merchantId, supplierId, warehouseId, status, total, remark, createdBy, approvedBy,
                approvedAt, createdAt, approvedAt != null ? approvedAt : createdAt);
        OffsetDateTime receivedAt = approvedAt != null ? approvedAt.plusHours(6) : null;
        if (receivedAt != null && receivedAt.isAfter(now)) {
            receivedAt = now.minusMinutes(30);
        }
        for (PurchaseItemSeed item : items) {
            SkuInfo sku = sku(item.skuCode());
            BigDecimal amount = MoneyUtils.scale(new BigDecimal(item.unitCost()).multiply(BigDecimal.valueOf(item.quantity())));
            db.insert("INSERT INTO purchase_order_item (po_id, sku_id, quantity, received_quantity, unit_cost, amount, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    poId, sku.id(), item.quantity(), item.receivedQuantity(), new BigDecimal(item.unitCost()), amount, createdAt);
            if (item.receivedQuantity() > 0 && receivedAt != null) {
                adjustStock(warehouseId, merchantId, sku.id(), item.receivedQuantity(), "PURCHASE_IN", "PURCHASE_ORDER",
                        poNo, createdBy, "采购入库", receivedAt);
            }
        }
    }

    private void completedStocktake(long merchantId, long warehouseId, String remark, OffsetDateTime at,
                                    Long operatorId, List<StocktakeItemSeed> items) {
        String no = nextStocktakeNo();
        long id = db.insert("INSERT INTO stocktake (stocktake_no, merchant_id, warehouse_id, status, created_by, remark, completed_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'COMPLETED', ?, ?, ?, ?, ?)",
                no, merchantId, warehouseId, operatorId, remark, at, at.minusHours(2), at);
        for (StocktakeItemSeed seed : items) {
            SkuInfo sku = sku(seed.skuCode());
            Map<String, Object> inv = db.row("SELECT stock, locked_stock FROM inventory WHERE warehouse_id = ? AND sku_id = ?",
                    warehouseId, sku.id());
            int book = ((Number) inv.get("stock")).intValue();
            Integer delta = seed.actualDelta();
            int actual = book + delta;
            if (actual < ((Number) inv.get("lockedStock")).intValue()) {
                throw new IllegalStateException("盘点实盘数量不能小于锁定库存: " + seed.skuCode());
            }
            db.insert("INSERT INTO stocktake_item (stocktake_id, sku_id, book_stock, actual_stock, diff, remark, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    id, sku.id(), book, actual, delta, delta == 0 ? "账实一致" : (delta > 0 ? "盘盈" : "盘亏"), at);
            if (delta != 0) {
                adjustStock(warehouseId, merchantId, sku.id(), delta, delta > 0 ? "STOCKTAKE_PROFIT" : "STOCKTAKE_LOSS",
                        "STOCKTAKE", no, operatorId, "盘点调整", at);
            }
        }
    }

    private void draftStocktake(long merchantId, long warehouseId, String remark, OffsetDateTime at,
                                Long operatorId, List<String> skuCodes) {
        String no = nextStocktakeNo();
        long id = db.insert("INSERT INTO stocktake (stocktake_no, merchant_id, warehouse_id, status, created_by, remark, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'DRAFT', ?, ?, ?, ?)",
                no, merchantId, warehouseId, operatorId, remark, at, at);
        for (String code : skuCodes) {
            SkuInfo sku = sku(code);
            Map<String, Object> inv = db.row("SELECT stock FROM inventory WHERE warehouse_id = ? AND sku_id = ?", warehouseId, sku.id());
            int book = inv == null ? 0 : ((Number) inv.get("stock")).intValue();
            db.insert("INSERT INTO stocktake_item (stocktake_id, sku_id, book_stock, created_at) VALUES (?, ?, ?, ?)",
                    id, sku.id(), book, at);
        }
    }

    private void cancelledStocktake(long merchantId, long warehouseId, String remark, OffsetDateTime at,
                                    Long operatorId, List<String> skuCodes) {
        String no = nextStocktakeNo();
        long id = db.insert("INSERT INTO stocktake (stocktake_no, merchant_id, warehouse_id, status, created_by, remark, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'CANCELLED', ?, ?, ?, ?)",
                no, merchantId, warehouseId, operatorId, remark, at, at);
        for (String code : skuCodes) {
            SkuInfo sku = sku(code);
            Map<String, Object> inv = db.row("SELECT stock FROM inventory WHERE warehouse_id = ? AND sku_id = ?", warehouseId, sku.id());
            int book = inv == null ? 0 : ((Number) inv.get("stock")).intValue();
            db.insert("INSERT INTO stocktake_item (stocktake_id, sku_id, book_stock, created_at) VALUES (?, ?, ?, ?)",
                    id, sku.id(), book, at);
        }
    }

    private void adjustStock(long warehouseId, long merchantId, long skuId, int delta, String type, String refType,
                             String refId, Long operatorId, String remark, OffsetDateTime at) {
        Map<String, Object> inv = db.row("SELECT id, stock, locked_stock FROM inventory WHERE warehouse_id = ? AND sku_id = ? FOR UPDATE",
                warehouseId, skuId);
        if (inv == null) {
            db.insert("INSERT INTO inventory (warehouse_id, merchant_id, sku_id, stock, locked_stock) VALUES (?, ?, ?, 0, 0)",
                    warehouseId, merchantId, skuId);
            inv = db.row("SELECT id, stock, locked_stock FROM inventory WHERE warehouse_id = ? AND sku_id = ? FOR UPDATE",
                    warehouseId, skuId);
        }
        int before = ((Number) inv.get("stock")).intValue();
        int locked = ((Number) inv.get("lockedStock")).intValue();
        int after = before + delta;
        if (after < 0 || after < locked) {
            throw new IllegalStateException("演示库存变动非法: warehouse=" + warehouseId + ", sku=" + skuId + ", before=" + before
                    + ", delta=" + delta + ", locked=" + locked);
        }
        db.update("UPDATE inventory SET stock = ?, updated_at = ? WHERE id = ?", after, at, inv.get("id"));
        db.insert("INSERT INTO stock_movement (movement_no, merchant_id, warehouse_id, sku_id, type, quantity, before_stock, after_stock, "
                        + "ref_type, ref_id, operator_id, remark, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                nextMovementNo(), merchantId, warehouseId, skuId, type, delta, before, after, refType, refId, operatorId, remark, at);
    }

    // ============ 结算 / 提现 / 审计 ============

    private void settleAllLedgers(LocalDate today) {
        List<Long> merchantIds = db.rows("SELECT id FROM merchant WHERE status = 'APPROVED' ORDER BY id").stream()
                .map(r -> ((Number) r.get("id")).longValue()).toList();
        for (Long merchantId : merchantIds) {
            Map<String, Object> minRow = db.row("SELECT min(created_at)::date AS d FROM merchant_ledger WHERE merchant_id = ?", merchantId);
            if (minRow == null || minRow.get("d") == null) {
                continue;
            }
            LocalDate start = toLocalDate(minRow.get("d"));
            LocalDate end = today.minusDays(2);
            for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
                settleForDate(merchantId, date, today);
            }
        }
        long unbound = db.count("SELECT count(*) FROM merchant_ledger WHERE settlement_id IS NULL");
        if (unbound > 0) {
            throw new IllegalStateException("存在未绑定结算单的演示账本行: " + unbound + "，请调整演示订单/退款日期");
        }
    }

    private void settleForDate(long merchantId, LocalDate date, LocalDate today) {
        String cutoff = date.plusDays(1) + " 00:00:00+08";
        List<Map<String, Object>> ledgers = db.rows(
                "SELECT id, type, amount FROM merchant_ledger WHERE merchant_id = ? AND settlement_id IS NULL "
                        + "AND created_at < ?::timestamptz ORDER BY id FOR UPDATE", merchantId, cutoff);
        if (ledgers.isEmpty()) {
            return;
        }
        BigDecimal gross = ZERO;
        BigDecimal commission = ZERO;
        BigDecimal refund = ZERO;
        for (Map<String, Object> ledger : ledgers) {
            BigDecimal amount = MoneyUtils.scale((BigDecimal) ledger.get("amount"));
            String type = String.valueOf(ledger.get("type"));
            if ("SALE_INCOME".equals(type)) {
                gross = MoneyUtils.scale(gross.add(amount));
            } else if ("COMMISSION".equals(type)) {
                commission = MoneyUtils.scale(commission.subtract(amount));
            } else if ("REFUND_DEDUCT".equals(type)) {
                refund = MoneyUtils.scale(refund.subtract(amount));
            }
        }
        BigDecimal net = MoneyUtils.scale(gross.subtract(commission).subtract(refund));
        if (net.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        long daysAgo = ChronoUnit.DAYS.between(date, today);
        String status = daysAgo >= 7 ? "PAID" : (daysAgo >= 3 ? "CONFIRMED" : "PENDING");
        OffsetDateTime createdAt = date.plusDays(1).atTime(2, 0).atOffset(ZoneOffset.ofHours(8));
        OffsetDateTime confirmedAt = "PENDING".equals(status) ? null : createdAt.plusHours(7);
        OffsetDateTime paidAt = "PAID".equals(status) ? confirmedAt.plusHours(2) : null;
        String settleNo = nextSettlementNo();
        long settlementId = db.insert(
                "INSERT INTO settlement (settle_no, merchant_id, period_end, gross_amount, commission_amount, refund_amount, net_amount, "
                        + "status, confirmed_at, paid_at, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                settleNo, merchantId, date, gross, commission, refund, net, status, confirmedAt, paidAt,
                createdAt, paidAt != null ? paidAt : (confirmedAt != null ? confirmedAt : createdAt));
        for (Map<String, Object> ledger : ledgers) {
            db.update("UPDATE merchant_ledger SET settlement_id = ? WHERE id = ?", settlementId, ledger.get("id"));
        }
        if ("PAID".equals(status)) {
            long walletId = walletOf("MERCHANT", merchantId);
            applyWalletTxn(walletId, "INCOME", net, "SETTLEMENT", settleNo, "结算单打款", paidAt);
        }
    }

    private void seedWithdrawals() {
        long m1 = merchantId("数码优选");
        long m2 = merchantId("服饰小铺");
        long m3 = merchantId("居家生活馆");
        long operator1 = accountId("erp_fin");
        long operator2 = accountId("merchant2");
        long operator3 = accountId("merchant3");
        OffsetDateTime t1 = now.minusDays(1);
        OffsetDateTime t2 = now.minusDays(4);
        OffsetDateTime t3 = now.minusDays(2);

        // 数码优选：审核中 + 已打款
        applyWithdrawal(m1, "1200.00", "中国工商银行", "数码优选店主", "6222021001001234567", "APPLYING",
                t1, null, null, null, null);
        applyWithdrawal(m1, "2000.00", "招商银行", "数码优选店主", "6214830012345678", "PAID",
                t2.minusDays(1), operator1, t2.minusHours(6), t2, null);

        // 服饰小铺：审核中
        applyWithdrawal(m2, "300.00", "中国建设银行", "服饰小铺店主", "6217000012345678", "APPLYING",
                t1.minusHours(2), null, null, null, null);

        // 居家生活馆：已打款 + 已拒绝（冻结后原路退回）
        applyWithdrawal(m3, "50.00", "中国农业银行", "居家生活馆店主", "6228480012345678", "PAID",
                t3.minusDays(2), operator3, t3.minusHours(6), t3, null);
        applyWithdrawal(m3, "30.00", "中国银行", "居家生活馆店主", "6216610012345678", "REJECTED",
                t3.minusHours(3), operator3, t3.minusHours(1), null, "账户信息有误，请核对后重新申请");
    }

    private void applyWithdrawal(long merchantId, String amountStr, String bankName, String accountName, String accountNo,
                                 String targetStatus, OffsetDateTime appliedAt, Long reviewerId,
                                 OffsetDateTime reviewedAt, OffsetDateTime paidAt, String rejectReason) {
        BigDecimal amount = MoneyUtils.scale(new BigDecimal(amountStr));
        long walletId = walletOf("MERCHANT", merchantId);
        Map<String, Object> wallet = db.row("SELECT balance, frozen FROM wallet WHERE id = ? FOR UPDATE", walletId);
        BigDecimal balanceBefore = MoneyUtils.nz((BigDecimal) wallet.get("balance"));
        if (balanceBefore.compareTo(amount) < 0) {
            throw new IllegalStateException("商家钱包余额不足以演示提现: merchant=" + merchantId + ", amount=" + amount + ", balance=" + balanceBefore);
        }
        String withdrawNo = nextWithdrawalNo();
        if ("APPLYING".equals(targetStatus)) {
            BigDecimal newBalance = MoneyUtils.scale(balanceBefore.subtract(amount));
            BigDecimal newFrozen = MoneyUtils.scale(MoneyUtils.nz((BigDecimal) wallet.get("frozen")).add(amount));
            db.update("UPDATE wallet SET balance = ?, frozen = ?, updated_at = ? WHERE id = ?", newBalance, newFrozen, appliedAt, walletId);
            insertWalletTxnFixed(walletId, "WITHDRAW_FREEZE", amount.negate(), newBalance, "WITHDRAWAL", withdrawNo,
                    "提现申请冻结", appliedAt);
        } else if ("PAID".equals(targetStatus)) {
            BigDecimal newBalance = MoneyUtils.scale(balanceBefore.subtract(amount));
            db.update("UPDATE wallet SET balance = ?, updated_at = ? WHERE id = ?", newBalance, appliedAt, walletId);
            insertWalletTxnFixed(walletId, "WITHDRAW_FREEZE", amount.negate(), newBalance, "WITHDRAWAL", withdrawNo,
                    "提现申请冻结", appliedAt);
        } else if ("REJECTED".equals(targetStatus)) {
            BigDecimal afterFreeze = MoneyUtils.scale(balanceBefore.subtract(amount));
            db.update("UPDATE wallet SET balance = ?, updated_at = ? WHERE id = ?", afterFreeze, appliedAt, walletId);
            insertWalletTxnFixed(walletId, "WITHDRAW_FREEZE", amount.negate(), afterFreeze, "WITHDRAWAL", withdrawNo,
                    "提现申请冻结", appliedAt);
            insertWalletTxnFixed(walletId, "WITHDRAW_REJECT", amount, balanceBefore, "WITHDRAWAL", withdrawNo,
                    "提现被拒绝退回", reviewedAt);
            db.update("UPDATE wallet SET balance = ?, updated_at = ? WHERE id = ?", balanceBefore, reviewedAt, walletId);
        }
        db.insert("INSERT INTO withdrawal (withdraw_no, merchant_id, amount, bank_name, account_name, account_no, status, reject_reason, "
                        + "reviewed_by, reviewed_at, paid_at, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                withdrawNo, merchantId, amount, bankName, accountName, accountNo, targetStatus, rejectReason,
                reviewerId, reviewedAt, paidAt, appliedAt, paidAt != null ? paidAt : (reviewedAt != null ? reviewedAt : appliedAt));
    }

    private void seedAuditLogs() {
        long admin = accountId("admin");
        long m1 = merchantId("数码优选");
        long m2 = merchantId("服饰小铺");
        long u1 = accountId("13800000001");
        long u2 = accountId("13800000002");
        long u4 = accountId("13800000004");
        List<Object[]> logs = new ArrayList<>();
        logs.add(new Object[]{admin, "平台管理员", m2, "merchant", "approve", "merchant", String.valueOf(m2),
                "{\"shopName\":\"服饰小铺\",\"result\":\"APPROVED\"}", now.minusDays(25)});
        logs.add(new Object[]{u1, "演示用户", m2, "after-sale", "apply", "after_sale", "ASDEMO0001",
                "{\"reason\":\"尺码不合适，申请退货退款\"}", now.minusDays(2).plusHours(2)});
        logs.add(new Object[]{m1, "数码优选店主", m1, "product", "update", "spu", "1",
                "{\"specDef\":\"内存/存储\"}", now.minusDays(18)});
        logs.add(new Object[]{admin, "平台管理员", null, "marketing", "create-platform-coupon", "coupon", "platform",
                "{\"name\":\"平台 满100减15\",\"threshold\":100,\"discount\":15}", now.minusDays(10)});
        logs.add(new Object[]{admin, "平台管理员", null, "marketing", "stop-seckill", "seckill", "stopped",
                "{\"skuCode\":\"BAND9-BLK\"}", now.minusDays(3)});
        logs.add(new Object[]{m1, "数码优选店主", m1, "merchant", "open-status", "merchant", String.valueOf(m1),
                "{\"open\":true}", now.minusDays(15)});
        logs.add(new Object[]{accountId("erp_wh"), "仓库管理员", m1, "shipment", "ship", "trade_order", "ORDDEMO0006",
                "{\"logistics\":\"SF\",\"trackingNo\":\"SFDemo\"}", now.minusDays(1)});
        logs.add(new Object[]{admin, "平台管理员", m1, "withdrawal", "approve", "withdrawal", "WDDEMO0002",
                "{\"amount\":2000.00}", now.minusDays(4)});
        logs.add(new Object[]{admin, "平台管理员", null, "config", "update", "platform_config", "site_name",
                "{\"key\":\"site_name\",\"value\":\"鲸鹿商城\"}", now.minusDays(12)});
        logs.add(new Object[]{u2, "李小明", m1, "after-sale", "apply", "after_sale", "ASDEMO0005",
                "{\"type\":\"RETURN_REFUND\"}", now.minusDays(1).plusHours(2)});
        logs.add(new Object[]{admin, "平台管理员", m1, "settlement", "pay", "settlement", "STDEMO0001",
                "{\"note\":\"结算打款\"}", now.minusDays(5)});
        logs.add(new Object[]{u4, "张伟", m2, "review", "reply", "product_review", "1",
                "{\"rating\":4,\"anonymous\":true}", now.minusDays(4)});
        logs.add(new Object[]{m2, "服饰小铺店主", m2, "marketing", "create-coupon", "coupon", String.valueOf(m2),
                "{\"name\":\"服饰小铺 满100减10\"}", now.minusDays(8)});
        logs.add(new Object[]{admin, "平台管理员", null, "finance", "run-reconciliation", "reconciliation", "latest",
                "{\"status\":\"MATCH\"}", now.minusDays(1).plusHours(3)});
        logs.add(new Object[]{admin, "平台管理员", m1, "merchant", "commission", "merchant", String.valueOf(m1),
                "{\"commissionRate\":0.05}", now.minusDays(20)});
        for (int i = 0; i < 8; i++) {
            logs.add(new Object[]{admin, "平台管理员", null, "audit", "review", "user", String.valueOf(1 + i),
                    "{\"note\":\"演示审计记录 " + (i + 1) + "\"}", now.minusDays(20 - i).minusHours(i + 1)});
        }
        for (Object[] e : logs) {
            db.insert("INSERT INTO audit_log (account_id, actor_name, merchant_id, module, action, target_type, target_id, detail, ip, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, '127.0.0.1', ?)",
                    e[0], e[1], e[2], e[3], e[4], e[5], e[6], e[7], e[8]);
        }
    }

    // ============ 公共辅助 ============

    private long accountId(String loginName) {
        Map<String, Object> row = db.row("SELECT id FROM account WHERE login_name = ?", loginName);
        if (row == null) {
            throw new IllegalStateException("演示账号不存在: " + loginName);
        }
        return ((Number) row.get("id")).longValue();
    }

    private long ensureAccount(String loginName, String phone, String password, String nickname, String adminLevel) {
        Map<String, Object> row = db.row("SELECT id FROM account WHERE login_name = ?", loginName);
        if (row != null) {
            return ((Number) row.get("id")).longValue();
        }
        return db.insert("INSERT INTO account (login_name, phone, password_hash, nickname, admin_level, status) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                loginName, phone, passwordEncoder.encode(password), nickname, adminLevel);
    }

    private long merchantId(String shopName) {
        Map<String, Object> row = db.row("SELECT id FROM merchant WHERE shop_name = ?", shopName);
        if (row == null) {
            throw new IllegalStateException("演示商家不存在: " + shopName);
        }
        return ((Number) row.get("id")).longValue();
    }

    private void ensureMerchantRecord(long ownerAccountId, String shopName, String description, String contactName,
                                      String contactPhone, String status, String rejectReason, OffsetDateTime createdAt) {
        Map<String, Object> existing = db.row("SELECT id FROM merchant WHERE owner_account_id = ?", ownerAccountId);
        long merchantId;
        if (existing != null) {
            merchantId = ((Number) existing.get("id")).longValue();
        } else {
            merchantId = db.insert("INSERT INTO merchant (shop_name, description, contact_name, contact_phone, status, reject_reason, "
                            + "commission_rate, open_status, owner_account_id, created_at, updated_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, 0.0500, 'OPEN', ?, ?, ?)",
                    shopName, description, contactName, contactPhone, status, rejectReason, ownerAccountId, createdAt, createdAt);
        }
        if (db.count("SELECT count(*) FROM merchant_staff WHERE merchant_id = ? AND account_id = ?", merchantId, ownerAccountId) == 0) {
            db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status, created_at, updated_at) "
                    + "VALUES (?, ?, 'MERCHANT', 'OWNER', 'ACTIVE', ?, ?)", merchantId, ownerAccountId, createdAt, createdAt);
        }
    }

    private void ensureStaff(long merchantId, String loginName, String nickname, String dept, String role) {
        long accountId = ensureAccount(loginName, null, STAFF_PASSWORD, nickname, null);
        if (db.count("SELECT count(*) FROM merchant_staff WHERE merchant_id = ? AND account_id = ?", merchantId, accountId) > 0) {
            return;
        }
        db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?)", merchantId, accountId, dept, role, now.minusDays(15), now.minusDays(15));
    }

    private long walletOf(String ownerType, long ownerId) {
        Map<String, Object> row = db.row("SELECT id FROM wallet WHERE owner_type = ? AND owner_id = ?", ownerType, ownerId);
        if (row != null) {
            return ((Number) row.get("id")).longValue();
        }
        return db.insert("INSERT INTO wallet (owner_type, owner_id, balance, frozen) VALUES (?, ?, 0, 0)", ownerType, ownerId);
    }

    private void applyWalletTxn(long walletId, String type, BigDecimal signedAmount, String refType, String refId,
                                String remark, OffsetDateTime at) {
        Map<String, Object> wallet = db.row("SELECT balance FROM wallet WHERE id = ? FOR UPDATE", walletId);
        BigDecimal before = MoneyUtils.nz((BigDecimal) wallet.get("balance"));
        BigDecimal after = MoneyUtils.scale(before.add(signedAmount));
        if (after.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalStateException("演示钱包余额不足: wallet=" + walletId + ", before=" + before + ", delta=" + signedAmount);
        }
        db.update("UPDATE wallet SET balance = ?, updated_at = ? WHERE id = ?", after, at, walletId);
        db.insert("INSERT INTO wallet_transaction (txn_no, wallet_id, type, amount, balance_after, ref_type, ref_id, remark, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                nextTxnNo(), walletId, type, MoneyUtils.scale(signedAmount), after, refType, refId, remark, at);
    }

    private void insertWalletTxnFixed(long walletId, String type, BigDecimal signedAmount, BigDecimal balanceAfter,
                                      String refType, String refId, String remark, OffsetDateTime at) {
        db.insert("INSERT INTO wallet_transaction (txn_no, wallet_id, type, amount, balance_after, ref_type, ref_id, remark, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                nextTxnNo(), walletId, type, MoneyUtils.scale(signedAmount), MoneyUtils.scale(balanceAfter), refType, refId, remark, at);
    }

    private long defaultWarehouseId(long merchantId) {
        Map<String, Object> row = db.row("SELECT id FROM warehouse WHERE merchant_id = ? AND is_default = true LIMIT 1", merchantId);
        if (row == null) {
            throw new IllegalStateException("商家缺少默认仓: " + merchantId);
        }
        return ((Number) row.get("id")).longValue();
    }

    private SkuInfo sku(String skuCode) {
        Map<String, Object> row = db.row(
                "SELECT k.id, k.spu_id, k.merchant_id, k.name AS sku_name, k.image_url, k.specs::text AS specs_text, k.price, s.name AS spu_name "
                        + "FROM sku k JOIN spu s ON s.id = k.spu_id WHERE k.sku_code = ?", skuCode);
        if (row == null) {
            throw new IllegalStateException("演示 SKU 不存在: " + skuCode);
        }
        String specsText = row.get("specsText") == null ? "{}" : String.valueOf(row.get("specsText"));
        return new SkuInfo(((Number) row.get("id")).longValue(), ((Number) row.get("spuId")).longValue(),
                ((Number) row.get("merchantId")).longValue(), String.valueOf(row.get("spuName")),
                String.valueOf(row.get("skuName")), specsText, (String) row.get("imageUrl"),
                MoneyUtils.scale((BigDecimal) row.get("price")));
    }

    private LocalDate toLocalDate(Object value) {
        if (value instanceof LocalDate d) {
            return d;
        }
        if (value instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        return LocalDate.parse(String.valueOf(value).substring(0, 10));
    }

    private String nextOrderNo() {
        return String.format("ORDDEMO%04d", ++orderSeq);
    }

    private String nextPaymentNo() {
        return String.format("PAYDEMO%04d", ++paymentSeq);
    }

    private String nextRefundNo() {
        return String.format("RFDDEMO%04d", ++refundSeq);
    }

    private String nextAfterSaleNo() {
        return String.format("ASDEMO%04d", ++afterSaleSeq);
    }

    private String nextMovementNo() {
        return String.format("SMDEMO%06d", ++movementSeq);
    }

    private String nextTxnNo() {
        return String.format("WTDEMO%06d", ++txnSeq);
    }

    private String nextSettlementNo() {
        return String.format("STDEMO%04d", ++settlementSeq);
    }

    private String nextWithdrawalNo() {
        return String.format("WDDEMO%04d", ++withdrawalSeq);
    }

    private String nextPurchaseNo() {
        return String.format("PODEMO%04d", ++purchaseSeq);
    }

    private String nextStocktakeNo() {
        return String.format("STKDEMO%04d", ++stocktakeSeq);
    }

    private String nextRechargeNo() {
        return String.format("RCDEMO%04d", ++rechargeSeq);
    }
}
