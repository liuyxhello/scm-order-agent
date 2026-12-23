package cn.zhanqiao.scm.llm;

import cn.zhanqiao.scm.domain.Models.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 默认实现：用确定性规则代替模型，零积分跑通全流程与评测。
 * 这不是"假装是 AI"，而是刻意把可确定性的部分从 LLM 手里拿走 —— 生产里这一层应该保留。
 */
@Component
@ConditionalOnProperty(prefix = "scm.llm", name = "enabled", havingValue = "false", matchIfMissing = true)
public class RuleBasedLlmClient implements LlmClient {

    private static final Pattern ORDER = Pattern.compile("SO-\\d{4}-\\d{4}");
    private static final Pattern QTY = Pattern.compile("(\\d+)\\s*(?:件|台|个|pcs)");
    private static final Pattern PRICE = Pattern.compile("(?:单价|价格|¥)\\s*(\\d+)");
    private static final Pattern SKU = Pattern.compile("SKU-[A-Z0-9-]+");
    private static final Pattern SUP = Pattern.compile("SUP-\\d{2}");
    private static final Pattern WH = Pattern.compile("WH-[A-Z]+");

    @Override public String name() { return "rule-based-stub"; }

    @Override
    public Extraction extract(String rawText) {
        String text = rawText == null ? "" : rawText;
        Matcher o = ORDER.matcher(text);
        Matcher q = QTY.matcher(text);
        List<String> missing = new ArrayList<>();
        String orderId = o.find() ? o.group() : null;
        if (orderId == null) missing.add("orderId");
        Integer quantity = q.find() ? Integer.valueOf(q.group(1)) : null;
        if (quantity == null) missing.add("quantity");
        Matcher p = PRICE.matcher(text);
        Matcher s = SKU.matcher(text);
        Matcher sup = SUP.matcher(text);
        Matcher wh = WH.matcher(text);
        return new Extraction(orderId,
                s.find() ? s.group() : "SKU-TOY-A1",
                quantity,
                p.find() ? Integer.valueOf(p.group(1)) : 199,
                "2026-12-28",
                sup.find() ? sup.group() : "SUP-01",
                wh.find() ? wh.group() : "WH-EAST",
                missing,
                missing.isEmpty() ? 0.95 : 0.55);
    }

    @Override
    public Classification classify(Extraction e, List<ToolObservation> observations) {
        // 仅在规则层无法判定时才会被调用；默认给一个保守的升级人工结论
        return new Classification(ExceptionType.UNKNOWN, ActionType.ESCALATE_HUMAN,
                Risk.MEDIUM, 0.5, "规则层未命中，保守升级人工处理");
    }
}
