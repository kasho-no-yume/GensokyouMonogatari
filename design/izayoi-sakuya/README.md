# 十六夜咲夜 · Sakuya Izayoi

Blockbench Bedrock 源稿：[`../../bbmodel/sakuya_izayoi.bbmodel`](../../bbmodel/sakuya_izayoi.bbmodel)。使用 `256 × 256` 内嵌像素图集，头顶约为 `Y = 32`，正面朝向 `−Z`，鞋底落在 `Y = 0`。

![咲夜正面、侧前和背面模型预览](preview.png)

## 外观与模型分组

- 银灰长发、双侧编辫与绿发结；带褶皱白女仆发饰；红褐眼睛。正面参考 `design/reference/十六夜咲夜.webp`。
- 深蓝女仆裙、白泡袖、胸前围裙、围裙后腰大蝴蝶结、裙边细褶和黑色带扣短靴。
- 腰侧怀表带链，肩侧有三把可独立移动的飞刀。
- `root/body/torso/head` 为主体层级；`braid_l`、`braid_r`、`maid_cap`、`apron`、`apron_bow`、`knife_fan/knife_1..3` 可单独编辑。
- 待机与行走片段分别为 `idle`、`walk`；`knife_ready` 是可编辑的攻击展示姿态。

## 文件

- `preview.png`：正面、侧前和背面排版预览。
- `preview-front.png`、`preview-three-quarter.png`、`preview-back.png`：独立角度预览。
- 源稿可由 `python tools/gen_scarlet_staff_models.py` 重建。
