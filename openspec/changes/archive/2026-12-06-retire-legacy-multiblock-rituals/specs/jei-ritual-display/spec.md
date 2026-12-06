## MODIFIED Requirements

### Requirement: 数据单源
JEI 配方页签与卡片 SHALL 由模型仪式配方、仪式战利品、专用冶炼配方和海洋特产数据自动派生：`ritual_recipes/*.json` 派生仪式配方卡，`ritual_loot/*.json` 派生工具献祭权重卡，`watatsumi_special.json` 配合原版钓鱼掉落表派生绵津见池卡。新增、删除或修改这些数据文件后无需改动 Java 集成代码即随热重载增删卡片；绵津见原版掉落来源 MAY 由客户端静态表呈现，MUST NOT 要求 dedicated server 同步原版掉落表。客户端需要的数据 SHALL 经服务端快照通道获取，MUST NOT 直读仅在逻辑服务端加载的数据加载器静态状态。

客户端 SHALL 通过业务快照同步/消费仍参与配方和掉落展示的 recipe、smelt、brew、loot、special 与 fuel 数据；MUST NOT 加载、同步或依赖旧 pattern/多方块结构数据作为 JEI 展示的前置条件。模型布局由客户端与服务端各自加载静态资源。同步 SHALL 由 JEI runtime/服务端快照事件驱动，MUST NOT 每 tick 轮询。

#### Scenario: 新增仪式配方文件
- **WHEN** 新增一个仪式配方 JSON 并执行 `/reload`
- **THEN** 对应模型仪式配方卡随数据快照更新，无需旧 pattern 文件或 Java 改动

#### Scenario: 新增献祭权重文件
- **WHEN** 新增一个 `ritual_loot` JSON 并执行 `/reload`
- **THEN** 该仪式的献祭权重卡自动出现在对应页签

#### Scenario: 修改海洋特产池
- **WHEN** 修改 `watatsumi_special.json` 并执行 `/reload`
- **THEN** 绵津见页签的特产池内容更新

#### Scenario: 模型内容无旧 pattern 数据
- **WHEN** 运行时不注册/不加载任何旧 pattern 数据，但加载模型布局和配方数据
- **THEN** 所有现有 JEI 配方、战利品和专用配方页签仍能正确呈现

#### Scenario: 专用服务器客户端内容
- **WHEN** 玩家连接 dedicated server 并打开 JEI
- **THEN** 客户端从服务端快照取得全部配方/战利品展示数据，内容与单人环境一致

#### Scenario: 快照延迟或缺失
- **WHEN** JEI 重建先于服务端新快照，或本轮没有新快照
- **THEN** 最终展示最新快照；新数据到达前保留上次已知内容，不因 pattern 数据不存在而显示空白
