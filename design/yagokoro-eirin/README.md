# 八意永琳 · Yagokoro Eirin

用 Blockbench 打开 [yagokoro_eirin.bbmodel](../../bbmodel/yagokoro_eirin.bbmodel)。Bedrock 格式，227 个立方体，内嵌一张 256 × 256 像素图集，逐面 UV。永琳右手持弓、左手拈箭，正面朝向 −Z，鞋底落在 Y = 0。

## 二维参考

依据仓库中的[立绘与出处](../character-refs/八意永琳/sources.md)制作造型与像素纹样。

| 立绘 | 造型依据 |
| --- | --- |
| [《东方永夜抄》](../character-refs/八意永琳/八意永琳（永夜抄立绘）.png) | 弓弦斜过胸前，红蓝衣裙在腰线处互换，星图下方环绕八卦纹 |
| [《东方 Project 人妖名鉴》](../character-refs/八意永琳/八意永琳&蓬莱山辉夜（人妖名鉴）.jpg) | 十字帽、蓬袖与向右肩外侧弯出的粗银辫 |
| [《东方幻存神签》](../character-refs/八意永琳/东方幻存神签（八意永琳）.png) | 鬓角短卷、交叠辫股和束起的发尾 |

## 三视图与动画

![八意永琳正面、侧面与背面三视图](three-views.png)

从左至右依次为[正面](view-front.png)、[侧面](view-side.png)和[背面](view-back.png)。

Blockbench 动画面板包含三段 `loop` 循环动画：

- `idle`（2.8 秒）：呼吸起伏、头部轻转，帽檐、鬓发与银辫轻摆，弓与箭随呼吸微微晃动。
- `walk`（1.04 秒）：双腿交替迈步，身体与头部轻微反向摆动，裙摆、银辫和鬓发随之摇曳，双手持弓与箭保持稳定。
- `float`（2.6 秒）：整体离地悬浮并缓慢上下起伏，双腿微收，裙摆、银辫、鬓发与手持弓箭轻轻飘动。

## 编辑分组

- `root / body / head` 下的 `physician_cap` 控制帽身、星纹帽翼与红十字；`hair / silver_braid` 包含八节辫股、红结和发尾。
- `root / body` 下的 `lunar_bow` 与 `arrow` 可分别隐藏。调整握姿时，弓与 `arm_right` 同选，箭与 `arm_left` 同选。
- `root / body / frog_closures` 控制六排白色盘扣。`root / trigram_skirt` 由十六片裙褶围合，每片的 `fold_2` 正面使用独立卦纹，白色衬裙收在 `petticoat`。
