# 七色人形操演阵 模型接入状态

更新时间/对应提交：2026-12-06（模型设计已交付；本轮修正楼梯、通行、屋面接缝及楼板/桥道重叠，未提交）
目标范围：`gensokyou:doll_orchestration_circle`；model family `doll_orchestration`；真实业务阶级 **T3 / T4 / T5**（累计工位 **16 / 32 / 64**）；复用既有业务
开发模式：已有业务接入（设计阶段已完成三阶源模型、共享图集、编号定位图、绕序复检与交接；尚未编写运行导出器与 Java 代码）

## 下一步（续接先读）

- 2026-12-12 终端真实状态接入已归档：验收见 `openspec/changes/archive/2026-12-12-bind-doll-terminal-to-ritual-state/acceptance.md`，正式规格已同步至 `openspec/specs/`。schema v3 的每核长期任务库、世界目标、版本化命令、独立查看会话及双页签真实任务／库存适配已完成；移动执行能力为待接入。21 个 JUnit suite 共 72 项及专服 9 项 required GameTest 通过；两个真实 TCP 客户端通过同核创建同步、不同核隔离、缓存／部署刷新、查看者离线、权限／距离失效。实际入口创建／重开／查看图／副本、相机／输入焦点保留、选中库存和人形替换刷新、新进程重载世界后的任务及目标恢复已通过。
- 续接任务 7.4 已完成，变更实现任务 48／48：正式成本表新增操演阵 T3／T4／T5 的 45／49／81 件独立成本，三条工坊配方及指导书页已生成；3～5 阶仪式石前置生产链通过 T2／T3／T4 造化的 24／32／40 供位接续。全部 71 条正式配方来源审计通过。13 项终端专服、22 项工坊、54 项相关 JUnit、8 项来源回归和发布包检查通过。正式配方覆盖自动填料、升至 T4 与连续升至 T5、缓存／原凭证／组件继承、缺料与结果占用拒绝、故障回滚及重复凭证拒绝；完整任务库 NBT 逐项相同。高阶选材按现有 `provisional-high-tier` 状态登记。
- 后续运行层必须独立完成：旧 runner 的 `WAITING_OWNER` 在线门控、任务完成立即释放占用、空闲返航及途中接单、同一 doll ID 单投影/库存、区块卸载冻结、模型外勤台面隐藏/物品提取边界与世界提线。旧 `RitualPedestalRenderer` 模型分支早于 `dollWorking` 判断，启用外勤前须修复。GUI 六色头像按真实 seed 取色，四组完整外观用现有文字说明；银色在原头像框标为待适配。

