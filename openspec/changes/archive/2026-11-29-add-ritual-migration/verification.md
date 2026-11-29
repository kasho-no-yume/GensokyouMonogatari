# add-ritual-migration 最终自动回归与验收记录

以下首先保留首轮验收结果；新增「放置即显示投影」需求的补充验收见文末，后续统计以补充记录为准。

## 验收结论

2026-11-29，本变更的服务端自动回归通过：迁移 GameTest **35/35**、无尽藏前置回归 **12/12**、完整构建内 JUnit **1564/1564**（其中迁移专项 **7/7**），均无失败或跳过；严格 OpenSpec 校验通过，发布包不含测试类和测试模板。

**全仓语言审计仍返回 1，不能宣称所有仓库检查全绿。** 其 4 个英文独有键及 32 个配方中文缺键与基线 `HEAD` 完全相同；迁移相关 27 个语言键中英均完整。本次未扩展修改无关词条。客户端交互和真实进程强杀/断电未在本轮实测，边界见下文。

任务 4.2 的集成覆盖与 4.3 的运行检查、实测记录已完成；本记录没有将语言审计存量缺口或未执行的实机检查登记为通过，也没有自动归档变更。

## 环境与基线

- 工作目录：`D:\code\Gensokyou`，Windows / PowerShell，JDK 21（`F:/application/jdk-21`）。
- Minecraft 1.21.1、NeoForge 21.1.248。
- 基线提交：`7e5aef81eb421dece419fa5611f40a194a8bdc9d`；被测对象是其上已有的未提交工作区，包含 `fix-wujinzang-downgrade` 前置实现，并非该提交的干净检出。
- 所有 Gradle 调用均经过 `tools/gradle_task.ps1`。迁移与无尽藏分别使用独立的 `build/migration-gametest-run`、`build/wujinzang-gametest-run`，未使用玩家日常存档。

## 本轮补齐

1. 新增拆除入口的菜单、距离、建造权限及保护事件拒绝测试，确认拒绝时不产生预留、不改源结构、不掉凭证。
2. 新增目标放置/拆障保护事件测试，确认连续右击也不能绕过保护，原凭证仍可重试。
3. 新增从实际磁盘区块 NBT 重建打包方块、目标核心和藏晶的测试；账本同样从 `.dat` 重载，验证配置/组件库存、归属、完成回执和防重放。
4. 新增模板指纹不兼容、库存超出容量时的整体验证，确认拒绝后凭证、现场和原始库存证据保留。
5. 将长计数用例提升为同一藏晶内两个类型各 20 亿、合计 **40 亿**，明确跨越 `Integer.MAX_VALUE`；增加稳定晶位对应的 TYPED/TOTAL 分组断言。
6. 增加 `unpack_drops_spawned` 中断点；目标中断测试放置真实泥土障碍，检查展开发布、重载对账和重复对账均不重复掉物。持久化边界由 13 个增为 14 个。
7. 补充持续高电平、真实下降沿及后续真实上升沿通知的断言。
8. 在 `verifyNoTestContent` 的禁止前缀中加入 `data/gensokyou_migration/`，与现有 jar 排除规则一致，防止后续修改将迁移测试模板带入发布包。

## 命令与实测证据

以下日志位于被 gitignore 的构建目录；本 Markdown 保留结论与测试范围，构建目录清理后可按命令重跑。

| 检查 | 结果 | 本轮证据 |
| --- | --- | --- |
| `openspec validate add-ritual-migration --strict` | 通过，退出码 0 | `Change 'add-ritual-migration' is valid` |
| `python -X utf8 tools/lang_audit.py` | **未通过，退出码 1；基线缺口未增加** | `build/agent-logs/20261129-ritual-migration-language.json` 包含完整输出、36 个缺键及基线对比 |
| 迁移语言键及新增键核对 | 通过 | 迁移相关 27 个键，缺中文 0、缺英文 0；本工作区新增键缺中文 0 |
| `tools/gradle_task.ps1 runGameTestServer -PmigrationTestsOnly -TimeoutSec 240` | **35/35** 必选测试通过，Gradle 成功 | `build/agent-logs/20261129-162014-runGameTestServer.log`；测试耗时 1.065 min，Gradle 1m30s |
| `tools/gradle_task.ps1 runGameTestServer -PwujinzangTestsOnly -TimeoutSec 180` | **12/12** 必选测试通过，Gradle 成功 | `build/agent-logs/20261129-161432-runGameTestServer.log`；测试耗时 5.826s，Gradle 26s |
| `tools/gradle_task.ps1 build -TimeoutSec 240` | **BUILD SUCCESSFUL**；JUnit **1564/1564**，244 个 suite，失败/错误/跳过均为 0 | `build/agent-logs/20261129-162202-build.log`；`build/test-results/test/TEST-*.xml`；Gradle 2m47s |
| 迁移专项 JUnit XML 汇总 | **7/7**，无失败/错误/跳过 | `MigrationLedgerTest` 3、`MigrationStructureTest` 3、`MigrationSavedStateTest` 1 |
| `verifyNoTestContent` 与独立 jar 目录核对 | 通过 | `build/libs/gensokyou-1.0.0.jar` 不含 `testkit/`、`data/gensokyou_migration/`、`data/gensokyou_wujinzang/` |
| 指导书生成一致性 | 通过 | 将 `build_migration_entry()` 输出定向到隔离临时目录，与现有 `packed_ritual.json` 对比，标准化换行后逐字相同；未重生成无关条目 |

