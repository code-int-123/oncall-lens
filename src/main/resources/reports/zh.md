# 事故报告: {{title}}

- 事故编号: {{incidentId}}
- 服务: {{service}}
- 严重级别: {{severity}}
- 影响范围: {{impact}}
- 状态: {{status}}
- 开始时间: {{startedAt}}
- 发现时间: {{detectedAt}}
- 恢复时间: {{resolvedAt}}
- 时间窗口: {{windowStart}} 至 {{windowEnd}}

## 摘要

{{summary}}

## 时间线

{{#timeline}}- {{at}} [{{kind}}] {{summary}} ({{source}} {{ref}})
{{/timeline}}{{^timeline}}- unknown
{{/timeline}}
## 疑似根因

{{suspectedRootCause.title}}

置信度: {{suspectedRootCause.confidence}}

{{suspectedRootCause.rationale}}

{{suspectedRootCause.disclaimer}}

证据:
{{#suspectedRootCause.evidence}}- {{kind}} / {{source}}: {{summary}} ({{ref}})
{{/suspectedRootCause.evidence}}{{^suspectedRootCause.evidence}}- unknown
{{/suspectedRootCause.evidence}}
## 相似历史事故及修复方式

{{#similarPastIncidents}}- {{incidentId}} {{title}} ({{service}}): {{whatFixedIt}}
{{/similarPastIncidents}}{{^similarPastIncidents}}- unknown
{{/similarPastIncidents}}
## 知识库匹配

{{#kbMatches}}- {{title}} ({{source}}, {{path}}, score {{score}}): {{excerpt}}
{{/kbMatches}}{{^kbMatches}}- unknown
{{/kbMatches}}
## 已采取措施

{{#actionsTaken}}- {{.}}
{{/actionsTaken}}{{^actionsTaken}}- unknown
{{/actionsTaken}}
## 后续事项

{{#followUpActions}}- {{.}}
{{/followUpActions}}{{^followUpActions}}- unknown
{{/followUpActions}}
## 待确认问题

{{#openQuestions}}- {{.}}
{{/openQuestions}}{{^openQuestions}}- unknown
{{/openQuestions}}
## 来源

{{#sources}}- {{.}}
{{/sources}}
{{disclaimer}}
