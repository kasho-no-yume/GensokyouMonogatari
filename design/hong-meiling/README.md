# 红美铃 · Hong Meiling

Blockbench Bedrock 源稿：[`../../bbmodel/hong_meiling.bbmodel`](../../bbmodel/hong_meiling.bbmodel)。使用 `256 × 256` 内嵌像素图集，帽顶约为 `Y = 33`，正面朝向 `−Z`，鞋底落在 `Y = 0`。

![美铃正面、侧前和背面模型预览](preview.png)

## 外观与模型分组

- 红色长发、脸侧小辫、黄绿门卫帽与星形「龍」徽章；青绿色眼睛。造型参考 `design/reference/红美玲.webp`。
- 橄榄绿交领长袍、浅色泡袖、扣结与回纹滚边；下摆开衩，配白裤和绿边黑鞋。
- `root/body/torso/head` 为主体层级；`hair_lock_1..7`、`braid_l`、`braid_r`、`beret`、`robe_panel_01..14` 可单独编辑。
- 待机与行走片段分别为 `idle`、`walk`；`guard_ready` 是可编辑的防守展示姿态。

## 文件

- `preview.png`：正面、侧前和背面排版预览。
- `preview-front.png`、`preview-three-quarter.png`、`preview-back.png`：独立角度预览。
- 源稿可由 `python tools/gen_scarlet_staff_models.py` 重建。
