# 内容接线（仅内容登记/配方任务读取）

所有代码路径从仓库根算；下表 Java 短路径相对 `src/main/java/com/bitsson/gensokyou/`。当前正式内容为镇魂 T1–T5、炎祭 T0–T3（2026-12-01 核对），以后以实际登记为准。

## 允许改动的最小面

| 待办 | 定位入口 | 实施要点 |
|---|---|---|
| 模型业务身份与布局列表 | `ritual/model/BuiltinModelRituals.java` | 唯一内建内容入口；声明 ID、角色、各阶 `LayoutRef` 和规则 |
| 四角色方块 | `registry/ModBlocks.java` | anchor 用 `ModelRitualCoreBlock`，body/tray 用 `ModelRitualPartBlock`，真实台用 `ModelRitualPedestalBlock` |
| BE 有效方块集合 | `registry/ModBlockEntities.java` | 核心集合加入 anchor，代理集合加入 body/tray，真实台集合加入 pedestal；不复制 BE |
| 核心物品、创造栏 | `registry/ModItems.java`、`ModCreativeTabs.java` | 复用共享核心；栏内已按 layout 枚举，核对新登记全阶是否出现 |
| 背包与迁移掉落物外观 | `tools/model_ritual_items.py`、`item/PackedRitualItem.java`、目标导出器、`design/_model_ritual_inventory.py` | 同步生成新核心与迁移物品的模型选择器，复用 GUI 缩略图；原 OBJ 仅供非 GUI；不依赖配方源 |
| 配方（仅当本次任务已确认） | `tools/model_ritual_items.py`、独立玩法配方数据 | 仅使用已确认的材料成本与升级链生成配方；不要求模型设计阶段提供 `recipes.json` |
| 非 idle 业务表现 | `client/renderer/ModelRitualAnimations.java` | 在客户端把 definition 绑定到已有状态→clip；不把 kind/mask 解释塞到通用 renderer |
| 翻译/JEI/指导书 | 对应 `assets/gensokyou/` 资源和现有入口 | 准确显示身份/阶级与真实配方；文案变化后 lang audit |

普通新增模型不改 `ModelRitualAssembly`、共用 handler、迁移算法、供物采样算法或增加具体仪式白名单。如现有框架确实缺能力，先记录具体缺口，再查 `docs/model-ritual-framework.md` / 对应契约的相关段落。

## Definition 与规则

`ModelRitualDefinition` 包含模型 ID、业务 pattern ID、`Roles(anchor,body,tray,pedestal)`、布局列表、诊断 `source`、独立 `RitualRules`。

- 每阶使用 `LayoutRef(resource, item, slotCount)`，普通新内容的 item 为 `gensokyou:model_ritual_core`；台数按该阶事实。
- `RitualRules.Settings` 显式声明业务 ID、祭品、toggleable、允许阶级。复用原 `RitualBehavior`，不要从旧阵 palette/levels 推导规则。
- 当前 `BuiltinModelRituals.definition(...)` 辅助函数写死四槽、空祭品列表及炎祭启停判断，仅适配两个已登记内容。第三种模型必须给出自身规则/台数；可直接构建 definition 或调整内容辅助函数，不能原样照抄或把判断扩散到通用框架。
- 业务依赖 enabled / `serverTick` 时，规则必须 `toggleable=true`；模型按钮不要求旧 pattern JSON。
- 模型 ID/布局 ID/业务阶级相互核对；当前 match key 为 `(业务 ID, level, version)`，同 key 不支持随意登记多个皮肤。

登记仅保存 ID/规则，不在静态初始化解析 `DeferredHolder.get()`，common 不引 client 类型。registry freeze 完整校验再发布唯一不可变索引；common setup 的 enqueueWork 核对真实 block/item 注册和 tier 属性。重复定义、资源缺失、角色冲突或身份不一致须明确失败，不取首个或半发布。

## 四角色与世界部件

