# 验证矩阵、运行入口与证据要求

## 1. 当前状态

本文是验证标准和矩阵，不把计划行本身当作通过证据。逐轮实际结果、失败原因、证据和未测层级见本 change 的 `delivery.md`；前序 change 的报告仍只作参考。2026-12-06 收尾的实际自动回归、93 阶覆盖台账和实机验收授权范围见 `docs/ritual-model-changes-closeout.md`：自动验证按真实结果记录，剩余客户端、外部兼容与性能任务按明确授权结项，历史矩阵不新增实测结论。

层级约定：**U** 单元/纯函数与资源契约；**G** 实际世界 GameTest；**S** 独立服务端启动/加载；**C** 客户端视觉与真实交互；**P** 固定条件性能对照。可复用现有测试，不要求每行都新建一个测试类。

## 2. 必需覆盖矩阵

| ID | 验证点与输入 | 层级 | 预期 / 应保留的证据 |
|---|---|---|---|
| M01 | 真实注册集合、layout ID、match key、角色绑定、item 映射 | U/S | 全部唯一且与基线一致；集合自动枚举，T0 不回退 |
| M02 | 重复 ID/key、方块角色冲突、冻结后修改、延迟注册时序 | U/S | 拒绝且含冲突身份；不覆盖、不抛初始化环 |
| M03 | 当前全部布局身份、fingerprint、structure、bounds、targets | U/G | 前后语义与资源摘要一致，旧 fixture 可读 |
| M04 | 缺字段、重复 cell、坏角色/坐标、非有限值、坏 period | U | 可定位加载错误，不静默换资源；有效旧格式不误拒 |
| M05 | 零槽、六槽、非连续 ID、重复/遗漏/未知 slotOrder | U/G | 合法映射往返；非法拒绝；实际台数遵业务契约 |
| M06 | 每台不同带组件物品，经盘沿、显示区、真实台、主体访问 | G/C | 所有入口同序，单台独立，组件不变，空台可用 |
| M07 | 无网格 locator、idle/burning、相位/周期边界 | U/C | 模型与供物同时间采样，位姿等价，无供物漂移 |
| M08 | 同阶镇魂/迦具土与同类实例相邻；跨区块存档重载 | G | 唯一 owner，不串线、不改 tier、不加载未加载区块 |
| M09 | 两个主体 handler 取同槽最后一件；盘区 handler；simulate | G | 总数最多一件；盘区单槽；模拟无副作用 |
| M10 | 保存 handler 后移除/替换 BE、失配、迁移、owner 卸载 | G | 旧引用无可写陈旧入口，不写新实例、不加载区块 |
| M11 | 旧缺 ID ownership、原 T1 样板、tier=0、受限升级 | U/G | 仅镇魂兼容；原 BE/库存保留；与炎祭 T0 区分 |
| M12 | 原型多主人/非法 offset/缺区块/新增格障碍 | U/G | 拒绝猜测、不覆盖障碍、不扩大搜索 |
| M13 | fresh 核心放置、预览姿态、收缩态、取消/回收 | G/C | 只放空包预览；原阶外观；无复制状态或提前结构写入 |
| M14 | 普通冲突、保护障碍、两次确认间现场/包/权限变化 | G | 原确认约束生效，保护物不强替，失败现场保全 |
| M15 | 普通缓存+带电槽核+各台物品+额外槽的迁移回放 | G | 分账守恒、只还一次、不复制凭证或物品电量 |
| M16 | 在途工作、重复凭证、故障注入、断点恢复/回滚 | G | 原事务与会话取消规则不变，世界记录为权威 |
| M17 | 旧表示拒绝与有效模型重成型 | U/G | 旧阵/旧 match/旧凭证按退役契约拒绝；有效模型 onFormed 不展开、不制造新凭证 |
| M18 | 镇魂 T1–T5 实际扣费/阶级拒绝/消耗一本/产物 | G/C | 原业务规则；失败不扣不吞；不是仅看菜单 |
| M19 | 迦具土 T0–T3 燃料、回桶、停机/续烧、满缓存、槽核、路由 | G/C | 原经济/时序和输出限额；燃烧选择来自原 update tag |
| M20 | 实际启停/燃烧切换、预览 idle、缺 clip 回退 | U/C | 表现与基线相同，无逐帧包，无动画驱动结算 |
| M21 | 仅测试第三种定义、独立角色/物品、非四槽与命名 clip | U/G/客户端逻辑测试 | 通过生产公共入口，不修改共用算法，不泄漏正式内容 |
| M22 | dedicated server、包客户端依赖、空栈存盘与同步 | U/S/G | 无 client classload 失败/空栈异常；update tag 正常 |
| M23 | 创造栏各阶新空核心、真实配方/JEI/书本入口、原 item 映射 | U/G/C | 原有分组/顺序/输出不变，无状态/世界凭证夹带 |
| M24 | 所有部位拆卸保护、原 GUI reach/权限、顶部和离开范围 | G/C | 原保护及菜单规则；普通部位不产生第二份库存 |
| M25 | 两个导出器 --check、资产摘要、语言审计 | U/工具 | 输出逐字节不变；无意外重绘/重生成/缺失语言键 |
| M26 | 同场景实际提交、代理数、帧时/MSPT、加载尖峰、同步频度 | P | 前后可比较，无新增逐代理 tick/逐帧同步或稳定劣化 |
| M27 | Jade/第三方管线集成及大模型边缘/低特效/跨区块裁剪 | C/外部环境 | 实际安装才签收；自身 handler 通过不能替代外部实测 |
| M28 | 死分支/包装、文档、diff 范围、严格 spec 校验 | 静态/工具 | 通用代码无具体名单；保留包装有理由；无越界变更 |
| M29 | 旧结构模板集合为空；模型独立的业务规则、九阶真实业务/菜单、模型迁移 | U/G | 无须旧 palette/levels/几何或旧结构 JSON；以 `-PmodelRitualNoLegacy` 独立 namespace/世界执行，旧阵仅作可删除的参考兼容 |

