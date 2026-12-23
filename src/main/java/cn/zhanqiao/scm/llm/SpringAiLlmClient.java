package cn.zhanqiao.scm.llm;

import cn.zhanqiao.scm.domain.Models.*;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 可选实现：打开 scm.llm.enabled=true 并提供 spring.ai.openai.base-url / api-key 后启用，
 * 用 Spring AI 的 ChatClient 做结构化输出。凭据只来自配置/环境变量，不落代码库。
 * 可指向任何 OpenAI 兼容端点；本项目不绑定具体厂商。
 */
@Component
@ConditionalOnProperty(prefix = "scm.llm", name = "enabled", havingValue = "true")
public class SpringAiLlmClient implements LlmClient {

    private final ChatClient chatClient;

    public SpringAiLlmClient(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    @Override public String name() { return "spring-ai-openai-compatible"; }

    @Override
    public Extraction extract(String rawText) {
        return chatClient.prompt()
                .system("把订单/供应商回复抽取为结构化字段。只输出 JSON，缺失字段留空。")
                .user(rawText)
                .call()
                .entity(Extraction.class);
    }

    @Override
    public Classification classify(Extraction e, List<ToolObservation> observations) {
        return chatClient.prompt()
                .system("根据抽取字段与工具观测结果判断异常类型和建议动作。只输出 JSON。")
                .user("extraction=" + e + "\nobservations=" + observations)
                .call()
                .entity(Classification.class);
    }
}
