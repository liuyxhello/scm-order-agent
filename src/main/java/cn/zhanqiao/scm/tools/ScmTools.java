package cn.zhanqiao.scm.tools;

import cn.zhanqiao.scm.data.SyntheticData;
import cn.zhanqiao.scm.domain.Models.ToolObservation;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent 可调用的业务工具。每个方法都包一层观测记录：
 * 输入、输出、耗时、异常一律留痕，这是"可评测"的前提。
 */
@Component
public class ScmTools {

    private final SyntheticData data;

    public ScmTools(SyntheticData data) { this.data = data; }

    public ToolRecord getOrder(String orderId) {
        return observe("getOrder", Map.of("orderId", orderId), () -> data.order(orderId));
    }

    public ToolRecord getInventory(String sku, String warehouse) {
        return observe("getInventory", Map.of("sku", sku, "warehouse", warehouse),
                () -> data.inventory(sku, warehouse));
    }

    public ToolRecord getSupplier(String supplierId) {
        return observe("getSupplier", Map.of("supplierId", supplierId), () -> data.supplier(supplierId));
    }

    public ToolRecord searchContractTerms(String supplierId) {
        return observe("searchContractTerms", Map.of("supplierId", supplierId),
                () -> data.contractTerms(supplierId));
    }

    /** 副作用动作：只生成草稿，绝不直接写库。审批通过后由外部系统执行。 */
    public ToolRecord draftChangeOrder(String orderId, String change) {
        return observe("draftChangeOrder", Map.of("orderId", orderId, "change", change),
                () -> Map.of("draftId", "DR-" + orderId, "status", "PENDING_APPROVAL"));
    }

    public record ToolRecord(Object value, ToolObservation observation) {}

    @FunctionalInterface
    interface Call { Object run() throws Exception; }

    private ToolRecord observe(String tool, Map<String, Object> args, Call call) {
        long t0 = System.currentTimeMillis();
        Object value = null;
        String error = null;
        try {
            value = call.run();
        } catch (Exception e) {
            error = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        long ms = System.currentTimeMillis() - t0;
        Map<String, Object> safeArgs = new LinkedHashMap<>(args);
        return new ToolRecord(value,
                new ToolObservation(tool, safeArgs, value, ms, error));
    }
}
