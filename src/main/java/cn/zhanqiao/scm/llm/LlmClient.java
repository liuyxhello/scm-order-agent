package cn.zhanqiao.scm.llm;

import cn.zhanqiao.scm.domain.Models.Classification;
import cn.zhanqiao.scm.domain.Models.Extraction;
import cn.zhanqiao.scm.domain.Models.ToolObservation;

import java.util.List;

/** 模型能力的唯一入口：编排层不依赖任何具体模型 SDK。 */
public interface LlmClient {
    String name();
    Extraction extract(String rawText);
    Classification classify(Extraction extraction, List<ToolObservation> observations);
}
