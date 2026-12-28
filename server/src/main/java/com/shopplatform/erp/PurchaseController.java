package com.shopplatform.erp;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.MoneyUtils;
import com.shopplatform.common.OrderNoGenerator;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/erp/purchase-orders")
public class PurchaseController {

    private final Db db;
    private final InventoryService inventoryService;
    private final OrderNoGenerator noGen;

    public PurchaseController(Db db, InventoryService inventoryService, OrderNoGenerator noGen) {
        this.db = db;
        this.inventoryService = inventoryService;
        this.noGen = noGen;
    }

    public record ItemReq(@NotNull Long skuId, @NotNull @Min(1) Integer quantity,
                          @NotNull @DecimalMin("0.01") BigDecimal unitCost) {
    }

    public record PurchaseReq(@NotNull Long supplierId, @NotNull Long warehouseId, @NotNull @Valid List<ItemReq> items, String remark) {
    }

    public record ReceiveItem(@NotNull Long itemId, @NotNull @Min(1) Integer quantity) {
    }

    public record ReceiveReq(@NotNull @Valid List<ReceiveItem> items) {
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String status,
                                                             @RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireStaff("ERP");
        StringBuilder where = new StringBuilder(
                " FROM purchase_order p JOIN supplier s ON s.id = p.supplier_id JOIN warehouse w ON w.id = p.warehouse_id WHERE p.merchant_id = ? ");
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        if (status != null && !status.isBlank()) {
            where.append(" AND p.status = ? ");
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
                "SELECT p.*, s.name AS supplier_name, w.name AS warehouse_name, "
                        + "(SELECT count(*) FROM purchase_order_item i WHERE i.po_id = p.id) AS item_count "
                        + where + " ORDER BY p.id DESC LIMIT ? OFFSET ?", full);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        Long merchantId = AuthContext.requireStaff("ERP");
        Map<String, Object> po = requirePo(merchantId, id);
        po.put("items", db.rows(
                "SELECT i.*, k.sku_code, k.name AS sku_name, s.name AS spu_name FROM purchase_order_item i JOIN sku k ON k.id = i.sku_id "
                        + "JOIN spu s ON s.id = k.spu_id WHERE i.po_id = ? ORDER BY i.id", id));
        return ApiResponse.ok(po);
    }