- 当前任务：本轮基本模型接入已完成；复用现有人形操演业务，生成 T3/T4/T5 runtime layout、OBJ、选中框与 GUI 缩略图，并登记共享模型仪式角色。
- 本轮模型修正：以墙外弧形阶梯替换穿墙直梯，补齐平台、桥道和明确门洞；三阶屋顶改为共边连续坡面；上层回廊改为单片闭合楼板，楼梯桥道截短至主楼板边缘和平台内缘之间，踏步止于平台分界。源几何通行与运行碰撞接入分开验收，不把本轮离线通过当作游戏内可走。
- 文件/符号：`design/doll-orchestration/export_runtime.py`；`BuiltinModelRituals.dollOrchestration()`；`ModBlocks.DOLL_ORCHESTRATION*`；`ModBlockEntities` 共用核心/代理/祭品台 BE 集合；布局 `doll_orchestration_t{3,4,5}.json`。
- 本轮完成判据：三阶布局各 16/32/64 个供位，`slotOrder` 沿用模型 authored ID；规则允许 T3/T4/T5 并启用现有开关逻辑；共用核心组件、槽位方块实体、布局物品外观和 idle 动画资源登记完成。按任务要求只编译，未运行测试或实机验证。
- 阻塞/未知：运行导出器 `--check`、完整 layout/选择框检查及客户端/业务行为均未单独验收；`circulation.json` 仍标记 `runtime_collision_verified=false`，实际碰撞/动线须后续实机确认。旧阵蓝图与迁移事务未改动。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成器：`design/doll-orchestration/build_doll_orchestration.py`
  - 源模型：`design/doll-orchestration/doll_orchestration_t3.bbmodel`（T3 爱丽丝提线工房）、`doll_orchestration_t4.bbmodel`（T4 魔导傀儡剧场）、`doll_orchestration_t5.bbmodel`（T5 七色大歌剧院）、`doll_orchestration_all_tiers_lineup.bbmodel`
  - 共享图集：`design/doll-orchestration/doll_orchestration_atlas.png`（256×256 RGBA）
  - 预览与定位图：`preview_t3.png`、`preview_t4.png`、`preview_t5.png`、`preview_all_tiers_lineup.png`、`preview_t5_interior.png`、`preview_architecture.png`（楼梯剖看/屋面特写）、`slot_map.png`、`slot_map_floors.png`、`stats.json`
  - 原点/朝向：16 单位/格，Y 向上，Anchor `(0,0,0)` 在中央指挥台基座底面中心，`+Z` 为南侧主入口正面。
  - 分区契约：
    - **静态主体**：底座台基、中央指挥谱台（核心菜单可达）、欧式白墙木构柱廊与蓝绿铜瓦屋顶、分层回廊楼板与护栏、东西侧宽体楼梯、全部工位台体 `pedestal_body_<id>`（每台底座+立柱+八角丝绒托盘+小丝结归入同一 authored 槽组，供导出单个完整长方体选中框）。
    - **动画装饰**（不占世界格碰撞，均位于高空净空之上）：七色绕线轴架（T3 1 组 7 轴 / T4 2 组 14 轴 / T5 7 组 49 轴，往复卷绕 ±22°）、悬吊傀儡操偶十字木架（T3 6 枚 / T4 8 枚 / T5 12 枚，±6.5° 倾摆）、剧场暖灯（T3 2 盏 / T4 4 盏）、T5 中央七色华盖主吊灯（±1.6 单位呼吸微浮）。
    - **真实供物与净空**：`slot_<id>` 位于各工位托盘正上方（`floor_y + 20`，静止零位移轨道），盘面上方保留 ≥ 2 格净空供真实人形展示；预览假物统一命名 `preview_item_*` 仅用于满盘渲染对比，不作为真实槽位。七色丝线仅为视觉装饰，不限制任何工位任务类型。
    - **行走碰撞与可达性（源设计）**：保留南侧主入口。T4 / T5 东西外翼楼梯宽均为 **28u**（1.75 格），每层高差 56u，以 **7 级 × 8u** 半格踏步连接；T4 梯道中心 R=152u、T5 R=166u，转向平台位于 ±150°（1F）、±90°（2F）、T5 ±42°（3F），平台/入廊桥道等高。桥道只覆盖回廊外沿至楼梯平台内缘的净隙，踏步在平台分界处衔接。主行走带为 T3 R=50u，T4 1F R=80u / 2F R=90u，T5 1F R=80u / 2F R=92u / 3F R=108u。楼梯出口的外栏杆让位，回廊内栏杆连续；工位与支柱避开通道。`circulation.json` 给出真实路径和行走表面名称，楼梯踏步/平台/桥道/楼板需单独导出简化碰撞，不能把整翼或纯视觉件填成整格实体。
    - **屋面衔接**：檐口、坡面与中央采光鼓座采用同组八角控制边；每阶共 6 条坡面→鼓座接缝精确重合，封闭屋面网格零敞口；青铜压脊沿实际共边布置。保留前方舞台开口与 T5 灯楼尖顶。
- 导出器与核验：未创建（待开发接入阶段实现 `export_runtime.py` 并纳入 `tools/model_ritual_selection.py --check`）。
- 行为/业务 spec：待开发核定（速查表确认已有生存业务：人形从台位接任务，支持等待/重复/通知/取放/合成）。
- 规则：待开发核定（允许阶级 T3/T4/T5；不按颜色限制任务种类）。
- 特殊接口：各工位承载真实人形展示与任务交互；无真实床/蜡烛宿主需求，无需在模型表面放置玩家方块。
- 配方开发：本次纯模型设计任务不含配方与材料成本。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T3 | `gensokyou:doll_orchestration_t3` / v1 | 16 / `slot_0..15`，1F 马蹄弧 | `idle` (6.0s 无缝循环) | `doll_orchestration_t3.bbmodel` + runtime export |
| T4 | `gensokyou:doll_orchestration_t4` / v1 | 32 / `slot_0..15` 1F + `16..31` 2F | `idle` (6.0s 无缝循环) | `doll_orchestration_t4.bbmodel` + runtime export |
| T5 | `gensokyou:doll_orchestration_t5` / v1 | 64 / `slot_0..15` 1F + `16..39` 2F + `40..63` 3F | `idle` (6.0s 无缝循环) | `doll_orchestration_t5.bbmodel` + runtime export |

## 接入待办（按实际范围勾选）

