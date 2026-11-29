# fix-wujinzang-downgrade 验证记录

日期：2026-11-29。

## 最终结果与复现

```powershell
.\tools\gradle_task.ps1 build test --tests '*ritual.*' --tests '*Crystal*' runGameTestServer --project-prop wujinzangTestsOnly --project-prop gameTestDirectory=build/wujinzang-gametest-verified -TimeoutSec 180
openspec validate fix-wujinzang-downgrade --strict
python -X utf8 tools/lang_audit.py
git diff --check
```

- wrapper 构建成功，退出码 0，Gradle 报告 `BUILD SUCCESSFUL in 36s`。日志：`build/agent-logs/20261129-144513-build.log`。
- JUnit 回归范围为仪式包及名称含 Crystal 的测试；392 个用例通过，0 失败、0 错误、0 跳过。XML 结果位于 `build/test-results/test/`。
- 无尽藏 GameTest：12/12 required tests 通过，测试耗时 7.414 秒；随后完成保存，出现 `Game test server shutting down`，进程正常退出。
- `verifyNoTestContent` 通过；发布产物 `build/libs/gensokyou-1.0.0.jar` 排除了测试类和 `data/gensokyou_wujinzang/` 测试模板。
- OpenSpec 严格校验通过。
- `git diff --check` 通过。
- 全仓语言审计退出码 1，原因是基线已缺少 4 个指导书 `.p2` 中文键和 32 个造化配方名称键；与 `git show HEAD:<lang 路径>` 比对得到相同缺项。本 change 新增的 3 个语言键在中英文中均存在，未新增缺键。未为本次收尾修改其他能力的翻译。

这是本 change 的针对性构建与回归结果，不代表全库单测通过。首次未过滤的构建运行到了弹幕 `ProgramBlue1Test.continuousDerivedPublicationUsesDecisionsWithoutCheckpointStormOrGhosts` 长回放，取线程栈确认其仍在执行后结束了本会话启动的该测试进程，改为上述范围；未将该次运行记为通过。未进行客户端视觉验收。

## 本轮修复

1. 修复真实关停卡死：原 `releaseForceLoads` 在区块卸载回调中通过 `level.getBlockEntity` 检查替代核心，引发对同一正在卸载区块的同步加载。线程栈停在 `ServerChunkCache.getChunk → releaseForceLoads → setRemoved → ServerLevel.unload → stopServer`。现使用 `getChunkNow` 和已加载区块内的 BE 查询，保持替代核心的票不被旧回调释放，同时不触发加载。修复后连续两轮 GameTest 均正常保存并退出。
2. 补齐 GameTest，使用真实匹配器和实际展开后的 pattern 搭建图案；图案切换夹具不再漏放四重对称展开的结构块。
3. 消除 JUnit 分组运行的注册表初始化顺序依赖：新增测试专用的自动发现扩展，统一调用已有 `MinecraftTestBootstrap.ensureStarted()`。修复前分组执行产生 `Not bootstrapped` 连锁失败，修复后同组 392 个用例全部通过。
4. 无尽藏测试默认使用独立世界目录，并允许 `gameTestDirectory` 覆盖；不终止先前已存在的其他测试进程。发布包守卫增加专用测试命名空间。

## 回归覆盖

| 场景 | 测试 |
| --- | --- |
| 坐标求差、规范序变化、负坐标区块与核心去重 | `VaultPositionsTest` |
| NBT 键序不影响来源指纹，长计数与类型差异保留，原始记录与完成墓碑往返、重复 UUID 拒绝 | `WujinzangRecoveryTest` |
| 3→2 降级，实际库存与组件、模式原位留存，独立期间存取后重新接入，外核冲突停机，完全失效 | `downgradeReattachOwnershipAndLoss` |
| 当前托管集合恰为低阶晶位，旧核心代理与构建器无法读取独立高阶藏晶 | `downgradeReattachOwnershipAndLoss` |
| 重载首扫低阶，不按旧 segment 错移库存；无运行时 match 拆核保全旧库存 | `reloadLowerTierOtherPatternAndUnformedRemoval` |
| 已启用存档重载遇障碍，在运行扣费前停机；冲突解除不自动启动 | `reloadConflictStopsBeforeRunningAndRequiresStart` |
| 卸载只释放票、持久绑定保留；旧 BE 代理、独立菜单和 capability 随归属失效；成型核心拆除 | `unloadReloadAndMenusRespectCurrentCustody` |
| 当前 match 已换图案仍清旧状态，首扫其他图案/完全失配，未解决恢复记录跨图案可查 | `patternSwitchAndFirstReloadScanPreserveHistory` |
| 两核心共用区块，释放 A 不影响 B 和已有 `/forceload` | `ticketsAreOwnedAndDoNotRemoveGlobalLoads` |
| 票集合去重、卸载/重载幂等，遗留全局条目保留并产生诊断 | `ticketReloadDeduplicationAndLegacyAudit` |
| 旧目标非空、容量不足、来源位置证据不足时冻结并保留完整原始 NBT | `recoveryConflictsCapacityAndEvidenceRemainIntact` |
| 接管后清源前中断复用 UUID，目标落盘后继续核销，取空后旧源重现不重放，预留后无回执冻结 | `recoveryReceiptsAndInterruptedWrites` |
| 核销后开放访问前中断，实际文件/区块读回保留组件与长计数；回执与内容不一致冻结 | `recoveryCompletionAndUncertainReceiptsAfterReload` |
| 无当前 match 的核心保全写盘失败取消拆除、保留源与历史绑定、延后新图案；后续重扫以同一身份完成清理 | `preservationFailureDefersCleanupAndRetries` |
| 恢复中库存被核心聚合及旧自动化代理排除，磁盘重载后门控仍有效，持久核销后仅出现一份库存 | `recoveryAccessGateAlsoExcludesCoreAggregation` |

恢复边界测试直接读回主世界账本文件和区块中的库存/回执 NBT，不把 `setDirty()` 当作持久化确认。保全失败测试主动占用隔离世界的 `.dat.pending` 路径，相关 `AccessDeniedException` 日志为预期注入；外网认证公钥请求失败不影响这些离线 GameTest 的通过与正常退出。

## add-ritual-migration 前提

- 降级后持久化 `Seg` 与当前低阶有效晶位集合相等；退出集合的藏晶独立保留，不计入聚合，构建器和旧核心代理也不能访问。迁移可从当前实际有效晶位逐一核验归属后读取内容，不能读取旧高阶独立藏晶。
- 核心图案改变及旧状态清空后，`WujinzangRecovery.get(level).unresolved(level, corePos)` 仍返回同一来源记录 UUID、状态与原因；后续迁移应以查询非空拒绝打包。
- 这些前提已有回归验证。本 change 不实现迁移打包、展开或其凭证账本。
