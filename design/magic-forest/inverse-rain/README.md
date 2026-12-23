# 断冠古树 · 逆雨之庭 | 结构交接

**2026-12-23 · A 阶段完成，独立静态版 `inverse_rain_v2`。** 用户选定先交付新版建筑。此目录是下一轮改图与接入的起点。当前游戏内 `/gs_debug tp gensokyo magic_forest tree` 和 `preview_landmark.py tree` 仍指向旧版断冠空树。

[24 机位总览](gallery/sheet.webp) · [魔法店方向](gallery/shop-bearing.webp) · [纵剖面](gallery/section.webp) · [提案](../../../openspec/changes/redesign-magic-forest-tree-dungeon/proposal.md) · [详细设计](../../../openspec/changes/redesign-magic-forest-tree-dungeon/design.md) · [后续任务](../../../openspec/changes/redesign-magic-forest-tree-dungeon/tasks.md)

![南侧全景：左侧炭化断叉，右侧复生偏冠，下方倒木入口与横枝测绘站](gallery/south.webp)

## 走一圈

1. **[倒木](gallery/approach.webp)**。从南侧低处顺着磨实的泥路进入斜卧的空枝。沿年轮、木芯与垂灯穿过最后一道低木肋，先看到远端的蓝光。
2. **[黑水树心](gallery/heart.webp)**。古树在北壁长出一副托住水滴形树种的枝杈。潭边路纹在此分岔，西侧青色引去根下，东侧金色引向高处。天井中央为将来的逆雨留空。
3. **[地下菌海](gallery/cisterns.webp)**。沿西南入口下到根系底部，面向西看闸，左列黄铜浮标、右列蓝色水痕，沿岸向北可从另一口出洞。水池取封闭静水；后续先动浮标再决定水面表现。
4. **[雷裂横枝](gallery/crossing.webp)**。东岸上行，经过北壁、菌棚和南侧采光裂口，过低垂木桥进入[测绘站](gallery/observatory.webp)。外有三角测量架、长镜，内有工作台、图册和档案龛。走北面回枝可直接回到上升路线。
5. **[逆雨天井](gallery/rainwell.webp)**。步道在不等高的树杈、菌盖与修补栈道之间绕行，开口处能[俯瞰来路](gallery/overlook.webp)。中央有 5×5 连续通空区，飞行者可以从水潭直上，再向东切入花庭。上层的两个检查区留给个人穿越。
6. **[新冠花庭](gallery/under-crown.webp)**。花庭落在活枝上，地面主体高 62 格，七瓣外萼包住内苞。花前的粉灯是未来主奖/唤醒位置。西沿可回到天井，领奖与终幕在同一空间。

## 复现与修改

从仓库根目录执行。打开现有成品直接用第三条；前两条分别是重新出图纸产物、从磁盘回读检查。单独给某些机位出大图使用第四条。

```powershell
uv run design/magic-forest/inverse-rain/build_tree.py
uv run design/magic-forest/inverse-rain/check_tree.py
uv run tools/preview_landmark.py design/magic-forest/inverse-rain/inverse_rain.nbt --cameras design/magic-forest/inverse-rain/views.json --out build/landmark-previews/inverse-rain --size 1280 960 --aa 2
uv run tools/preview_landmark.py design/magic-forest/inverse-rain/inverse_rain.nbt --cameras design/magic-forest/inverse-rain/views.json --view heart --view flower --view under-crown --out build/landmark-previews/inverse-rain/detail --size 1600 1200
```

