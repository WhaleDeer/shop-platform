package com.shopplatform.catalog;

import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class CategoryService {

    private final Db db;

    public CategoryService(Db db) {
        this.db = db;
    }

    public List<Map<String, Object>> tree(boolean onlyEnabled) {
        String where = onlyEnabled ? " WHERE status = 'ENABLE' " : "";
        List<Map<String, Object>> rows = db.rows(
                "SELECT id, parent_id, name, level, sort, icon_url, status FROM category" + where + " ORDER BY sort, id");
        Map<Long, Map<String, Object>> level1 = new LinkedHashMap<>();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            if (((Number) r.get("level")).intValue() == 1) {
                Map<String, Object> node = new LinkedHashMap<>(r);
                node.put("children", new ArrayList<Map<String, Object>>());
                level1.put(((Number) r.get("id")).longValue(), node);
                result.add(node);
            }
        }
        for (Map<String, Object> r : rows) {
            if (((Number) r.get("level")).intValue() == 2) {
                Object pid = r.get("parentId");
                if (pid instanceof Number n) {
                    Map<String, Object> parent = level1.get(n.longValue());
                    if (parent != null) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> children = (List<Map<String, Object>>) parent.get("children");
                        children.add(r);
                    }
                }
            }
        }
        return result;
    }

    public void validateCategoryForProduct(Long categoryId) {
        Map<String, Object> cat = db.row("SELECT id, level, status, parent_id FROM category WHERE id = ?", categoryId);
        if (cat == null || ((Number) cat.get("level")).intValue() != 2) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "请选择二级类目");
        }
        if (!"ENABLE".equals(cat.get("status"))) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "所选类目已停用，请更换类目");
        }
        Object parentId = cat.get("parentId");
        if (parentId != null) {
            Map<String, Object> parent = db.row("SELECT status FROM category WHERE id = ?", parentId);
            if (parent != null && !"ENABLE".equals(parent.get("status"))) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "所选类目的上级类目已停用，请更换类目");
            }
        }
    }
}
