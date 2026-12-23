package cn.zhanqiao.scm.agent;

import cn.zhanqiao.scm.domain.Models.*;
import cn.zhanqiao.scm.llm.LlmClient;
import cn.zhanqiao.scm.tools.ScmTools;
import cn.zhanqiao.scm.tools.ScmTools.ToolRecord;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.*;

/**
 * 状态机收口的编排器：不采用 ReAct 让模型自由规划，步骤固定、可回放、可评测。
 *
 * 六条设计原则在这里落地：
 * 1) 能确定性的不交给 LLM —— 校验、计算、规则分类全用代码
 * 2) 副作用动作必须人工确认 —— 只生成草稿，finalStatus=PENDING_APPROVAL
 * 3) 状态机收口 —— 固定 5 个状态
 * 4) 所有工具可观测 —— 每次调用都收 ToolObservation
 * 5) 有评测集 —— EvaluationService 直接复用本编排器
 * 6) 默认安全 —— 缺字段/异常一律保守升级人工
 */
@Component
public class ScmOrchestrator {

    enum State { EXTRACT, VALIDATE, OBSERVE, CLASSIFY, GATE, DONE }

    private final ScmTools tools;
    private final LlmClient llm;
    private final AuditLog audit;

    public ScmOrchestrator(ScmTools tools, LlmClient llm, AuditLog audit) {
        this.tools = tools;
        this.llm = llm;
        this.audit = audit;
    }

    public Decision analyze(String caseId, String rawText) {
        long t0 = System.currentTimeMillis();
        State state = State.EXTRACT;
        List<ToolObservation> observations = new ArrayList<>();
        audit.record(caseId, "STATE", state.name());

        // 1. 抽取：只有这一步交给模型（可换成规则实现）
        Extraction extraction = llm.extract(rawText);
        audit.record(caseId, "EXTRACT", llm.name() + " -> " + extraction);
        state = State.VALIDATE;
        audit.record(caseId, "STATE", state.name());

        // 2. 校验：确定性规则，不信任模型输出
        List<String> violations = validate(extraction);
        if (!violations.isEmpty()) {
            audit.record(caseId, "VALIDATE_REJECT", violations.toString());
            Classification c = new Classification(ExceptionType.MISSING_FIELD,
                    ActionType.ESCALATE_HUMAN, Risk.MEDIUM, 0.99,
                    "字段校验未通过：" + String.join("、", violations));
            return finish(caseId, extraction, c, observations, false, "REJECTED_BY_VALIDATION", t0);
        }

        // 3. 观测：固定工具序列，不让模型自由选择工具
        state = State.OBSERVE;
        audit.record(caseId, "STATE", state.name());
        ToolRecord order = tools.getOrder(extraction.orderId());
        ToolRecord inv = tools.getInventory(extraction.sku(), extraction.warehouse());
        ToolRecord supplier = tools.getSupplier(extraction.supplierId());
        ToolRecord contract = tools.searchContractTerms(extraction.supplierId());
        observations.addAll(List.of(order.observation(), inv.observation(),
                supplier.observation(), contract.observation()));
        audit.record(caseId, "OBSERVE", observations.size() + " tools");

        // 4. 分类：规则优先，规则未命中才调用模型
        state = State.CLASSIFY;
        audit.record(caseId, "STATE", state.name());
        Classification classification = ruleClassify(extraction, rawText,
                order.value(), inv.value(), supplier.value());
        if (classification == null) {
            classification = llm.classify(extraction, observations);
            audit.record(caseId, "CLASSIFY_LLM", llm.name() + " -> " + classification);
        } else {
            audit.record(caseId, "CLASSIFY_RULE", classification.toString());
        }

        // 5. 审批门：高风险/副作用动作一律停在人工审批，绝不自动执行
        state = State.GATE;
        audit.record(caseId, "STATE", state.name());
        boolean requiresApproval = classification.risk() == Risk.HIGH
                || classification.suggestedAction() != ActionType.NO_ACTION
                || classification.suggestedAction() == ActionType.ESCALATE_HUMAN;
        if (requiresApproval && hasSideEffect(classification.suggestedAction())) {
            ToolRecord draft = tools.draftChangeOrder(extraction.orderId(),
                    classification.suggestedAction().name());
            observations.add(draft.observation());
            audit.record(caseId, "DRAFT_ONLY", "副作用动作仅生成草稿，未执行");
        }
        String status = requiresApproval ? "PENDING_APPROVAL" : "AUTO_RESOLVED";
        return finish(caseId, extraction, classification, observations, requiresApproval, status, t0);
    }

