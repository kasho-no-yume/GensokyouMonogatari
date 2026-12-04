---
name: model-ritual-code-dev
description: 从零新增模型仪式（无旧多方块、可无现成业务）或扩展模型仪式框架时使用。涵盖玩法契约、独立规则、行为与模型交付；业务已存在的已有模型接入走 model-ritual-integration。
metadata:
  version: "2.2"
---

# 模型仪式代码开发

这是长期开发入口，适用于迁移完成后的全新仪式。**不以旧多方块、旧 pattern JSON、原行为或迁移前设计为前提。** 已有模型且业务已实现的接线任务直接用 `model-ritual-integration`，不同时加载两套入口。

## 从零开始

1. 先明确目标玩法与当前阶段：设计中、业务待写、模型待做、接线或验收。已有任务状态就从下一项续接；不要先扫描全部旧仪式。
2. 新仪式先定义输入/输出、触发与停止、阶级、供位/逻辑槽序、供能与费用、失败/存档/迁移语义，再据此开发行为和交付模型。具体步骤查 [从零开发流程](references/from-scratch.md) 的当前阶段。
3. 模型自持 `ModelRitualDefinition`、版本化 layout 与 `RitualRules`；新建或有意复用 `RitualBehavior`，沿用共享宿主、菜单、库存、能力和展开/收回事务。
4. 槽数和规则由新玩法确定；迁移任务才要求与被迁移仪式保持一致。没有旧阵时直接交付模型，不为接入、指导书或测试伪造旧阵。

## 按当前任务查一处

| 当前任务 | 入口 |
|---|---|
| 全新仪式的业务契约与实施顺序 | [从零开发流程](references/from-scratch.md) |
| 外形/动画/材质设计 | `model-ritual-design`，仅设计阶段使用 |
| 新行为、供能、额外槽或 GUI | `ritual-code-dev`，仅当前业务主题 |
| 运行资产、槽位/动画导出 | [共享导出参考](../model-ritual-integration/references/export-and-slots.md) |
| 祭品台选中框 | 每供位一个完整台体长方体，跨格不切分、不拼多个格内框；按 [独立选中框导出契约](../model-ritual-integration/references/export-and-slots.md#祭品台完整选中框) 交付 |
| 创造栏/背包/JEI 图标、GUI 掉帧 | 下方「GUI 缩略图」；离线烘焙现有模型，GUI 固定两面 |
| 模型表面需放床、箱子等真实方块 | 必须声明支撑面与目标格，并执行 [表面放置导出约束](../model-ritual-integration/references/export-and-slots.md#模型表面放置真实方块) 和 [真实物品放置验收](../model-ritual-integration/references/verification.md#模型表面放置验收) |
| definition、角色、核心外观/创造栏；或已确认的配方 | [共享内容接线](../model-ritual-integration/references/content-wiring.md) |
| 能力/同步/存档/迁移 | [共享运行约束](../model-ritual-integration/references/runtime-contracts.md) 的对应小节 |
| 自动测试与实机交付 | [共享验收参考](../model-ritual-integration/references/verification.md) 的对应层 |

只有改变共享框架算法时再查 `docs/model-ritual-framework.md` 和对应契约 Requirement。详细参考供新设计与迁移共用，不能把“复用原业务”理解为新仪式必须存在原版。历史具体仪式可作选择性范例，不是前置输入。

## GUI 缩略图（新增/修改模型必做）

- 创造栏、背包、快捷栏和 JEI 的 `GUI` 上下文必须使用 **64×64 透明 RGBA 预渲染缩略图**；不得逐帧提交整座仪式的 `inventory.obj`。模型虽已烘焙缓存，数千面的图标仍会在每帧遍历和写入顶点。
- 复用 `design/_model_ritual_inventory.py::export_inventory`：输入本次导出的 inventory OBJ 文本与实际运行图集，离线投影原模型/UV/材质，统一视角、光照、完整居中和留白；不重绘源图集，不放预览假供物。图集有运行态加工时传加工后的 bytes。
- 物品模型使用 `neoforge:separate_transforms`：`base` 完整保留原 OBJ 模型，只有 `perspectives.gui` 指向 `gensokyou:item/model_ritual_thumbnail`。该父模型显式只有 **2 个面**，关闭再次明暗处理；不要用 `item/generated` 沿透明轮廓挤出大量侧面。手持、掉落、展示框继续使用三维 base。
- GUI 迁移得到的物品复用对应阶级核心的名称、GUI 缩略图及非 GUI 微缩模型。`tools/model_ritual_items.py` 同时生成新核心和 `packed_ritual` 的模型选择器；迁移物品仍携带原迁移凭证，不能用全新空核心替换。具体接线见 [共享内容接线](../model-ritual-integration/references/content-wiring.md)。
- 读取场景几何/变换时先调用 `BakedModel.applyTransform(context, pose, leftHand)` 并使用其返回模型；包装模型的 `getTransforms()` 不代表内部 base 的变换。供物的 FIXED 对齐沿用 `ItemFixedBounds`，不要绕过场景选择。
- PNG 位置：`assets/gensokyou/textures/item/model_ritual_thumbnails/<layout>.png`。**目标导出器必须同时生成/检查 wrapper 和 PNG**，不能靠事后手工改 JSON；`--check` 在内存重烘焙，PNG 逐字节核对，JSON 仅归一化换行，过期/缺失立即失败。导出器有 `--dry-run` 时所有输出继续交给其 writer，不绕过无写入契约。
- 全库补生成及拼图：`python tools/model_ritual_thumbnails.py --montage`；核验：`python tools/model_ritual_thumbnails.py --check`、`python -m unittest tools.test_model_ritual_thumbnails`。可用 `--only <layout> ...` 只处理目标阶级；先确保新 layout 已加入共享模型选择器。`--check` 不写文件，不与 `--montage` 合用。
- 验收看全阶拼图及真实 GUI：缩略图不空白、不裁边、不镜像、身份/阶级正确；GUI 实际烘焙模型最多两面，非 GUI 仍为原三维模型。改源网格/运行图集后重生成，不把旧 PNG 当作通过证据。

所有 Gradle 命令经项目 wrapper。完整保留代码开发知识、按任务加载内容；节省 token 不能省去新行为实现或真实业务/库存/迁移验收。上表链接相对本 skill；`src/`、`docs/` 等路径相对仓库根。
