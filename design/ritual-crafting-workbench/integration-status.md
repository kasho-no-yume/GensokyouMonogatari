# 灵仪工坊 · 模型与接线

- 业务/方块 ID：`gensokyou:ritual_crafting_workbench`。独立制作设备，菜单内有 81 个材料槽和 1 个结果槽，世界供物台数为 0。
- 原点：锚点方块底面中心，模型单位 16/格；+Y 向上、+Z 为正面。放置时正面对玩家；四个水平方向共用旋转后的几何与占位。
- 外观：深木切角工案、浅石 9×9 阵面、黄铜标尺、侧翼卷轴及笔砚，后架悬挂三张御札。
- 静态外框：模型坐标 `[-22.7,0,-21.79] → [22.7,28.7,21.79]`，约 **2.84×2.72 占地、高 1.79 格**。
- 动画：`idle`，6 秒循环。`charm_0/2` 绕 X 轴 `0 → 5 → 0 → -5 → 0°`，`charm_1` 反相、幅度 4°；关键时间 `0/1.5/3/4.5/6s`，线性插值。纸符扫掠仍包含于静态主体外框。
- 实际占位：同层 3×3 的 9 格，加后排上层 3 格，共 12 格。锚点是唯一 BE，11 个代理无库存。上层中前部留空。
- 碰撞/点击：桌面、桌腿、后架采用按所在格裁切的简化碰撞；悬符仅补充后架点击区域。正面可走到桌缘，右击任一代理打开同一容器。
- 放置预检：完整占位可替换、无流体/BE、世界边界及高度合法、区块已加载、玩家可编辑，且实体不被实体碰撞框包住。失败不消费台体物品。
- 拆除：锚点统一释放 82 格库存并清理所属代理；破坏代理定位锚点，生存掉一个台体，创造模式按正常规则处理。活塞推动关闭。

## 交付路径

- 可编辑源：`ritual_crafting_workbench.bbmodel`
- 图集：`ritual_crafting_workbench_atlas.png`（256×256，16×16 ASCII 材质块）
- 材质数据：`tools/textures/ritual_workbench.py`
- 生成器：`python design/ritual-crafting-workbench/build_model.py`
- 复现检查：同一命令加 `--check`，检查源文件、图集、OBJ、模型 JSON、blockstate 和 item。
- 五视图：`overview.png`；尺寸摘要：`stats.json`。
- 运行网格：`assets/gensokyou/models/block/ritual_crafting_workbench/`，`body` 静态、`charm_0..2` 动画；物品网格包含完整桌体与悬符。
- 代码：`RitualWorkbenchStructure`、`RitualCraftingWorkbenchBlock/PartBlock`、`RitualCraftingWorkbenchRenderer`。

## 验收

- [x] 可编辑源、五视图、图集与运行资源已生成；Java 编译通过。
- [x] 新增放置/朝向/代理交互及生存/创造拆除 GameTest 全通过（15/15）。
- [x] 客户端模型、材质和 idle 实机检查通过；截图归入 `evidence/`。
- [x] 与界面、配方发现和持久化回归一起完成客户端验收：JEI 30 条配方 exact-layout 查询、配方选择/填料/合成/重开、scale 2/3/4 与 854×480、指导书配方页和代理重开均通过。
- [x] 模型仪式获取/核心回归通过：`runRitualCoreRecipeRegressionGameTest`，212/212。
- [x] 成品名统一为“灵仪工坊”；物品 OBJ 原点垂直居中，GUI 显示缩放至 0.9，并通过 Y 偏移 +6 上移物品栏图标。

验收证据：`evidence/workbench-model.png`、`evidence/workbench-proxy-opened.png`、`evidence/workbench-854x480.png`、`evidence/workbench-jei.png`、`evidence/workbench-guidebook.png`。自动化客户端报告位于 `build/ritual-workbench-preview/ritual-workbench-report.json`，完成标记位于 `build/ritual-workbench-preview/ritual-workbench-pass.txt`。模型仪式回归日志：`build/agent-logs/20261206-150724-runRitualCoreRecipeRegressionGameTest.log`。
