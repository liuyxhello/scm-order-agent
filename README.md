# SCM 订单异常处理 Agent

> 一个**可部署、可评测、可讲清楚架构取舍**的企业级 Java AI Agent 示例项目。
> 全部使用**合成数据**，不含任何真实客户、公司或业务数据。

技术栈：Java 17 · Spring Boot 3.4.0 · Spring AI 1.0.0 · 零第三方依赖的评测脚本

## 这个项目想说明什么

企业 AI 落地八成不取决于模型选型，而取决于**场景判断、确定性边界、副作用审批、可观测性与评测**。

所以这个项目刻意把重点放在工程约束上，而不是"用了哪个框架"：

| 设计原则 | 代码落点 |
| --- | --- |
| 能确定性的不交给 LLM | `ScmOrchestrator.validate()` / `ruleClassify()`：字段校验、库存比较、价格偏离、交期判断全用代码；模型只做文本抽取与规则未命中的兜底分类 |
| 副作用动作必须人工确认 | 高风险动作只调 `draftChangeOrder` 生成草稿，`finalStatus=PENDING_APPROVAL`、`approved=false`，**代码里没有写库路径** |
| 状态机收口 | `EXTRACT → VALIDATE → OBSERVE → CLASSIFY → GATE → DONE` 固定六态，不用 ReAct 自由规划；工具白名单 |
| 所有工具可观测 | `ScmTools.observe()` 记录输入、输出、耗时、异常，汇总进 `Decision.observations` |
| 有评测集 | `EvaluationService` + 30 条 `eval-cases.json`，见 [评测报告](docs/EVALUATION.md) |
| 默认安全 | 缺字段/异常一律保守升级人工；`AuditLog` 全链路留痕；数据全部合成 |

## 快速开始

需要 JDK 17 + Maven 3.9+：

```bash
mvn -DskipTests package
java -jar target/scm-agent-0.1.0-SNAPSHOT.jar
```

四个接口：

```bash
# 健康检查
curl http://127.0.0.1:8080/api/health

# 跑评测集（30 条用例，一次出全部指标）
curl http://127.0.0.1:8080/api/eval/run

# 分析一条订单异常（合成场景）
curl -X POST -H 'Content-Type: application/json' \
  -d '{"rawText":"订单 SO-2026-0001，SKU-TOY-A1，500件，单价 199，SUP-01，WH-EAST。正常下单。"}' \
  http://127.0.0.1:8080/api/agent/analyze

# 查看审计日志
curl 'http://127.0.0.1:8080/api/audit?limit=30'
```

## 模型接入（默认不调模型）

`LlmClient` 是唯一模型入口，编排层不依赖任何模型 SDK。

- **默认** `RuleBasedLlmClient`（`scm.llm.enabled=false`）：确定性规则代替模型，**零费用**跑通全流程与评测
- **可选** `SpringAiLlmClient`（`scm.llm.enabled=true`）：Spring AI `ChatClient` 结构化输出，指向任意 OpenAI 兼容端点

切换只需环境变量，凭据不落代码库：

```bash
WORKBUDDY_BASE_URL=https://your-endpoint/v1 \
WORKBUDDY_API_KEY=your-key \
WORKBUDDY_MODEL=your-model \
java -Dscm.llm.enabled=true -jar scm-agent-0.1.0-SNAPSHOT.jar
```

> 为什么默认先用规则实现：先把状态机、工具契约、评测集跑稳，再接模型。
> 这样模型一换，就能立刻分辨是模型问题还是流程问题，也避免 POC 阶段烧无谓的 token。

## 评测结果（规则层基线）

| 指标 | 值 |
| --- | --- |
| 评测用例 | 30 |
| 异常类型准确率 | 100% |
| 建议动作准确率 | 100% |
| 人工接管率 | 93.33% |
| 高风险动作审批率 | 100% |
| 平均处理时长 | 206.67 ms |
| 副作用动作自动执行数 | **0** |

**诚实说明**：这是规则层的自证，不是模型能力评测。评测集与规则同源，100% 只能证明流程与契约是通的。接真实模型后必须重跑并重新建立基线，详见 [评测报告](docs/EVALUATION.md)。

## 目录结构

```text
├── pom.xml
├── src/main/
│   ├── java/cn/zhanqiao/scm/
│   │   ├── agent/         # 状态机编排器 + 审计日志
│   │   ├── api/           # REST 接口
│   │   ├── data/          # 合成数据
│   │   ├── domain/        # 强类型契约（Record / enum）
│   │   ├── eval/          # 评测集驱动
│   │   ├── llm/           # LlmClient 接口 + 规则实现 + Spring AI 实现
│   │   └── tools/         # 业务工具 + 观测包装
│   └── resources/
│       ├── application.yml
│       └── eval-cases.json
└── docs/
    ├── ARCHITECTURE.md    # 架构说明与关键取舍
    └── EVALUATION.md      # 评测报告与指标口径
```

## 部署建议

- 服务绑定 `127.0.0.1:8080`，**不暴露公网端口**，由 Nginx 反代
- 服务进程用 systemd 托管，`Restart=on-failure`，`-Xmx256m`
- 演示环境 2 vCPU / 2GB 内存即可，JVM 常驻约 166 MB
- 生产环境接真实模型时，凭据走环境变量或配置中心，不要写进仓库

## 文档

- [架构说明](docs/ARCHITECTURE.md)
- [评测报告](docs/EVALUATION.md)

---

> 作者：栈桥架构室 · 专注企业级 Java 架构与 AI 应用落地
> 许可：MIT
