---
name: model-ritual-design
description: 从零设计或改造模型仪式的外形、动画、供位和交互体积。新仪式交给 model-ritual-code-dev；已有业务的模型接线走 model-ritual-integration。
---

# 最小读取入口

- 存量仪式先查 [待建模仪式速查表](../../../docs/model-ritual-design-briefs.md)：只读使用说明、共通硬约束和目标业务 ID 对应的一行，不通读整表、源码、旧 pattern、spec 或历史设计。
- 表内区分硬参数与可选意象，并单列已有模型源；未登记运行模型不等于未设计，已有模型优先从目标 `integration-status.md` 的“下一步”续接。
- 特殊宿主/空间耦合交开发定点核对，设计侧标清位置、净空和未知项，不为此递归预读开发手册。表外全新仪式先取得玩法契约；仅当目标事实缺失或输入发生变化时补读对应资料。
- **开工读取到此为止**：本 skill、速查表的说明/共通约束/目标行，以及已有目标交接的本次相关段落。先据此设计、编写目标生成器，不递归列举整个 `design/` 或通读其他仪式生成器。
- **工具可导入执行，不作为预读资料**：`design/_bbmodel_kit.py`、`design/_mesh_winding.py` 的使用契约见下文与[工具参考](references/bbmodel-kit.md)。禁止为熟悉工具按 `1–250 / 251–600 / …` 连续分页读完整实现。仅当参考缺少本次必需接口、签名不符或出现具体报错时，先用 `inspect.signature` / `inspect.getdoc` 或 AST 列符号，再只读相关函数；解决该问题后停止扩读。使用工具不要求额外加载代码搜索/开发 skill。

# 模型仪式需求准则
- 如果仪式不是新设计，而是从旧多方块仪式改造，需注意尽量参考原设计的意象（从仪式用途入手），最重要的是各阶的祭品台数量必须严格保持一致。
- 全新仪式无需旧多方块参考：按新玩法契约确定阶级、各阶台数/逻辑槽序与特殊接口；行为尚未实现时标为开发待办，不从旧阵数量或外形推导。配方、材料成本与进度门槛属于独立玩法/代码任务，不是模型设计交付。
- 不再对仪式外观有任何要求，不要求对称。
- 仪式必须携带一个idle动画。其他动画按需求添加会另外说明。
- 仪式须越高阶越华丽，且体积越大。建议参考占地如下，高度不限。但根据各仪式的意象不同，不需要严格遵守这个占地设计，仅作设计时的建议参考。
- 少用自转环万向节式设计，太烂大街了。宁愿不要那么明显的动态视觉也不要烂大街。

阶级| 0     | 1     | 2       | 3         | 4         | 5         |
建议|3*3~5*5|5*5~8*8|8*8~12*12|10*10~15*15|12*12~18*18|15*15~20*20|

# 模型仪式技术准则

