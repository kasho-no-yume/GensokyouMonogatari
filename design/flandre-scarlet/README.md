# 芙兰朵露·斯卡蕾特 · Flandre Scarlet

用 Blockbench 打开 [flandre_scarlet.bbmodel](../../bbmodel/flandre_scarlet.bbmodel)。Bedrock 格式，331 个方块，逐面 UV，内嵌一张 256 × 256 像素图集。角色面朝 −Z，鞋底落在 Y = 0。双臂向外舒展，翼骨从背后上扬，让两排水晶垂在肩线两侧。

## 二维参考

造型和像素贴图从零制作。原图链接见 [THBWiki 立绘来源](../character-refs/芙兰朵露/sources.md)。

| 立绘 | 造型依据 |
| --- | --- |
| [《东方刚欲异闻》](../character-refs/芙兰朵露/芙兰朵露·斯卡蕾特（刚欲异闻立绘）.png) | 单侧翘起的马尾、帽沿荷叶边、白色衬裙和折线翼骨 |
| [《东方红魔乡》](../character-refs/芙兰朵露/芙兰朵露·斯卡蕾特（红魔乡立绘）.png) | 红瞳、金色领结、红白配色与彩晶的尖端轮廓 |
| [《东方幻存神签》](../character-refs/芙兰朵露/东方幻存神签（芙兰朵露·斯卡蕾特）.png) | 帽侧大蝴蝶结、腰后缎带与外张的裙摆 |

## 编辑分组

- `root / body / wing_right` 和 `wing_left` 分别控制两翼。每侧从翼根到翼尖依次为 `prism_01` 至 `prism_08`，转轴在挂点。每枚水晶的七段切面沿同一条纵向 UV 排列。
- `root / body / head / mob_cap` 包含软帽、帽带、褶边和红结。侧马尾在同级 `hair / side_ponytail` 下。
- `root / body / sash` 是腰后蝴蝶结。`root / skirt` 按十六片裙褶分组，正中 `pleat_00` 为白色衬裙，两侧 `pleat_01`、`pleat_15` 带白滚边。

## 三视图

![芙兰朵露正面、侧面、背面三视图](three-view.png)

- [front.png](front.png)：正面，双臂展开、双翼对称展开。
- [side.png](side.png)：侧面，可查看帽沿、侧马尾与翼骨的前后层次。
- [back.png](back.png)：背面，可查看腰后蝴蝶结与两翼根部。
- [three-view.png](three-view.png)：以上三张正面、侧面、背面横向排版。

## 动画

模型内置三段 `loop` 循环动画：

| 名称 | 时长 | 内容 |
| --- | --- | --- |
| `idle` | 3.0 秒 | 身体呼吸起伏，头部轻摆，双翼缓慢舒展，侧马尾与腰后蝴蝶结跟随晃动。 |
| `walk` | 0.96 秒 | 双腿交替迈步并带轻微上下起伏，双臂反向摆动，双翼、裙摆、侧马尾与缎带随步伐轻振。 |
| `float` | 2.8 秒 | 整体上浮悬停，双翼连续扇动，双臂外展，裙摆后掠，侧马尾与腰后缎带飘动。 |
