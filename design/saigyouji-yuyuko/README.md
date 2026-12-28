# 西行寺幽幽子 · Saigyouji Yuyuko

用 Blockbench 打开 [saigyouji_yuyuko.bbmodel](../../bbmodel/saigyouji_yuyuko.bbmodel)。Bedrock 格式，内嵌一张 256 × 256 像素图集。正面朝 −Z，鞋底落在 Y = 0。右手持樱色折扇，两只人魂一高一低绕在身侧。

## 二维参考

造型与像素图集从零制作。[参考图及原图链接](../character-refs/幽幽子/sources.md)来自 THBWiki 角色图集。

| 立绘 | 造型依据 |
| --- | --- |
| [《东方妖妖梦》](../character-refs/幽幽子/西行寺幽幽子（妖妖梦立绘）.png) | 浅蓝长裙、偏置的粉白襟边、深蓝腰结与鞋面蝴蝶结 |
| [《东方永夜抄》](../character-refs/幽幽子/西行寺幽幽子（永夜抄立绘）.png) | 宽袖、裙身的白色人魂纹和层叠袖口 |
| [《东方神灵庙》](../character-refs/幽幽子/西行寺幽幽子（神灵庙立绘）.png) | 两颊外翻的短卷发、水滴状人魂与细长焰尾 |
| [《东方萃梦想》](../character-refs/幽幽子/西行寺幽幽子（萃梦想立绘）.png) · [《东方绯想天》](../character-refs/幽幽子/西行寺幽幽子（绯想天立绘）.png) | 三角巾上的红涡、软帽褶边、帽后垂布与领口系带 |

## 三视图

![西行寺幽幽子三视图：正面、侧面、背面](three-view.png)

单张视图：[正面](front.png) · [侧面](side.png) · [背面](back.png)。三张视图采用同一比例与基线，侧面取角色右侧（持扇侧）。

## 动画

模型内附三段循环动画（`loop`，可在 Blockbench 的动画模式切换预览）：

| 动画 | 时长 | 表现 |
| --- | --- | --- |
| `idle` | 2.8 秒 | 身体轻微呼吸起伏，头部微侧，双袖与折扇轻摆，两只人魂上下浮动 |
| `walk` | 1.0 秒 | 双腿交替迈步、双臂反向摆动，裙摆与后发随步伐摇摆，人魂随行 |
| `float` | 2.6 秒 | 整体离地上浮，裙褶外展、双臂展开，折扇、后发与袖摆漂浮，人魂环绕 |

## 编辑分组

- `root / body / head` 下的 `mob_cap` 收纳软帽、三角巾 `crest` 与垂布；`hair` 下可分别调整刘海、两侧卷发与后发。
- `root / body / arm_right / hand_right / sensu` 的九根扇骨共用扇轴，折扇跟随右手。双臂下的 `sleeve_right`、`sleeve_left` 可独立调整袖摆。
- `root / kimono` 下有十六片放射裙褶，`gore_15` 带偏襟。`root / hitodama` 控制两只人魂，隐藏后可单看服装。
- [SP 版](../sp-saigyouji-yuyuko/README.md)沿用相同的头身比例与关节命名。
