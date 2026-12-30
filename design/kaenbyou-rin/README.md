# 火焰猫燐 · Rin Kaenbyou

用 Blockbench 打开 [kaenbyou_rin.bbmodel](../../bbmodel/kaenbyou_rin.bbmodel)。角色采用 Bedrock 格式，正面朝向 −Z，站姿鞋底在 Y = 0。256 × 256 像素贴图已内嵌。

造型以项目里提供的 [火焰猫燐参考图](../reference/火焰猫燐.jpeg) 为主。红色双辫、花纹连衣裙、绿色裙褶和两团蓝色骷髅灵火沿用参考图的配色和轮廓。模型比例、逐面像素贴图与分层衣褶参考项目的 [摩多罗隐岐奈](../matara-okina/README.md)。

![火焰猫燐模型预览](model-sheet.png)

## 动画

| 名称 | 循环时长 | 动作 |
| --- | --- | --- |
| `idle` | 2.8 秒 | 身体轻微呼吸，猫耳微动，双辫与双尾错开轻摆，两团灵火缓慢起伏 |
| `walk` | 1.0 秒 | 双腿交替迈步，摆动腿屈膝，支撑脚随步点滚动，袖口、裙褶与双辫跟随步伐 |
| `float` | 2.6 秒 | 身体升空，双臂舒展，鞋尖自然下垂，裙摆外展，灵火从两侧错开回旋 |

[三段动画预览](animations.gif) 将每个动作的一次循环拉到相同长度，方便对照。

## 骨骼与资源

- `head` 下可分别编辑猫耳、刘海、缎带与两条分节发辫。
- `body` 下的 `tail_high_0` 和 `tail_low_0` 分别是两条尾巴的起点。每条尾巴分为八节。
- `skirt` 下的 `panel_00` 至 `panel_15` 控制独立裙褶。鞋子随各自的膝部骨骼摆动。
- `spirits` 下可分别调整两团灵火的焰形、骷髅与火星。隐藏整组可单独查看人物。

GeckoLib 资源位于 `assets/gensokyou` 下的 `geo/entity`、`textures/entity` 与 `animations/entity`。资源名为 `kaenbyou_rin`，动画键名为 `animation.kaenbyou_rin.idle`、`animation.kaenbyou_rin.walk` 与 `animation.kaenbyou_rin.float`。后续可由实体的渲染器与动画控制器引用。

从仓库根目录运行 `python design/kaenbyou-rin/build_model.py --check`，可检查生成文件、UV 范围、骨骼绑定及动画首尾。建模脚本需要 Pillow。无头预览脚本 `render_preview.py --motion` 另外需要 NumPy。
