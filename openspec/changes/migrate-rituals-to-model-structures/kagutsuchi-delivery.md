# 迦具土炎祭：0～3 阶模型交付与回归

## 交付范围

将既有 `kagutsuchi_flame_circle` 接入模型表示，不改行为身份、四供位语义、等级经济或配方；新增四阶无状态模型核心、实际运行布局、真实碰撞/点击代理、`idle` 与 `burning` 动画、普通 GUI/灵力核心槽、核心栏入口、配方、JEI 和指导书页。

应用户确认，删除二阶双层万向炎轮、三阶十二焰日轮/内环、三阶悬浮重檐顶盖及其檐铃与专属动画。保留二阶中央晶核、铜莲、炉火与香炉；保留三阶公转火羽、神剑、鸟居、熔岩瀑与火炉。旧模型版本未曾正式发布，因此目前从版本 1 导出；布局身份显式绑定图案和资源 id，缺失/重载不得回落镇魂布局。

## 游戏入口和原行为

- 创造栏「仪式核心」按镇魂五阶后接炎祭四阶展示（合计 9 个）；炎祭零阶不可因 tier=0 被误认作旧打包方块。
- 生存工作台配方逐阶九格无序，升级只接收上阶新核心；不会复制 NBT、背包、缓存或迁移凭证。
- 预览共用服务器确认、冲突、障碍保护与迁移账本事务。展开继续使用 `KagutsuchiFlameBehavior`、原核心 GUI、点火/空烧/停等/储灵核心槽、缓存、路由和四个原祭品台。
- 燃烧动画由已有 Kagutsuchi render kind/mask 选择；IDLE / burning 在本地推进，不新增逐帧包。视觉净空只影响新核心的放置冲突预检，不放置代理方块，不阻碍已经展开的主体碰撞/交互。
- 盘区捕获同步改为稳定 N/W/E/S 槽序；普通部位 ItemHandler、菜单距离、存档 owner 与迁移还原沿用共享核心。
- 修改共享模型布局读取器前，已加独立图集、占位角色、碰撞盒、完整 runtime ID 与 locator 身份；旧布局 tag 缺省身份仍只映射镇魂，避免和同阶炎祭串线。镇魂原版本 1 模型、旧阵、凭证和样板升级继续回归。

## 自动化证据

- `build/agent-logs/20261130-151414-compileJava.log`：首次模型接入编译成功。
- `build/agent-logs/20261130-151458-runGameTestServer.log`：首轮发现四阶测试把服务器端尚未 tick 到的即时 renderState 当作客户端状态；测试调整为读真实 update tag，并补上存盘批次/路由限速/确认边界。
- `build/agent-logs/20261130-152315-runGameTestServer.log`：`-PritualRegressionAll -PgameTestDirectory=build/kagutsuchi-model-regression-final`，75/75 required tests 通过。包含炎祭四阶实际启停和燃料批次、4 个可燃/非燃测试物、煤→缓存→真实核心能量守恒、熔岩桶回桶、停机与 NBT 续烧、满缓存空烧/停等、独立路由输出限额、真实 update tag 燃烧 mask、四阶库存与缓存存盘、不同身体代理并发提取、原 GUI 迁移/重复凭证拒绝、失败回滚/确认状态、核心栏、配方合成与输入状态隔离、visual-only 净空不生成 BE、失效再成型、同阶镇魂邻接和旧多方块/旧凭证。
- `build/agent-logs/20261130-152050-runClient.log`：真实 Minecraft 客户端自动运行四阶；每阶网格烘焙、原 GUI 烧料/槽核业务和原 GUI 迁移＋凭证回放均 PASS。T0/T1/T2/T3 客户端读回槽核分别有 60/240/960/3000 灵力，T3 额外留缓存 840；这与单秒产灵、首台燃煤时长及核心槽速率一致。
- 实机截图在 `build/kagutsuchi-model-preview/screenshots/`：每阶 preview、idle、burning GUI、全景燃烧、迁移有损确认与恢复。已打开检查四阶 idle、燃烧、迁移确认；燃烧 GUI 中有真实煤图标、进度/剩余秒与原核心槽，三阶确认截图中显示原提示/按钮。自动相机下 T0～T3 全景递增，T3 已看不到被删除的日轮与屋顶；火羽作为剩余设计保留。
- `python tools/lang_audit.py`：zh-first 语言审计通过；`python design/kagutsuchi-flame/export_runtime.py --check`：导出与工作区运行 OBJ/布局/JSON 逐字节一致。

## 尚未签收的范围

未执行 50 座/跨区块高负载性能与非 Jade 第三方自动化兼容压力测试；逐阶单机截图和能力测试不作为大规模性能结论。其他模型仪式仍按主变更台账逐阶交付。用户现有未提交文件保留。
