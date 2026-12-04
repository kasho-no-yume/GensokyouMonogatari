# 导出与槽位（仅导出/交接任务读取）

所有代码路径从仓库根算。先读目标交接单的功能、槽序、动画和交接确认小节；不要为理解模型整读 `.bbmodel`、运行网格、layout 或另一个仪式的完整交付历史。

## 交接最小事实

| 项目 | 必须明确的内容 |
|---|---|
| 身份 | 业务 pattern ID、模型 family、每阶 layout ID/version、源资产路径 |
| 业务 | 对应 `RitualBehavior`，支持阶级，启停规则，核心额外槽、特殊库存/宿主或路由端点 |
| 坐标 | 单位、原点、朝向、锚点与世界转换；当前已交付模型为 16 模型单位/格、正面 +Z，但新资产仍核对自己的交接 |
| 供位 | 每阶 authored ID、逻辑索引、真实台格、物品 locator 和盘区可点击范围 |
| 动画 | 必有循环 idle；其他 clip 的名称、周期、业务状态触发条件与最大包络 |
| 体积 | 视觉网格、碰撞、点击、净空分别提供；纯装饰不默认产生世界代理 |
| 配方（仅当本次代码任务包含） | 由独立玩法方案确认每阶材料、数量、标签替代、升级输入和进度门槛；生存工作台至多 9 格。模型设计无需提供配方 |

已知事实写入 `design/<目标>/integration-status.md`。缺少槽序或业务规则时，先查目标行为和相关交接图；不要从坐标排序、遍历顺序或另一个仪式的四槽推断。

## 运行布局字段

位置：`src/main/resources/data/gensokyou/model_rituals/<layout>.json`。准确解码边界在 `ritual/model/ModelRitualLayoutLoader.java`，只在修改输出 schema/报错时查具体校验。

| 字段 | 作用与限制 |
|---|---|
| `id / pattern / level / version` | 独立布局身份、业务身份、业务阶级、正版本；T0 合法 |
| `anchor / blockFamily` | 显式声明四角色所属内容，不用镇魂缺省；与 definition 登记一致 |
| `atlas / bones` | 图集与 idle 骨骼/网格绑定；滤除预览假供物 |
| `period / animations` | 顶层 idle 周期/轨道；其他命名 clip 各持周期和 bones |
| `slots / slotOrder` | 每个 authored ID 对应唯一真实台格和供物位置；顺序是全部 ID 的双射 |
| `cells` | 稀疏交互代理，含锚点格；`slot=-1` 为主体，盘区引用目标槽 ID |
| `boxes / collision` | 命中与碰撞分别导出；解码省略 collision 时会沿用 boxes，不能误把装饰变成碰撞 |
| `clearance` | 必须净空但不一定放代理的格；装配/投影/冲突检查共用 |
| `bounds` | 覆盖动画最大范围的显式包围盒，不拿静态截图范围代替 |

锚点不能兼作真实台位。槽 ID 非负且唯一，允许不连续；框架支持零槽和六槽，具体内容的 `LayoutRef.slotCount` 必须与该阶交接一致。不要把测试用非四槽能力误当作任何旧仪式可改变台数的授权。

## 槽序贯通

- 业务索引→authored ID：`ModelRitualLayout.logicalSlotAt(index)`；反向：`logicalSlot(id)`；真实世界位置：`pedestalPositions(anchor)`。
- 所有行为、`RitualCoreBlockEntity.pedestalPositions()`、自动化 handler、供物渲染与迁移都使用这份映射，不在各入口按世界坐标重排。
- 每个 clip 都必须包含 `slot_<id>` locator；即使 locator 没有 mesh，也要导出轨道，否则真实物品留在错误位置。
- 镇魂已有映射为 `[3,2,0,1]`，炎祭为 `[0,1,2,3]`；这是两个具体内容的事实，不是其他模型的模板。
- 支持旋转时，几何、台位、能力、净空和预览必须使用同一变换；不从视觉方向单独猜槽位。

## 导出器选择与执行

- 目标已有 `design/<目标>/export_runtime.py` 时先用它，仅查看要改的函数。
- 需要 mesh、旋转 cube、多 clip、稀疏交互时，可定位 `design/kagutsuchi-flame/export_runtime.py` 对应函数；仅 idle/已发布镇魂兼容参考 `design/chinkon-monument/export_runtime.py`。不要整读两个导出器再开始，也不要照搬镇魂缺省。
- 可编辑源→运行网格/材质/轨道/layout 必须可复现。`python design/<目标>/export_runtime.py --check` 应逐字节核对，不写文件；先检查目标脚本确实支持此参数。
- 背包三维 OBJ 生成后，必须调用 `design/_model_ritual_inventory.py::export_inventory` 同步烘焙 64×64 GUI 缩略图与 `separate_transforms` 物品模型。GUI 使用共享固定两面父模型，非 GUI 保留 OBJ；图片从本次实际网格/运行图集生成，`--check` 核对 PNG 内容及模型接线。全库补生成/校验使用 `python tools/model_ritual_thumbnails.py [--check]`，不要手工改完 JSON 后留下会覆盖它的旧导出器。
- 不为了“重导一遍”重绘源资产。新增/改绘 PNG 才触发 `gen-textures`；纯复用图集不加载贴图 skill。
- 导出总结只打印每阶 ID/version、台数/槽序、clip 名、面数、代理/净空计数、bounds、差异文件；模型全文留在磁盘。

