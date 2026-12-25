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
 * 演示数据：app.demo-seed=true 时幂等创建（已存在演示用户则跳过）。
 */
@Component
@Order(2)
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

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

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!demoSeed) {
            return;
        }
        if (db.count("SELECT count(*) FROM account WHERE login_name = '13800000001'") > 0) {
            return;
        }
        long userId = createAccount("13800000001", "13800000001", "User@123456", "演示用户", null);
        createWallet("USER", userId, "500.00");
        long userWalletId = ((Number) db.row("SELECT id FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", userId).get("id")).longValue();
        db.insert("INSERT INTO wallet_transaction (txn_no, wallet_id, type, amount, balance_after, ref_type, remark) "
                + "VALUES ('WTINITUSERDEMO', ?, 'RECHARGE', 500.00, 500.00, 'INIT', '演示数据初始余额')", userWalletId);

        long m1 = createMerchant("数码优选", "merchant1", "Merchant@123456", "数码优选店主");
        long w1 = createWarehouse(m1, "主仓", "MAIN");
        long m2 = createMerchant("服饰小铺", "merchant2", "Merchant@123456", "服饰小铺店主");
        long w2 = createWarehouse(m2, "主仓", "MAIN");
        createWallet("MERCHANT", m1, "0");
        createWallet("MERCHANT", m2, "0");

        createStaff(m1, "erp_wh", "仓库管理员", "ERP", "WAREHOUSE");
        createStaff(m1, "erp_buy", "采购员", "ERP", "PURCHASER");
        createStaff(m1, "erp_fin", "财务专员", "ERP", "FINANCE");
        createStaff(m1, "mer_ops", "运营专员", "MERCHANT", "OPERATOR");

        long cDigital = category(null, "手机数码", 1, 1);
        long cPhone = category(cDigital, "手机", 2, 1);
        long cEar = category(cDigital, "耳机", 2, 2);
        long cCloth = category(null, "服饰鞋包", 1, 2);
        long cMen = category(cCloth, "男装", 2, 1);
        long cWomen = category(cCloth, "女装", 2, 2);
        long cFood = category(null, "食品生鲜", 1, 3);
        long cSnack = category(cFood, "零食", 2, 1);

        createProduct(m1, w1, cPhone, "华为 Mate 70 手机", "旗舰影像 · 鸿蒙系统", List.of(
                new SkuSeed("MATE70-12-256", "12GB+256GB", Map.of("内存", "12GB", "存储", "256GB"), "4999.00"),
                new SkuSeed("MATE70-16-512", "16GB+512GB", Map.of("内存", "16GB", "存储", "512GB"), "5999.00")));
        long earSkuId = createProduct(m1, w1, cEar, "小米无线蓝牙耳机 Pro", "主动降噪 · 长续航", List.of(
                new SkuSeed("XMEAR-PRO-BLK", "曜石黑", Map.of("颜色", "曜石黑"), "299.00")));
        createProduct(m1, w1, cEar, "索尼降噪耳机 WH-1000XM5", "头戴式旗舰降噪", List.of(
                new SkuSeed("SONY-XM5-BLK", "黑色", Map.of("颜色", "黑色"), "2399.00")));
        createProduct(m2, w2, cMen, "纯棉圆领 T 恤", "舒适透气 · 多色可选", List.of(
                new SkuSeed("TEE-WHT-L", "白色/L", Map.of("颜色", "白色", "尺码", "L"), "79.00"),
                new SkuSeed("TEE-BLK-XL", "黑色/XL", Map.of("颜色", "黑色", "尺码", "XL"), "79.00")));
        createProduct(m2, w2, cWomen, "雪纺连衣裙", "夏季新款 · 显瘦", List.of(
                new SkuSeed("DRESS-PNK-M", "粉色/M", Map.of("颜色", "粉色", "尺码", "M"), "199.00")));
        createProduct(m2, w2, cSnack, "三只松鼠坚果礼包", "每日坚果 · 混合装", List.of(
                new SkuSeed("NUTS-GIFT-500", "500g 礼包", Map.of("规格", "500g"), "89.00")));

        OffsetDateTime now = OffsetDateTime.now();
        db.insert("INSERT INTO promotion (merchant_id, name, threshold_amount, reduce_amount, start_time, end_time, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE')",
                m1, "满100减10", new BigDecimal("100.00"), new BigDecimal("10.00"),
                now.minusDays(1), now.plusDays(30));
        db.insert("INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, total_count, per_user_limit, start_time, end_time, status) "
                        + "VALUES (?, ?, 'FIXED', ?, ?, ?, ?, ?, ?, 'ACTIVE')",
                m1, "数码优选 满50减5", new BigDecimal("50.00"), new BigDecimal("5.00"),
                100, 2, now.minusDays(1), now.plusDays(30));
        db.insert("INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, total_count, per_user_limit, start_time, end_time, status) "
                        + "VALUES (NULL, ?, 'FIXED', ?, ?, ?, ?, ?, ?, 'ACTIVE')",
                "平台 满30减3", new BigDecimal("30.00"), new BigDecimal("3.00"),
                100, 1, now.minusDays(1), now.plusDays(30));
        long seckillSpu = db.count("SELECT spu_id FROM sku WHERE id = ?", earSkuId);
        db.insert("INSERT INTO seckill_activity (merchant_id, spu_id, sku_id, seckill_price, seckill_stock, per_user_limit, start_time, end_time, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'APPROVED')",
                m1, seckillSpu, earSkuId, new BigDecimal("9.90"), 5, 1, now.minusHours(1), now.plusDays(7));
        log.info("演示数据已创建：用户 13800000001/User@123456，商家 merchant1、merchant2，员工 erp_wh/erp_buy/erp_fin/mer_ops");
    }

    private long createAccount(String loginName, String phone, String password, String nickname, String adminLevel) {
        return db.insert("INSERT INTO account (login_name, phone, password_hash, nickname, admin_level, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                loginName, phone, passwordEncoder.encode(password), nickname, adminLevel);
    }

    private void createWallet(String ownerType, long ownerId, String balance) {
        db.insert("INSERT INTO wallet (owner_type, owner_id, balance, frozen) VALUES (?, ?, ?, 0)",
                ownerType, ownerId, new BigDecimal(balance));
    }

    private long createMerchant(String shopName, String loginName, String password, String nickname) {
        long accountId = createAccount(loginName, null, password, nickname, null);
        long merchantId = db.insert("INSERT INTO merchant (shop_name, description, contact_name, contact_phone, status, commission_rate, open_status, owner_account_id) "
                        + "VALUES (?, ?, ?, '13800000000', 'APPROVED', 0.0500, 'OPEN', ?)",
                shopName, shopName + "官方店铺", nickname, accountId);
        db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status) VALUES (?, ?, 'MERCHANT', 'OWNER', 'ACTIVE')",
                merchantId, accountId);
        return merchantId;
    }

    private long createWarehouse(long merchantId, String name, String code) {
        return db.insert("INSERT INTO warehouse (merchant_id, name, code, address, contact, phone, is_default, status) "
                        + "VALUES (?, ?, ?, '默认仓库地址', '仓管', '13800000000', true, 'ENABLE')",
                merchantId, name, code);
    }

    private void createStaff(long merchantId, String loginName, String nickname, String dept, String role) {
        long accountId = createAccount(loginName, null, "Staff@123456", nickname, null);
        db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                merchantId, accountId, dept, role);
    }

    private long category(Long parentId, String name, int level, int sort) {
        return db.insert("INSERT INTO category (parent_id, name, level, sort, status) VALUES (?, ?, ?, ?, 'ENABLE')",
                parentId, name, level, sort);
    }

    private long createProduct(long merchantId, long warehouseId, long categoryId, String name, String subtitle, List<SkuSeed> skus) {
        BigDecimal min = null;
        BigDecimal max = null;
        for (SkuSeed s : skus) {
            BigDecimal p = new BigDecimal(s.price());
            if (min == null || p.compareTo(min) < 0) {
                min = p;
            }
            if (max == null || p.compareTo(max) > 0) {
                max = p;
            }
        }
        long spuId = db.insert("INSERT INTO spu (merchant_id, category_id, name, subtitle, main_image, images, description, attrs, spec_def, status, sales_count, min_price, max_price) "
                        + "VALUES (?, ?, ?, ?, NULL, '[]'::jsonb, ?, '{}'::jsonb, '[]'::jsonb, 'ON_SALE', 0, ?, ?)",
                merchantId, categoryId, name, subtitle, name + " 商品详情", min, max);
        long firstSkuId = 0;
        for (SkuSeed s : skus) {
            long skuId = db.insert("INSERT INTO sku (spu_id, merchant_id, sku_code, name, specs, price, status, warn_stock) "
                            + "VALUES (?, ?, ?, ?, ?::jsonb, ?, 'ENABLE', 10)",
                    spuId, merchantId, s.code(), s.name(), toJson(s.specs()), new BigDecimal(s.price()));
            db.insert("INSERT INTO inventory (warehouse_id, merchant_id, sku_id, stock, locked_stock, bin_code) VALUES (?, ?, ?, 100, 0, 'A-01')",
                    warehouseId, merchantId, skuId);
            db.insert("INSERT INTO stock_movement (movement_no, merchant_id, warehouse_id, sku_id, type, quantity, before_stock, after_stock, ref_type, remark) "
                            + "VALUES (?, ?, ?, ?, 'OTHER_IN', 100, 0, 100, 'INIT', '演示数据初始库存')",
                    "SMINIT" + spuId + "_" + skuId, merchantId, warehouseId, skuId);
            if (firstSkuId == 0) {
                firstSkuId = skuId;
            }
        }
        return firstSkuId;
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
