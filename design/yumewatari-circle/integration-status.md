# 梦渡之座 (yumewatari_circle) 模型接入状态

更新时间：2026-12-03
目标：gensokyou:yumewatari_circle；family yumewatari_circle；T0/T1/T2；复用现有被动睡眠产灵业务。

## 下一步

- 当前待办：客户端验收三阶模型展开与视觉、跳夜结算、T1/T2 供位菜单、迁移收回后重放。床位净空、真实床放置及旧表面代理清理已有专项 GameTest 证据。
- 完成判据：床完整放在核心上方一格的平坦台基内；玩家/村民睡眠结算可产灵；T1/T2 真实供位、核心菜单和恢复流程可用。
- 尚未知：尚未进行客户端手动验收；碰撞手感、完整睡眠事件链及截图均待验证。本次 GameTest 只签床放置及旧薄层清理，不代表完整业务接入验收。

## 已核实输入与接线

- 模型源与图集：design/yumewatari-circle/yumewatari_circle_tier_{0,1,2}.bbmodel、yumewatari_circle_atlas.png。源模型拓扑检查既有记录：repaired_caps=0、无非流形。
- 业务：复用 YumewatariBehavior；模型床区 y=coreY+1，XZ 分别为核心周围 5×5、7×7、9×9 格。旧阵仍按核心同层结构包围盒扫描。
- 台基碰撞：导出器将各阶完整 1 格高平坦台基写入碰撞体，作为原版床的连续支撑。装饰水渠不生成碰撞代理。
- 床位净空：台面、齐平月印和踏阶不再把 y=16 顶面采样到 coreY+1；中央 3×3 / 5×5 / 7×7 床位层无点击或碰撞代理，外围真实立柱、栏杆及祭品台保留。模型、贴图、槽序与动画不变。
- 模型规则：被动（toggleable=false），允许阶级 0/1/2，供位 0/4/8。没有新增配方或推测材料成本。

| 阶级 | layout ID/version | 供位 / slotOrder | 动画 |
|---|---|---|---|
| T0 | yumewatari_circle / v1 | 0 / [] | idle，6.0s |
| T1 | yumewatari_circle_t1 / v1 | 4 / [0,1,2,3] | idle，6.0s |
| T2 | yumewatari_circle_t2 / v1 | 8 / [0,1,2,3,4,5,6,7] | idle，8.0s |

## 接入待办

- [x] 源模型可复现导出；包括网格、图集、locator、槽映射、碰撞/点击/净空、动画和 bounds。
- [x] 床区业务适配模型台基的 y 偏移和各阶床区矩形；legacy 扫描保持原行为。
- [x] 登记 definition、独立规则、四角色方块与既有 BE 有效方块。
- [x] 共享核心 layout 外观选择器已登记三阶；创造栏从布局注册表动态枚举，idle 无需额外动画绑定。
- [x] 中英文核心/方块名与指导书模型提示已接入；不添加配方。
- [x] 重新导出三阶运行布局；床位层净空加入导出断言；真实床物品放置与旧薄层存档重载清理专项 GameTest 7/7 通过。
- [ ] GameTest/JUnit 与客户端实机：床区跳夜产灵、菜单供位、收回/重放及视觉检查。

## 本次接线

- 新增 design/yumewatari-circle/export_runtime.py；扩展 design/_sacrifice_model_export.py 的内容级体素钩子，用于整块床台支撑。
- 注册 T0/T1/T2 layout 和模型四角色；复用 YumewatariBehavior 与核心/供位 BE。
- YumewatariBehavior.scanRect 对模型布局读取床台层及该阶 5×5/7×7/9×9范围；旧结构分支不变。
- tools/model_ritual_items.py 增加三个无配方模型变体；Patchouli 条目保留旧结构说明并补充模型核心与床台提示。

## 验证证据

| 检查 | 结果 | 证据 |
|---|---|---|
| python design/yumewatari-circle/export_runtime.py --check | PASS；T0/T1/T2，面数 586/1238/3476，反转面 60/192/972，封盖修复 0 | 运行输出 |
| 台基碰撞范围抽查 | PASS；连续满支撑覆盖 25/49/81 个床台方块 | 生成布局 JSON |
| python tools/model_ritual_items.py --check | PASS；45 个模型变体、30 个既有配方 | 运行输出；本次只增加 3 个外观变体 |
| python tools/lang_audit.py | PASS；中英文 key 对齐、Java literal 与数据派生审计通过 | 运行输出 |
| .\tools\gradle_task.ps1 compileJava -TimeoutSec 240 | PASS | build/agent-logs/20261203-093019-compileJava.log |
| .\tools\gradle_task.ps1 processResources -TimeoutSec 240 | PASS | build/agent-logs/20261203-093534-processResources.log |
| 修复后 export_runtime.py --check | PASS；三阶代理数 75/117/267；只更新 cells/clearance，90 个梦渡视觉资源哈希不变 | 2026-12-03 本次重导出及差异核对 |
| 原版床物品 + 顶面射线 GameTest | PASS；T0/T1/T2 分别 56/120/192 次，共 368 次，床两半均在 coreY+1，台面顶恰为 coreY+1 | build/agent-logs/20261203-101040-runGameTestServer.log |
| 旧表面代理重载清理 GameTest | PASS；三阶含 T2 外围踏阶；保留已放床、其他归属/无归属部件、真实栏杆/立柱/祭品台、供物及核心缓存；owner 未加载不强载，加载后可清理 | 同上；专项共 7 项 required，失败 0、跳过 0 |
| python tools/check_model_ritual_baseline.py --check | PASS；182 个已冻结资源未变 | 2026-12-03 本次输出 |

## 台面薄层修复与旧实例

- 根因：面采样把 y=16 顶面分配到上方格，1/8 格薄层仍是不可替换代理方块；只验证台基支撑会漏掉此问题。
- 导出：保留上次的 YumewatariExporter.interaction_voxels 修正并实际重导出；额外加入中央床位层点击/碰撞双重净空断言。新布局比旧布局分别少 19/37/70 个废弃代理。
- 旧实例：YumewatariDeckRepair 只识别梦渡 v1、y=1、现布局已取消且已改为 clearance 的普通代理。BE 加载后安排单次方块 tick，验证持久化 offset 对应的已加载核心再清理；不扫描猜测其他核心，不清空真实供位。不加载 owner 区块，owner 尚未加载或迁移中则延后。
- 使用：更新并重启游戏/服务器，旧实例所在区块加载后自动清理；已经放在 coreY+2 的床不会自动移动，需拆下再贴台面放置。放置时沿用仪式的潜行交互规则。
- 重跑：.\tools\gradle_task.ps1 runGameTestServer -PyumewatariModelTestsOnly -PgameTestDirectory=build/yumewatari-deck-gametest-focused。
- 验证边界：首次全模型回归因本次测试断言把零阶上方真实装饰误判为空气失败后中止；修正断言后专项 7/7 通过，未宣称其他模型完整回归通过。更改占位后的旧迁移凭证仍遵循原始指纹校验，本次没有篡改指纹放行。

## 交付边界

- 代码编译及资源生成检查已通过。
- 床放置与旧表面代理清理的服务端真实世界 GameTest 已通过；尚未运行本目标完整业务 JUnit/GameTest，也未进行客户端睡眠结算、GUI/迁移或截图验收。
- 后续应先完成上述实机验收，再关闭本接入记录。
