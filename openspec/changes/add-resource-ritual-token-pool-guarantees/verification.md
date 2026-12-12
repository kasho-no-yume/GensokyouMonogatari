## 验证记录

日期：2026-12-12。

| 检查 | 结果 | 证据 |
|---|---|---|
| 定向 JUnit：共享补足、四种信物、独立通道、绵津见及资源模型 | 55 项通过，0 失败、0 错误、0 跳过 | `build/agent-logs/20261212-120031-test.log`；`build/test-results/test/TEST-*.xml` |
| 模型仪式 GameTest：`-PmodelRitualTestsOnly` | 267 项 required 全部通过，wrapper 退出码 0；包含五个物资仪式的 15 个逐阶业务及相关迁移用例 | `build/agent-logs/20261212-120530-runGameTestServer.log`；隔离目录 `build/resource-token-guarantees-gametest/` |
| `python tools/lang_audit.py` | 退出码 0，语言键审计通过 | 本次命令输出 |
| 中英文翻译差异检查 | 每种语言恰好修改四条指定条件行，`%s` 数量占位符保留 | 与 `HEAD` 的 JSON 键值对比 |
| OpenSpec 严格校验 | 通过；8 个修改 Requirement 名称与主规格匹配 | `openspec validate add-resource-ritual-token-pool-guarantees --strict --no-interactive` |
| 差异与编码检查 | `git diff --check` 通过；范围限于结算、必要测试、指定 GUI 名称及本次 change；UTF-8 无 BOM | 本次差异、范围和字节检查 |

实际世界业务断言覆盖原产物及组件保留、逐池缺口件数、合法拆栈、信物留存、灵力不足待机、一次工具／灵力消耗、启停及冷却。绵津见二阶分别强制覆盖埋藏宝藏奖励未触发与触发，检查原奖励、原版物品组件及对应冷却。

本次采用服务端 GameTest 与语言数据审计验证，客户端 GUI 视觉布局尚未另行实测。

复现命令：

```powershell
.\tools\gradle_task.ps1 test --tests '*RitualLootGuaranteesTest' --tests '*SacrificeGensokyouPoolTest' --tests '*OyamatsumiOutputQuotaTest' --tests '*WatatsumiTokenGuaranteeTest' --tests '*ResourceSacrificeModelTest' --tests '*OyamatsumiModelTest'
.\tools\gradle_task.ps1 runGameTestServer -PmodelRitualTestsOnly -PgameTestDirectory=build/resource-token-guarantees-gametest
python tools/lang_audit.py
openspec validate add-resource-ritual-token-pool-guarantees --strict --no-interactive
```
