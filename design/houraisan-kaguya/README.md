# 蓬莱山辉夜 · Houraisan Kaguya

用 Blockbench 打开 [houraisan_kaguya.bbmodel](../../bbmodel/houraisan_kaguya.bbmodel)。Bedrock 格式，276 个立方体，内嵌一张 256 × 256 像素图集，逐面 UV。辉夜右手举起蓬莱玉枝，正面朝向 −Z，鞋底落在 Y = 0。

## 二维参考

依据仓库中的[立绘与出处](../character-refs/蓬莱山辉夜/sources.md)制作造型与像素纹样。

| 立绘 | 造型依据 |
| --- | --- |
| [《东方永夜抄》](../character-refs/蓬莱山辉夜/蓬莱山辉夜（永夜抄立绘）.png) | 齐刘海、垂直的白结、绯红长裙上的金色花叶与五色玉枝 |
| [《东方 Project 人妖名鉴》](../character-refs/蓬莱山辉夜/八意永琳&蓬莱山辉夜（人妖名鉴）.jpg) | 宽袖金色流云、白褶滚边与披散的长发 |
| [《东方幻存神签》](../character-refs/蓬莱山辉夜/东方幻存神签（蓬莱山辉夜）.png) | 举枝手势、胸前大结和外展的上衣下摆 |

## 三视图与动画

![蓬莱山辉夜正面、侧面与背面三视图](three-views.png)

从左至右依次为[正面](view-front.png)、[侧面](view-side.png)和[背面](view-back.png)。

Blockbench 动画面板包含三段 `loop` 循环动画：

- `idle`（2.6 秒）：呼吸起伏、头部微转，长发、鬓发、垂袖铃与蓬莱玉枝轻轻摆动。
- `walk`（0.96 秒）：双腿交替迈步，身体与头部轻微反向摆动，长裙、长发与垂袖铃随之摇曳。
- `float`（2.4 秒）：整体离地悬浮并缓慢上下起伏，双腿微收，长发、垂袖铃、玉枝与裙摆轻轻飘动。

## 编辑分组

- `root / body / head / hair` 下的 `fringe` 控制齐刘海，`back_hair` 内十一束长发从后颈向裙摆展开，各束可单独调整。
- `root / body / jeweled_branch` 包含金枝、五色宝珠和穗饰。调整持枝姿势时与 `arm_right` 同选。
- `arm_right / sleeve_right / bell_right` 与左侧对应组控制垂袖、袖口和白褶边。胸前大结与五枚小结位于 `root / body / ribbon_closures`。
- `root / brocade_skirt` 下十六片裙褶分三段外展，中下两段交错使用花、枫叶与竹枝纹样，留出深红底色。
