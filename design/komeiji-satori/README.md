# 古明地觉 · Komeiji Satori

用 Blockbench 打开 [komeiji_satori.bbmodel](../../bbmodel/komeiji_satori.bbmodel)。Bedrock 格式，197 个方块，内嵌一张 256 × 256 像素图集，逐面 UV。角色正面朝向 −Z，鞋底落在 Y = 0。双臂略向前展开，露出左胸的第三眼和两侧袖扣。

## 二维参考

造型与像素贴图依据以下立绘制作，原图链接见[参考图来源](../character-refs/古明地觉/sources.md)。

| 立绘 | 造型依据 |
| --- | --- |
| [《东方地灵殿》](../character-refs/古明地觉/古明地觉（地灵殿立绘）.png) | 外翻的粉紫短发、半垂眼睑、浅蓝外衣、粉色花纹裙与红鞋上的白心 |
| [《东方 Project 人妖名鉴》](../character-refs/古明地觉/古明地觉&古明地恋（人妖名鉴）.jpg) | 深色发箍、金心发饰、喇叭袖口与绕过肩背的眼线 |

## 编辑分组

- `root / body / head` 下的 `headband` 控制发箍和心形发饰。`hair` 下分前刘海 `fringe`、两侧鬓发 `sidelock_right`、`sidelock_left` 和后发 `back_curls`。
- `root / body / third_eye` 包含眼座、瞳面 `pupil` 和连线 `cords`。转头时同步调整 `temple` 线段的发饰端；调整手臂时对齐 `right`、`left` 线段与两侧金心袖扣。
- `root / skirt` 下的 16 片裙褶各分腰部、蔷薇纹裙面和浅色衬边。鞋袜分别跟随 `leg_right` 与 `leg_left`。

## 三视图

![古明地觉三视图](three_view.png)

`three_view.png` 为正面、右侧面与背面的合影；单张分别为 `front.png`、`side.png`、`back.png`。侧面取角色右侧，可同时看到第三眼、金心发饰与袖口连线。

## 动画

模型内置三个循环播放的动画，可在 Blockbench 动画面板选择预览：

| 动画 | 时长 | 循环 | 内容 |
| --- | --- | --- | --- |
| `idle` | 2.6 s | loop | 呼吸起伏、头部微转，鬓发、后发与发箍轻摆，裙褶随呼吸微微张开 |
| `walk` | 1.0 s | loop | 双腿 22° 交替迈步，双臂反向摆动，身体随步点起伏，鬓发后发惯性摆动，裙褶同步起伏 |
| `float` | 2.4 s | loop | 整体悬浮至离地约 2.2–3.5 个模型像素并轻轻回旋，脚尖下垂，鬓发后发上飘，双臂微展，16 片裙褶向外舒展 |
