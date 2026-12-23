package cn.zhanqiao.scm.data;

import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 全部为合成数据。绝不使用任何真实客户/公司数据。
 */
@Repository
public class SyntheticData {

    private final Map<String, Map<String, Object>> orders = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> inventory = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> suppliers = new LinkedHashMap<>();
    private final Map<String, String> contractTerms = new LinkedHashMap<>();

    public SyntheticData() {
        orders.put("SO-2026-0001", row("orderId", "SO-2026-0001", "sku", "SKU-TOY-A1",
                "quantity", 200, "price", 199, "deliveryDate", "2026-12-28",
                "supplierId", "SUP-01", "warehouse", "WH-EAST"));
        orders.put("SO-2026-0002", row("orderId", "SO-2026-0002", "sku", "SKU-TOY-B2",
                "quantity", 50, "price", 349, "deliveryDate", "2026-12-22",
                "supplierId", "SUP-02", "warehouse", "WH-SOUTH"));
        orders.put("SO-2026-0003", row("orderId", "SO-2026-0003", "sku", "SKU-TOY-C3",
                "quantity", 800, "price", 99, "deliveryDate", "2026-12-20",
                "supplierId", "SUP-01", "warehouse", "WH-NORTH"));

        inventory.put("SKU-TOY-A1|WH-EAST", row("sku", "SKU-TOY-A1", "warehouse", "WH-EAST", "available", 180));
        inventory.put("SKU-TOY-A1|WH-SOUTH", row("sku", "SKU-TOY-A1", "warehouse", "WH-SOUTH", "available", 500));
        inventory.put("SKU-TOY-B2|WH-SOUTH", row("sku", "SKU-TOY-B2", "warehouse", "WH-SOUTH", "available", 12));
        inventory.put("SKU-TOY-C3|WH-NORTH", row("sku", "SKU-TOY-C3", "warehouse", "WH-NORTH", "available", 1200));

        suppliers.put("SUP-01", row("supplierId", "SUP-01", "name", "合成供应商甲",
                "onTimeRate", 0.86, "leadTimeDays", 14));
        suppliers.put("SUP-02", row("supplierId", "SUP-02", "name", "合成供应商乙",
                "onTimeRate", 0.97, "leadTimeDays", 7));

        contractTerms.put("SUP-01", "标准交期 14 天；单价上浮超过 5% 需重新审批；延迟交付按日 0.3% 计违约金。");
        contractTerms.put("SUP-02", "标准交期 7 天；单价固定；缺货须 48 小时内书面通知。");
        contractTerms.put("GLOBAL", "所有高风险动作（改单、拆单、换供应商）必须经人工审批后方可执行。");
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    public Map<String, Object> order(String id) { return orders.get(id); }
    public Map<String, Object> inventory(String sku, String warehouse) {
        return inventory.get(sku + "|" + warehouse);
    }
    public Map<String, Object> supplier(String id) { return suppliers.get(id); }
    public String contractTerms(String supplierId) {
        return contractTerms.getOrDefault(supplierId, contractTerms.get("GLOBAL"));
    }
    public List<String> orderIds() { return List.copyOf(orders.keySet()); }
}