- 外轮廓不必对齐方块格。斜撑、斜檐优先用旋转构件或连续网格；切角、收坡、环沿直接建面，不用叠立方体模拟连续轮廓。保留有意的像素轮廓和材料分界，不为追求低面数牺牲识别度。镇魂 T5 的 [天盖与台基样件](../../../design/chinkon-monument/t5-slope-study/overview.png) 是参考，不是正式运行资产，也不代表着一定要设计一个天盖与台基出来。新网格先和开发侧确认导出支持。
- 分开交付静态主体、动画装饰、必要净空、行走碰撞和实际点击区域。纯视觉件不默认生成实体占位；桥、坡道、台阶另做简化碰撞，供盘、可达主体和自动化端点照原契约标注。交付静态与最大动画包络，留出四周动线；不能因为视觉简化改变供位或交互。
- 每个祭品台将底座、立柱、托盘等台体构件明确归属同一 authored 槽 ID，便于导出**一个覆盖完整台体的长方体选中框**；跨方块格不切分，不用多个盒拼接外框。预览供物、供物动画扫掠和连接主体的远伸装饰不混入台体外框，见 [选中框交接契约](../model-ritual-integration/references/export-and-slots.md#祭品台完整选中框)。
- 表面需要放床、箱子等真实方块时，各阶交接明确支撑面高度、预期放置格/朝向及栏杆、立柱、供位等禁放区；放置格所需空间不铺模型代理。设计侧标注这些区域，开发侧按 [表面放置约束](../model-ritual-integration/references/export-and-slots.md#模型表面放置真实方块) 导出并验收，不为此预读源码。视觉上平坦不能代替真实方块可放置性。
- 每阶交付可编辑源、共享图集、稳定编号定位图、idle 循环。尺寸、真实槽序和特殊宿主先与对应仪式交接；模型设计不拟定配方或材料成本。
- 交接时按 [接入状态模板](../model-ritual-integration/templates/integration-status.md) 提供简短 `integration-status.md`：业务 ID、逐阶台数/逻辑槽序、clip、源/导出路径和特殊接口；未核实标未知、代码/验收待办保持未完成，开发侧据此直接续接，不再预读全部设计历史。

# 建模工具速查（使用时直接查本节）

- 目标脚本放在 `design/<目标>/`；将 `Path(__file__).resolve().parents[1]` 加入 `sys.path`，即可 `from _bbmodel_kit import ...`。依赖 `numpy`、`Pillow`。图集绘制另按 `gen-textures`；这里只处理模型与图集接线。
- 工具使用 **16 模型单位/格、Y 向上**，五视图以 **+Z 为正面**；交接仍显式记录目标原点/朝向。图集为 **256×256 RGBA**，`uv = {材质名: (u0, v0, u1, v1)}` 使用像素坐标，所有材质名必须已登记。
- `m = ModelBuilder(model_name, ns, uv)`；模型名/命名空间跨阶区分，同模型内组名唯一。`push_group(name, origin=(0,0,0), rotation=(0,0,0))` / `pop_group()` 成对使用；`origin` 是旋转枢轴，不会平移子件坐标。几何调用自动加入当前组，不要再次手工挂接。

| 用途 | 常用调用（`m` 为 builder；长度为模型单位，旋转为度） |
|---|---|
| 梁、板、旋转构件 | `m.cube(name, center, size, side_mat, top_mat=None, bottom_mat=None, rotation=(0,0,0), origin=None)`；默认绕自身中心旋转，底材默认跟随顶材 |
| 多边形台基、碗、柱 | `m.profile_mesh(name, center, sides, rings, materials, caps=None)`；`rings=[(相对高度, 内切半径), ...]`，每段一个材质，封盖顺序为首环/末环；闭合轮廓见工具参考 |
| 坡道、曲管、尖峰、晶体 | 按需查[几何接口](references/bbmodel-kit.md#几何接口)的签名与参数含义；不为选构件读实现 |
| 循环摆动 | `make_sway_track(ns, tag, length, amp_x=4.5, amp_z=3.0, phase_flip=False)` |
| 自定义关键帧 | `kf(ns, channel, time, x, y, z, key, interp="linear")`；时间/周期为秒，位置为模型单位，旋转为度，`key` 在命名空间内唯一 |

- clip 输入为 `[{"name": "idle", "length": 秒数, "tracks": {组名: 关键帧列表}}]`；轨道必须引用已存在的组。`make_bbmodel_doc` 会把所有 clip 写成循环，额外业务态动画另行确认。`slot_<id>` 作为真实供物 locator，与实体供盘分组；静止 locator 也保留零位移轨道，每个 clip 均保留这些 locator。
- 单阶生成顺序：`make_bbmodel_doc(m, atlas_filename, atlas_b64, clips)` → `compute_stats(doc, slots)` → `render_5in1_sheet(doc, np.array(atlas_img), stats, title, out_path)`；`atlas_b64` 是 PNG 字节的 Base64，`slots` 是按已确认逻辑顺序记录的位置列表，写文件显式 UTF-8。可直接套用[最小接线示例](references/bbmodel-kit.md#最小接线示例)。
- `compute_stats` 提供面数、静态尺寸、槽位等摘要，**不采样动画**；`anim_max_blocks` 只是静态尺寸加固定余量。五视图也是静态姿态，最大动画包络/可达性须按实际设计核定；图上写的旧槽序文案不决定真实 `slotOrder`。
- 多阶并排图、槽位图与 `run_ritual_build` 仅在需要时查[输出接口](references/bbmodel-kit.md#输出接口)。后者按列表索引从 T0 连续编号并写 `recipes.json`；非连续阶级或不含配方的设计任务直接按真实阶级调用单项函数。
- 预览假供物统一命名 `preview_item_*`，不算真实槽位；`extract_scene_faces(doc, hide_preview=True)` / `compute_stats` 会排除它们。完整工具函数与[绕序契约](references/bbmodel-kit.md#绕序接口)按需查阅；运行导出与游戏验收仍由开发侧续接。
