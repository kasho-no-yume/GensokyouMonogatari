---
name: model-ritual-code-dev
description: 模型仪式的代码开发准则。将已设计模型接入游戏、开发布局导出与渲染、核心和祭品台代理、GUI/Jade/物品能力、合成注册、预览迁移或游戏内验收时使用。外形、动画设计和选材走 model-ritual-design。
---

# 模型仪式代码开发准则

输入是设计侧的源资产、槽位定位图与配方方案。先读 `docs/model-ritual-framework.md`、对应行为与能力 spec，再查模型 definition/layout/业务规则，核实阶级、逻辑槽序、额外槽、特殊宿主与端点。旧 `data/gensokyou/rituals/<id>.json` 仅是迁移参考，不是新模型必备输入。改 NeoForge 代码同读 `neoforge-1211-dev`；核心行为、GUI、灵力与路由遵循 `ritual-code-dev`。

1. **模型独立，旧阵可移除。** 旧多方块暂留仅作参考/过渡兼容，不是永久双轨架构承诺。模型自持定义、布局、槽位和 `RitualRules`，不得依赖旧阵 JSON、palette、levels 或旧 matcher 才能运行；不为新模型补造旧阵。共用原业务身份、`RitualBehavior`、`RitualCoreMenu`、真实库存/灵力槽及公共迁移事务，但几何无关的业务规则不能寄生在旧结构定义中。现阶段不擅自破坏旧存档/凭证，兼容留在可删除适配层；镇魂旧样板不作通用实现模板。
2. **导出与所有权。** 可复现地从源资产导出运行模型、材质、动画、稀疏占位与命中数据，滤除预览假物。每个代理格能在重载后找回唯一锚点。布局带版本；槽号按交接表映射原逻辑顺序，不从遍历顺序猜。支持旋转时，几何、槽位、能力与投影用同一变换。
3. **交互与能力。** 盘沿和显示物命中都落到同一真实祭品台；其他可达主体部位打开原 GUI，菜单距离校验应适配巨型模型。Jade 显示仪式名，盘区显示祭品台。普通部位代理同一个核心物品接口，无尽藏等沿用专属能力。拆迁、失效、区块卸载时使缓存失效，不为装饰分配第二份库存。
4. **渲染与同步。** 用真实栈渲染供物，覆盖空栈存盘和清空同步；idle 在客户端本地推进，运行态只同步必要变更。包围盒覆盖动画最大范围；检查跨区块裁剪、低特效、远距及重复加载。不让每个占位格独立 tick 或每帧扫描整座结构。
5. **配方与迁移。** 将审核过的无序配方注册为指定仪式/阶级的全新空包，核对标签替代、九格限制、JEI 和指导书；禁止继承输入包库存。新包走原预览、冲突标红和服务端二次确认；保护障碍不可强替。展开后只有原 GUI「迁移」可正常收回。普通缓存、原地退物、会话能量和特殊库存分别按迁移契约对账。
6. **创造栏登记（每次迁移必做）。** 所有已接入的模型仪式各阶核心（全新空包）必须加入独立的「仪式核心」创造物品栏（`gensokyou:ritual_cores`，`ModCreativeTabs.RITUAL_CORES_TAB`），按仪式分组、阶级升序排列。每新增或迁移一阶，同步登记该阶，并回归核对已有各阶；不得只放在普通创造栏、依赖 `/give` 或漏登高阶。创造栏只能提供无库存、无缓存、无迁移凭证的全新核心，不得复制世界记录或已打包实例；通用旧核心和灵力核心不混入该专栏。同步维护栏名翻译，并把创造栏可见、可领取、身份/阶级正确及领出后可展开列为该阶验收项。
7. **按阶验收。** 首先验证无旧结构模板时模型仍能执行业务、菜单和迁移；在旧兼容仍存在期间另做同服兼容对照，不能用旧阵证明模型独立性。各台放不同物品并单独取回；点主体开原 GUI、装取灵力核心；验证创造栏、Jade、跨部位漏斗并发、专属端点；测冲突确认、迁移再放、重载和失败回滚。必须执行实际业务并核对扣费、消耗、产物和阶级门槛，不凭模型可见或 GUI 可打开签收。保存实机图和测试记录，只签已验证的阶。

## 框架入口与允许改码面