- [x] 核定 `doll_orchestration_circle` 的 authored `slotOrder` 为 `0..15 / 0..31 / 0..63`；核心 anchor 继续位于中央指挥台位置，旧阵蓝图与迁移事务未改。
- [x] 运行资产已生成；包含三阶槽 locator、按动线数据导出的碰撞采样、`pedestal_body_<id>` 完整选中框与背包 OBJ/缩略图。导出 `--check` 尚未运行。
- [x] definition + 独立 RitualRules；四角色方块及共享核心/代理/祭品台 BE 登记。
- [x] 共享核心 layout 组件、背包选择器与创造栏自动枚举接入；本次未增加配方/升级。
- [x] 仅有 `idle` 动画，无需非 idle 客户端绑定；现有人形任务菜单和行为继续复用。
- [ ] JEI/指导书/中文翻译入口逐项核对；本次只补模型块与核心物品中英文名称。
- [ ] 目标相关 JUnit/GameTest 通过，确实覆盖 T3/T4/T5 与真实人形任务业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/核心菜单业务/楼梯行走与各层工位可达性/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `build_doll_orchestration.py` / `architecture.py`：重建三阶屋面，替换 T4/T5 外翼楼梯，修正墙段端点与柱线错位；T4 二层、T5 二/三层调整工位分布以留门洞，不改 16/32/64 数量、ID 分组或 6s `idle`。上层回廊楼板使用连续闭合网格，桥道止于主楼板边缘和楼梯平台内缘、踏步端点贴合平台分界；重新生成模型、并排图、特写和按真实路线绘制的楼层图。
- `circulation.json`：交付待导出的简化行走碰撞来源、玩家动线路径与屋面接缝；`runtime_collision_verified=false`，不代替运行布局或实机验证。
- `test_architecture.py`：回归覆盖墙堵楼梯入口、入口桥道缺失、屋面/鼓座接缝张开、上层楼板连续性与楼梯桥道边界；以上几何缺陷必须使校验失败。
- 已有用户工作：保留 `design/doll-orchestration/` 原有旧阵蓝图、任务编辑器与人形预览图（未修改/未删除）。
- 输入变化检查：已将 `docs/model-ritual-design-briefs.md` 中 `doll_orchestration_circle` 从待建模主表移至“已有模型源”。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/doll-orchestration/build_doll_orchestration.py` | 源模型生成，绕序/选中框分组双射/同层间距/`idle` 无缝断言；通行校验覆盖楼梯、平台、桥道和各层回廊，玩家宽 0.6 格、高 1.8 格，横向额外留 1u 余量，按脚印支撑面检查全身与约 30u 头顶空间；结果见本轮 `stats.json` | T3 / T4 / T5 | `stats.json`, `circulation.json`, `preview_t3.png`, `preview_t4.png`, `preview_t5.png`, `preview_all_tiers_lineup.png`, `preview_t5_interior.png`, `preview_architecture.png`, `slot_map.png`, `slot_map_floors.png` |
| `python design/doll-orchestration/build_doll_orchestration.py --check` | 只读复核已生成模型、图集、统计和动线交接与生成器一致，并重跑几何通行/屋面接缝校验 | T3 / T4 / T5 | `stats.json`, `circulation.json` |
| `python -m unittest discover -s design/doll-orchestration -p test_architecture.py -v` | 6 项回归通过：堵墙、断桥、屋面接缝偏移检测及楼板/桥道/踏步边界检查 | T4 / T5（通用建筑检查） | `test_architecture.py` |
| `python design/doll-orchestration/export_runtime.py` 与 `--check` | T3/T4/T5 layout、OBJ、选中框、图集与 GUI 缩略图已生成并通过逐字节校验；槽数、locator、selection ID 等断言通过 | T3 / T4 / T5 | `src/main/resources/data/gensokyou/model_rituals/doll_orchestration_t{3,4,5}.json` |
| `python tools/model_ritual_items.py` | 已将三个 layout 加入共享核心与迁移物品的外观选择器；未运行 `--check` | T3 / T4 / T5 | `assets/gensokyou/models/item/{model_ritual_core,packed_ritual}.json` |
| `\.\tools\gradle_task.ps1 compileJava -Filter 'error:|BUILD'` | `BUILD SUCCESSFUL`，18s；未运行测试 | Java 编译 | `build/agent-logs/20261205-232250-compileJava.log` |
| JUnit / GameTest / 客户端实机 | 按本次任务要求未运行 | T3 / T4 / T5 | — |

## 剩余风险与交付边界

- 已实现：修正后的 T3/T4/T5 三阶 `.bbmodel` 源模型、原 256×256 共享图集、全套渲染预览与楼层动线图、建筑特写和离线通行/屋面共边检查。静态尺寸以 `stats.json` 的 X/Y/Z 为准；其中 `anim_max_blocks` 是预览器固定余量估计，非逐帧采样的最大动画包络，实际导出须按装饰轨道复核。
- 自动验证：源模型绕序、选中框分组双射、同层最小间距（T5 ≥20.08u）与 `idle` 首尾无缝；新增玩家脚印支撑/全身净空及屋面共边断言，并附 3 项缺陷注入回归。
- 实机验证：未测（所有渲染预览图已肉眼打开核对；游戏内运行导出与实机尚未执行）。
- 未测/失败/后续待办：运行导出器与 `model_ritual_selection` 导出、真实逻辑 `slotOrder` 核定、Java 业务登记、JUnit/GameTest 与 T3/T4/T5 客户端实机截图验收。
