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
- 不为了“重导一遍”重绘源资产。新增/改绘 PNG 才触发 `gen-textures`；纯复用图集不加载贴图 skill。
- 导出总结只打印每阶 ID/version、台数/槽序、clip 名、面数、代理/净空计数、bounds、差异文件；模型全文留在磁盘。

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