- 内容定义：`BuiltinModelRituals` → `ModelRitualDefinition` / `LayoutRef(resource,item,slotCount)` / `RitualRules.Settings`。登记只持 ID，冻结建立唯一索引；真实注册检查在 common setup，禁止提前 `.get()` 或 common 引 client。
- 布局：`ModelRitualLayoutLoader` 解码/校验，`ModelRitualLayout` 持不可变数据与懒形状；`ModelRituals` 是正式冻结权威。模型台数按自己的内容契约校验，旧几何只在测试对照。
- 世界与交互：`ModelRitualCoreBlock` / `PartBlock` / `PedestalBlock` / `ModelRitualAssembly`。普通模型新增只改内容角色、BE/item/创造栏声明，不增加具体仪式名单。
- 表现：`ModelRitualRenderer`；客户端 `ModelRitualAnimations` 绑定内容到 clip，`ModelRitualAnimation` 共用模型与真实供物的时间/采样。默认预览 idle，未知 clip 明确失败，不改 wire 或逐帧发包。
- 旧模型缺省与样板分别在 `ChinkonLayoutCompatibility` / `ChinkonPrototypeCompatibility`；不得把这些回退扩大到新定义。
- 具体步骤、错误与分层验收见 `docs/model-ritual-framework.md`；本 change 兼容清单见 `openspec/changes/refactor-model-ritual-framework/compatibility.md`。

## 模型性能验收

- 视觉斜面、碰撞、命中和放置净空分开导出。装饰不默认生成实体代理；需要变更已发布的占位或指纹时保留旧版或显式迁移，不能为省格子破坏原能力与保护契约。
- 分别测渲染提交和世界占位成本。固定镜头、分辨率、视距、供品、限帧和 GPU，记录实际提交实例数、P95 帧时、服务端 P95/P99 MSPT，再单列预览、加载和展开尖峰。镇魂本机目标：50 座 T5 实际提交，P95 ≤33.3 ms；25 ms 为 40 FPS 目标。旧阵、空场与模型采用相同测试设置。不可用单座截图、平均 FPS 或纯面数签收。

## 镇魂正式接入的已验证经验

- **布局身份不能复用会被重扫归零的视觉状态。** 镇魂核心的 `tier` 选择对应实体布局，结构暂时失配或部分区块未加载时必须保留；旧核心的灰色回落只适用于旧表示。`RitualMatch` 明确携带 `representation/layoutVersion`，缺省构造仍为 legacy，不能仅凭 patternId/level 把旧凭证展开成模型。
- **槽序要贯穿所有入口。** 只修改 `RitualPedestals.positions()` 不够；`RitualCoreBlockEntity.pedestalPositions()`、能力代理及迁移也必须用同一映射。镇魂交接图的原逻辑顺序明确映射 `slot_3, slot_2, slot_0, slot_1`；`slot_*` 即使无网格也要导出动画轨道，真实物品才会按原定位播放。
- **跨格形状必须 `dynamicShape()`。** 命中/碰撞从位置归属取得时，方块静态 shape 缓存会把首个位置的形状用于其他位置。归属使用不 tick、无库存的 BE 保存相对锚点与布局版本；盘沿代理与真实祭品台用不同方块角色但相同本地化祭品台身份。
- **静态包络不能代表 idle 占用。** 用源轨道采样运动范围生成稀疏命中体积，先于交互、投影、冲突和迁移共用；相邻实例测试按该体积排布。供品展示区也要可点。纯装饰、槽物品与运行光柱分别核对渲染包围盒，不要为了模型裁剪缩掉原行为特效的范围。
- **新核心不直接放展开态。** 使用独立无状态 `ModelRitualCoreItem`，放下共享 `PackedRitualBlockEntity`；确认用每个放下实例的随机标识，替换同坐标同阶空包也不能沿用旧确认。真正提交时才绑定世界唯一记录，随后走原展开事务。多个 BlockItem 共用 packed 方块时，覆写 `registerBlocks`，防止覆盖原打包物的方块到物品映射。
- **缓存接口不能留下陈旧写入口。** 代理每次访问重新核对原 BE 身份、已加载锚点、有效 match 和布局；归属未加载时返回空且不加载区块。至少测试两个部位取同一末件、迁移后继续调用旧 handler、真实盘区单槽和相邻重载。原型兼容只允许明确的一阶旧格式，并预检新增空格；不得跨实例猜测归属或覆盖用户障碍。
- **实测证据分层。** `runGameTestServer -PmodelRitualTestsOnly` 检验实际业务、配方/创造栏、存盘、迁移与回滚；`-PritualRegressionAll` 合并旧迁移和旧样板回归；`runClient -PchinkonMonumentPreview` 逐阶截图并通过原菜单执行镇魂。Gradle 一律经项目 wrapper。导出可用 `python design/chinkon-monument/export_runtime.py --check` 做逐字节复现核对。客户端截图必须实际打开检查，空天空截图不能算外观签收。
