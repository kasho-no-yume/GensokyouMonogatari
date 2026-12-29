# 十六夜咲夜 · Sakuya Izayoi

Blockbench Bedrock 源稿：[`../../bbmodel/sakuya_izayoi.bbmodel`](../../bbmodel/sakuya_izayoi.bbmodel)。使用 `256 × 256` 内嵌像素图集，头顶约为 `Y = 32`，正面朝向 `−Z`，鞋底落在 `Y = 0`。

![咲夜正面、侧前和背面模型预览](preview.png)

## 外观与模型分组

- 银灰长发、双侧编辫与绿发结；带褶皱白女仆发饰；红褐眼睛。正面参考 `design/reference/十六夜咲夜.webp`。
- 深蓝女仆裙、白泡袖、胸前围裙、围裙后腰大蝴蝶结、裙边细褶和黑色带扣短靴。
- 腰侧怀表带链，肩侧有三把可独立移动的飞刀。
- `root/body/torso/head` 为主体层级；`braid_l`、`braid_r`、`maid_cap`、`apron`、`apron_bow`、`knife_fan/knife_1..3` 可单独编辑。
- 三个循环片段均为 `loop`，首尾关键帧闭合：`idle`（3 秒）站立呼吸与发梢、围裙轻摆；`walk`（1 秒）双腿交替迈步并带动裙摆、辫发与腰间飞刀摇曳；`float`（2.8 秒）离地悬浮，身体微仰、双臂展开，长发、围裙、怀表与飞刀随气流飘动。

## 文件

- `preview.png`：正面、侧前和背面排版预览。
- `preview-front.png`、`preview-three-quarter.png`、`preview-back.png`：独立角度预览。
- 源稿可由 `python tools/gen_scarlet_staff_models.py` 重建。
