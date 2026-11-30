---
name: neoforge-1211-dev
description: NeoForge 21.1 / Minecraft 1.21.1 API、网络、BE 同步、交互、实体与数据包开发速查。按实际修改查主题；已有仪式模型接入优先 model-ritual-integration。
metadata:
  author: bitsson
  version: "2.0"
---

# NeoForge 1.21.1 开发入口

**先核实本次实际涉及的 API，不整读所有历史坑。** 复用既有模型框架只做内容登记时，用 `model-ritual-integration`；该入口已包含此场景的最小约束。

| 当前问题 | 在 [API 参考](references/api-handbook.md) 中定位 |
|---|---|
| 新 API / 方法名不确定 | `验证工作流`、`高频映射名差异`；优先查项目现有用法，再查源码 jar 的具体类 |
| 网络、BE 同步或客户端表现 | `结构性规则` 内对应条目 |
| 方块点击、菜单或创造模式扣物 | `结构性规则` 的交互入口、真实 stack、菜单条目 |
| JEI、shader、InfoLine | 搜对应名称，仅读该条及当前实现 |
| worldgen / 数据包加载失败 | `数据包格式陷阱`、`数值与调试` |
| PowerShell / 编码问题 | 根 `AGENTS.md`；必要时查 `docs/agent-tooling-notes.md` |

- 新/不确定符号从当前项目调用点或 JDK/NeoForge 缓存源码核实，不因每次新会话重复验证已记录的相同签名。
- common 侧不引用 client 类型；注册时不提前解析 `DeferredHolder`。
- BE 数据变更按现有实现落盘并同步，包含空态清除；持续表现由客户端推进，只同步必要变化。
- 服务端权威处理库存、权限和 C2S；同时核对持物与空手交互。
- 数据包目录使用 1.21.1 的单数形式；增加可见文本后跑 `python tools/lang_audit.py`。
- 所有 Gradle 命令经根 `AGENTS.md` 的 wrapper。只运行改动对应的检查；通过后没有新变化就复用报告。

参考页中的 `src/`、`tools/`、`docs/` 等路径相对仓库根。用标题或符号定位段落，避免整页加载。
