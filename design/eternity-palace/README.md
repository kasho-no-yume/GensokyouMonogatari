# 永远亭 · 竹海双月

[全景](estate.jpg) · [双兔月庭](courtyard.jpg) · [游戏实景](in-game.jpg) · [20 个视角与剖面](sheet.jpg) · [门印、灯位、战场与宝箱](../../src/main/resources/data/gensokyou/eientei/layout.json)

在幻想乡新生成的竹林中执行 `/gs_debug tp gensokyo misty_bamboo_grove`，从南门外 `(1650,81,2538)` 面北进入。已探索过这片竹林的存档，用新世界验收整座建筑。以地坪 `(1650,80,2300)` 为局部零点，+X 向东，+Z 向南。占地 X `1456..1839`、Z `2064..2543`，共 24×30 个区块。地标及南门外的迎客道共用一整块平地，外沿另留 8 格植被净距。

## 三次来访

动线按 `sheet/story_outline.xlsx` 的「阶段总览」与「主线剧情分段表」。认准金座上的月结纹章，右键门心的弦月印进出。来访者各自保留解谜进度，创造模式可直接满足神恩门槛。45 只共享宝箱按首次开启结算，四张表在 `data/gensokyou/loot_table/chests/eientei/`。

执行[机关方块准则](../../docs/landmark-building-guide.md#机关方块准则)：11 道门共 17 个实体印面，每面菱形 13 格均为 `eientei_seal`。27 个操作点使用 `eientei_<puzzle>`，按罗针、药瓶、星轮、石钵、玉枝、龙珠、归燕辨认。读数用 `eientei_clue`，兔耳与火幕门槛用 `eientei_ears`、`eientei_robe`。普通檐灯负责照明。

| 剧情分段 | 主路 | 探索支路 |
| --- | --- | --- |
| S1-02 · 三阶，恢复草药供应 | 送药兔迷失在竹阵中。四方灯亭 → 兔耳陷阱廊 → 双兔月庭 → 紫雾拉门。 | 竹阵折返路、帘后暗仓、东西药栈的装货夹层、西池朱桥下、东边竹林深处。 |
| S2-02 · 四阶，铃仙求援 | 穿过神代药雾，沿青线向西，调五行剂量、拨月都星轮。秘药炼成殿里的实验簿指向仍在供能的后户之楔。 | 药架背后、两座观测档案库、东廊停在五个时刻的摆锤与屏风夹道。 |
| S3-02 · 五阶，破开须臾障壁 | 从内廊沿紫线向东。五个独立试炼房折叠在庭下，依次通往最深处的满月内殿。 | 每室各两箱；失手只回溯当前试炼。往南点门印可逐室折返。 |

<details>
<summary>机关走查与答案</summary>

1. 红针向北，按各亭吊灯从一到四盏走东、北、西、南。陷阱廊三排都过双耳等高的门：面北靠右、靠左、居中。每排之间有足够距离横移，走错回廊口。
2. 西翼按瓶身金刻把木、火、土、金、水调成 `2、1、3、1、2` 剂，三剂之后归零。土剂瓶背后进入观星室。月轮每次带动右邻，最右接最左；初态点中一次、东两次，三月同圆。出炼成殿后再向东走。
3. 佛前石钵：东池的倒影是满月。蓬莱玉枝：沿阶梯上三座平台，次序自由。火鼠裘：青光时依次过三道门，金色为即将复燃的提示。龙首之玉：沿中央珠列由南往北读，依次点南、西、北、东。燕子安贝：对照屏风上的星点，从最高燕巢往下，西向东编号 `4、2、5、1、3`。

</details>

## 剧情与战场接点

`Eientei.threshold(id)` 返回门前的世界脚位。`entrance` 对应商路委托，`courtyard` 对应前庭会面，`mist` 对应铃仙的劝阻与求援，`eirin` 通往炼成殿，`stillness` 通往五难题，`kaguya` 通往内殿。当前门印依据神恩和探索进度通行，`stillness` 记录的前置是到访炼成殿。委托、首领出场、胜利判定、后户秘纹与药铺交易解锁由剧情系统接手。

`Eientei.arena(id)` 返回包含两端、底层位于玩家脚部的世界坐标盒。室内的月轮、星轨、花纹和灯带全部嵌入墙、天花和地坪，转移玩家时保留封闭的六个面。室外 `Eientei.barrierPanels(id)` 提供净空外侧四壁和顶盖的五个互斥盒，供战斗控制器按需启闭；平时庭院和上空自由通行。

| ID | 场地 | 净宽 × 纵深 × 净高 | 局部地坪中心 |
| --- | --- | --- | --- |
| `courtyard` | 因幡帝与铃仙 · 双兔月庭 | 131 × 119 × 64 | `(0,0,61)` |
| `eirin` | 八意永琳 · 秘药炼成殿 | 125 × 125 × 55 | `(-87,0,-137)` |
| `kaguya` | 蓬莱山辉夜 · 永远与须臾的内殿 | 141 × 141 × 69 | `(87,0,-137)` |
| `grove` | 竹林深处 · 可选妹红联动 | 81 × 81 × 48 | `(128,0,53)` |

## 导出与验收

```powershell
python design/eternity-palace/generate.py
python design/eternity-palace/generate.py --check
uv run tools/preview_landmark.py eientei
.\tools\gradle_task.ps1 test --tests '*EienteiTest' --tests '*ScarletExplorationTest' --tests '*GensokyoLayoutTest' --tests '*LandmarkColorsTest'
.\tools\gradle_task.ps1 runClient '-PeienteiProbe'
```

`drawing.py` 提供构件与交互点，`garden.py` 绘制前庭、竹阵和药栈，`palace.py` 绘制内廊，`halls.py` 绘制战厅，`trials.py` 绘制五难题。图纸导出 743,566 格建筑与机关方块、80 份 48×160×48 结构 NBT 和一份 GLC2。`--check` 逐格验证室内外边界、净空、门印与落点，按开门次序检验两格净高步行网络与全部操作点、宝箱，再比对分发资源。

`TiledLandmarkFeature` 在地表修饰阶段按 16×16 窗口开挖试炼房、写入模板及功能宝箱。`-PeienteiProbe` 使用 `build/eientei-checks` 下的独立世界，检查自然生成的区块、四处战场与空气墙预留、四种战利品、神恩门槛、机关回溯、双向门印和客户端逐格配色。成功标记为 `EIENTEI_PROBE PASS`。

2026-12-27 专属机关验收：图纸复核 191,012 个可达位置；生存探针通过五难题和双向门印、同坐标错块拒绝、不可挖掘与防活塞属性、弦月门印染色。见[纹样索引](../../docs/landmark-mechanisms.png)。