无尽藏回归中的两条 `compatibility preservation failed` / `AccessDeniedException` 来自 `preservationFailureDefersCleanupAndRetries` 主动创建 `.pending` 同名目录的故障注入；测试验证保留源数据、延迟清理及恢复写权限后重试。这两条不是未处理的测试失败。

首轮生成 jar 的 SHA-256：`8915d8dd7219b762eb06f8dec6c7cbe74dd5d1ac2e52a452ca6627cbe8728900`。它仅标识首轮本地构建产物，不表示已发布，也不是后续增量构建产物的摘要。

## 集成覆盖对应

迁移套件共 21 个显式 GameTest 和 14 个动态边界用例；实现位于 `src/main/java/com/bitsson/gensokyou/testkit/scenario/MigrationGameTests.java`。

| 要求 | 已运行的用例/断言 |
| --- | --- |
| 混料、普通缓存、组件、长计数、模式/分组及重复凭证 | `vaultLongCountsComponentsMixedMaterialsAndDuplicateVoucher`；同晶总量 40 亿，命名剑组件、稳定晶位、缓存 1234、重复展开不追加 |
| 同存档跨维度与新归属 | `crossDimensionRestoresPhysicalInventoryAndNewBinding`；末地新维度/新坐标绑定，旧位置为空，共享主世界账本 |
| 降级后的独立藏晶不迁移 | `downgradeIndependentCrystalsStayAtSource`；3→2 阶，退出晶位与库存 321 原位保留，不进入源计划 |
| 遗留恢复未完成拒绝 | `unresolvedLegacyRefusesWithoutChangingAnything`；旧核心暂存及前置恢复账本未解记录均拒绝 |
| 人形取消、强制中断及库存 | `dollDraftTasksProjectionAndFullInventoryAreSeparated`；取消不改任务/投影，打包仅掉一只人形及其完整库存，展开保留草稿、清空任务、停止运行 |
| 已投入造化材料不退款 | `investedCraftFlightsAreNotRefundedByMigration`；已投入实体消耗，账本重载后仍阻止晚加载实体退款 |
| 障碍变化与容器保护 | `obstacleChangesRequireNewConfirmationAndContainersAreProtected`；变化重新确认，箱子不强拆，正常障碍掉落一次 |
| 源/目标写入失败回退 | `packingFailureRestoresSlotsAndDoesNotPublishDrops`、`expansionFailureRestoresPackageAndObstacleWithoutDrops`；回退原槽、包及障碍，不发布未提交掉落 |
| 中间态访问锁与目标回执 | `interruptedSourceAndTargetRemainLockedAfterLedgerReload`、`interruptedTargetReceiptCannotBeAccessedOrReplayed`；磁盘账本重载后仍限制访问且保留原始证据 |
| 原版容器与装饰 | `vanillaContainerSlotsAreDroppedOnceAndProgressCleared`、`bannerPatternsSurviveRealMigration`、`decoratedPotKeepsSherdsButDropsContainerContent`；熔炉清进度、旗帜图案/陶片保留、容器物品只掉一次 |
| AIR 与支撑 | `airConstraintIsPartOfObstacleConfirmation`、`missingSupportIsRejectedBeforeAnyWrites`；AIR 障碍须确认，花/沙子缺支撑拒绝，最终布局提供支撑时允许 |
| 挖掘保凭证与持续红石 | `packageMiningAndPersistentRedstoneKeepIdentityAndStoppedState`；挖掘掉落同 UUID，高电平初始化且保持停止，真实降/升沿被检测 |
| 服务端权限与保护 | `unauthorizedOrProtectedPackingNeverMutatesSource`、`protectedPlacementAndObstacleBreakKeepVoucherRetryable`；拒绝菜单伪调用/越距/无建造权及被保护的源/目标位置 |
| 封装后保存、目标保存及核销重载 | `sealedVoucherAndCompletedReceiptsSurviveDiskReconstruction`；重建实际保存的包/核心/藏晶，保留组件库存、归属与回执，重载后重复凭证不生效 |
| 模板/容量不兼容 | `incompatibleTemplateOrCapacityNeverConsumesVoucher`；整份预检拒绝、不落残缺结构、不核销、不喷库存 |

