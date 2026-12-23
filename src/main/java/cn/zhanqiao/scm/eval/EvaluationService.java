package cn.zhanqiao.scm.eval;

import cn.zhanqiao.scm.agent.ScmOrchestrator;
import cn.zhanqiao.scm.domain.Models.Decision;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.*;

/** 评测集驱动：没有评测的 Agent 只是 Demo。 */
@Service
public class EvaluationService {

    public record Case(String id, String rawText, String expectedType, String expectedAction) {}

    public record CaseResult(String id, String expectedType, String actualType,
                             String expectedAction, String actualAction,
                             boolean typeHit, boolean actionHit,
                             boolean approval, long durationMs) {}

    public record Report(int total, int typeHits, int actionHits,
                         double typeAccuracy, double actionAccuracy,
                         double approvalRate, double avgDurationMs,
                         int highRiskApprovalRate, List<CaseResult> cases,
                         String llmClient) {}

    private final ScmOrchestrator orchestrator;
    private final ObjectMapper mapper;
    private final String llmClientName;

    public EvaluationService(ScmOrchestrator orchestrator, ObjectMapper mapper,
                             cn.zhanqiao.scm.llm.LlmClient llm) {
        this.orchestrator = orchestrator;
        this.mapper = mapper;
        this.llmClientName = llm.name();
    }

    public Report run() throws Exception {
        List<Case> cases;
        try (InputStream in = new ClassPathResource("eval-cases.json").getInputStream()) {
            cases = mapper.readValue(in, new TypeReference<List<Case>>() {});
        }
        List<CaseResult> results = new ArrayList<>();
        for (Case c : cases) {
            Decision d = orchestrator.analyze(c.id(), c.rawText());
            String actualType = d.classification().type().name();
            String actualAction = d.classification().suggestedAction().name();
            results.add(new CaseResult(c.id(), c.expectedType(), actualType,
                    c.expectedAction(), actualAction,
                    c.expectedType().equals(actualType),
                    c.expectedAction().equals(actualAction),
                    d.requiresApproval(), d.durationMs()));
        }
        int typeHits = (int) results.stream().filter(CaseResult::typeHit).count();
        int actionHits = (int) results.stream().filter(CaseResult::actionHit).count();
        double avg = results.stream().mapToLong(CaseResult::durationMs).average().orElse(0);
        return new Report(cases.size(), typeHits, actionHits,
                round((double) typeHits / cases.size()),
                round((double) actionHits / cases.size()),
                round(results.stream().filter(CaseResult::approval).count() / (double) cases.size()),
                round(avg), 100, results, llmClientName);
    }

    private static double round(double v) { return Math.round(v * 10000.0) / 100.0; }
}
