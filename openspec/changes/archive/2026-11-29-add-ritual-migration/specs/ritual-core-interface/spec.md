## ADDED Requirements

### Requirement: 通用迁移功能入口
全部成型仪式的通用面板及无尽藏专属终端 SHALL 在功能区提供「迁移」按钮，tooltip 首行为「将整个仪式打包带走」。按钮 SHALL 独立于 toggleable 和行为注入操作，MUST NOT 挤掉既有行为按钮或被红石代管触发。点击 SHALL 经过服务端菜单距离、目标及权限校验，再进入迁移或有损确认流程。

#### Scenario: 非启停仪式也可迁移
- **WHEN** 玩家打开未声明 toggleable 的成型仪式
- **THEN** 可见迁移按钮，现有操作仍完整可用

#### Scenario: 无尽藏专属终端
- **WHEN** 玩家打开无尽藏终端并点击迁移
- **THEN** 进入同一服务端迁移流程，关闭相关终端前正确处理临时合成槽和光标物品
