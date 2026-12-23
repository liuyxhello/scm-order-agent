package cn.zhanqiao.scm.domain;

import java.util.List;
import java.util.Map;

/** 该演示项目的全部数据契约。刻意用 Java Record / 枚举，让 LLM 输出收敛成强类型。 */
public final class Models {
    private Models() {}

    public enum ExceptionType {
        MISSING_FIELD, CONTRACT_MISMATCH, DELAY, SHORTAGE, WAREHOUSE_MISMATCH,
        PRICE_ANOMALY, LOGISTICS, RECONCILIATION, UNKNOWN
    }

    public enum ActionType {
        CHANGE_DELIVERY, SPLIT_ORDER, REPLENISH, SWITCH_SUPPLIER, ESCALATE_HUMAN, NO_ACTION
    }

    public enum Risk { LOW, MEDIUM, HIGH }

    /** 抽取结果：LLM 只负责把非结构化文本变成这个结构，字段校验交给规则。 */
    public record Extraction(
            String orderId, String sku, Integer quantity, Integer price,
            String deliveryDate, String supplierId, String warehouse,
            List<String> missingFields, double confidence) {}

    /** 工具调用的观测记录，任何一次工具调用都必须留下这一行。 */
    public record ToolObservation(String tool, Map<String, Object> arguments,
                                  Object result, long durationMs, String error) {}

    public record Classification(ExceptionType type, ActionType suggestedAction,
                                 Risk risk, double confidence, String reason) {}

    public record Decision(String caseId, Extraction extraction, Classification classification,
                           List<ToolObservation> observations, boolean requiresApproval,
                           boolean approved, String finalStatus, long durationMs) {}

    public record AnalyzeRequest(String rawText) {}
}
