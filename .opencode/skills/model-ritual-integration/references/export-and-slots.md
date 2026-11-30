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
| 配方 | 每阶材料、数量、标签替代、升级输入和进度门槛；生存工作台至多 9 格 |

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

## 已发布数据

layout 指纹来自原始输入，不用新解码对象重序列化再算。占位/槽序/几何变动可能使旧存档和凭证失配：保留已发布版或明确迁移，不篡改指纹放行。`ChinkonLayoutCompatibility` 的缺字段解码仅服务已发布镇魂，不能扩大到新 definition。
