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

## 动画

两份模型各自内嵌 `idle`、`walk`、`float` 三段 `loop` 循环动画，均以既有分组为驱动对象，首尾关键帧一致，可在 Blockbench 动画模式中继续微调。

| 名称 | 时长 | 内容 |
| --- | --- | --- |
| `idle` | 3.0 秒 | 身体随呼吸轻起伏，头部轻转，双翼缓慢舒展，帽结、短卷发、胸前领结、腰后蝴蝶结与长垂带轻摆，裙边沿周向轻微浮动。掌中红果随左手托举轻轻起伏；持枪姿态的右手稳住神枪、左手扶腰，枪身随握点微动。 |
| `walk` | 0.96 秒 | 双腿交替迈步并带膝弯与鞋尖俯仰，身体前倾起伏，双翼随步点轻扇，裙褶、帽结、长发、腰后垂带与袖结跟随摆动。掌中红果版本右臂前后摆动、左手稳托苹果；持枪版本右手斜举神枪、左手扶腰，枪身随步伐保持稳固。 |
| `float` | 2.8 秒 | 整体升空上下漂浮，身体微仰，双腿自然悬垂后收、鞋尖下垂，双翼连续扇动，裙摆与裙边向外飘散，长发、帽结与腰后垂带向后飘扬。掌中红果版本双臂舒展；持枪版本神枪随右手斜举，衣摆与双翼在气流中展开。 |