纯逻辑用例另覆盖旋转、稀疏状态差异、IGNORE 不写入、模板变化/未知方块/未知属性拒绝、凭证仅含紧凑概要、各账本状态重载规则、重复 UUID/未来格式拒绝，以及负坐标五位区块调色板的补齐位读取。

## 持久化边界结果

每个用例在真实事务对应 checkpoint 抛出专用 `Error` 中断正常后续步骤，从磁盘 `.dat` 重载账本，再执行两次对账。目标边界均使用有真实掉落的泥土障碍。测试确认原始快照保留、状态符合下表，重复对账不追加凭证或清障掉落。

| 方向 | checkpoint | 重载并对账后 | 发布行为 |
| --- | --- | --- | --- |
| 打包 | `pack_reserved` | `CANCELLED` | 现场等于原快照，取消预留，不发布 |
| 打包 | `source_removed` | `FROZEN` | 无可靠提交证明，不补发 |
| 打包 | `source_persisted` | `FROZEN` | 账本尚不能证明源提交，不补发 |
| 打包 | `pack_committed` | `SEALED` | 可证明未开始发布，仅补发一次凭证 |
| 打包 | `pack_publish_reserved` | `FROZEN` | 发布结果不确定，不重发 |
| 打包 | `pack_drops_spawned` | `FROZEN` | 已有掉落保留，不重发 |
| 打包 | `sealed` | `SEALED` | 已封装凭证可继续使用，不重发 |
| 展开 | `target_reserved` | `SEALED` | 现场仍是包及原障碍，取消目标预留 |
| 展开 | `target_written` | `FROZEN` | 目标提交尚无可靠证明，不发布 |
| 展开 | `target_persisted` | `FROZEN` | 尚未记录可恢复提交阶段，不发布 |
| 展开 | `target_committed` | `COMPLETED` | 可证明未开始发布，仅发布一次泥土掉落 |
| 展开 | `unpack_publish_reserved` | `FROZEN` | 发布结果不确定，不重发 |
| 展开 | `unpack_drops_spawned` | `FROZEN` | 已有一份泥土掉落，不重发 |
| 展开 | `completed` | `COMPLETED` | 保留核销墓碑及一份既有掉落，不重发 |

## 剩余限制与后续抽验

1. **全仓语言基线未清。** `gensokyou.book.entry.{monsters_fairies,preface,rituals_basics,term_basics}.p2` 共 4 个键只存在于英文，另有 32 个 `jei.gensokyou.recipe.*` 缺中文。JSON 证据保存完整键名；与上述基线提交一致。修复属于另一次语言补全，不应在本记录中写成审计通过。
2. **不等同于强杀/断电测试。** 14 个边界用例验证真实写入流程、磁盘账本重载和对账；新增用例还从实际保存的区块 NBT 重建 BE，但没有杀掉 JVM 后重启整个服务器，也没有模拟操作系统缓存丢失、磁盘损坏或实体分区部分写入。SavedData、区块和实体文件仍不是跨文件原子事务；未知现场冻结且不自动重发是预期策略。
3. **客户端/多人交互尚需实机抽验。** 本轮为 headless GameTest，未做 GUI 像素与鼠标检查。发版前应在非启停普通面板和无尽藏终端核对按钮/tooltip/风险确认与既有按钮不遮挡，并用真实玩家验证终端临时合成槽、光标物品及多人菜单关闭后的物品守恒。
4. **兼容范围有边界。** 保护测试使用 NeoForge 放置/破坏事件取消，并未遍历第三方领地插件；支撑测试覆盖花和重力方块，旗帜以真实仪式迁移覆盖，未枚举所有方块与全部仪式阶级。熔炉、旗帜、陶罐已跑完整迁移；高炉/酿造台的每种加工状态没有独立穷举。
5. **正常使用约束仍有效。** 包只在同存档使用；模板、材料注册或容量不兼容时保留包并拒绝，不能自动替换或截断。不确定冻结记录需连同源/目标区块、回执和实体证据核查，不应直接改为可领取状态。

自动化任务已闭环；若验收口径要求全仓语言审计为 0、真实客户端和真实进程崩溃实测全部完成，应在完成对应后续项后再签署发版验收。

## 2026-11-29 补充验收：放下打包仪式即显示投影

### 已实现行为

