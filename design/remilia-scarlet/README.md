# 蕾米莉亚 · Remilia Scarlet

用 Blockbench 打开[红苹果常态](../../bbmodel/remilia_scarlet.bbmodel)或[神枪「冈格尼尔」持枪姿态](../../bbmodel/remilia_scarlet_gungnir.bbmodel)。两份 Bedrock 源稿各自内嵌相同的 `256 × 256` 像素图集，正面朝向 `−Z`，鞋底 `Y = 0`。造型参考[所提供的立绘](../reference/蕾米莉亚.png)。

## 掌中红果

左手托起红苹果，右手向外舒展，帽饰最高点约 `Y = 30.97`。苹果位于 `hand_left / apple`。

![蕾米莉亚常态三视图及红瞳与苹果特写](sheet.png)

[正面](preview-front.png) · [侧前方](preview-three-quarter.png) · [背面](preview-back.png)

## 神枪「冈格尼尔」 · Gungnir

右手斜举长枪，左手扶腰，双翼抬高。枪尖最高点约 `Y = 35.53`。`hand_right / grip` 的轴心在掌中，旋转它可同时调整握拳和枪身方向。`gungnir` 下的 `scarlet_blade`、`thorn_guard`、`counterweight` 分别控制枪刃、荆棘护手和尾锥。

![蕾米莉亚持枪三视图及枪刃与护手特写](sheet-gungnir.png)

[正面](preview-gungnir-front.png) · [侧前方](preview-gungnir-three-quarter.png) · [背面](preview-gungnir-back.png)

## 两种姿态的共用分组

- `head / bonnet / scarlet_ribbon` 控制帽结，`head / hair / bob` 控制短卷发。
- `body / wing_right`、`body / wing_left` 控制双翼开合；各自的 `wrist_right`、`wrist_left` 可折转外翼，翼膜随翼骨一起转动。
- `skirt` 下有 18 组裙褶和双层裙边。`waist_bow` 下的 `streamer_right`、`streamer_left` 控制两条垂带。
