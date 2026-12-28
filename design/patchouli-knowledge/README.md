# 帕秋莉 · Patchouli Knowledge

用 Blockbench 打开 [执书立姿](../../bbmodel/patchouli_knowledge.bbmodel)。Bedrock 格式，内嵌 `256 × 256` 像素图集，正面朝向 `−Z`，鞋底 `Y = 0`，最高点约 `Y = 32.87`。造型参考[所提供的立绘](../reference/帕秋莉.jpg)。

![帕秋莉正面、侧前方、背面和魔法书特写](sheet.png)

[正面](preview-front.png) · [侧前方](preview-three-quarter.png) · [背面](preview-back.png)

## 编辑分组

- `head / nightcap / waxing_moon` 是金色月饰。帽边两侧的发结在 `hat_ribbon_right` 和 `hat_ribbon_left`。
- `head / hair` 下的 `ribbon_lock_right`、`ribbon_lock_left` 分别控制红蓝交错的两束鬓发。`long_hair` 下有九束长发和两侧的飘发。
- `cape` 是肩披；`nightgown` 下的竖纹内裙和 `open_robe` 外袍可分开调整。
- 左手 `hand_left / grimoire` 以书脊上端为轴。转动 `cover_right`、`cover_left` 可调节开合角度，移动 `hand_left` 可带动整本书。

## 动画

三个循环片段均为 `loop`，首尾关键帧闭合：

- `idle`（3 秒）：站立呼吸，头部轻微环视，鬓发、长发、睡帽与肩披随呼吸轻摆，书页细微起伏。
- `walk`（1 秒）：双腿交替迈步，右臂自然摆动，左手稳持魔导书；长发、睡帽饰带、披肩与长裙下摆随步幅摇曳。
- `float`（2.8 秒）：整体离地悬浮，身体微仰，双腿轻屈，双臂展开托书；长发、披肩、外袍与裙摆向后上方飘动。
