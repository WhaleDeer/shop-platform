package com.shopplatform.trade;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopplatform.common.BizException;
import com.shopplatform.config.ConfigService;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.MoneyUtils;
import com.shopplatform.common.OrderNoGenerator;
import com.shopplatform.common.PageResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class OrderService {

    private final Db db;
    private final OrderNoGenerator noGen;
    private final ConfigService config;
    private final ObjectMapper objectMapper;

    public OrderService(Db db, OrderNoGenerator noGen, ConfigService config, ObjectMapper objectMapper) {
        this.db = db;
        this.noGen = noGen;
        this.config = config;
        this.objectMapper = objectMapper;
    }

    public record OrderItemReq(@NotNull Long skuId, @NotNull @Min(1) Integer quantity) {
    }

    public record CouponItemReq(@NotNull Long merchantId, @NotNull Long userCouponId) {
    }

    public record CreateOrderReq(@NotNull @Valid List<OrderItemReq> items, @NotNull Long addressId,
                                 @Valid List<CouponItemReq> coupons, String userRemark) {
    }

    public record SeckillOrderReq(@NotNull Long activityId, @NotNull @Min(1) Integer quantity, @NotNull Long addressId) {
    }

    private record Line(long skuId, long spuId, String spuName, String skuName, Object specs, String skuImage,
                        BigDecimal unitPrice, int quantity, BigDecimal itemAmount, Map<String, Object> sku) {
    }

    // ============ 校验工具 ============

    private Map<String, Object> loadSaleableSku(long skuId) {
        Map<String, Object> sku = db.row(
                "SELECT k.id AS sku_id, k.spu_id, k.name AS sku_name, k.specs, k.price, k.status AS sku_status, k.image_url, k.merchant_id, "
                        + "s.name AS spu_name, s.status AS spu_status, m.shop_name, m.status AS merchant_status, m.open_status, "
                        + "c.status AS category_status, pc.status AS parent_category_status "
                        + "FROM sku k JOIN spu s ON s.id = k.spu_id JOIN category c ON c.id = s.category_id "
                        + "LEFT JOIN category pc ON pc.id = c.parent_id JOIN merchant m ON m.id = k.merchant_id WHERE k.id = ?", skuId);
        if (sku == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "SKU 不存在");
        }
        if (!"ENABLE".equals(sku.get("skuStatus")) || !"ON_SALE".equals(sku.get("spuStatus"))
                || !"APPROVED".equals(sku.get("merchantStatus")) || !"OPEN".equals(sku.get("openStatus"))) {
            throw new BizException(ErrorCode.CONFLICT, "商品已下架或店铺暂停营业：" + sku.get("spuName"));
        }
        if (!"ENABLE".equals(sku.get("categoryStatus"))
                || (sku.get("parentCategoryStatus") != null && !"ENABLE".equals(sku.get("parentCategoryStatus")))) {
            throw new BizException(ErrorCode.CONFLICT, "商品所属类目已停用：" + sku.get("spuName"));
        }
        if (MoneyUtils.nz((BigDecimal) sku.get("price")).compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "商品价格异常，请联系商家");
        }
        return sku;
    }

    private long requireDefaultWarehouse(long merchantId) {
        Map<String, Object> wh = db.row("SELECT id FROM warehouse WHERE merchant_id = ? AND is_default = true LIMIT 1", merchantId);
        if (wh == null) {
            throw new BizException(ErrorCode.NO_DEFAULT_WAREHOUSE);
        }
        return ((Number) wh.get("id")).longValue();
    }

    private List<Line> buildLines(List<Map<String, Object>> groupLines) {
        List<Line> lines = new ArrayList<>();
        for (Map<String, Object> gl : groupLines) {
            @SuppressWarnings("unchecked")
            Map<String, Object> sku = (Map<String, Object>) gl.get("sku");
            int qty = ((Number) gl.get("quantity")).intValue();
            BigDecimal price = MoneyUtils.scale((BigDecimal) sku.get("price"));
            BigDecimal amount = MoneyUtils.scale(price.multiply(BigDecimal.valueOf(qty)));
            lines.add(new Line(
                    ((Number) sku.get("skuId")).longValue(),
                    ((Number) sku.get("spuId")).longValue(),
                    String.valueOf(sku.get("spuName")),
                    String.valueOf(sku.get("skuName")),
                    sku.get("specs"),
                    (String) sku.get("imageUrl"),
                    price, qty, amount, sku));
        }
        return lines;
    }

    private Map<String, Object> bestPromotion(long merchantId, BigDecimal itemAmount) {
        return db.row(
                "SELECT id, name, threshold_amount, reduce_amount FROM promotion WHERE merchant_id = ? AND status = 'ACTIVE' "
                        + "AND start_time <= now() AND end_time >= now() AND threshold_amount <= ? "
                        + "ORDER BY reduce_amount DESC, id ASC LIMIT 1", merchantId, itemAmount);
    }

    private Map<Long, List<Map<String, Object>>> groupByMerchant(List<OrderItemReq> items) {
        if (items == null || items.isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "下单商品不能为空");
        }
        Set<Long> seen = new HashSet<>();
        Map<Long, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (OrderItemReq it : items) {
            if (it.skuId() == null || it.quantity() == null || it.quantity() < 1) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "商品数量必须大于 0");
            }
            if (!seen.add(it.skuId())) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "存在重复的 SKU");
            }
            Map<String, Object> sku = loadSaleableSku(it.skuId());
            long merchantId = ((Number) sku.get("merchantId")).longValue();
            Map<String, Object> entry = new HashMap<>();
            entry.put("sku", sku);
            entry.put("quantity", it.quantity());
            groups.computeIfAbsent(merchantId, k -> new ArrayList<>()).add(entry);
        }
        return groups;
    }

    // ============ 预览 ============

    public Map<String, Object> preview(Long userId, List<OrderItemReq> items) {
        Map<Long, List<Map<String, Object>>> groups = groupByMerchant(items);
        List<Map<String, Object>> resultGroups = new ArrayList<>();
        for (Map.Entry<Long, List<Map<String, Object>>> entry : groups.entrySet()) {
            long merchantId = entry.getKey();
            List<Line> lines = buildLines(entry.getValue());
            BigDecimal itemAmount = MoneyUtils.ZERO;
            List<Map<String, Object>> itemList = new ArrayList<>();
            for (Line line : lines) {
                itemAmount = MoneyUtils.scale(itemAmount.add(line.itemAmount()));
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("skuId", line.skuId());
                m.put("spuId", line.spuId());
                m.put("spuName", line.spuName());
                m.put("skuName", line.skuName());
                m.put("specs", line.specs());
                m.put("skuImage", line.skuImage());
                m.put("price", line.unitPrice());
                m.put("quantity", line.quantity());
                m.put("itemAmount", line.itemAmount());
                long available = db.count(
                        "SELECT COALESCE(sum(i.stock - i.locked_stock), 0) FROM inventory i JOIN warehouse w ON w.id = i.warehouse_id "
                                + "WHERE i.sku_id = ? AND w.merchant_id = ? AND w.is_default = true",
                        line.skuId(), ((Number) line.sku().get("merchantId")).longValue());
                m.put("availableStock", available);
                itemList.add(m);
            }
            Map<String, Object> promo = bestPromotion(merchantId, itemAmount);
            BigDecimal promotionReduce = MoneyUtils.ZERO;
            Long promotionId = null;
            String promotionName = null;
            if (promo != null) {
                promotionId = ((Number) promo.get("id")).longValue();
                promotionName = (String) promo.get("name");
                promotionReduce = effectivePromotionReduce(itemAmount, promo);
            }
            BigDecimal payable = MoneyUtils.scale(itemAmount.subtract(promotionReduce));
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("merchantId", merchantId);
            g.put("shopName", lines.get(0).sku().get("shopName"));
            g.put("items", itemList);
            g.put("itemAmount", itemAmount);
            g.put("promotionId", promotionId);
            g.put("promotionName", promotionName);
            g.put("promotionReduce", promotionReduce);
            g.put("payable", payable);
            resultGroups.add(g);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("groups", resultGroups);
        result.put("defaultAddress", db.row(
                "SELECT id, receiver, phone, province, city, district, detail, is_default FROM user_address WHERE user_id = ? "
                        + "ORDER BY is_default DESC, id DESC LIMIT 1", userId));
        return result;
    }

    // ============ 下单 ============

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Long userId, CreateOrderReq req) {
        Map<String, Object> address = db.row("SELECT * FROM user_address WHERE id = ? AND user_id = ?", req.addressId(), userId);
        if (address == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "收货地址不存在");
        }
        Map<Long, List<Map<String, Object>>> groups = groupByMerchant(req.items());
        Map<Long, Long> couponByMerchant = new HashMap<>();
        if (req.coupons() != null) {
            for (CouponItemReq c : req.coupons()) {
                if (couponByMerchant.put(c.merchantId(), c.userCouponId()) != null) {
                    throw new BizException(ErrorCode.VALIDATION_ERROR, "同一商家只能使用一张优惠券");
                }
            }
        }
        List<String> orderNos = new ArrayList<>();
        for (Map.Entry<Long, List<Map<String, Object>>> entry : groups.entrySet()) {
            orderNos.add(createSingleOrder(userId, entry.getKey(), entry.getValue(), address,
                    couponByMerchant.get(entry.getKey()), req.userRemark()));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderNos", orderNos);
        return result;
    }

    private BigDecimal effectivePromotionReduce(BigDecimal itemAmount, Map<String, Object> promo) {
        BigDecimal reduce = MoneyUtils.scale((BigDecimal) promo.get("reduceAmount"));
        BigDecimal cap = MoneyUtils.scale(itemAmount.subtract(MoneyUtils.MIN_PAY));
        if (cap.compareTo(BigDecimal.ZERO) < 0) {
            cap = MoneyUtils.ZERO;
        }
        if (reduce.compareTo(cap) > 0) {
            reduce = cap;
        }
        return reduce.compareTo(BigDecimal.ZERO) < 0 ? MoneyUtils.ZERO : reduce;
    }

    /**
     * 折扣分摊：换算成“分”，先按比例向下取整，剩余分数按余数从大到小逐分补齐。
     * 保证 sum(allocations) == discountTotal，且 0 <= allocation_i <= itemAmount_i。
     */
    private List<BigDecimal> allocateDiscount(BigDecimal discountTotal, List<Line> lines) {
        int n = lines.size();
        List<BigDecimal> allocations = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            allocations.add(MoneyUtils.ZERO);
        }
        long discountCents = discountTotal.movePointRight(2).longValueExact();
        if (discountCents == 0) {
            return allocations;
        }
        long[] itemCents = new long[n];
        long totalCents = 0;
        for (int i = 0; i < n; i++) {
            itemCents[i] = lines.get(i).itemAmount().movePointRight(2).longValueExact();
            totalCents += itemCents[i];
        }
        long[] allocCents = new long[n];
        long[] remainders = new long[n];
        long allocated = 0;
        for (int i = 0; i < n; i++) {
            long numerator = discountCents * itemCents[i];
            allocCents[i] = numerator / totalCents;
            remainders[i] = numerator % totalCents;
            allocated += allocCents[i];
        }
        long leftover = discountCents - allocated;
        List<Integer> order = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            order.add(i);
        }
        order.sort((a, b) -> {
            int cmp = Long.compare(remainders[b], remainders[a]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
        for (int k = 0; k < leftover && k < n; k++) {
            allocCents[order.get(k)]++;
        }
        for (int i = 0; i < n; i++) {
            if (allocCents[i] < 0 || allocCents[i] > itemCents[i]) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "订单金额分摊异常");
            }
            allocations.set(i, BigDecimal.valueOf(allocCents[i]).movePointLeft(2));
        }
        return allocations;
    }

    private String createSingleOrder(Long userId, long merchantId, List<Map<String, Object>> groupLines,
                                     Map<String, Object> address, Long userCouponId, String userRemark) {
        long warehouseId = requireDefaultWarehouse(merchantId);
        List<Line> lines = buildLines(groupLines);
        BigDecimal itemAmount = MoneyUtils.ZERO;
        for (Line line : lines) {
            itemAmount = MoneyUtils.scale(itemAmount.add(line.itemAmount()));
        }
        Map<String, Object> promo = bestPromotion(merchantId, itemAmount);
        Long promotionId = null;
        BigDecimal promotionReduce = MoneyUtils.ZERO;
        if (promo != null) {
            promotionId = ((Number) promo.get("id")).longValue();
            promotionReduce = effectivePromotionReduce(itemAmount, promo);
        }

        BigDecimal couponDiscount = MoneyUtils.ZERO;
        if (userCouponId != null) {
            Map<String, Object> uc = db.row(
                    "SELECT uc.id, uc.status, uc.expire_at, c.merchant_id AS coupon_merchant_id, c.type, c.threshold_amount, "
                            + "c.discount_amount, c.discount_rate, c.max_discount_amount, c.status AS coupon_status "
                            + "FROM user_coupon uc JOIN coupon c ON c.id = uc.coupon_id WHERE uc.id = ? AND uc.user_id = ?",
                    userCouponId, userId);
            if (uc == null || !"UNUSED".equals(uc.get("status")) || !"ACTIVE".equals(uc.get("couponStatus"))) {
                throw new BizException(ErrorCode.COUPON_INVALID);
            }
            if (db.count("SELECT count(*) FROM user_coupon WHERE id = ? AND expire_at > now()", userCouponId) == 0) {
                throw new BizException(ErrorCode.COUPON_INVALID, "优惠券已过期");
            }
            Object couponMerchant = uc.get("couponMerchantId");
            if (couponMerchant != null && ((Number) couponMerchant).longValue() != merchantId) {
                throw new BizException(ErrorCode.COUPON_INVALID, "优惠券不适用于该店铺");
            }
            BigDecimal threshold = MoneyUtils.nz((BigDecimal) uc.get("thresholdAmount"));
            if (itemAmount.compareTo(threshold) < 0) {
                throw new BizException(ErrorCode.COUPON_INVALID, "未达到优惠券使用门槛");
            }
            if ("FIXED".equals(uc.get("type"))) {
                couponDiscount = MoneyUtils.scale((BigDecimal) uc.get("discountAmount"));
            } else if ("DISCOUNT".equals(uc.get("type"))) {
                BigDecimal rate = (BigDecimal) uc.get("discountRate");
                BigDecimal discount = MoneyUtils.scale(itemAmount.multiply(BigDecimal.ONE.subtract(rate)));
                BigDecimal max = (BigDecimal) uc.get("maxDiscountAmount");
                if (max != null && discount.compareTo(max) > 0) {
                    discount = MoneyUtils.scale(max);
                }
                couponDiscount = discount;
            }
            if (couponDiscount.compareTo(BigDecimal.ZERO) < 0) {
                couponDiscount = MoneyUtils.ZERO;
            }
        }

        BigDecimal maxDiscount = MoneyUtils.scale(itemAmount.subtract(MoneyUtils.MIN_PAY));
        if (maxDiscount.compareTo(BigDecimal.ZERO) < 0) {
            maxDiscount = MoneyUtils.ZERO;
        }
        BigDecimal totalDiscount = MoneyUtils.scale(promotionReduce.add(couponDiscount));
        if (totalDiscount.compareTo(maxDiscount) > 0) {
            totalDiscount = maxDiscount;
        }
        BigDecimal discountTotal = totalDiscount;
        BigDecimal orderCouponDiscount = MoneyUtils.scale(discountTotal.subtract(promotionReduce));
        if (orderCouponDiscount.compareTo(BigDecimal.ZERO) < 0) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "订单优惠计算异常");
        }
        BigDecimal payAmount = MoneyUtils.scale(itemAmount.subtract(discountTotal));
        if (payAmount.compareTo(MoneyUtils.MIN_PAY) < 0) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "订单应付金额异常");
        }

        // 分摊折扣：按分最大余数法，保证每项折扣非负且不超过商品小计
        List<BigDecimal> allocations = allocateDiscount(discountTotal, lines);
        BigDecimal sumPay = MoneyUtils.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            sumPay = MoneyUtils.scale(sumPay.add(lines.get(i).itemAmount().subtract(allocations.get(i))));
        }
        if (sumPay.compareTo(payAmount) != 0) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "订单金额分摊异常");
        }

        String orderNo = noGen.generate("ORD");
        long orderId = db.insert(
                "INSERT INTO trade_order (order_no, user_id, merchant_id, warehouse_id, status, item_amount, promotion_id, promotion_reduce, "
                        + "user_coupon_id, coupon_discount, discount_amount, pay_amount, receiver_name, receiver_phone, receiver_province, "
                        + "receiver_city, receiver_district, receiver_detail, user_remark) "
                        + "VALUES (?, ?, ?, ?, 'PENDING_PAY', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                orderNo, userId, merchantId, warehouseId, itemAmount, promotionId, promotionReduce,
                userCouponId, orderCouponDiscount, discountTotal, payAmount,
                address.get("receiver"), address.get("phone"), address.get("province"), address.get("city"),
                address.get("district"), address.get("detail"), userRemark);

        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            BigDecimal itemPay = MoneyUtils.scale(line.itemAmount().subtract(allocations.get(i)));
            db.insert("INSERT INTO trade_order_item (order_id, spu_id, sku_id, merchant_id, spu_name, sku_name, sku_specs, sku_image, "
                            + "unit_price, quantity, item_amount, discount_amount, pay_amount) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?)",
                    orderId, line.spuId(), line.skuId(), merchantId, line.spuName(), line.skuName(),
                    toJson(line.specs()), line.skuImage(), line.unitPrice(), line.quantity(),
                    line.itemAmount(), allocations.get(i), itemPay);
        }

        // 按 sku_id 升序锁库存，避免死锁
        List<Line> sorted = new ArrayList<>(lines);
        sorted.sort(Comparator.comparingLong(Line::skuId));
        for (Line line : sorted) {
            int updated = db.update(
                    "UPDATE inventory SET locked_stock = locked_stock + ?, updated_at = now() "
                            + "WHERE warehouse_id = ? AND sku_id = ? AND stock - locked_stock >= ?",
                    line.quantity(), warehouseId, line.skuId(), line.quantity());
            if (updated == 0) {
                throw new BizException(ErrorCode.STOCK_INSUFFICIENT, "库存不足：" + line.spuName());
            }
        }

        if (userCouponId != null) {
            int updated = db.update(
                    "UPDATE user_coupon SET status = 'LOCKED', order_id = ?, updated_at = now() "
                            + "WHERE id = ? AND user_id = ? AND status = 'UNUSED' AND expire_at > now()",
                    orderId, userCouponId, userId);
            if (updated == 0) {
                throw new BizException(ErrorCode.COUPON_INVALID);
            }
        }

        writeLog(orderId, null, "PENDING_PAY", "USER", userId, "创建订单");
        return orderNo;
    }

    // ============ 秒杀下单 ============

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createSeckill(Long userId, SeckillOrderReq req) {
        Map<String, Object> address = db.row("SELECT * FROM user_address WHERE id = ? AND user_id = ?", req.addressId(), userId);
        if (address == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "收货地址不存在");
        }
        Map<String, Object> act = db.row("SELECT * FROM seckill_activity WHERE id = ?", req.activityId());
        if (act == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "秒杀活动不存在");
        }
        if (!"APPROVED".equals(act.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "秒杀活动未通过审核或已停止");
        }
        int qty = req.quantity();
        if (qty < 1) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "秒杀数量必须大于 0");
        }
        int updated = db.update(
                "UPDATE seckill_activity SET sold_count = sold_count + ?, updated_at = now() "
                        + "WHERE id = ? AND status = 'APPROVED' AND now() BETWEEN start_time AND end_time AND sold_count + ? <= seckill_stock",
                qty, req.activityId(), qty);
        if (updated == 0) {
            boolean inWindow = db.count("SELECT count(*) FROM seckill_activity WHERE id = ? AND now() BETWEEN start_time AND end_time", req.activityId()) > 0;
            if (!inWindow) {
                throw new BizException(ErrorCode.CONFLICT, "秒杀活动不在进行时间内");
            }
            throw new BizException(ErrorCode.SECKILL_SOLD_OUT);
        }
        long bought = db.count(
                "SELECT COALESCE(sum(oi.quantity), 0) FROM trade_order_item oi JOIN trade_order o ON o.id = oi.order_id "
                        + "WHERE oi.seckill_activity_id = ? AND o.user_id = ? "
                        + "AND o.status NOT IN ('CANCELLED','REFUNDED') AND oi.refunded_amount < oi.pay_amount",
                req.activityId(), userId);
        int limit = ((Number) act.get("perUserLimit")).intValue();
        if (bought + qty > limit) {
            throw new BizException(ErrorCode.SECKILL_LIMIT);
        }
        long merchantId = ((Number) act.get("merchantId")).longValue();
        long skuId = ((Number) act.get("skuId")).longValue();
        Map<String, Object> sku = loadSaleableSku(skuId);
        long warehouseId = requireDefaultWarehouse(merchantId);
        BigDecimal price = MoneyUtils.scale((BigDecimal) act.get("seckillPrice"));
        BigDecimal itemAmount = MoneyUtils.scale(price.multiply(BigDecimal.valueOf(qty)));
        String orderNo = noGen.generate("ORD");
        long orderId = db.insert(
                "INSERT INTO trade_order (order_no, user_id, merchant_id, warehouse_id, status, item_amount, promotion_reduce, coupon_discount, "
                        + "discount_amount, pay_amount, receiver_name, receiver_phone, receiver_province, receiver_city, receiver_district, receiver_detail) "
                        + "VALUES (?, ?, ?, ?, 'PENDING_PAY', ?, 0, 0, 0, ?, ?, ?, ?, ?, ?, ?)",
                orderNo, userId, merchantId, warehouseId, itemAmount, itemAmount,
                address.get("receiver"), address.get("phone"), address.get("province"), address.get("city"),
                address.get("district"), address.get("detail"));
        db.insert("INSERT INTO trade_order_item (order_id, spu_id, sku_id, merchant_id, spu_name, sku_name, sku_specs, sku_image, "
                        + "unit_price, quantity, item_amount, discount_amount, pay_amount, seckill_activity_id) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, 0, ?, ?)",
                orderId, ((Number) act.get("spuId")).longValue(), skuId, merchantId,
                sku.get("spuName"), sku.get("skuName"), toJson(sku.get("specs")), sku.get("imageUrl"),
                price, qty, itemAmount, itemAmount, req.activityId());
        int locked = db.update(
                "UPDATE inventory SET locked_stock = locked_stock + ?, updated_at = now() "
                        + "WHERE warehouse_id = ? AND sku_id = ? AND stock - locked_stock >= ?",
                qty, warehouseId, skuId, qty);
        if (locked == 0) {
            throw new BizException(ErrorCode.STOCK_INSUFFICIENT, "秒杀商品库存不足");
        }
        writeLog(orderId, null, "PENDING_PAY", "USER", userId, "秒杀下单");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderNo", orderNo);
        return result;
    }

    // ============ 取消 ============

    @Transactional(rollbackFor = Exception.class)
    public void cancelByUser(Long userId, String orderNo) {
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE order_no = ? FOR UPDATE", orderNo);
        if (order == null || ((Number) order.get("userId")).longValue() != userId) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        cancelOrder(order, "USER_CANCEL", "USER", userId, "用户取消订单");
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelTimeout(Long orderId) {
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE id = ? FOR UPDATE", orderId);
        if (order == null || !"PENDING_PAY".equals(order.get("status"))) {
            return;
        }
        cancelOrder(order, "TIMEOUT", "SYSTEM", null, "超时未支付自动取消");
    }

    private void cancelOrder(Map<String, Object> order, String reason, String operatorType, Long operatorId, String remark) {
        long orderId = ((Number) order.get("id")).longValue();
        int updated = db.update(
                "UPDATE trade_order SET status = 'CANCELLED', cancel_time = now(), cancel_reason = ?, version = version + 1, updated_at = now() "
                        + "WHERE id = ? AND status = 'PENDING_PAY'", reason, orderId);
        if (updated == 0) {
            throw new BizException(ErrorCode.ORDER_STATUS_INVALID);
        }
        long warehouseId = ((Number) order.get("warehouseId")).longValue();
        List<Map<String, Object>> items = db.rows("SELECT * FROM trade_order_item WHERE order_id = ? ORDER BY sku_id", orderId);
        for (Map<String, Object> item : items) {
            int qty = ((Number) item.get("quantity")).intValue();
            long skuId = ((Number) item.get("skuId")).longValue();
            db.update("UPDATE inventory SET locked_stock = locked_stock - ?, updated_at = now() "
                    + "WHERE warehouse_id = ? AND sku_id = ? AND locked_stock >= ?", qty, warehouseId, skuId, qty);
            Object seckillId = item.get("seckillActivityId");
            if (seckillId != null) {
                db.update("UPDATE seckill_activity SET sold_count = sold_count - ?, updated_at = now() WHERE id = ? AND sold_count >= ?",
                        qty, ((Number) seckillId).longValue(), qty);
            }
        }
        Object userCouponId = order.get("userCouponId");
        if (userCouponId != null) {
            db.update("UPDATE user_coupon SET status = 'UNUSED', order_id = NULL, updated_at = now() "
                    + "WHERE id = ? AND status = 'LOCKED' AND order_id = ?", ((Number) userCouponId).longValue(), orderId);
        }
        db.update("UPDATE payment SET status = 'CLOSED', updated_at = now() WHERE order_id = ? AND status = 'PENDING'", orderId);
        writeLog(orderId, "PENDING_PAY", "CANCELLED", operatorType, operatorId, remark);
    }

    // ============ 确认收货 / 完成 ============

    @Transactional(rollbackFor = Exception.class)
    public void confirmReceive(Long userId, String orderNo) {
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE order_no = ?", orderNo);
        if (order == null || ((Number) order.get("userId")).longValue() != userId) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        completeOrder(order, "USER", userId, "用户确认收货");
    }

    @Transactional(rollbackFor = Exception.class)
    public void autoComplete(Long orderId) {
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE id = ?", orderId);
        if (order == null || !"SHIPPED".equals(order.get("status"))) {
            return;
        }
        completeOrder(order, "SYSTEM", null, "发货后自动确认收货");
    }

    private void completeOrder(Map<String, Object> order, String operatorType, Long operatorId, String remark) {
        long orderId = ((Number) order.get("id")).longValue();
        int updated = db.update(
                "UPDATE trade_order SET status = 'COMPLETED', receive_time = now(), complete_time = now(), version = version + 1, updated_at = now() "
                        + "WHERE id = ? AND status = 'SHIPPED'", orderId);
        if (updated == 0) {
            throw new BizException(ErrorCode.ORDER_STATUS_INVALID);
        }
        long merchantId = ((Number) order.get("merchantId")).longValue();
        Map<String, Object> merchant = db.row("SELECT commission_rate FROM merchant WHERE id = ?", merchantId);
        BigDecimal rate = merchant == null ? BigDecimal.ZERO : MoneyUtils.nz((BigDecimal) merchant.get("commissionRate"));
        List<Map<String, Object>> items = db.rows(
                "SELECT id, pay_amount, refunded_amount FROM trade_order_item WHERE order_id = ? ORDER BY id", orderId);
        for (Map<String, Object> item : items) {
            long itemId = ((Number) item.get("id")).longValue();
            BigDecimal pay = MoneyUtils.scale((BigDecimal) item.get("payAmount"));
            BigDecimal refunded = MoneyUtils.nz((BigDecimal) item.get("refundedAmount"));
            if (refunded.compareTo(pay) >= 0) {
                // 商品已在完成前全额售后退款，不确认收入与平台佣金
                continue;
            }
            db.insert("INSERT INTO merchant_ledger (merchant_id, type, amount, order_id, order_item_id, remark) VALUES (?, 'SALE_INCOME', ?, ?, ?, ?)",
                    merchantId, pay, orderId, itemId, "订单完成销售收入");
            BigDecimal commission = MoneyUtils.scale(pay.multiply(rate)).negate();
            db.insert("INSERT INTO merchant_ledger (merchant_id, type, amount, order_id, order_item_id, remark) VALUES (?, 'COMMISSION', ?, ?, ?, ?)",
                    merchantId, commission, orderId, itemId, "平台佣金");
        }
        writeLog(orderId, "SHIPPED", "COMPLETED", operatorType, operatorId, remark);
    }

    // ============ 查询 ============

    public PageResult<Map<String, Object>> userOrders(Long userId, String status, int page, int pageSize) {
        StringBuilder where = new StringBuilder(" FROM trade_order o JOIN merchant m ON m.id = o.merchant_id WHERE o.user_id = ? ");
        List<Object> params = new ArrayList<>();
        params.add(userId);
        if (status != null && !status.isBlank()) {
            where.append(" AND o.status = ? ");
            params.add(status);
        }
        Object[] arr = params.toArray();
        long total = db.count("SELECT count(*) " + where, arr);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        Object[] full = new Object[arr.length + 2];
        System.arraycopy(arr, 0, full, 0, arr.length);
        full[arr.length] = ps;
        full[arr.length + 1] = (long) (p - 1) * ps;
        List<Map<String, Object>> list = db.rows(
                "SELECT o.*, m.shop_name " + where + " ORDER BY o.created_at DESC, o.id DESC LIMIT ? OFFSET ?", full);
        attachItems(list);
        return PageResult.of(list, total, p, ps);
    }

    public Map<String, Object> userOrderDetail(Long userId, String orderNo) {
        Map<String, Object> order = db.row(
                "SELECT o.*, m.shop_name FROM trade_order o JOIN merchant m ON m.id = o.merchant_id WHERE o.order_no = ? AND o.user_id = ?",
                orderNo, userId);
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        return decorateOrder(order);
    }

    public PageResult<Map<String, Object>> merchantOrders(Long merchantId, String status, int page, int pageSize) {
        StringBuilder where = new StringBuilder(" FROM trade_order o JOIN merchant m ON m.id = o.merchant_id JOIN account a ON a.id = o.user_id WHERE o.merchant_id = ? ");
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        if (status != null && !status.isBlank()) {
            where.append(" AND o.status = ? ");
            params.add(status);
        }
        Object[] arr = params.toArray();
        long total = db.count("SELECT count(*) " + where, arr);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        Object[] full = new Object[arr.length + 2];
        System.arraycopy(arr, 0, full, 0, arr.length);
        full[arr.length] = ps;
        full[arr.length + 1] = (long) (p - 1) * ps;
        List<Map<String, Object>> list = db.rows(
                "SELECT o.*, m.shop_name, a.nickname AS buyer_nickname, a.login_name AS buyer_login_name "
                        + where + " ORDER BY o.created_at DESC, o.id DESC LIMIT ? OFFSET ?", full);
        attachItems(list);
        return PageResult.of(list, total, p, ps);
    }

    public Map<String, Object> merchantOrderDetail(Long merchantId, String orderNo) {
        Map<String, Object> order = db.row(
                "SELECT o.*, m.shop_name, a.nickname AS buyer_nickname, a.login_name AS buyer_login_name "
                        + "FROM trade_order o JOIN merchant m ON m.id = o.merchant_id JOIN account a ON a.id = o.user_id "
                        + "WHERE o.order_no = ? AND o.merchant_id = ?", orderNo, merchantId);
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        return decorateOrder(order);
    }

    public PageResult<Map<String, Object>> adminOrders(String orderNo, String status, int page, int pageSize) {
        StringBuilder where = new StringBuilder(" FROM trade_order o JOIN merchant m ON m.id = o.merchant_id JOIN account a ON a.id = o.user_id WHERE 1 = 1 ");
        List<Object> params = new ArrayList<>();
        if (orderNo != null && !orderNo.isBlank()) {
            where.append(" AND o.order_no = ? ");
            params.add(orderNo.trim());
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND o.status = ? ");
            params.add(status);
        }
        Object[] arr = params.toArray();
        long total = db.count("SELECT count(*) " + where, arr);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        Object[] full = new Object[arr.length + 2];
        System.arraycopy(arr, 0, full, 0, arr.length);
        full[arr.length] = ps;
        full[arr.length + 1] = (long) (p - 1) * ps;
        List<Map<String, Object>> list = db.rows(
                "SELECT o.*, m.shop_name, a.nickname AS buyer_nickname " + where + " ORDER BY o.created_at DESC, o.id DESC LIMIT ? OFFSET ?", full);
        attachItems(list);
        return PageResult.of(list, total, p, ps);
    }

    public Map<String, Object> adminOrderDetail(String orderNo) {
        Map<String, Object> order = db.row(
                "SELECT o.*, m.shop_name, a.nickname AS buyer_nickname, a.login_name AS buyer_login_name "
                        + "FROM trade_order o JOIN merchant m ON m.id = o.merchant_id JOIN account a ON a.id = o.user_id WHERE o.order_no = ?", orderNo);
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        return decorateOrder(order);
    }

    private void attachItems(List<Map<String, Object>> orders) {
        for (Map<String, Object> order : orders) {
            long orderId = ((Number) order.get("id")).longValue();
            order.put("items", db.rows("SELECT * FROM trade_order_item WHERE order_id = ? ORDER BY id", orderId));
        }
    }

    private Map<String, Object> decorateOrder(Map<String, Object> order) {
        long orderId = ((Number) order.get("id")).longValue();
        List<Map<String, Object>> items = db.rows("SELECT * FROM trade_order_item WHERE order_id = ? ORDER BY id", orderId);
        order.put("items", items);
        order.put("statusLogs", db.rows("SELECT * FROM trade_order_log WHERE order_id = ? ORDER BY id", orderId));
        order.put("shipment", db.row("SELECT * FROM shipment WHERE order_id = ?", orderId));
        order.put("afterSales", db.rows(
                "SELECT id, after_sale_no, order_item_id, type, status, refund_amount, created_at FROM after_sale WHERE order_id = ? ORDER BY id DESC", orderId));

        String status = (String) order.get("status");
        int afterSaleDays = config.getInt("after_sale_days", 7);
        boolean inAfterSaleWindow = false;
        if ("PAID".equals(status) || "SHIPPED".equals(status)) {
            inAfterSaleWindow = true;
        } else if ("COMPLETED".equals(status) && db.count(
                "SELECT count(*) FROM trade_order WHERE id = ? AND complete_time + (? * interval '1 day') >= now()", orderId, afterSaleDays) > 0) {
            inAfterSaleWindow = true;
        }
        boolean anyItemEligible = false;
        for (Map<String, Object> item : items) {
            long itemId = ((Number) item.get("id")).longValue();
            BigDecimal refunded = MoneyUtils.nz((BigDecimal) item.get("refundedAmount"));
            long activeAfterSale = db.count("SELECT count(*) FROM after_sale WHERE order_item_id = ? AND status IN ('APPLYING','RETURNING')", itemId);
            boolean canAfterSale = inAfterSaleWindow && refunded.compareTo(BigDecimal.ZERO) == 0 && activeAfterSale == 0;
            item.put("canAfterSale", canAfterSale);
            item.put("canReview", "COMPLETED".equals(status) && !Boolean.TRUE.equals(item.get("reviewed")));
            if (canAfterSale) {
                anyItemEligible = true;
            }
        }
        Object createdAt = order.get("createdAt");
        if (createdAt instanceof java.time.OffsetDateTime created) {
            order.put("payExpireAt", created.plusMinutes(config.getInt("order_timeout_minutes", 30)));
        }
        order.put("canCancel", "PENDING_PAY".equals(status));
        order.put("canPay", "PENDING_PAY".equals(status));
        order.put("canConfirm", "SHIPPED".equals(status));
        order.put("canApplyAfterSale", anyItemEligible);
        return order;
    }

    public void writeLog(long orderId, String fromStatus, String toStatus, String operatorType, Long operatorId, String remark) {
        db.insert("INSERT INTO trade_order_log (order_id, from_status, to_status, operator_type, operator_id, remark) VALUES (?, ?, ?, ?, ?, ?)",
                orderId, fromStatus, toStatus, operatorType, operatorId, remark);
    }

    private String toJson(Object value) {
        if (value == null) {
            return "{}";
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }
}
