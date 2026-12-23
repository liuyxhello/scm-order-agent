# 架构说明

## 流程

```mermaid
flowchart TD
    A[订单 / 供应商回复<br/>合成数据] --> B[EXTRACT<br/>LlmClient.extract]
    B --> C{VALIDATE<br/>字段与范围校验}
    C -- 不通过 --> Z[ESCALATE_HUMAN<br/>REJECTED_BY_VALIDATION]
    C -- 通过 --> D[OBSERVE<br/>固定工具序列]
    D --> E{ruleClassify<br/>确定性规则}
    E -- 命中 --> G[CLASSIFY 结果]
    E -- 未命中 --> F[LlmClient.classify<br/>仅此一处调模型]
    F --> G
    G --> H{GATE<br/>高风险/副作用?}
    H -- 是 --> I[生成草稿<br/>PENDING_APPROVAL<br/>approved=false]
    H -- 否 --> J[AUTO_RESOLVED]
    I --> K[AuditLog]
    J --> K
    Z --> K
```

**关键取舍**：不是 ReAct。步骤固定、每次工具调用留痕、结果可回放，才能做评测和排障。模型只在两处出现：把非结构化文本变成 `Extraction`，以及规则未命中时给一个 `Classification`。

## 状态与契约

| 状态 | 输入 | 输出 | 失败行为 |
| --- | --- | --- | --- |
| EXTRACT | 原始文本 | `Extraction` | 规则实现不会抛异常 |
| VALIDATE | `Extraction` | 违规字段列表 | 非空则直接升级人工 |
| OBSERVE | orderId/sku/warehouse/supplierId | 4 条 `ToolObservation` | 工具异常记录进 observation.error，不中断 |
| CLASSIFY | 抽取结果 + 观测 | `Classification` | 规则未命中才调 LLM |
| GATE | `Classification` | `Decision` | 副作用动作仅生成草稿 |
| DONE | — | 审计记录 | — |

所有跨层数据用 Java `Record` / `enum`，让模型输出收敛成强类型；JSON Schema 由 Spring AI 结构化输出处理。

## 工具与观测

每次调用 `ScmTools.observe()` 包一层，产出：

```java
record ToolObservation(String tool, Map<String,Object> arguments,
                       Object result, long durationMs, String error) {}
```

`Decision.observations` 携带全部记录，评测与排障都基于它。生产环境应把 `AuditLog` 换成持久化、不可篡改存储。

## 规则优先的具体判定顺序

1. 交期延迟 / 已过期 → `DELAY` / `CHANGE_DELIVERY`（HIGH）
2. 可用库存 < 订单量 → `SHORTAGE` / `REPLENISH`（HIGH）
3. 单价偏离合同价 > 5% → `PRICE_ANOMALY` / `ESCALATE_HUMAN`（HIGH）
4. 仓库信息不符 → `WAREHOUSE_MISMATCH` / `SPLIT_ORDER`（MEDIUM）
5. 供应商准时率 < 0.9 且文本涉及交期/供应 → `DELAY` / `SWITCH_SUPPLIER`（HIGH）
6. 对账/账单差异 → `RECONCILIATION` / `ESCALATE_HUMAN`（MEDIUM）
7. 以上都不命中 → 交模型兜底（当前规则实现给 `UNKNOWN` / `ESCALATE_HUMAN`）

金额计算、库存判断、权限校验、状态流转全部在代码里，**不交给 LLM**。

## 审批门

`requiresApproval = risk==HIGH || action!=NO_ACTION || action==ESCALATE_HUMAN`

为 true 且动作有副作用（改交期/拆单/补货/换供应商）时，只调用 `draftChangeOrder` 生成 `PENDING_APPROVAL` 草稿，`approved` 恒为 false。**本项目没有任何写库路径**。

## 数据与隐私

- `SyntheticData` 全部为构造数据，3 个订单、4 条库存、2 个供应商、3 条合同条款
- 不含任何真实客户、公司、价格或文档
- 演示服务不在代码库里保存任何凭据

## 部署拓扑

```text
Internet
   │ HTTPS 443
   ▼
Nginx (api.example.com)
   │ proxy_pass 127.0.0.1:8080
   ▼
systemd: scm-agent.service  (Java 17, -Xmx256m)
   │
   └── 规则实现 / 可选 Spring AI ChatClient → OpenAI 兼容端点

同机其他服务略
```
