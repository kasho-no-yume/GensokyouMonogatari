# 魂魄妖梦 · Konpaku Youmu

用 Blockbench 打开 [konpaku_youmu.bbmodel](../../bbmodel/konpaku_youmu.bbmodel)。Bedrock 格式，175 个方块，逐面 UV，内嵌一张 256 × 256 像素图集。角色面朝 −Z，鞋底落在 Y = 0。右手低持出鞘的楼观剑，左手握住带鞘的白楼剑，半灵悬在左肩外侧。

## 二维参考

造型和像素贴图从零制作。原图链接见 [THBWiki 立绘来源](../character-refs/魂魄妖梦/sources.md)。

| 立绘 | 造型依据 |
| --- | --- |
| [《东方妖妖梦》](../character-refs/魂魄妖梦/魂魄妖梦（妖妖梦立绘）.png) | 银色齐刘海、黑发带、胸前白纹与长短双刀 |
| [《东方神灵庙》](../character-refs/魂魄妖梦/魂魄妖梦（神灵庙立绘）.png) | 深青马甲、裙边魂纹、短袜和黑色搭扣鞋 |
| [《东方鬼形兽》](../character-refs/魂魄妖梦/魂魄妖梦（鬼形兽立绘）.png) | 白色短袖、弯曲的刀尖、柄尾白穗和回卷的半灵 |

## 编辑分组

- `root / half_phantom` 可整体移动或隐藏。圆头由 `will_o_wisp` 叠出，尾部从 `wisp_0` 到 `wisp_6` 逐级收细。
- `root / body / arm_right / forearm_right / hand_right / roukanken` 控制楼观剑。刀身分为 `steel`、`curve`、`point`，转轴在握柄处。
- `root / body / arm_left / forearm_left / hand_left / hakurouken` 控制白楼剑。`saya` 是深色刀鞘，`kojiri` 是金色鞘尾。
- `root / body / head / headband` 包含发带与黑结。`root / skirt` 下十六片裙褶交替排列素面和白色魂纹，底边各有独立的 `lace`。

## 三视图

![魂魄妖梦正面、侧面、背面三视图](three-view.png)

- [front.png](front.png)：正面，右手低持楼观剑、左手握白楼剑，半灵悬在左肩外侧。
- [side.png](side.png)：侧面，可查看发带黑结、双刀与半灵尾部的前后层次。
- [back.png](back.png)：背面，可查看后发、双刀握持位置与半灵卷尾。
- [three-view.png](three-view.png)：以上三张正面、侧面、背面横向排版。

## 动画

模型内置三段 `loop` 循环动画：

| 名称 | 时长 | 内容 |
| --- | --- | --- |
| `idle` | 3.0 秒 | 身体轻缓呼吸，头部微摆，双臂与双刀随呼吸轻晃，半灵缓慢回卷。 |
| `walk` | 1.0 秒 | 双腿交替迈步并带轻微上下起伏，双臂持刀前后摆动，裙摆、鬓发与半灵跟随摆动。 |
| `float` | 2.8 秒 | 整体上浮悬停，手臂外展抬起双刀，双腿后收，裙摆与鬓发后掠，半灵回卷摇曳。 |
