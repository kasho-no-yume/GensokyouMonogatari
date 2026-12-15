# 摩多罗隐岐奈 · Matara Okina

用 Blockbench 打开 [matara_okina.bbmodel](../../bbmodel/matara_okina.bbmodel)。文件采用 Bedrock 格式，内嵌一张 256 × 256 像素图集。角色以站姿左手托鼓，正面朝向 −Z，靴底落在 Y = 0。

## 二维参考

造型和像素贴图从零制作。参考图来自 [THBWiki 角色图集](https://thb.lilywhite.cc/摩多罗隐岐奈#外貌特征)。

| 立绘 | 造型依据 |
| --- | --- |
| [《东方天空璋》EX 面](https://upload.thbwiki.cc/f/f4/摩多罗隐岐奈EX（天空璋立绘）.png) | 站姿、外展的绿裙和从胸前贯穿衣摆的北斗七星 |
| [《东方天空璋》六面](https://upload.thbwiki.cc/5/5e/摩多罗隐岐奈（天空璋立绘）.png) | 红绳小鼓、鼓面粉色纹样、粉绿蓝橙四道灵焰 |
| [《东方刚欲异闻》](https://upload.thbwiki.cc/8/86/摩多罗隐岐奈（刚欲异闻立绘）.png) | 上翘的幞头、金色帽缘、鬓发和宽袖的深色滚边 |
| [《东方 Project 人妖名鉴》](https://upload.thbwiki.cc/thumb/9/9a/摩多罗隐岐奈（人妖名鉴）.jpg/300px-摩多罗隐岐奈（人妖名鉴）.jpg) | 长发分束和鼓身交叉系绳 |

## 编辑分组

- 隐藏 `root / four_seasons` 可单独查看角色和鼓。四道灵焰分别在 `spring`、`summer`、`winter`、`autumn` 下。
- `root / body / tsuzumi` 包含鼓身 `drum_shell` 和垂绳 `drum_cords`。调整托鼓手势时可同时选中 `arm_left` 与 `tsuzumi`。
- `root / body / head` 下的 `futou` 和 `hair` 分别控制幞头与发束。
- `root / body` 下的 `tabard_front` 和 `tabard_back` 分别对应前后星图。每片沿胸、腰、下摆分段，共用连续的纵向 UV。绿色裙褶位于 `root / hakama`。
