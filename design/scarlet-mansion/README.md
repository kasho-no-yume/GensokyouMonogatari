# 红魔馆 · 红月之下

[庄园全景](estate.jpg) · [游戏实景](in-game.jpg) · [16 个视角与剖面](sheet.jpg) · [交互与战厅坐标](../../src/main/resources/data/gensokyou/scarlet_mansion/layout.json)

在幻想乡**新生成的区域**运行 `/gs_debug tp gensokyo scarlet_devil_mansion`，从南门外 `(2200,97,-964)` 朝北进馆。存档已探索过红魔馆坐标时，用新世界验收整座建筑。庄园覆盖 X `2032..2367`、Z `-1248..-961`，共 21×18 个区块；局部地坪中心 `(0,0,0)` 对应世界 `(2200,96,-1100)`。东西两翼围住钟楼，屋顶以红月穹顶收束，地坪下 80 格是禁地。

## 三次来访

动线取自 `sheet/story_outline.xlsx` 的「主线剧情分段表」。右键蝠翼门印通行，进门后回身点同一式样的门印即可返回。机关按玩家保存；创造模式可直接满足神恩门槛，仍可逐项试玩机关。

执行[机关方块准则](../../docs/landmark-building-guide.md#机关方块准则)：9 道门共 11 个实体印面，每面 16 格 `scarlet_seal`。26 个操作点使用 `scarlet_<puzzle>`，金角红框内分别为钟摆、魔导书、齿轮、血滴与镜面。绯晶刻纹 `scarlet_clue` 标记读数，传动齿 `scarlet_cog` 构成钟摆杆和齿轮台。激光廊的红叉射口 `scarlet_beam` 与冰蓝双箭 `scarlet_gap` 分别标示危险区和安全列。

| 分段 | 来访路线 | 可探索的支路 |
| --- | --- | --- |
| S1-01 · 神恩三阶 | 绕过妖精女仆的货箱墙，从三枚钟摆读出报时快慢。东翼穿过宴会厅到银时舞池；西翼在彩色书架间找齐五行灯，进五曜书库。 | 玫瑰花圃两侧的柱廊、后墙塔楼、红毯梯下、帷幕后备餐间、书架后方的二层阅廊。 |
| S2-01 · 神恩四阶 | 回到前厅，登上红毯阶梯。踏过五级停转的巨齿轮，沿血雾回廊数清吊灯上的血滴。北墙升降门印通向钟楼顶层。 | 齿轮下方的检修层与南端返程金阶、末端两侧平台、血雾回廊边龛。 |
| S3-01 · 神恩五阶 | 前厅大阶梯东侧的窄红毯通向地下封印门。从十字路口进入四重镜像迷宫，找齐四印后沿北路穿过三道光幕。 | 四个镜像死角、最后一道光幕后方的双宝箱。 |

29 只实体宝箱使用 `loot_table/chests/scarlet/` 下的庄园、藏书、钟楼、禁地四张战利品表，按原版容器规则同服共享。每个箱子第一次打开时结算。重点线索也会在门印、灯台附近的动作栏显示。

<details>
<summary>机关答案与复查路线</summary>

- 面北看钟摆，按短、中、长依次点灯：东、西、中央。东翼北墙门印解开。
- 五行相生：木、火、土、金、水。五盏书架灯的局部 `(x,z)` 依次为 `(-119,18)`、`(-69,38)`、`(-134,38)`、`(-106,38)`、`(-82,18)`。
- 齿轮由南到北，落稳后点亮右侧轴灯。回廊朝北三排依次选右、左、中。
- 四个象限以十字路口为镜轴，封印次序自由。激光从南到北的安全列中心为局部 `x=-6,6,0`，在两道光幕之间横移。接触红光即回起点，通关后可自由折返。
</details>

## 剧情与战斗接点

`ScarletMansion.threshold(id)` 是门前的世界脚位。`entrance` 对应洋货商路委托，`clock` 对应咲夜拦路与晚宴邀请，`basement` 对应地下四重魔导封印。委托、邀请函、Boss 出场与胜利结算留给剧情系统。`ScarletMansion.arena(id)` 返回世界坐标、双端包含的无障碍盒，底层即玩家脚位。每座战厅以实体地面、四墙和顶盖围合，出入时仅移动触发门印的玩家。

| 战厅 ID | 用途 | 净宽 × 纵深 × 净高 | 地坪中心（局部） |
| --- | --- | --- | --- |
| `patchouli` | 帕秋莉 · 五曜书库 | 97 × 105 × 47 | `(-94,0,-57)` |
| `sakuya` | 十六夜咲夜 · 银时舞池 | 97 × 105 × 47 | `(94,0,-57)` |
| `remilia` | 蕾米莉亚 · 红月露台 | 107 × 107 × 45，中央穹顶更高 | `(0,74,-81)` |
| `flandre` | 芙兰朵露 · 地下禁忌玩具室 | 119 × 119 × 61 | `(0,-80,-77)` |

## 再生成与验收

```powershell
python design/scarlet-mansion/generate.py
python design/scarlet-mansion/generate.py --check
uv run tools/preview_landmark.py scarlet
.\tools\gradle_task.ps1 test --tests '*ScarletExplorationTest' --tests '*GensokyoLayoutTest' --tests '*LandmarkColorsTest'
.\tools\gradle_task.ps1 runClient '-PscarletProbe'
```

`drawing.py` 定义共用形体和交互标记，`exterior.py`、`interior.py`、`arenas.py` 分别绘制庄园、探索区和战厅。导出器将 637,015 格建筑与机关方块写入 42 份 NBT，并按固定世界坐标生成 `scarlet_mansion.bin`。`--check` 比对分发资源，核对四厅边界、净空、全部门印方块、落点及从庄园南门到所有机关和宝箱的两格净高路线。预览器直接复原 NBT 与 GLC2，宝箱以代理方块标出；`--view moon` 等机位见 `views.json`。

`TiledLandmarkFeature` 在新区块的地表修饰阶段取本区块所属的 48×48 模板，以 16×16 窗口裁剪地下开挖和模板写入。结构与颜色均以固定原点对齐。红月露台跨越世界 Y=192 的原版云层；镜头处于厅内时，`ScarletVaultCloudMixin` 让穹顶星空和月轮完整可见。

`-PscarletProbe` 在 `build/scarlet-mansion-checks` 下创建独立存档。探针检查 378 个区块的地坪、四座战厅的中央净高与前后墙，分别开启四类宝箱，并通过生存玩家的实际方块交互复查阶级、谜题和进出落点。客户端收到玩具室地坪后核对色值，在 `screenshots/` 下保存五处实机视图。成功标记为 `SCARLET_MANSION_PROBE PASS`。

2026-12-27 专属机关验收：图纸复核 127,280 个可达位置；生存探针通过开门、解谜、激光回退与错块拒绝，实景见[前厅钟摆](mechanism-nave.png)、[红叉与通行箭纹](mechanism-rays.png)。
