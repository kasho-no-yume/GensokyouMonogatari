# 2026-11-28 收尾记录

## 范围

按用户要求删除本变更的巨树地牢设计段落、`broken-crown-dungeon` delta spec，以及对应空间、战斗、机关、奖励和试玩任务。后续地牢由用户亲自设计；保留站点和观测接口，不将既有原型视为本次认可的地牢方案。主规格只同步 `magic-forest-exploration`。

## 爱丽丝阵庭高度

- 完整三阶 `doll_orchestration_circle` 从核心局部坐标 `(12,0,0)` 移到 `(12,2,0)`；阵体从 `-2..7` 移到 `0..9`，正式仪式 pattern 不变。
- 入庭步道收在阵体边界之外，增加西侧 landmark 砖台阶。同步生成分件 NBT、GLC3 色表及双角预览，更新原生探针的核心位置。
- 检查直接读取分发 NBT：1,383 个阵块与正式三阶 pattern 的方块身份逐格一致，16 个台座保留，并有从侧廊走上核心的有支撑路线。
- 首次新世界探针发现旧步道覆盖了抬高后阵基的 15 个方块，导致仪式不匹配。已将步道截在阵外并补入逐格回归检查；`20261128-145111-runMagicForestProbe.log` 是该诊断失败，不作为通过记录。

## 已完成的自动检查

- `python design/magic-forest/generate.py`：成功生成两宅及保留的原型资源。
- `python design/magic-forest/check.py`：分发模板检查通过，包括阵图逐格比较、16 个台座和抬高后的步行路线。
- `20261128-145025-test.log`：相关六个 JUnit 测试类共 **35 tests，0 failures/errors/skips**，覆盖站点布点/保存/配色、森林生态、观测镜几何/载荷与既有运行单元回归。该次测试先于步道覆盖修正；最终结构检查和新世界识别另行复核模板修正。
- `openspec validate magic-forest-landmarks --strict --no-interactive`：通过。
- 最终修正后执行 `tools/gradle_task.ps1 build -TimeoutSec 600`：全量构建通过；`20261128-145709-build.log` 记录 **BUILD SUCCESSFUL in 9m 27s**，wrapper 正常返回成功。
- 归档后 `openspec validate magic-forest-exploration --type spec --strict --no-interactive`：通过；主规格与保留的 delta 要求逐项一致，活动变更列表中已无 `magic-forest-landmarks`。

## 最终新世界识别

`20261128-145441-runMagicForestProbe.log`，独立存档 `build/magic-forest-probe/raised-final-112358-20261128/world`，种子 `112358`，自然区块加载后得到：

```text
MAGIC_FOREST_PROBE PASS seed=112358
alice=BlockPos{x=-2224, y=100, z=-848}
core=BlockPos{x=-2212, y=102, z=-848}
array=gensokyou:doll_orchestration_circle/3
```

该记录来自 `RitualMatcher.matchAt` 的实际匹配，并检查入庭台阶；不是仅凭 Gradle 的 `BUILD SUCCESSFUL` 判定。核心相对宅邸地坪上移两格，完整正式 pattern 在生成地形中仍可识别。

## 验收边界

本次不声称完成客户端视觉或双人交互试玩。既有森林生态双种子专项通过，维度总探针的独立矿物/村庄刷怪失败保留于 `ecology-verification.md`，不修改其阈值。修复只应用于新生成站点；既有存档保存的站点定义、模板和已放置建筑不自动迁移。

额外执行 `python tools/lang_audit.py` 返回 1：缺少 4 个书目中英对照键及 32 个造化配方中文键。逐项核对 `HEAD` 的语言文件与相关配方定义，确认这些缺口在本次收尾之前即存在；本次没有修改语言文件或这些配方，不将语言审计记为通过。