    @PostMapping
    @Audit(module = "purchase", action = "create")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody PurchaseReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "PURCHASER");
        validateRefs(merchantId, req);
        String poNo = noGen.generate("PO");
        BigDecimal total = calcTotal(req.items());
        long id = db.insert("INSERT INTO purchase_order (po_no, merchant_id, supplier_id, warehouse_id, status, total_amount, remark, created_by) "
                        + "VALUES (?, ?, ?, ?, 'DRAFT', ?, ?, ?)",
                poNo, merchantId, req.supplierId(), req.warehouseId(), total, req.remark(), AuthContext.requireLogin().accountId());
        insertItems(id, req.items());
        return ApiResponse.ok(detail(id).getData());
    }

    @PutMapping("/{id}")
    @Audit(module = "purchase", action = "update")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody PurchaseReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "PURCHASER");
        Map<String, Object> po = requirePo(merchantId, id);
        if (!"DRAFT".equals(po.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "仅草稿采购单可以修改");
        }
        validateRefs(merchantId, req);
        db.update("UPDATE purchase_order SET supplier_id = ?, warehouse_id = ?, total_amount = ?, remark = ?, updated_at = now() WHERE id = ?",
                req.supplierId(), req.warehouseId(), calcTotal(req.items()), req.remark(), id);
        db.update("DELETE FROM purchase_order_item WHERE po_id = ?", id);
        insertItems(id, req.items());
        return ApiResponse.ok(detail(id).getData());
    }

    @PostMapping("/{id}/submit")
    @Audit(module = "purchase", action = "submit")
    public ApiResponse<Map<String, Object>> submit(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "PURCHASER");
        Map<String, Object> po = requirePo(merchantId, id);
        validateRefsForPo(merchantId, po);
        int updated = db.update("UPDATE purchase_order SET status = 'SUBMITTED', updated_at = now() WHERE id = ? AND status = 'DRAFT'", id);
        if (updated == 0) {
            throw new BizException(ErrorCode.CONFLICT, "仅草稿采购单可以提交");
        }
        return ApiResponse.ok(detail(id).getData());
    }

    @PostMapping("/{id}/approve")
    @Audit(module = "purchase", action = "approve")
    public ApiResponse<Map<String, Object>> approve(@PathVariable Long id) {
        Long merchantId = AuthContext.requireStaff("ERP", "FINANCE");
        Map<String, Object> po = requirePo(merchantId, id);
        validateRefsForPo(merchantId, po);
        int updated = db.update("UPDATE purchase_order SET status = 'APPROVED', approved_by = ?, approved_at = now(), updated_at = now() "
                + "WHERE id = ? AND status = 'SUBMITTED'", AuthContext.requireLogin().accountId(), id);
        if (updated == 0) {
            throw new BizException(ErrorCode.CONFLICT, "仅已提交采购单可以审批");
        }
        return ApiResponse.ok(detail(id).getData());
    }

    @PostMapping("/{id}/cancel")
    @Audit(module = "purchase", action = "cancel")
    public ApiResponse<Map<String, Object>> cancel(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "PURCHASER");
        requirePo(merchantId, id);
        int updated = db.update("UPDATE purchase_order SET status = 'CANCELLED', updated_at = now() WHERE id = ? AND status IN ('DRAFT','SUBMITTED')", id);
        if (updated == 0) {
            throw new BizException(ErrorCode.CONFLICT, "当前状态不可取消");
        }
        return ApiResponse.ok(detail(id).getData());
    }

    @PostMapping("/{id}/close")
    @Audit(module = "purchase", action = "close")
    public ApiResponse<Map<String, Object>> close(@PathVariable Long id) {
        Long merchantId = AuthContext.requireStaff("ERP", "PURCHASER", "FINANCE");
        requirePo(merchantId, id);
        int updated = db.update("UPDATE purchase_order SET status = 'CANCELLED', updated_at = now() WHERE id = ? AND status IN ('APPROVED','PARTIAL_RECEIVED')", id);
        if (updated == 0) {
            throw new BizException(ErrorCode.CONFLICT, "仅已审批或部分收货的采购单可以关闭");
        }
        return ApiResponse.ok(detail(id).getData());
    }

    @PostMapping("/{id}/receive")
    @Audit(module = "purchase", action = "receive")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> receive(@PathVariable Long id, @Valid @RequestBody ReceiveReq req) {
        Long merchantId = AuthContext.requireStaff("ERP", "WAREHOUSE");
        db.row("SELECT id FROM purchase_order WHERE id = ? AND merchant_id = ? FOR UPDATE", id, merchantId);
        Map<String, Object> po = requirePo(merchantId, id);
        if (!"APPROVED".equals(po.get("status")) && !"PARTIAL_RECEIVED".equals(po.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "当前状态不可收货");
        }
        Map<String, Object> receiveWh = db.row("SELECT status FROM warehouse WHERE id = ? AND merchant_id = ?", po.get("warehouseId"), merchantId);
        if (receiveWh == null || !"ENABLE".equals(receiveWh.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "入库仓库已停用，无法收货；请先启用仓库");
        }
        if (req.items() == null || req.items().isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "请填写收货明细");
        }
        long warehouseId = ((Number) po.get("warehouseId")).longValue();
        long operatorId = AuthContext.requireLogin().accountId();
        for (ReceiveItem ri : req.items()) {
            Map<String, Object> item = db.row("SELECT * FROM purchase_order_item WHERE id = ? AND po_id = ? FOR UPDATE", ri.itemId(), id);
            if (item == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "采购明细不存在");
            }
            int quantity = ((Number) item.get("quantity")).intValue();
            int received = ((Number) item.get("receivedQuantity")).intValue();
            if (received + ri.quantity() > quantity) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "收货数量超过采购数量");
            }
            db.update("UPDATE purchase_order_item SET received_quantity = received_quantity + ? WHERE id = ?", ri.quantity(), ri.itemId());
            inventoryService.applyMovement(warehouseId, merchantId, ((Number) item.get("skuId")).longValue(), "PURCHASE_IN",
                    ri.quantity(), "PURCHASE_ORDER", String.valueOf(po.get("poNo")), operatorId, "采购入库");
        }
        long unfinished = db.count("SELECT count(*) FROM purchase_order_item WHERE po_id = ? AND received_quantity < quantity", id);
        String newStatus = unfinished == 0 ? "RECEIVED" : "PARTIAL_RECEIVED";
        db.update("UPDATE purchase_order SET status = ?, updated_at = now() WHERE id = ? AND status IN ('APPROVED','PARTIAL_RECEIVED')",
                newStatus, id);
        return ApiResponse.ok(detail(id).getData());
    }

    private void validateRefsForPo(long merchantId, Map<String, Object> po) {
        long supplierId = ((Number) po.get("supplierId")).longValue();
        long warehouseId = ((Number) po.get("warehouseId")).longValue();
        List<ItemReq> items = db.rows("SELECT sku_id FROM purchase_order_item WHERE po_id = ?", po.get("id")).stream()
                .map(r -> new ItemReq(((Number) r.get("skuId")).longValue(), 1, BigDecimal.ONE)).toList();
        validateRefs(merchantId, new PurchaseReq(supplierId, warehouseId, items, null));
    }

    private void validateRefs(long merchantId, PurchaseReq req) {
        if (req.items() == null || req.items().isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "采购明细不能为空");
        }
        Map<String, Object> supplier = db.row("SELECT status FROM supplier WHERE id = ? AND merchant_id = ?", req.supplierId(), merchantId);
        if (supplier == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "供应商不存在");
        }
        if (!"ENABLE".equals(supplier.get("status"))) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "供应商已停用");
        }
        Map<String, Object> warehouse = db.row("SELECT status FROM warehouse WHERE id = ? AND merchant_id = ?", req.warehouseId(), merchantId);
        if (warehouse == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "仓库不存在");
        }
        if (!"ENABLE".equals(warehouse.get("status"))) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "仓库已停用");
        }
        java.util.Set<Long> seenSkuIds = new java.util.HashSet<>();
        for (ItemReq item : req.items()) {
            if (!seenSkuIds.add(item.skuId())) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "采购明细存在重复 SKU: " + item.skuId());
            }
            Map<String, Object> sku = db.row("SELECT status FROM sku WHERE id = ? AND merchant_id = ?", item.skuId(), merchantId);
            if (sku == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "SKU 不存在: " + item.skuId());
            }
            if (!"ENABLE".equals(sku.get("status"))) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "SKU 已停用: " + item.skuId());
            }
        }
    }

    private BigDecimal calcTotal(List<ItemReq> items) {
        BigDecimal total = MoneyUtils.ZERO;
        for (ItemReq item : items) {
            BigDecimal amount = MoneyUtils.scale(item.unitCost().multiply(BigDecimal.valueOf(item.quantity())));
            total = MoneyUtils.scale(total.add(amount));
        }
        return total;
    }

    private void insertItems(long poId, List<ItemReq> items) {
        for (ItemReq item : items) {
            BigDecimal amount = MoneyUtils.scale(item.unitCost().multiply(BigDecimal.valueOf(item.quantity())));
            db.insert("INSERT INTO purchase_order_item (po_id, sku_id, quantity, received_quantity, unit_cost, amount) VALUES (?, ?, ?, 0, ?, ?)",
                    poId, item.skuId(), item.quantity(), MoneyUtils.scale(item.unitCost()), amount);
        }
    }

    private Map<String, Object> requirePo(long merchantId, long id) {
        Map<String, Object> po = db.row(
                "SELECT p.*, s.name AS supplier_name, w.name AS warehouse_name FROM purchase_order p "
                        + "JOIN supplier s ON s.id = p.supplier_id JOIN warehouse w ON w.id = p.warehouse_id WHERE p.id = ? AND p.merchant_id = ?",
                id, merchantId);
        if (po == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "采购单不存在");
        }
        return po;
    }
}
