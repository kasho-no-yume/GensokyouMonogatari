# 运行约束与踩坑（仅涉及的主题读取）

路径从仓库根算。本页收拢原模型接入手册中的运行红线，不要求普通内容登记先读相关实现的全部代码。

## 交互、真实库存与能力

- 盘沿/显示供物的命中都落到同一真实祭品台，其他可达主体打开原核心 GUI。大型模型菜单距离适配交互部位，离开后仍应失效；不能无限远保持菜单。
- Jade 主体显示仪式名、盘区显示祭品台。只有实际安装并测试才能签外部兼容通过。
- 普通部位代理原核心物品接口；无尽藏等专用库存/宿主沿用原行为接口。真实盘区仍是自己的单槽，不能指向另一实例或装饰库存。
- 每次代理访问重新确认原 BE 身份、owner 已加载、match/layout 有效。owner 未加载返回空，不加载区块；拆迁、失效、卸载后旧 handler 必须失效。
- 最小并发证据：两个部位争取同一末件、迁移后继续调用旧 handler、真实盘单槽、相邻实例及跨区块重载。不能只测一次查询返回非空。
- NeoForge 持物/空手分别走 `useItemOn` / `useWithoutItem`；需要让物品处理时两处都放行。修改玩家物品必须用真实 stack，创造判断沿用 `hasInfiniteMaterials()`。

## 布局身份与归属

- 核心 tier 用来选实体布局。结构暂失配或部分区块没加载时不能归零；旧核心灰色回落不适用于模型。
- `RitualMatch` 携带 representation/layoutVersion；缺省构造仍是 legacy，不能只凭 pattern/level 把旧凭证解释成模型。
- 每个代理重载后能找回唯一 anchor；缺 ID、未知 version、指纹不符或歧义失败关闭，不猜相邻实例。
- `ChinkonLayoutCompatibility` 与 `ChinkonPrototypeCompatibility` 仅服务已发布格式/早期 T1 样板。普通新增不读它们、不扩展缺省、不以“兼容”名义扫描邻居或覆盖障碍。
- 不在 `onFormed` 自动展开或转换旧阵。旧系统暂留不代表模型运行依赖旧模板；需要移除旧系统时才查其兼容清单。

## 形状、动画与同步

- 跨格形状依赖位置归属，必须 `dynamicShape()`；静态 shape 缓存会把首个位置的形状复用给其他格。
- 视觉、命中、碰撞、净空分别导出。idle 的实际运动范围用于必要交互/净空；纯视觉装饰不默认铺 BE。不要把静态轮廓或总面数当作交互占用和性能证据。
- 供物区域可点；角色/槽 ID 正确。投影、冲突、真实占位和迁移必须使用同一布局数据。
- render bounds 覆盖最大动画、真实供物和原业务光柱等特效。检查跨区块、远距、低特效及重载，不为避免裁剪缩掉旧业务特效。
- idle 用客户端时间推进，运行状态只同步必要变化；不逐帧发包、不让每个代理 tick、不每帧扫整座模型。新增表现不能用服务端持续 `sendParticles`。
- BE 落盘与同步沿用原实现，处理真栈/空栈与清空。`ItemStack.save(registries)` 对空栈抛异常；定长槽数组写空 tag 保序，不能让 update tag 同路径异常使客户端永远收不到清空/渲染态。

## 全新空包、展开与迁移

- 新核心放下是 packed 状态；服务端预览、冲突标红和二次确认之后走原展开事务。保护/障碍不可强替。
- 每次放置实例用独立随机确认身份。同坐标同阶替换空包，也不能重用旧确认；真正提交才绑定世界唯一记录。
- `ModelRitualCoreItem` 与多个历史 BlockItem 共用 packed 方块的 block→item 映射不能被覆盖；涉及物品注册时保留现有 `registerBlocks` 处理。
- 展开后正常收回走原 GUI「迁移」。缓存、电池、实体物品、会话和专用库存分别对账；普通缓存、原地退物与特殊库存遵循现有迁移契约，不能混成一个“总量”。
- 迁移/展开失败必须回滚，缺区块/歧义/障碍不得留下半座结构或写入错误 owner。改变事务才补读 `openspec/specs/ritual-migration/spec.md` 相关 Requirement；复用时用测试证明。

## 业务与供能的最小边界

模型负责结构表示，业务可以新建或复用，行为均经 `SpiritPowerAccess`。per-pattern 行为实例不持 per-core 可变状态；实例数据由 `RitualBehaviorState` 承载。从零新增的完整流程见 `model-ritual-code-dev`，不要求存在迁移前业务。

非托管核心的缓存与槽核电量独立。`refillsCacheFromSocket()` 只是声明，真实搬运由行为调用；如果修改到这条链才查 `ritual-code-dev` 的补能小节，不能仅因装了模型就改变供能时序。in/out 是两个独立端点上限；路由实搬经 `extractRouted/receiveRouted` 账本，内部产灵/普通费用沿用原通道。动画始终不参与扣费/结算。

更改公共规则或业务语义时，查对应单个契约（lifecycle / core-interface / core-automation / power-attributes / extra-slots），不要把所有 spec 设为每次接入前置条件。