- 沿用现有方块属性：跨格 shape 为 `dynamicShape()`，没有额外重复掉落，保护规则不退化。
- 原 `RitualCoreBlockEntity` 持业务/电池/额外槽，原 `RitualPedestalBlockEntity` 持真实供物；`ModelRitualPartBlockEntity` 只持相对锚点、layout ID/version 等归属。
- body/tray 不分配第二份库存、不新增每格 ticker。沿用原 BE 类型挂的 capability，先核对当前 `ModCapabilities`，不为每种新模型复制一套接口注册。
- 注册新模型角色对应的 blockstate 和空壳模型资源；确认资源来源而非借用某个无意的旧模型默认路径。

## 全新核心及可选配方

现行核心只有共享 item：`gensokyou:model_ritual_core`。layout 身份存 `gensokyou:model_ritual_layout` 数据组件。

- 用 `layout.coreStack()` 创建可用核心。`new ItemStack(layout.coreItem())` 会丢组件，不能代表某仪式/阶级。
- 历史分阶 item ID 只供旧档读取；新模型不再新增同类 ID。放置及升级走共享物品路径。
- 全新核心是空包，不能复制世界实例、库存、缓存、会话或迁移凭证。生存升级的输入只匹配身份/阶级，不把其库存带入输出。
- 背包模型选择器应能独立于配方源登记新 layout 变体；需新增配方时，才将经确认的玩法配方源加入 `tools/model_ritual_items.py` 的配方生成输入。
- 每阶通过 `export_inventory` 从现有运行 OBJ/图集离线生成 64×64 透明缩略图；`neoforge:separate_transforms` 仅 `gui` 指向固定两面父模型 `gensokyou:item/model_ritual_thumbnail`，其他显示场景完整保留 OBJ base。不要让 GUI 绘制整座模型或用 `item/generated` 挤出轮廓侧面；目标导出器的 `--check` 同时核对 PNG 与 wrapper。全库核验：`python tools/model_ritual_thumbnails.py --check`、`python -m unittest tools.test_model_ritual_thumbnails`；完整规范见 [模型仪式代码开发](../../model-ritual-code-dev/SKILL.md#gui-缩略图新增修改模型必做)。
- 迁移收回的 `packed_ritual` 通过 `PackedRitualItem.displayLayout()` 按凭证的业务 ID/阶级选择同一核心名称与物品模型；`GensokyouClient` 为它注册同一个 `ritual_layout` 谓词，生成器为两个物品同步写 overrides。已有凭证无需重制；无凭证或未接入模型的仪式保留通用外观。此映射只决定显示，不能替代账本中的 representation/layoutVersion/指纹校验，不能换成 `layout.coreStack()` 或去掉迁移凭证。
- 配方生成只属于已确认的配方任务：升级原料须带 layout 组件，产物是全新空核心；核对工作台格数≤9、材料数量/标签替代及阶段可得性。模型设计阶段不决定这些数值。
- 生成配方后跑 `python tools/model_ritual_items.py --check`；未纳入本次范围时只验证外观选择器，不创建或推测配方。
- JEI 子类型按 layout 组件区分；检查其通用处理是否已覆盖新内容。指导书必须能发现真实核心/配方，不因旧结构页存在就视作已支持模型。

## 创造栏

`ModCreativeTabs.RITUAL_CORES_TAB` / `gensokyou:ritual_cores` 目前通过 `ModelRitualLayout.all()`→`coreStack()` 枚举。新增 definition 后检查按仪式分组、阶级升序、包含全部已接入阶级；通常无需再手写一份阶级名单。领出每阶核对身份、阶级、预览及展开；通用旧核心/灵力核心不混入专栏。

## 动画内容绑定

只有 idle 时不增加业务绑定。需要运行 clip 时在 `ModelRitualAnimations` 的内容映射解释既有渲染态，再由 `ModelRitualAnimation` 同时采样主体和真实供物。预览固定 idle；未知 clip 明确失败，不能用任意 idle 回退掩盖缺轨。炎祭表面柔软火焰是专用客户端附着层，不是通用骨骼轨道的新格式，也不改 layout 指纹/占位。
