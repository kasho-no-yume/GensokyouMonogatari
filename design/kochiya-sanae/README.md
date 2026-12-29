# 东风谷早苗 · Kochiya Sanae

用 Blockbench 打开 [kochiya_sanae.bbmodel](../../bbmodel/kochiya_sanae.bbmodel)。Bedrock 格式，199 个方块，逐面 UV，内嵌一张 256 × 256 像素图集。正面朝向 −Z，鞋底落在 Y = 0。早苗右手举御币，左手向外舒展，纸垂和长发向同一侧飘动。

## 三视图

![东风谷早苗正面、侧面与背面三视图](sheet.png)

[正面](front.png) · [侧面](side.png) · [背面](back.png)

## 二维参考

模型和贴图从零制作。[参考图来源](../character-refs/东风谷早苗/sources.md)与本地立绘：

| 立绘 | 造型依据 |
| --- | --- |
| [《东方风神录》](../character-refs/东风谷早苗/东风谷早苗（风神录立绘）.png) | 白色分离袖、点纹蓝边、及踝的蓝裙与露出的白色衬裙 |
| [《东方非想天则》](../character-refs/东风谷早苗/东风谷早苗（非想天则立绘）.png) | 绿发分束与高光、红眼蛙饰、双道发环与绕发白蛇 |
| [《东方虹龙洞》](../character-refs/东风谷早苗/东风谷早苗（虹龙洞立绘）.png) | 深色御币杆、折纸轮廓、白袜与深色鞋 |

## 编辑分组

- `root / body / head / frog` 控制蛙饰。`head / hair` 下的 `white_snake` 和 `sidelock_left` 共用左侧发束的走向，调整发束时一起选中这两组。
- `root / body / arm_right / hand_right / gohei` 的轴心在掌心，旋转这一组可改变御币倾角。两臂的 `sleeve_* / drape` 分别控制垂袖。
- `root / hakama` 下有 16 组 `gore_*`，各自从腰际向外展开，包含蓝裙、滚边和白色衬裙。`root / leg_right` 与 `leg_left` 可分别调整站姿。

## 动画

模型内置三段循环动画，均以 `loop` 循环并首尾衔接：

| 名称 | 时长 | 循环 | 动作 |
| --- | ---: | --- | --- |
| `idle` | 2.8 秒 | `loop` | 呼吸起伏、头部轻转，御币与垂袖随呼吸微摆，发束与绕发白蛇轻晃。 |
| `walk` | 1.0 秒 | `loop` | 双腿交替迈步，身体轻微前倾并左右摆动，左臂大幅前后摆动、右臂持御币小幅摆动，裙摆、垂袖与长发跟随。 |
| `float` | 2.4 秒 | `loop` | 整体升离地面并上下悬浮，身体微仰，双臂与御币抬起，双腿并拢后摆、鞋尖下垂，裙摆与长发向后飘动。 |
