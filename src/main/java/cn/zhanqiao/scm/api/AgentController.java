package cn.zhanqiao.scm.api;

import cn.zhanqiao.scm.agent.AuditLog;
import cn.zhanqiao.scm.agent.ScmOrchestrator;
import cn.zhanqiao.scm.domain.Models.AnalyzeRequest;
import cn.zhanqiao.scm.domain.Models.Decision;
import cn.zhanqiao.scm.eval.EvaluationService;
import cn.zhanqiao.scm.llm.LlmClient;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class AgentController {

    private final ScmOrchestrator orchestrator;
    private final EvaluationService evaluation;
    private final AuditLog audit;
    private final LlmClient llm;

    public AgentController(ScmOrchestrator orchestrator, EvaluationService evaluation,
                           AuditLog audit, LlmClient llm) {
        this.orchestrator = orchestrator;
        this.evaluation = evaluation;
        this.audit = audit;
        this.llm = llm;
    }

    public record AnalyzeBody(@NotBlank String rawText) {}

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "ok");
        m.put("service", "scm-agent");
        m.put("llmClient", llm.name());
        m.put("dataPolicy", "synthetic-only");
        return m;
    }

    @PostMapping("/agent/analyze")
    public Decision analyze(@Valid @RequestBody AnalyzeBody body) {
        return orchestrator.analyze("CASE-" + UUID.randomUUID().toString().substring(0, 8),
                body.rawText());
    }

    @GetMapping("/eval/run")
    public EvaluationService.Report eval() throws Exception {
        return evaluation.run();
    }

    @GetMapping("/audit")
    public List<String> audit(@RequestParam(defaultValue = "30") int limit) {
        return audit.recent(limit);
    }
}
