---
name: ritual-code-dev
description: 从零开发或修改仪式业务行为、供能结算、额外槽、GUI 信息行和指导书。新模型的整体开发走 model-ritual-code-dev；业务已存在的模型接入走 model-ritual-integration。
metadata:
  author: bitsson
  version: "3.1"
---

# 仪式行为开发入口

先定位目标 `RitualBehavior` 及当前待办。**按下表选择参考小节，不整读手册，也不递归加载其他 skill。** 只做模型内容登记、资源和外观接入，转 `model-ritual-integration`。

从零新增时先定义业务契约并新建行为；不要求已有旧多方块、旧 pattern 或原行为。整体顺序见 `model-ritual-code-dev` 的 [从零开发流程](../model-ritual-code-dev/references/from-scratch.md)，业务阶段再查本表对应主题。

| 实际修改 | 按需参考 |
|---|---|
| 新行为、状态、生命周期钩子 | [行为参考 §1–2、§4](references/behavior-handbook.md#1-一个仪式--三件套) |
| 槽核、缓存、托管或路由 | [行为参考 §3.1、§3、§5](references/behavior-handbook.md#31-灵力核心槽的两个方向默认值-true) |
| 核心额外槽、红石按钮 | [行为参考 §3.2–3.3](references/behavior-handbook.md#32-核心-gui-的额外物品槽ritualextraslots) |
| 信息行、表现或存盘故障 | [行为参考 §5](references/behavior-handbook.md#5-红线--极易踩的坑)，只查对应故障 |
| 找参考实现/调试入口 | [行为参考 §6–8](references/behavior-handbook.md#6-调试与验证工具链)，仪式状态以当前注册表为准 |
| 指导书生成与排版 | [行为参考 §9](references/behavior-handbook.md#9-指导书补充规范新增修改仪式后必做) |

共同约束：

- 行为是 per-pattern 单例，实例状态放 `RitualBehaviorState`；宿主使用 `SpiritPowerAccess`，仪式专属状态留在行为侧。
- 模型业务规则来自自身 `RitualRules`，不要为接入模型补旧 pattern；跨阶数值使用业务 level。
- 缓存与槽核分账；in/out 分别声明，路由实搬经端点账本。动画不参与结算。
- 战力放代码常量；经济放 SERVER 配置。新增可调项遵循用户已有授权与 `docs/config-guidelines.md`。
- 只读本次改变的契约 Requirement；验证复用当前 JUnit/GameTest。所有 Gradle 调用遵循根 `AGENTS.md` 的 wrapper 规则。
- 制定或修改仪式物品合成配方时，遵循 [配方制定规范](../../../docs/ritual-crafting-guidelines.md)，核对件数、中心布局、阶段来源及严格空核心升级链。

`src/`、`docs/` 等路径相对仓库根。参考页较长，先用标题/符号定位，再读取对应段落；不要把目录内所有内容装入上下文。
