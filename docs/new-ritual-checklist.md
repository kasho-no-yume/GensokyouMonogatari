# 新增仪式检查单

从零新增模型仪式使用 [`model-ritual-code-dev`](../.opencode/skills/model-ritual-code-dev/SKILL.md)，详细步骤见 [从零开发流程](../.opencode/skills/model-ritual-code-dev/references/from-scratch.md)。不要求旧多方块、旧 pattern JSON 或现成同名行为；这里只列交付检查，按当前阶段查对应参考。

- [ ] 定义玩法契约：用途/业务 ID、阶级、输入/输出、触发/停止、费用/供能、失败与持久化语义。
- [ ] 定义每阶供位、逻辑槽序、额外槽/特殊宿主和自动化接口；新仪式按新玩法确定数量。
- [ ] 完成新业务行为及注册、per-core 状态、容量/生命周期、所需 UI 和渲染态。
- [ ] 交付源模型/图集/idle、稳定槽位定位和可复现导出；命中、碰撞、净空、视觉分开。
- [ ] 登记独立 definition/layout/规则及四角色/原 BE 集合；无旧模板仍能工作。
- [ ] 按[仪式物品合成规范](ritual-crafting-guidelines.md)制定逐阶成本、中心布局、材料来源与严格空核心升级链；共享核心组件、创造栏、背包外观正确，业务配方与核心合成分开。
- [ ] 完成 JEI、中文与指导书；生成器未适配纯模型的地方明确实现，不伪造旧阵作为输入。
- [ ] 目标测试覆盖实际业务、槽序、费用/消耗/产出、展开/重载/收回再放和失败回滚。
- [ ] 逐阶实机交互、空满台、动画、核心菜单与证据；外部兼容/性能按需求实测。
- [ ] 更新目标 `integration-status.md`：下一项任务、已核实事实、验证范围/证据与未完成项。

已有模型且业务已实现时，直接用 [`model-ritual-integration`](../.opencode/skills/model-ritual-integration/SKILL.md) 续接，不重新走全新业务设计。旧多方块的退役边界见 [退役说明](legacy-ritual-retirement.md)；开发与验收使用模型布局和独立规则。