    private Decision finish(String caseId, Extraction e, Classification c,
                            List<ToolObservation> obs, boolean approval, String status, long t0) {
        audit.record(caseId, "DONE", status + " approved=false elapsed=" + (System.currentTimeMillis() - t0) + "ms");
        return new Decision(caseId, e, c, List.copyOf(obs), approval, false, status,
                System.currentTimeMillis() - t0);
    }

    private static boolean hasSideEffect(ActionType a) {
        return a == ActionType.CHANGE_DELIVERY || a == ActionType.SPLIT_ORDER
                || a == ActionType.REPLENISH || a == ActionType.SWITCH_SUPPLIER;
    }

    private List<String> validate(Extraction e) {
        List<String> v = new ArrayList<>(e.missingFields() == null ? List.of() : e.missingFields());
        if (e.orderId() == null || !e.orderId().matches("SO-\\d{4}-\\d{4}")) v.add("orderId 格式");
        if (e.quantity() == null || e.quantity() <= 0 || e.quantity() > 100000) v.add("quantity 范围");
        if (e.price() == null || e.price() <= 0) v.add("price 范围");
        return v;
    }

    /** 规则层：返回 null 表示规则无法判定，交给模型。 */
    @SuppressWarnings("unchecked")
    private Classification ruleClassify(Extraction e, String rawText,
                                        Object order, Object inv, Object supplier) {
        String text = rawText == null ? "" : rawText;

        // 交期延迟：文本明确声明 或 交期已过
        if (text.contains("延迟") || text.contains("延期") || text.contains("推迟")
                || (e.deliveryDate() != null && LocalDate.parse(e.deliveryDate()).isBefore(LocalDate.now()))) {
            return new Classification(ExceptionType.DELAY, ActionType.CHANGE_DELIVERY,
                    Risk.HIGH, 0.95, "交期延迟/已过期，需改交期并人工审批");
        }
        // 库存不足
        if (inv instanceof Map<?, ?> m && m.get("available") instanceof Number avail
                && e.quantity() != null && avail.intValue() < e.quantity()) {
            return new Classification(ExceptionType.SHORTAGE, ActionType.REPLENISH,
                    Risk.HIGH, 0.95, "可用库存 " + avail + " < 订单量 " + e.quantity());
        }
        // 价格异常：与订单单价偏离超过 5%
        if (order instanceof Map<?, ?> m && m.get("price") instanceof Number contractPrice
                && e.price() != null && contractPrice.intValue() > 0
                && Math.abs(e.price() - contractPrice.intValue()) / (double) contractPrice.intValue() > 0.05) {
            return new Classification(ExceptionType.PRICE_ANOMALY, ActionType.ESCALATE_HUMAN,
                    Risk.HIGH, 0.9, "单价偏离合同价超过 5%，需重新审批");
        }
        // 仓库不匹配
        if (text.contains("仓库") && (text.contains("不符") || text.contains("错发") || text.contains("不一致"))) {
            return new Classification(ExceptionType.WAREHOUSE_MISMATCH, ActionType.SPLIT_ORDER,
                    Risk.MEDIUM, 0.85, "仓库信息不一致，建议拆单核对");
        }
        // 供应商准时率低且文本提到交期风险
        if (supplier instanceof Map<?, ?> m && m.get("onTimeRate") instanceof Number rate
                && rate.doubleValue() < 0.9 && (text.contains("交期") || text.contains("供应"))) {
            return new Classification(ExceptionType.DELAY, ActionType.SWITCH_SUPPLIER,
                    Risk.HIGH, 0.8, "供应商准时率 " + rate + " 偏低，建议评估换供应商");
        }
        if (text.contains("对账") || text.contains("账单")) {
            return new Classification(ExceptionType.RECONCILIATION, ActionType.ESCALATE_HUMAN,
                    Risk.MEDIUM, 0.8, "对账差异需人工核对");
        }
        return null;
    }
}
