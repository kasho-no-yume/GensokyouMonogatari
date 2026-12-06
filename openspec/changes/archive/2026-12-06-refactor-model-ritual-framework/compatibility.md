# 兼容基线与禁止变化清单

> 2026-12-06 范围对齐：`retire-legacy-multiblock-rituals` 已取代本文中旧多方块 matcher、缺 representation 的 legacy match/凭证及旧阵外观兼容要求。对应 fixture 与已完成对照保留为历史证据；版本化模型布局、指纹、槽序、动画、事务和库存保全仍按本文有效部分验收。`tasks.md` 中尚未完成的客户端、区块重载和性能项目继续保留。

## 1. 本文状态与采集时机

本文定义实施时必须冻结和比较的基线，不是已经采集完成的快照。本提案创建阶段没有生成运行 fingerprint/NBT fixture，也没有运行游戏回归；不能把下列要求描述为已通过。

实施已采集的原始 fixture、来源和逐轮检查见 `delivery.md`，本文仍是验收约束，不自动刷新期望。用户于 2026-11-30 明确旧多方块暂留仅作参考、后续可移除；本次保全旧实例不构成新模型对旧系统的运行依赖。

实施前从**当前实际工作树**采集，记录日期、HEAD、相关工作树 diff 摘要及所纳入内容。原始期望必须在替换生产解析/寻址代码前保存；新实现输出不能反过来作为自己的唯一正确性来源。可在 `src/test/resources/` 中建立专用模型兼容 fixture 目录（具体路径按现有测试约定），运行日志和大型截图放 `build/`，在 change 的交付记录中引用。

## 2. 当前已观察到的内容身份

以下 ID 均为 `gensokyou:` 命名空间，实施时重新枚举；不把列表当作未来内容上限。

| 业务 pattern | level | layout / 全新核心 item 的现有 path |
|---|---:|---|
| `chinkon_hanshou_circle` | 1 | `chinkon_monument` |
| 同上 | 2 | `chinkon_monument_t2` |
| 同上 | 3 | `chinkon_monument_t3` |
| 同上 | 4 | `chinkon_monument_t4` |
| 同上 | 5 | `chinkon_monument_t5` |
| `kagutsuchi_flame_circle` | 0 | `kagutsuchi_hearth` |
| 同上 | 1 | `kagutsuchi_hearth_t1` |
| 同上 | 2 | `kagutsuchi_hearth_t2` |
| 同上 | 3 | `kagutsuchi_hearth_t3` |

必须保留两组方块 ID：

- `chinkon_monument` / `_part` / `_tray` / `_pedestal`；
- `kagutsuchi_hearth` / `_part` / `_tray` / `_pedestal`。

Java 类重命名不等于 registry ID 重命名。继续使用原核心、真实祭品台和无 tick 代理 BE 的 type；具体 BE ID、有效方块集合、capability 挂载与 item-to-block 映射由实施前快照记录，不能凭本表猜测新 ID。

## 3. 每个布局必须保存的快照字段

建议一份可读 manifest + 小型语义 fixture；完整几何仍以原资源及摘要为准，不在文档粘贴数 MB JSON。

| 类别 | 必须保存/比较 |
|---|---|
| 来源 | layout 资源路径、文件 SHA-256、参与导出的网格/图集等文件路径与摘要 |
| 身份 | layout ID、pattern ID、level、version、原 fingerprint、对应全新 item/anchor/角色族 |
| 槽位 | 全部 authored ID、slotOrder、真实 cell、locator、逻辑下标到世界偏移的映射 |
| 体积 | cells 数与语义摘要、每格角色、形状/碰撞摘要、clearance 集、bounds、区块包络 |
| 动画 | period、idle/burning 的骨骼及 track 摘要、无 mesh locator、指定时间的采样期望 |
| 放置 | 固定 anchor 下 targets 的有序或明确规范化快照；AIR 是放置净空，不是实体依赖 |
| 迁移 | `structure()` 完整 tag，含 Pattern / Level / Representation / Layout / LayoutVersion / Fingerprint |

文件 SHA-256 与运行时 fingerprint 是不同用途；两者都要保存，不能用前者替代旧凭证中的后者。测试比较 target/形状集合时可用稳定排序，但不得因此改变生产 fingerprint 的原输入。

## 4. 必须保留的持久化解释

### 4.1 legacy 与版本化模型

