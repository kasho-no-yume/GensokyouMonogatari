---
name: model-ritual-integration
description: 为业务已实现的已有仪式模型完成接入：运行导出、内容登记、槽序、核心外观、创造栏与验收；配方仅在玩法成本已确认且纳入任务时处理。全新仪式的业务与模型开发走 model-ritual-code-dev。
metadata:
  version: "1.3"
---

# 已有仪式模型接入

目标：复用现有业务与共享框架，让目标模型可制作、展开、操作、执行业务并迁移。全新仪式或业务尚未实现时用 `model-ritual-code-dev`；本目录的详细参考两类开发共用。下文 `src/`、`design/`、`tools/`、`docs/`、`openspec/` 均从仓库根算；链接从本 skill 目录算。

## 最短开工路径

1. `git status --short` 确认已有工作；读目标 `design/<目录>/integration-status.md`（若有），从“下一步”续接。
2. 没有记录时，仅从目标 `design-spec.md` / 槽位图 / 模型统计提取：业务 ID、阶级、槽数与逻辑顺序、额外槽/特殊宿主、动画、源文件/导出器路径。模型设计交接不要求 `recipes.json` 或配方成本；只有本次明确包含配方开发且玩法成本已确认时，才读取独立的配方输入。不要整读大型模型或全目录。按 [状态模板](templates/integration-status.md) 建短记录。
3. 定位当前待办涉及的源码/导出函数，读相关段落后实施。普通接入从 `ritual/model/BuiltinModelRituals.java` 与 `registry/ModBlocks.java` 开始（相对 `src/main/java/com/bitsson/gensokyou/`）。
4. 完成当前任务就更新记录：改了什么、下一步、验证与证据。未核实项明确标未知，不把推测写成事实。

**本页就是该场景的必读入口。** 不再要求先读完整框架文档、通用仪式/NeoForge 手册或整套 spec；不自动加载设计、美术、贴图或 OpenSpec skill。实际修改到相应主题时才读下面一项；用户明确调用的流程照常遵循。

## 当前实现的底线

- 模型自持 `ModelRitualDefinition` / 版本化 layout / `RitualRules`；复用原 `RitualBehavior`、核心菜单、库存和迁移事务。无需旧 pattern JSON，不能给新模型补旧阵依赖。
- 四角色为 anchor/body/tray/pedestal；代理仅保存归属，不复制库存、不独立 tick。跨格形状保留 `dynamicShape()`。
- authored 槽 ID 与业务索引由 `slotOrder` 对应；行为、自动化、供物和迁移共用映射。槽数按目标交接，不照抄四槽；各 clip 保留无网格 `slot_<id>` locator。
- 全新核心共用 `gensokyou:model_ritual_core`，layout 身份在 `gensokyou:model_ritual_layout` 组件；使用 **`layout.coreStack()`**，不能裸建 `coreItem()` 的栈或再造逐阶物品 ID。
- 全阶进入 `gensokyou:ritual_cores` 创造栏（当前自动枚举 layout，核对即可）。若本次另行实现配方/升级，必须匹配组件身份且产物为全新空包；配方成本不由模型设计决定。
- GUI 迁移掉落物按凭证中的业务 ID/阶级复用创造栏核心的名称和微缩模型，GUI 使用同一缩略图；保留 `packed_ritual` 物品和迁移凭证，不能替换成全新空核心。外观选择不参与布局版本/展开权限校验。
- 放下走 packed→预览/冲突→服务端确认→原展开事务；正常收回走原 GUI 迁移。未知布局/版本/归属失败关闭；不改已发布指纹去放行、不覆盖障碍、不强载区块。
- 真实供物与主体共用动画时钟；idle 客户端本地推进，只同步必要变化。视觉、命中、碰撞、净空分别导出，包围盒覆盖动画与原业务特效。
- 祭品台选中框每供位只画一个贴合完整台体的长方体，包含底座、立柱、托盘，跨格不切分、不拼多个格内框；不混入供物浮动预留空间。独立客户端尺寸资源随导出器生成/检查，详见 [完整选中框](references/export-and-slots.md#祭品台完整选中框)。
- 模型表面需要放床、箱子等真实方块时，必须分别验证支撑面、目标格可放置性和真实物品放置结果；薄碰撞或空碰撞代理仍可能占格，不能仅凭“台面有支撑”签收。
- mesh 的正反面是导出契约：检查实际骨骼与背包网格的绕序，不以关闭剔除、贴图存在或面数正常代替；修正渲染面时不得顺带改变布局采样与指纹。
- 每阶实际执行业务并对账消耗/产物；编译、截图、GUI 可打开分别只证明对应范围。Gradle 一律经根 `AGENTS.md` 指定 wrapper。

## 只在需要时展开

| 当前待办 | 读取 |
|---|---|
| 导出器、布局字段、槽序、动画交接或正反面剔除异常 | [导出与槽位](references/export-and-slots.md)，剔除异常读“网格绕序与背面剔除” |
| 模型台面/平台需放置玩家方块，或出现薄层挡放/放高一格 | [模型表面放置真实方块](references/export-and-slots.md#模型表面放置真实方块) 与 [模型表面放置验收](references/verification.md#模型表面放置验收) |
| 新 definition、四角色、BE 登记、核心外观/创造栏；或已确认的配方 | [内容接线](references/content-wiring.md) |
| 交互/自动化、同步、存档/迁移或框架故障 | [运行约束与踩坑](references/runtime-contracts.md) 的对应小节 |
| 本阶段测试与最终验收 | [验证与证据](references/verification.md) 的对应层 |
| 首次建立任务记录 | [状态模板](templates/integration-status.md)；续接只读已建立的记录 |
| 维护 skill 或继续节省上下文 | [优化待办](TOKEN-TODO.md)，普通接入不读 |

要新增业务/改变扣费才用 `ritual-code-dev`；要引入不确定的 NeoForge API 才查 `neoforge-1211-dev`。共享框架算法或公共契约确需变化时，再查 `docs/model-ritual-framework.md`、对应 spec 的具体 Requirement；旧 change 的全套材料仅在继续该 change 时加载。

## 控制无用读取

- 一次只读目标任务需要的参考小节；文档互相链接不构成递归必读。已在上下文中的内容不重读。
- 大 JSON/`.bbmodel` 用脚本抽身份、计数、槽序和 clip 名，不把全文打印到上下文；新编写导出器时只抽相关节点/轨道。
- 状态记录保留事实、文件/符号和报告路径；长日志/截图留在 evidence，不粘贴全文。恢复时只复核相关文件是否变化。
- 已通过的检查在输入未变时复用；必要业务/迁移/实机验证不因节省 token 而省略。材料不足只补缺失事实，继续可独立完成的任务。