## 祭品台完整选中框

- **每个 authored 槽 ID 只有一个完整长方体外框**，包住该台底座、立柱、托盘和附属爪沿。指向同一台任何可命中部位时显示同一个框，跨格也不切分。禁止逐格描边、多个盒拼框、按体素表面描边或只圈供物定位格。
- 从实际台体顶点及其模型静态变换计算紧凑 AABB。预览假供物、真实物品的浮动/旋转扫掠、仪式主体及远伸连接装饰不计入。新模型优先将台体归入 `pedestal_body_<id>`；旧命名在 `design/_model_ritual_selection.py::pedestal_owner` 明确映射，不按最近台位或全阵盒猜归属。若台体本身会动，须扩展外框跟随同一台体变换，不能把整个运动包络当常驻外框。
- 独立客户端资源：`assets/gensokyou/model_ritual_selection/<layout>.json`，格式为 `{"layout":"gensokyou:<layout>","pedestals":[{"slot":0,"bounds":[minX,minY,minZ,maxX,maxY,maxZ]}]}`。坐标为相对 anchor 的方块单位，与模型世界渲染一致；每台恰六个有限坐标，最小值小于最大值，ID 与全部 authored 槽双射。零台位布局不需要此文件。
- 目标运行导出器调用 `export_selection(doc, layout, assets, write_json)`，沿用其 writer 的 `--check` / `--dry-run` 语义。共享入口为 `design/_model_ritual_selection.py`；旧资产可用 `python tools/model_ritual_selection.py [--only <layout> ...]` 批量补生成，之后必须跑 `--check`。新命名补完整归属映射，缺台体或未知槽报错，不回退拼格内框。
- `ModelRitualSelectionRenderer` 在 `RenderHighlightEvent.Block` 画一个 `renderLineBox` 并取消原选中框；按命中部位的真实槽归属选台，同格多供位沿用 `offeringHits`。显示资源可跨格，内部命中/碰撞仍按布局分格；不可把显示 AABB 回灌占位或为外框修复改原 layout、已发布指纹、库存及迁移凭证。
- 验收：全量 `python tools/model_ritual_selection.py --check`，JUnit `ModelRitualSelectionTest` 与布局兼容回归；客户端检查空/满台、底座/盘沿/供物命中、跨格时不跳框、相邻及混合盘区不串台，截图后实际打开核对。

## 模型表面放置真实方块

触发：平台要承载床、箱子、工作方块等玩家放置的真实方块，或出现“看着贴住台面，实际放高一格/无法放置”。**支撑、碰撞与方块位置占用是独立条件；只检查下方有支撑不能签收。**