`uv` 读取脚本内依赖，已缓存时可用 `uv run --offline`。检查使用 `tools/landmark_scene.py` 的 GLC3 读取器；完整走查还需要 `tools/preview_landmark.py`、`tools/landmark_raytrace.py` 和本机原版资源 jar，见[项目工具指南](../../../docs/landmark-building-guide.md#离线多视角走查)。本次这三个工具在工作区已有，随包转移或跨机器续接时确认可用。`gallery/` 里保存总览与 11 张原尺寸选图的 WebP 版本；所有 PNG 可在上述 `build/` 输出目录重放。剖面切掉的枝叶、地下外壁和没有环境地形的天际线，结合完整外观判断。

| 入口 | 管什么 |
|---|---|
| [grove.py](grove.py) | `ground` 林地与板根，`leaders` 枝干和偏冠，`fall` 洞口，`limb`、`crown`、`tuft`、`mushroom` 控制形体和材质 |
| [rooms.py](rooms.py) | `heart` 岸线与干路、`lodestone` 树种、`grotto` 三闸与菌穴、`ascent` 分层枝路、`station`、`flower`、`waymarks`；`draw_rooms` 规定覆盖顺序和锚点 |
| [build_tree.py](build_tree.py) | 复用 `tools/struct_compile.py` 与 `tools/export_human_village_common.py`。`LOW/HIGH`、`export`、`cameras` 分别决定边界、分件及预览 |
| [check_tree.py](check_tree.py) | 从磁盘独立还原，检查存档块、颜色、支承、封水与通路。失败先看报出的局部坐标，再用 `--slice` 单独观察 |

修改先动图纸，同步 `draw_rooms` 返回的数据与 `cameras()`，再重建、检查和重渲染。`trail` 在水平面内按最近线段决定每列的高度，同一条绕井路线跨越自己时必须分段调用。生成器修剪至多 24 个离体边角格，超过阈值即报错；大枝、菌盖、平台须通过实体支承接回。若改图使某组完全消失，检查器会提示多余分件，核对 `layout.json` 后移除对应旧产物。避免运行上一级的全站 `generate.py`，它针对分发版和旧人偶阵庭。

## 文件与坐标约定

- [inverse_rain.nbt](inverse_rain.nbt) 为整棵离线预览，`DataVersion=3955`，与 [inverse_rain.local.bin](inverse_rain.local.bin) 同目录同名。地坪包围盒 `[-56,-12,-44]..[56,103,44]`，占地 113×89，含地下总高 116，坐标首尾均计。预览器的单个 NBT 原点为包围盒最小角，**预览坐标 = 站点坐标 + (56,12,44)**。[views.json](views.json) 已平移。例如树心局部脚点 `(0,1,12)` 对应预览眼位 `(56.5,14.62,56.5)`。
- [layout.json](layout.json) 为一个站点对象，[forest/inverse_rain/](forest/inverse_rain/) 是它引用的 49 件。将来装配需按 `gensokyou:forest/inverse_rain/b_…` 对应模板路径，**站点坐标 = 分件局部坐标 + 清单中该件 xyz**。`b_…` 后缀只区分空间分组，不是实际偏移。每件真实最小角可与 32 格分组起点不同。现行 `ForestSiteManifest.read` 要求三个站点；这里的对象只用于未来合并到 `sites` 数组。
- [anchors.json](anchors.json) 全部使用站点坐标，+X 东、+Z 南，绝对坐标只加一次地坪原点。`feet` 是供角色站立的空气格，`interact` 是预留待替换方块，`gauges` 是水尺和水池，`fx` 是表现参考点，`volumes` 是含两端的区域范围（转连续 AABB 上界各加 1）。战区包含枝叶和掩体，只有 `flight` 表示整盒无阻挡。脚点传送建议 x/z 各加 0.5。

| 用途 | 脚点 | 交互块或区域 |
|---|---|---|
| 入口 / 潭边 | `(-12,1,41)` / `(0,1,12)` | 树种 `(0,9,-5)`；雨线 `(0,1,0)` 至 `(0,68,0)` |
| 水闸 A、B、C（南向北） | `(-24,-8,z)`，z 为 `7,0,-7` | 手轮 `(-26,-7,z)`；浮标 x=-27、z+1；旧水痕 x=-27、z-1；档位 y=-8+档 |
| 桥头校准 / 长镜 | `(32,26,10)` / `(39,26,10)` | `(32,27,12)` / `(39,27,12)` |
| 记录龛 | `(38,26,6)` | `(40,27,6)` |
| 穿越 | `(11,30,-4)` → `(8,63,9)` | 检查带 y=36..37、49..50，休息点 `rest_1/2`；空中启动区和落点可按实飞扩展 |
| 花心 / 回潭 | `(16,63,2)` / `(6,63,0)` | 交互 `(16,64,0)`；苞顶 `(16,71,-3)`；守护者候选脚点 `(21,63,3)` |

## 验收记录与下一会话

本次用分件与合件双向核对，整树 **169,308** 格，含 **157,069** 个非空气方块（36 种 ID）、**12,239** 格显式空气；**9,334** 格 GLC3 染色、**83** 个 RGB。重新构建后整棵 NBT、色表与机位哈希一致。24 个视角均可渲染，最终走查无 `Proxy cubes` 或 `Untextured` 提示。

- 跨件重合为 0，方块状态和显式空气与整树一致；所有木叶 `persistent=true`。排除空气与水后，六邻接只有一个连通体。水的底面和四侧封闭，三组水尺与浮标均在预定位置。
- 22 个脚点从入口有支撑可达；菌穴南北两路、横枝桥与站后回枝分别限制搜索区域后仍可达。入口到树心、中央闸、长镜、花前最短网格步数各为 41、71、166、307。按四向移动、升降最多一格、两格净空计算，未模拟精确楼梯碰撞。
- 7 个交互位按站立眼高到方块中心小于 4.5 格且采样无遮挡。`flight` 为 x/z=-2..2、y=1..69 的贯通空井，上方到花庭西沿有水平净空。门区各与可步行的落脚格相交。

**下一步是 B 的 2.1**。新会话若获接入授权，先读 [设计中的旧实现对照与迁移计划](../../../openspec/changes/redesign-magic-forest-tree-dungeon/design.md)，从实例版本、色表键和开发世界装配开始。旧主匣会按固定偏移反推站点，直接替换模板会将刷怪和光束放错位置。三闸现状是浮标 `(2,1,0)`、水痕 `(1,0,2)`，同高静水用于封边；机关、逆雨动画、守卫、首领、复苏和奖励均为后续任务。实机验收还要测跨区块水更新、材质防火、树叶、坡地、照明、飞行速度和多人同步。
