# 灵乌路空 · Reiuji Utsuho

用 Blockbench 打开 [reiuji_utsuho.bbmodel](../../bbmodel/reiuji_utsuho.bbmodel)。Bedrock 格式，286 个方块，内嵌一张 256 × 256 像素图集，逐面 UV。角色正面朝向 −Z，靴底落在 Y = 0。双翼展开，左手收在腰侧，右臂制御棒斜向下伸出。

## 二维参考

造型与像素贴图依据以下立绘制作，原图链接见[参考图来源](../character-refs/灵乌路空/sources.md)。

| 立绘 | 造型依据 |
| --- | --- |
| [《东方地灵殿》](../character-refs/灵乌路空/灵乌路空（地灵殿立绘）.png) | 金边黑日、白色翼内侧与黑羽翼尖、星空披风、右脚岩甲与左脚星轨 |
| [《东方非想天则》](../character-refs/灵乌路空/灵乌路空（非想天则立绘）.png) | 叉腰姿态、暗红发内层、胸前红眼和制御棒铜壳上的黑色回路 |
| [《东方刚欲异闻》](../character-refs/灵乌路空/灵乌路空（刚欲异闻立绘）.png) | 翠绿大蝴蝶结、分层飞羽和短袖轮廓 |

## 编辑分组

- `root / body` 下的 `wing_right`、`wing_left` 以翼根为轴，各自的 `primaries_right`、`primaries_left` 控制外层飞羽。`night_sky` 单独控制星空披风。隐藏 `root / eclipse` 可单独查看展翼立姿。
- `root / body / arm_right / control_rod` 包含接口、铜壳、回路、导轨和发光色棒芯。胸前红眼位于 `root / body / yata`，头顶蝴蝶结位于 `root / body / head / ribbon`。
- `root / skirt` 下为 16 片绿裙褶。`leg_right / boot_right` 下的 `slag` 是分层岩甲；`leg_left / boot_left` 下的 `orbit` 与 `satellite` 是交叉星轨和金色卫星。

## 三视图

![灵乌路空三视图](three_view.png)

`three_view.png` 为正面、右侧面与背面的合影；单张分别为 `front.png`、`side.png`、`back.png`。侧面取角色右侧，可同时看到制御棒、翼根与星空披风的叠层。

## 动画

模型内置三个循环播放的动画，可在 Blockbench 动画面板选择预览：

| 动画 | 时长 | 循环 | 内容 |
| --- | --- | --- | --- |
| `idle` | 2.8 s | loop | 呼吸起伏、头部轻转，双翼与飞羽缓慢开合，星空披风微动，日蚀光环轻轻摆动 |
| `walk` | 1.04 s | loop | 双腿 20° 交替迈步，左臂自然摆动，右臂稳住制御棒随步轻晃，双翼随步点轻振，裙褶与光环同步起伏 |
| `float` | 2.8 s | loop | 整体悬浮至离地约 2.4–3.8 个模型像素并轻轻回旋，双翼抬升 10° 带动飞羽扇动，星空披风与 16 片裙褶外展，日蚀光环在 2.8 秒内旋转一周 |