- 有效包放置后通过 BE 更新及首次区块追踪取得布局，不依赖先右击或手持构建器；重新加载包后可从账本重新生成相同布局。
- 使用服务端展开计划的实际 BlockState、相对坐标、AIR 约束和生成藏晶位置，不按默认模板重新猜材料；重复状态用调色板去重，不下发配置、库存或完整账本，也不把派生预览写进存档或物品组件。
- 普通模型显示白色半透明投影，非普通模型的晶位等用白色线框表示。所有已占用目标位置显示红色提示，包括同材质、AIR 与晶位；包本身不算冲突。占用变化由客户端每帧查询当前现场更新，不增加持续同步包。
- 独立 BER 的渲染包围盒覆盖整个布局，并通过每帧弱引用队列将绘制安排到 `AFTER_TRANSLUCENT_BLOCKS`，与已有构建器投影保持相同阶段，避免先画投影再被水面覆盖。包移除、展开或区块卸载后随 BE 停止渲染；队列在每帧绘制时清空并核验当前世界与 BE 身份，不持有跨世界的投影会话。
- 预览不创建障碍确认、不拆方块、不发布掉落、不核销凭证；第一次右击遇障碍仍只建立确认。同步时未知、已核销或不兼容凭证不发送投影布局。

### 已运行验证

| 检查 | 结果 | 证据 |
| --- | --- | --- |
| wrapper `test --tests 'com.bitsson.gensokyou.ritual.migration.*'` | 成功；新增 4 个预览单元测试，迁移专项合计 11 项 | `build/agent-logs/20261129-165736-test.log` |
| wrapper `runGameTestServer -PmigrationTestsOnly -TimeoutSec 240` | **37/37** 必选测试通过，Gradle 成功；含原有 14 个持久化边界 | `build/agent-logs/20261129-165809-runGameTestServer.log`；GameTest 1.733 min，Gradle 2m11s |
| wrapper `build -TimeoutSec 240` | **BUILD SUCCESSFUL**；JUnit **1568/1568**，245 个 suite，失败/错误/跳过均为 0；迁移专项 **11/11**，发布包隔离检查通过 | `build/agent-logs/20261129-170144-build.log`；Gradle 3m38s；`build/test-results/test/TEST-*.xml` |
| wrapper `compileJava jar verifyNoTestContent -TimeoutSec 180` | 最后仅调整客户端绘制阶段后，重新编译与打包检查通过；未重复运行不涉及该绘制阶段的服务端/JUnit 套件 | `build/agent-logs/20261129-170547-compileJava.log`；Gradle 6s |
| 严格 OpenSpec 校验 | 通过 | `openspec validate add-ritual-migration --strict` |

新增 `MigrationPreviewTest` 覆盖：调色板/相对坐标/准确状态往返、只读布局、同材质与 AIR 占用实时变化、包自身排除、不读取未加载格、非法数组/调色板索引/重复位置/未知状态整体拒绝，以及完整渲染包围盒。

新增集成用例 `placedPackageSyncsOnlyExactGeometryAndMarksCrystalOccupancy`、`previewMarksAirAndSameMaterialWithoutConfirmingExpansion`；同时增强 `sealedVoucherAndCompletedReceiptsSurviveDiskReconstruction`，检查磁盘重建后重新同步布局，以及已核销凭证不再生成新预览。

补充实现的最终本地 jar SHA-256：`6cd3c5e8fdb430666fbe8134b21d4c49d3b7970da2732fc498ff2c24fc5a8335`，仅标识本次构建，不表示已发布。

本补充不增加玩家可见语言键，首轮记录的 36 个全仓语言基线缺口不变。上述测试核验数据同步、分类和交互语义；尚未在真实图形客户端逐像素检查透明混合、跨屏边缘可见性或与其他渲染模组的兼容，不能将其记为视觉验收已通过。

## 2026-11-29 补充验收：冲突标记清理与物品提示

- 展开障碍提示现在按来源打包方块单独分组；移除该方块时向当前维度客户端发送定向清理，不会抹掉构建器或其他打包方块的红框。
- 打包仪式物品 tooltip 仅显示仪式种类与阶级；使用和存档限制仍在指导书说明。

| 检查 | 结果 | 证据 |
| --- | --- | --- |
| wrapper `build` | BUILD SUCCESSFUL；JUnit 1569/1569，246 suites，失败/错误/跳过均为 0 | `build/agent-logs/20261129-174648-build.log`、`build/test-results/test/` |
| wrapper `runGameTestServer -PmigrationTestsOnly -TimeoutSec 300` | 37/37 必选迁移 GameTest 通过 | `build/agent-logs/20261129-175030-runGameTestServer.log` |
| 严格 OpenSpec 校验 | 通过 | `openspec validate add-ritual-migration --strict` |
| 语言审计 | 退出码 1；仍为既有基线的 4 个 en-only 键及 32 个数据派生 zh 缺键，本次 tooltip 键无缺失 | `python tools/lang_audit.py` |

新增 `MigrationConflictGroupsTest` 验证来源独立清理、重叠冲突保留及过期回收。以上自动验证未替代真实客户端视觉抽验。
