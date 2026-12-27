package com.shopplatform.auth;

import com.shopplatform.common.Db;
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
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 演示数据：app.demo-seed=true 时幂等创建（按登录名/店铺名/商品名逐项补齐，已有演示数据时只补缺失项）。
 */
@Component
@Order(2)
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final String DEMO_IMAGE = "/demo/";
    private static final String DEMO_DESC_SUFFIX = "。正品保障，支持 7 天无理由退换（演示商品）。";

    private final Db db;
    private final PasswordEncoder passwordEncoder;
    private final boolean demoSeed;

    public DemoDataSeeder(Db db, PasswordEncoder passwordEncoder,
                          @Value("${app.demo-seed:false}") boolean demoSeed) {
        this.db = db;
        this.passwordEncoder = passwordEncoder;
        this.demoSeed = demoSeed;
    }

    private record SkuSeed(String code, String name, Map<String, Object> specs, String price) {
    }

    private record ProductSeed(String slug, String name, String subtitle, List<SkuSeed> skus) {
    }

    private record ProductIds(long spuId, long firstSkuId) {
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!demoSeed) {
            return;
        }
        long userId = ensureAccount("13800000001", "13800000001", "User@123456", "演示用户", null);
        long userWalletId = ensureWallet("USER", userId, "500.00");
        ensureWalletTxn("WTINITUSERDEMO", userWalletId, "RECHARGE", "500.00", "500.00", "演示数据初始余额");

        long m1 = ensureMerchant("数码优选", "merchant1", "Merchant@123456", "数码优选店主");
        long w1 = ensureWarehouse(m1, "主仓", "MAIN");
        long m2 = ensureMerchant("服饰小铺", "merchant2", "Merchant@123456", "服饰小铺店主");
        long w2 = ensureWarehouse(m2, "主仓", "MAIN");
        long m3 = ensureMerchant("居家生活馆", "merchant3", "Merchant@123456", "居家生活馆店主");
        long w3 = ensureWarehouse(m3, "主仓", "MAIN");
        ensureWallet("MERCHANT", m1, "0");
        ensureWallet("MERCHANT", m2, "0");
        ensureWallet("MERCHANT", m3, "0");

        ensureStaff(m1, "erp_wh", "仓库管理员", "ERP", "WAREHOUSE");
        ensureStaff(m1, "erp_buy", "采购员", "ERP", "PURCHASER");
        ensureStaff(m1, "erp_fin", "财务专员", "ERP", "FINANCE");
        ensureStaff(m1, "mer_ops", "运营专员", "MERCHANT", "OPERATOR");
        ensureStaff(m3, "erp_wh3", "居家仓管", "ERP", "WAREHOUSE");

        long cDigital = ensureCategory(null, "手机数码", 1, 1);
        long cPhone = ensureCategory(cDigital, "手机", 2, 1);
        long cEar = ensureCategory(cDigital, "耳机", 2, 2);
        long cWearable = ensureCategory(cDigital, "智能穿戴", 2, 3);
        long cTablet = ensureCategory(cDigital, "平板电脑", 2, 4);
        long cAccessory = ensureCategory(cDigital, "数码配件", 2, 5);
        long cCloth = ensureCategory(null, "服饰鞋包", 1, 2);
        long cMen = ensureCategory(cCloth, "男装", 2, 1);
        long cWomen = ensureCategory(cCloth, "女装", 2, 2);
        long cShoes = ensureCategory(cCloth, "鞋靴", 2, 3);
        long cBag = ensureCategory(cCloth, "箱包", 2, 4);
        long cFood = ensureCategory(null, "食品生鲜", 1, 3);
        long cSnack = ensureCategory(cFood, "零食", 2, 1);
        long cDrink = ensureCategory(cFood, "饮品", 2, 2);
        long cHome = ensureCategory(null, "家用电器", 1, 4);
        long cKitchen = ensureCategory(cHome, "厨房电器", 2, 1);
        long cLiving = ensureCategory(cHome, "生活电器", 2, 2);

        ProductIds mate70 = upsertProduct(m1, w1, cPhone, new ProductSeed("phone-mate70", "华为 Mate 70 手机", "旗舰影像 · 鸿蒙系统", List.of(
                new SkuSeed("MATE70-12-256", "12GB+256GB", Map.of("内存", "12GB", "存储", "256GB"), "4999.00"),
                new SkuSeed("MATE70-16-512", "16GB+512GB", Map.of("内存", "16GB", "存储", "512GB"), "5999.00"))));
        upsertProduct(m1, w1, cPhone, new ProductSeed("phone-xiaomi15", "小米 15 Pro 手机", "徕卡光学 · 骁龙旗舰", List.of(
                new SkuSeed("MI15PRO-12-256", "12GB+256GB", Map.of("内存", "12GB", "存储", "256GB"), "5299.00"),
                new SkuSeed("MI15PRO-16-512", "16GB+512GB", Map.of("内存", "16GB", "存储", "512GB"), "5999.00"))));
        ProductIds ear = upsertProduct(m1, w1, cEar, new ProductSeed("earbuds-xiaomi", "小米无线蓝牙耳机 Pro", "主动降噪 · 长续航", List.of(
                new SkuSeed("XMEAR-PRO-BLK", "曜石黑", Map.of("颜色", "曜石黑"), "299.00"))));
        upsertProduct(m1, w1, cEar, new ProductSeed("headphones-sony", "索尼降噪耳机 WH-1000XM5", "头戴式旗舰降噪", List.of(
                new SkuSeed("SONY-XM5-BLK", "黑色", Map.of("颜色", "黑色"), "2399.00"))));
        upsertProduct(m1, w1, cEar, new ProductSeed("earbuds-edifier", "漫步者蓝牙耳机", "半入耳 · 低延迟", List.of(
                new SkuSeed("EDF-X2-WHT", "云雾白", Map.of("颜色", "云雾白"), "159.00"))));
        upsertProduct(m1, w1, cWearable, new ProductSeed("watch-gt5", "华为 WATCH GT5", "运动健康 · 两周长续航", List.of(
                new SkuSeed("GT5-46-BLK", "46mm 黑色", Map.of("尺寸", "46mm", "颜色", "黑色"), "1488.00"))));
        upsertProduct(m1, w1, cWearable, new ProductSeed("band-9", "小米手环 9", "全天心率 · 睡眠监测", List.of(
                new SkuSeed("BAND9-BLK", "曜石黑", Map.of("颜色", "曜石黑"), "249.00"))));
        upsertProduct(m1, w1, cTablet, new ProductSeed("tablet-matepad", "华为 MatePad 11.5 平板", "2.2K 护眼屏 · 学习办公", List.of(
                new SkuSeed("MATEPAD-8-256", "8GB+256GB", Map.of("内存", "8GB", "存储", "256GB"), "2299.00"))));
        upsertProduct(m1, w1, cAccessory, new ProductSeed("speaker", "便携蓝牙音箱", "360° 环绕 · IPX7 防水", List.of(
                new SkuSeed("SPK-PORT-BLU", "海岛蓝", Map.of("颜色", "海岛蓝"), "199.00"))));
        upsertProduct(m1, w1, cAccessory, new ProductSeed("powerbank", "20000mAh 移动电源", "22.5W 快充 · 双向输出", List.of(
                new SkuSeed("PB-20000-WHT", "极地白", Map.of("颜色", "极地白"), "129.00"))));

        upsertProduct(m2, w2, cMen, new ProductSeed("tshirt", "纯棉圆领 T 恤", "舒适透气 · 多色可选", List.of(
                new SkuSeed("TEE-WHT-L", "白色/L", Map.of("颜色", "白色", "尺码", "L"), "79.00"),
                new SkuSeed("TEE-BLK-XL", "黑色/XL", Map.of("颜色", "黑色", "尺码", "XL"), "79.00"))));
        upsertProduct(m2, w2, cMen, new ProductSeed("jeans", "休闲直筒牛仔裤", "弹力水洗 · 显瘦百搭", List.of(
                new SkuSeed("JEANS-BLU-32", "牛仔蓝/32", Map.of("颜色", "牛仔蓝", "尺码", "32"), "169.00"))));
        ProductIds dress = upsertProduct(m2, w2, cWomen, new ProductSeed("dress", "雪纺连衣裙", "夏季新款 · 显瘦", List.of(
                new SkuSeed("DRESS-PNK-M", "粉色/M", Map.of("颜色", "粉色", "尺码", "M"), "199.00"))));
        upsertProduct(m2, w2, cWomen, new ProductSeed("cardigan", "针织开衫", "柔软亲肤 · 通勤百搭", List.of(
                new SkuSeed("CARD-GRY-M", "燕麦灰/M", Map.of("颜色", "燕麦灰", "尺码", "M"), "159.00"))));
        upsertProduct(m2, w2, cShoes, new ProductSeed("sneakers", "轻便跑步鞋", "缓震回弹 · 透气网面", List.of(
                new SkuSeed("SHOES-RUN-42", "冰川白/42", Map.of("颜色", "冰川白", "尺码", "42"), "259.00"))));
        upsertProduct(m2, w2, cBag, new ProductSeed("backpack", "通勤双肩包", "大容量 · 防泼水面料", List.of(
                new SkuSeed("BAG-BLK", "曜石黑", Map.of("颜色", "曜石黑"), "189.00"))));
        upsertProduct(m2, w2, cSnack, new ProductSeed("nuts", "三只松鼠坚果礼包", "每日坚果 · 混合装", List.of(
                new SkuSeed("NUTS-GIFT-500", "500g 礼包", Map.of("规格", "500g"), "89.00"))));
        upsertProduct(m2, w2, cSnack, new ProductSeed("mango", "芒果干", "鲜果切片 · 酸甜不腻", List.of(
                new SkuSeed("MANGO-200", "200g 袋装", Map.of("规格", "200g"), "29.90"))));
        upsertProduct(m2, w2, cDrink, new ProductSeed("coffee", "冷萃咖啡液", "0 糖 0 脂 · 即溶美式", List.of(
                new SkuSeed("COFFEE-10", "10 支装", Map.of("规格", "10 支"), "49.00"))));
        upsertProduct(m2, w2, cDrink, new ProductSeed("soda", "无糖气泡水", "白桃味 · 整箱 12 罐", List.of(
                new SkuSeed("SODA-PEACH-12", "白桃味 12 罐", Map.of("口味", "白桃", "规格", "12 罐"), "36.00"))));

        upsertProduct(m3, w3, cKitchen, new ProductSeed("ricecooker", "智能电饭煲", "4L 容量 · 24 小时预约", List.of(
                new SkuSeed("RICE-4L-WHT", "4L 象牙白", Map.of("容量", "4L", "颜色", "象牙白"), "299.00"))));
        ProductIds airfryer = upsertProduct(m3, w3, cKitchen, new ProductSeed("airfryer", "空气炸锅", "无油低脂 · 可视窗", List.of(
                new SkuSeed("FRY-5L-BLK", "5L 曜石黑", Map.of("容量", "5L", "颜色", "曜石黑"), "399.00"))));
        upsertProduct(m3, w3, cKitchen, new ProductSeed("kettle", "电热水壶", "1.7L 大容量 · 双层防烫", List.of(
                new SkuSeed("KETTLE-17-SLV", "1.7L 银色", Map.of("容量", "1.7L", "颜色", "银色"), "99.00"))));
        upsertProduct(m3, w3, cLiving, new ProductSeed("purifier", "空气净化器", "除醛除菌 · 静音睡眠", List.of(
                new SkuSeed("PURIFY-WHT", "白色标准版", Map.of("颜色", "白色"), "899.00"))));
        upsertProduct(m3, w3, cLiving, new ProductSeed("humidifier", "香薰加湿器", "静音细雾 · 七彩夜灯", List.of(
                new SkuSeed("HUMID-WHT", "白色", Map.of("颜色", "白色"), "139.00"))));
        upsertProduct(m3, w3, cLiving, new ProductSeed("lamp", "护眼台灯", "国 AA 级照度 · 无频闪", List.of(
                new SkuSeed("LAMP-WHT", "白色", Map.of("颜色", "白色"), "129.00"))));

        OffsetDateTime now = OffsetDateTime.now();
        ensurePromotion(m1, "满100减10", "100.00", "10.00", now);
        ensurePromotion(m2, "满200减20", "200.00", "20.00", now);
        ensurePromotion(m3, "满300减30", "300.00", "30.00", now);
        ensureCoupon(m1, "数码优选 满50减5", "50.00", "5.00", 100, 2, now);
        ensureCoupon(null, "平台 满30减3", "30.00", "3.00", 100, 1, now);
        ensureCoupon(m2, "服饰小铺 满200减20", "200.00", "20.00", 100, 2, now);
        ensureCoupon(m3, "居家生活馆 满300减30", "300.00", "30.00", 100, 2, now);

        ensureSeckill(m1, ear.firstSkuId(), "9.90", 5, 1, now);
        ensureSeckill(m2, dress.firstSkuId(), "99.00", 20, 2, now);
        ensureSeckill(m3, airfryer.firstSkuId(), "199.00", 15, 1, now);

        log.info("演示数据已就绪：演示用户 13800000001/User@123456，商家 merchant1/merchant2/merchant3，员工 erp_wh/erp_buy/erp_fin/mer_ops/erp_wh3，商品 {} 个",
                db.count("SELECT count(*) FROM spu WHERE main_image LIKE '/demo/%'"));
    }

    private long ensureAccount(String loginName, String phone, String password, String nickname, String adminLevel) {
        Map<String, Object> row = db.row("SELECT id FROM account WHERE login_name = ?", loginName);
        if (row != null) {
            return ((Number) row.get("id")).longValue();
        }
        return db.insert("INSERT INTO account (login_name, phone, password_hash, nickname, admin_level, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                loginName, phone, passwordEncoder.encode(password), nickname, adminLevel);
    }

    private long ensureWallet(String ownerType, long ownerId, String balance) {
        Map<String, Object> row = db.row("SELECT id FROM wallet WHERE owner_type = ? AND owner_id = ?", ownerType, ownerId);
        if (row != null) {
            return ((Number) row.get("id")).longValue();
        }
        return db.insert("INSERT INTO wallet (owner_type, owner_id, balance, frozen) VALUES (?, ?, ?, 0)",
                ownerType, ownerId, new BigDecimal(balance));
    }

    private void ensureWalletTxn(String txnNo, long walletId, String type, String amount, String balanceAfter, String remark) {
        if (db.count("SELECT count(*) FROM wallet_transaction WHERE txn_no = ?", txnNo) > 0) {
            return;
        }
        db.insert("INSERT INTO wallet_transaction (txn_no, wallet_id, type, amount, balance_after, ref_type, remark) "
                + "VALUES (?, ?, ?, ?, ?, 'INIT', ?)", txnNo, walletId, type, new BigDecimal(amount), new BigDecimal(balanceAfter), remark);
    }

    private long ensureMerchant(String shopName, String loginName, String password, String nickname) {
        long accountId = ensureAccount(loginName, null, password, nickname, null);
        Map<String, Object> existing = db.row("SELECT id FROM merchant WHERE owner_account_id = ?", accountId);
        long merchantId;
        if (existing != null) {
            merchantId = ((Number) existing.get("id")).longValue();
        } else {
            merchantId = db.insert("INSERT INTO merchant (shop_name, description, contact_name, contact_phone, status, commission_rate, open_status, owner_account_id) "
                            + "VALUES (?, ?, ?, '13800000000', 'APPROVED', 0.0500, 'OPEN', ?)",
                    shopName, shopName + "官方店铺", nickname, accountId);
        }
        if (db.count("SELECT count(*) FROM merchant_staff WHERE merchant_id = ? AND account_id = ?", merchantId, accountId) == 0) {
            db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status) VALUES (?, ?, 'MERCHANT', 'OWNER', 'ACTIVE')",
                    merchantId, accountId);
        }
        return merchantId;
    }

    private long ensureWarehouse(long merchantId, String name, String code) {
        Map<String, Object> row = db.row("SELECT id FROM warehouse WHERE merchant_id = ? AND code = ?", merchantId, code);
        if (row != null) {
            return ((Number) row.get("id")).longValue();
        }
        return db.insert("INSERT INTO warehouse (merchant_id, name, code, address, contact, phone, is_default, status) "
                        + "VALUES (?, ?, ?, '默认仓库地址', '仓管', '13800000000', true, 'ENABLE')",
                merchantId, name, code);
    }

    private void ensureStaff(long merchantId, String loginName, String nickname, String dept, String role) {
        long accountId = ensureAccount(loginName, null, "Staff@123456", nickname, null);
        if (db.count("SELECT count(*) FROM merchant_staff WHERE merchant_id = ? AND account_id = ?", merchantId, accountId) > 0) {
            return;
        }
        db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                merchantId, accountId, dept, role);
    }

    private long ensureCategory(Long parentId, String name, int level, int sort) {
        Map<String, Object> row = parentId == null
                ? db.row("SELECT id FROM category WHERE name = ? AND parent_id IS NULL", name)
                : db.row("SELECT id FROM category WHERE name = ? AND parent_id = ?", name, parentId);
        if (row != null) {
            return ((Number) row.get("id")).longValue();
        }
        return db.insert("INSERT INTO category (parent_id, name, level, sort, status) VALUES (?, ?, ?, ?, 'ENABLE')",
                parentId, name, level, sort);
    }

    private ProductIds upsertProduct(long merchantId, long warehouseId, long categoryId, ProductSeed seed) {
        String image = DEMO_IMAGE + seed.slug() + ".svg";
        String imagesJson = "[\"" + image + "\"]";
        String description = seed.name() + "｜" + seed.subtitle() + DEMO_DESC_SUFFIX;
        Map<String, Object> existing = db.row("SELECT id FROM spu WHERE merchant_id = ? AND name = ?", merchantId, seed.name());
        if (existing != null) {
            long spuId = ((Number) existing.get("id")).longValue();
            db.update("UPDATE spu SET category_id = ?, main_image = ?, images = ?::jsonb, "
                            + "description = CASE WHEN description IS NULL OR description = '' THEN ? ELSE description END WHERE id = ?",
                    categoryId, image, imagesJson, description, spuId);
            db.update("UPDATE sku SET image_url = COALESCE(image_url, ?) WHERE spu_id = ?", image, spuId);
            long skuId = ((Number) db.row("SELECT min(id) AS id FROM sku WHERE spu_id = ?", spuId).get("id")).longValue();
            return new ProductIds(spuId, skuId);
        }
        BigDecimal min = null;
        BigDecimal max = null;
        for (SkuSeed s : seed.skus()) {
            BigDecimal p = new BigDecimal(s.price());
            if (min == null || p.compareTo(min) < 0) {
                min = p;
            }
            if (max == null || p.compareTo(max) > 0) {
                max = p;
            }
        }
        long spuId = db.insert("INSERT INTO spu (merchant_id, category_id, name, subtitle, main_image, images, description, attrs, spec_def, status, sales_count, min_price, max_price) "
                        + "VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, '{}'::jsonb, '[]'::jsonb, 'ON_SALE', 0, ?, ?)",
                merchantId, categoryId, seed.name(), seed.subtitle(), image, imagesJson, description, min, max);
        long firstSkuId = 0;
        for (SkuSeed s : seed.skus()) {
            long skuId = db.insert("INSERT INTO sku (spu_id, merchant_id, sku_code, name, specs, price, status, image_url, warn_stock) "
                            + "VALUES (?, ?, ?, ?, ?::jsonb, ?, 'ENABLE', ?, 10)",
                    spuId, merchantId, s.code(), s.name(), toJson(s.specs()), new BigDecimal(s.price()), image);
            db.insert("INSERT INTO inventory (warehouse_id, merchant_id, sku_id, stock, locked_stock, bin_code) VALUES (?, ?, ?, 100, 0, 'A-01')",
                    warehouseId, merchantId, skuId);
            db.insert("INSERT INTO stock_movement (movement_no, merchant_id, warehouse_id, sku_id, type, quantity, before_stock, after_stock, ref_type, remark) "
                            + "VALUES (?, ?, ?, ?, 'OTHER_IN', 100, 0, 100, 'INIT', '演示数据初始库存')",
                    "SMINIT" + spuId + "_" + skuId, merchantId, warehouseId, skuId);
            if (firstSkuId == 0) {
                firstSkuId = skuId;
            }
        }
        return new ProductIds(spuId, firstSkuId);
    }

    private void ensurePromotion(long merchantId, String name, String threshold, String reduce, OffsetDateTime now) {
        if (db.count("SELECT count(*) FROM promotion WHERE merchant_id = ? AND name = ?", merchantId, name) > 0) {
            return;
        }
        db.insert("INSERT INTO promotion (merchant_id, name, threshold_amount, reduce_amount, start_time, end_time, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE')",
                merchantId, name, new BigDecimal(threshold), new BigDecimal(reduce), now.minusDays(1), now.plusDays(30));
    }

    private void ensureCoupon(Long merchantId, String name, String threshold, String discount, int totalCount, int perUserLimit, OffsetDateTime now) {
        if (db.count("SELECT count(*) FROM coupon WHERE name = ? AND merchant_id IS NOT DISTINCT FROM ?", name, merchantId) > 0) {
            return;
        }
        db.insert("INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, total_count, per_user_limit, start_time, end_time, status) "
                        + "VALUES (?, ?, 'FIXED', ?, ?, ?, ?, ?, ?, 'ACTIVE')",
                merchantId, name, new BigDecimal(threshold), new BigDecimal(discount), totalCount, perUserLimit, now.minusDays(1), now.plusDays(30));
    }

    private void ensureSeckill(long merchantId, long skuId, String seckillPrice, int stock, int perUserLimit, OffsetDateTime now) {
        if (db.count("SELECT count(*) FROM seckill_activity WHERE sku_id = ? AND status IN ('PENDING','APPROVED')", skuId) > 0) {
            return;
        }
        long spuId = ((Number) db.row("SELECT spu_id AS spu_id FROM sku WHERE id = ?", skuId).get("spuId")).longValue();
        db.insert("INSERT INTO seckill_activity (merchant_id, spu_id, sku_id, seckill_price, seckill_stock, per_user_limit, start_time, end_time, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'APPROVED')",
                merchantId, spuId, skuId, new BigDecimal(seckillPrice), stock, perUserLimit, now.minusHours(1), now.plusDays(7));
    }

    private static String toJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(e.getKey()).append("\":\"").append(e.getValue()).append('"');
        }
        return sb.append('}').toString();
    }
}