## 3. 测试复用与建议新增位置

现有测试必须重新阅读并尽量复用，不能按名称猜覆盖：

- `src/main/java/com/bitsson/gensokyou/testkit/scenario/ModelRitualGameTests.java`
- `src/main/java/com/bitsson/gensokyou/testkit/scenario/KagutsuchiModelGameTests.java`
- `src/main/java/com/bitsson/gensokyou/testkit/scenario/MigrationGameTests.java`
- `src/main/java/com/bitsson/gensokyou/testkit/scenario/ChinkonMonumentGameTests.java`
- `src/test/java/com/bitsson/gensokyou/ritual/migration/` 下的实际迁移测试。
- `src/test/java/com/bitsson/gensokyou/ritual/RitualRenderStateTest.java` 等现有 wire/语义测试。

建议在现有 `src/test/java/com/bitsson/gensokyou/ritual/` 约定下增加 registry/layout/slot/compatibility/animation 契约；如有必要新增共享 GameTest helper 和框架契约测试类。名称由实施者确定，不为了图省事给生产 handler 或世界对象创建不真实的替代实现。

测试 registry 应是可独立构造、冻结的实例，测试第三种定义不能修改全局生产冻结表。需要真实世界验证的 case 走现有隔离 GameTest 设施；新增测试块/资源仅在明确测试环境启用，不放正式创造栏、配方或书本。

## 4. 已核对存在的运行入口

所有 Gradle 调用必须走项目 wrapper。以下是实施阶段命令，不是本提案阶段的执行结果；接手时先核对 `build.gradle` 和 skills 是否变化。

### Windows / PowerShell

```powershell
.\tools\gradle_task.ps1 compileJava
.\tools\gradle_task.ps1 test
.\tools\gradle_task.ps1 runGameTestServer -PmodelRitualTestsOnly -PgameTestDirectory=build/model-framework-model-tests -TimeoutSec 600
.\tools\gradle_task.ps1 runGameTestServer -PmodelRitualNoLegacy -PgameTestDirectory=build/model-framework-independent-tests -TimeoutSec 600
.\tools\gradle_task.ps1 runGameTestServer -PritualRegressionAll -PgameTestDirectory=build/model-framework-full-regression -TimeoutSec 600
.\tools\gradle_task.ps1 runClient -PchinkonMonumentPreview -NoWait
.\tools\gradle_task.ps1 runClient -PkagutsuchiModelPreview -NoWait
.\tools\gradle_task.ps1 runClient -PmodelRitualPerf -NoWait
python design/chinkon-monument/export_runtime.py --check
python design/kagutsuchi-flame/export_runtime.py --check
python tools/lang_audit.py
openspec validate refactor-model-ritual-framework --strict
```

基线与修改后使用不同 `gameTestDirectory`，不要并行操作同一个运行世界。现有客户端 preview/perf 配置各有固定 `build/` 目录；重跑前保存基线截图/数据，不能把真实玩家世界放进去。GameTest only 的成功不代表全量单测或完整旧迁移回归成功。

Linux/WSL 一律替换为 `bash tools/gradle_task.sh ...`，按 wrapper 实际参数传 `--timeout` / `--no-wait`，不要照抄 PowerShell 的 `-TimeoutSec`。禁止裸 `gradlew`、`Start-Process`、`Out-String` 或用 `Select-Object -First` 截断构建。

wrapper 超时返回不代表测试成功，也不代表后台已停止；按其日志/哨兵确认状态后再启动另一轮。客户端 `-NoWait` 只证明启动命令提交，必须检查真实日志、截图和游戏业务结果后才可签收。

## 5. 性能对照边界

本次是框架回归而非新一轮占位/渲染优化：不改视觉面数、cells、指纹或帧同步策略。复用 `ModelRitualPerformance` 与前序 `chinkon-performance.md` 的实测方法，固定机器/GPU、分辨率、镜头、视距、特效、限帧、供物和实例集合，先采集当前工作树基线，再测修改后。

至少记录空场、代表单实例与现有批量场景的实际提交数、P95 帧时、服务端 P95/P99 MSPT、代理/BE 数及加载/展开尖峰；重复采样以区分环境噪声。现有工具若仅覆盖镇魂，明确此限制，并为受影响的迦具土动画路径补有界样本，不声称已完成全部仪式压力测试。

不编造统一提升比例。先锁定同机基线及采样噪声，稳定劣化超出噪声必须定位处理或作为未通过项说明。前序镇魂特定 50 座目标只作为同条件参考，不能推广成新布局/所有硬件的保证。

## 6. 最终证据记录格式

实施者新增本 change 的实际交付记录，每次运行至少保存：日期、阶段、HEAD 与相关工作树状态、命令/环境、退出码、测试总数/required/失败/跳过、日志或报告路径、覆盖的 M 编号及未覆盖项。客户端另附截图路径与已打开检查的说明；性能另附机器/参数与原始样本摘要。

历史报告只引用，不覆盖。不用“全部通过”掩盖未安装 Jade、无法验证外部搬运器或未做批量性能的事实；矩阵中某层未完成则对应任务保持未勾选，并交由用户决定后续处理。
