# 魔法之森建筑蓝图

预览（两个角度）：[爱丽丝宅与阵庭](alice.png) · [雾雨魔法店](marisa.png) · [断冠空树](tree.png) · [巨树纵剖面](tree-section.png)。预览以 landmark 实际色表着色，原版方块只作示意，阵庭以游戏内方块及染色玻璃为准。

[离线多视角走查](../../docs/landmark-building-guide.md#离线多视角走查)：`uv run tools/preview_landmark.py tree` 从当前分发 NBT 生成 `build/landmark-previews/tree/sheet.png`。修改 [tree-views.json](tree-views.json) 可调整第一人称机位。

## 三条游览路线

新世界中可用 `/gs_debug tp gensokyo magic_forest alice`、`marisa` 或 `tree`（替换末尾站点名）到对应入口附近。以生存或冒险模式进入巨树才会触发守卫。

- **人偶师宅**：从南门廊进客厅，往东经过裁衣桌、穿过宽侧门，在带顶看台正对完整三阶阵庭。西北木梯到二层；北墙外有晾布架。仪式直接由正式 pattern 三阶展开，不维护第二份阵图。阵体整体上移两格：核心相对宅邸地坪为 `(12,2,0)`，阵体高度为 `0..9`，西侧有入庭台阶，基础不再埋在生成地形中。
- **雾雨魔法店**：西侧磨实的土路经菌架与灶间到前店，北侧木梯上阁楼，在固定镜旁转身可出试射平台。歪烟道、屋后靶桩和店前突出的小招牌是近景识别点。
- **断冠空树**：南面根洞贴水入树，先看水线三行刻痕。沿西壁琥珀灯折返梯上行：26 格高的断桥接第二组交叉火力，39 格高的西廊通向光栅与宝库，52 格高的横桥通向水位刻轮；继续上行到 78 格高、直径 51 格的露天树冠决斗台。四组守卫与水位解谜由全队共享，穿越光栅和领取主奖按玩家记录。和平难度免战斗封印。

## 再生成与检查

巨树执行[机关方块准则](../../docs/landmark-building-guide.md#机关方块准则)。默认布局在根腹和横枝用 `forest_watermark` 表示刻痕，铜绿包角的 `forest_water_dial` 保留一至三道凸刻。两道光栅的射口用 `forest_emitter`，八个守位用 `forest_guard_seal`。树纹主匣 `forest_main_reward`、地图记录龛 `forest_side_reward` 开启后顶面显出亮星。开发布局见[逆雨之庭](inverse-rain/README.md)。

单独修改默认巨树时，使用以下命令从图纸导出并回读 45 个分件，核对清单偏移、机关 ID、两格净空路线与两道光栅的封闭性：

```text
python design/magic-forest/generate.py --tree-only
python design/magic-forest/check.py --tree-only
```

需要仓库结构工具使用的 Python 包 `nbtlib` 和 `Pillow`。`--tree-only` 只更新树的分件、GLC3 固定色表和预览。无参数的历史三站流程还依赖旧阵庭 pattern。飞行速度、联网判定和遭遇强度在游戏内验收。

2026-12-27 专属机关验收：默认树分件回读通过；`-PinverseRainProbe=legacy` → `-PinverseRainProbe=resume` 以种子 `112358` 从单区块存档继续放置，主匣、刻轮、冠台守位、试炼记录和区块回执通过。见[纹样索引](../../docs/landmark-mechanisms.png)。

所有分件以实际最小角为模板零点，清单偏移与功能机关均使用站点的地坪中心坐标。站点色表单独以保护包围盒最小角为原点；固定色不套用人间之里随机配色。树内空腔显式写空气，树外未指定格保留原地形。

### 新版专用服务器验收

2026-11-28 阵庭高度修复：全新存档 `raised-final-112358-20261128/world`，种子 `112358`，宅邸地坪原点 `(-2224,100,-848)`，核心 `(-2212,102,-848)`，原生 `RitualMatcher` 返回 `gensokyou:doll_orchestration_circle/3`；`20261128-145441-runMagicForestProbe.log` 记录 `MAGIC_FOREST_PROBE PASS`。阵庭步道已收在阵体之外，分发 NBT 的 1,383 个阵块逐格检查通过。下列早期记录中的仪式高度不适用于修复后的新站点。

种子 `112358`，新存档自然加载：爱丽丝 `(-2224,100,-848)`、魔理沙 `(-2500,91,-900)`、巨树 `(-2992,76,-1232)`。探针命中树冠决斗台、树内两处机关和阁楼望远镜，仪式匹配器返回 `gensokyou:doll_orchestration_circle/3`，日志 `MAGIC_FOREST_PROBE PASS`。

### 旧版布局专用服务器验收记录（坐标不适用于新版选址）

`MagicForestStructureProbe` 通过正常区块加载触发放置，然后在实服读取方块和 `RitualMatcher`，没有用 `/place`。两次记录均得到 `MAGIC_FOREST_PROBE PASS`：

| 种子 | 爱丽丝宅地坪原点 | 雾雨魔法店地坪原点 | 断冠空树地坪原点 | 阵法识别 |
| --- | --- | --- | --- | --- |
| 112358 | -2224,100,-848 | -2500,91,-900 | -2992,75,-1200 | doll_orchestration_circle / 3 |
| 271828 | -2256,94,-848 | -2500,91,-900 | -3056,78,-1264 | doll_orchestration_circle / 3 |

两服均命中阁楼镜筒、裂心主奖励、横枝刻轮和根腹守位地板。此探针不覆盖双客户端渲染、阶段武器强度与玩家操作手感。