- 缺 representation 的既有 `RitualMatch` 构造继续解释为 legacy，不能仅凭 pattern/level 推断 model。
- 旧阵 capture/resolve、旋转、材料差异、旧凭证和 matcher 保留原路径。
- 模型 match key 唯一；带 ID 的 persisted ownership 必须同时匹配 layout ID、tier 和 version。
- 带状态包由世界账本/凭证决定表示和内容，不能由拿在手中的同名 item 或当前方块外观替代。
- 未知 ID/版本/指纹保持数据并拒绝危险操作，不删除、升级或同阶回退。

### 4.2 已有 ownership 与包外观

`ModelRitualPartBlockEntity` 当前使用的 `ModelOffset`、`ModelTier`、`ModelVersion`、`ModelLayout` 继续按原类型和含义读写。真实祭品台的对应 model 归属字段以及 packed BE 的 fresh structure、fresh instance ID、token 和预览外观字段须实施时按实际源码补入 fixture；不得因方法重命名改变持久化语义。

缺 `ModelLayout` 的已支持旧 ownership 只属于镇魂，不扩大为“任意第一个同阶模型”。镇魂旧 T1 样板升级的 tier=0 特例与迦具土合法 T0 分离。原型兼容需覆盖歧义主人、缺区块、原 offset 非法和新增格有障碍等拒绝路径。

模型包外观仍按原布局恢复对应阶核心底座/休眠晶体；legacy 包外观保持旧样。外观属性不是包身份的事实源。

### 4.3 资源和动画缺省

- 旧镇魂省略 atlas / anchor / blockFamily / bounds 的资源仍用原规则解释；特别保留原静态 bounds 数组和计算结果。
- 顶层 bones / period 是旧 idle，`animations.burning` 是旧 burning。内部可转换为命名 clip，但不改原 JSON 字节与指纹。
- 缺 burning 仍按原语义取 idle；槽位无 mesh 仍有可采样定位。
- 现有 mesh 的路径推导、图集、采样时间/循环、位移缩放与 Z/Y/X 旋转组合不因 API 整理变化。

## 5. 库存、灵力和实例边界

必须分别跟踪下列四类资源，不把它们统称为“NBT 全部打包”：

1. 普通核心缓存：按原规则随迁移凭证恢复一次。
2. 槽内灵力核心、台面和额外槽物品：按原规则原地返还，物品电量不能再次计入恢复缓存。
3. 会话/燃料/运行进度：按所属行为原取消或保留规则，不为框架整理统一语义。
4. 世界级特殊库存与绑定：继续由其原权威记录管理，不由通用模型复制。

代理只持归属，不持第二份库存。两个主体接口读写同一宿主，盘区只读写本台；旧 handler 在 BE 替换、结构失效、卸载或迁移后失效。暂时未加载不能导致模型 tier 归零或其他定义接管。

## 6. 必须拒绝的“顺便优化”

| 提议 | 本次处理 |
|---|---|
| 补齐旧 JSON 缺省字段、改 key 顺序后重算指纹 | 禁止；兼容解码与原始指纹路径分离 |
| 为省代理缩减已发布 cells / 改 collision / 清空净空 | 禁止；属于布局/性能变更，另案处理 |
| 把四台换成更多台验证通用性 | 正式内容禁止；用隔离测试 fixture |
| 给 `RitualMatch` 加 layoutId 以支持多皮肤 | 本次不做；先禁止同 key 歧义 |
| 给所有非发电仪式统一补缓存 | 禁止；与本 change 无关且可能改变玩法 |
| 在 onFormed 中展开或把旧阵替换成模型 | 禁止；继续使用已确认的事务 |
| 读取失败就删除凭证/选择同阶布局/强制加载核心区块 | 禁止；失败关闭并保留数据 |
| 重命名 Java 类时顺带重命名 block/item/BE ID | 禁止；代码符号与世界身份分离 |

## 7. 回退边界

本次应做到代码阶段可回退、世界无需反向迁移。回退只处理本 change 产生的修改，不触碰接手时已有变动；不得用 `git reset --hard`、全文件 checkout 或自动清理未跟踪资源。

一旦实现要求提升 layoutVersion、修改 fingerprint/NBT 或迁移玩家世界，就超出了此兼容基线，必须停止并说明原因，再取得明确授权；不能偷偷放宽验收。