1. **先声明放置契约。** 逐阶记录模型到世界坐标转换、支撑面高度、目标格及允许朝向；床等多格方块包含全部组成格。栏杆、立柱、真实供位等禁放区单列，不能把整个模型上层都要求为空。预期底面高度须与该真实方块的放置规则相容，不能仅看模型表面平坦。
2. **从实际方块位置检查净空。** 本框架普通模型代理不可替换；即使只有 1/8 格薄层，或 `collision=[]`，只要仍在目标格生成代理，真实方块就可能无法放入或被放到更高一格。明确供玩家放置的目标格不应出现在 `cells` 中；不能只删 `collision` 而留下点击代理。`clearance` 是展开时的净空要求，不等于那里存在一个可供玩家替换的代理。
3. **处理采样边界，不挪整座模型。** 顶面恰落在整格边界时，表面采样可能向上一格溢出；应让该支撑面的碰撞/点击采样留在支撑侧。例如梦渡 y=16 顶面曾在 `coreY+1` 生成薄皮，占掉床位。按目标构件处理齐平嵌饰、台阶及必要容差，保留真正高于台面的立柱/栏杆/供位；不要全局裁掉所有模型的上层碰撞，也不要照搬本例的 y=16 或体素阈值。
4. **把契约变成导出断言。** 同时验证支撑几何与完整目标格集合不被模型占用；多阶、允许朝向和多格占地均覆盖。断言检查生成的占位/点击数据，不能只检查碰撞盒厚度。约束仅作用于声明的可放区域，真实障碍保留；在共享导出器增加此类规则时须由内容显式声明区域，不能对所有仪式硬套一层净空。
5. **完成生成链路。** 修改导出代码后实际重导出运行资源，再跑 `--check` 核对可复现性、差异与无关资产哈希；同步运行资源后按 [表面放置验收](verification.md#模型表面放置验收) 测真实物品。仅改了生成器、仅跑旧资源测试或只看到 `BUILD SUCCESSFUL` 都不算完成。
6. **处理已生成的旧占位。** 新 layout 不会自动删除存档里原有的代理方块。列出已取消的旧格，明确重载清理或迁移方案；只处理身份/版本/归属可验证、现布局不再需要且无独立库存的旧部件。保留已替换成床等玩家方块的位置、真实供位与库存；未知归属失败关闭，不强载 owner 区块。已发布指纹和旧凭证另按既有版本/迁移契约处理，不能篡改指纹放行，也不擅自移动玩家已放高的方块。

已验证案例：`design/yumewatari-circle/export_runtime.py` 的支撑与床位净空断言、`YumewatariDeckGameTests` 的真实放置/重载回归；事实与证据见 `design/yumewatari-circle/integration-status.md`。复用检查方法，目标区域与高度按各模型定义。

## 网格绕序与背面剔除

触发：外侧正面消失、从背后反而可见，或树干/拱门/盘壁像被掏空。先检查有向顶点绕序；整座随镜头或距离消失再查 render bounds。缺图棋盘、UV 颠倒、法线光照与背面剔除分别定位，不用同一个开关兜底。

### 已复现的生成器陷阱

- Bezier 管段的截面坐标基与面索引必须匹配手性。既有生成器使用 `u = tangent × ref`、`v = u × tangent`，此时 `u × v = -tangent`；配合原有“沿截面递增，再连下一环”的拼面顺序，侧面朝内。不要只因顶点位置正确就假设绕序正确，也不要同时翻坐标基和面序造成二次反转。
- 奇数边封盖以 `range(0, sides, 2)` 成对覆盖扇区时，既有条件 `i + 1 == sides - 1` 永远命不中：左侧为奇数、右侧为偶数。末段取模后成为 `[末点, 0, 1]`，重复覆盖首扇区；五边形应检查最后一个单独三角扇区，不能把重叠面仅当作法线问题。
- 辅助函数存在不等于链路已接入。沿源 mesh → 世界变换 → 每个骨骼 OBJ / `inventory.obj` → 游戏烘焙核对实际调用和输出；复制出的独立导出器也要覆盖。`--check` 只能证明可复现，贴图/面数烘焙检查不能证明正反面正确。

### 修复边界与顺序

1. 对已交付的可定向实体壳，复用 `design/_mesh_winding.py` 的 `outward_mesh(element)`，建立**非原地修改的渲染副本**；不要直接重建源模型或重绘图集。新建生成器时也应在源头建立一致绕序契约。
2. 先以共享边传播局部一致性，再按各连通壳体的有符号体积选择外侧；不要逐面“背离模型中心”翻面，那会破坏碗、盘和管道的内壁。开口可临时封合用于测向，但不向输出添加封口。新资产若是零体积薄片、非流形或朝向含糊，明确报错并补正面/双面设计契约，不套用实体壳推断。
3. 反转时保留 UV 与原顶点键的对应；封盖仅修复已识别的重叠模式，保留材质与 UV。渲染器的双面开关、关闭剔除或全模型反转都不是混合绕序错误的默认修复。若引入镜像/负尺度，另外核对变换后的手性，避免修好后再次反转。
4. **渲染面与布局采样分流**。骨骼 OBJ 和背包 OBJ 使用修正面；已发布布局的点击、碰撞、净空与 bounds 继续使用原采样输入。哪怕顶点没动，改变多边形扇形三角剖分也可能改变体素化结果，进而改变原始 layout JSON 与迁移指纹。

```python
layout_faces = mesh_world_faces(element, parents)  # 保留原布局采样路径。
render_element, report = outward_mesh(element)
render_faces = mesh_world_faces(render_element, parents)
parts[part].extend(render_faces)                  # 世界与背包共享修正结果。
# 点击/碰撞/净空/bounds 仍使用 layout_faces；不将 render_faces 回灌。
```

修复前后保存哈希，确认目标外旧资源、源 `.bbmodel`、PNG、layout JSON、槽序与轨道不变；记录反转/封盖修复数量。只有明确要改变布局时才另行处理版本/迁移，不借渲染修复刷新冻结基线。项目案例与证据入口：`design/model-winding-fix.md`；验证方法见 [验证与证据](verification.md)。

## 已发布数据

layout 指纹来自原始输入，不用新解码对象重序列化再算。占位/槽序/几何变动可能使旧存档和凭证失配：保留已发布版或明确迁移，不篡改指纹放行。`ChinkonLayoutCompatibility` 的缺字段解码仅服务已发布镇魂，不能扩大到新 definition。
