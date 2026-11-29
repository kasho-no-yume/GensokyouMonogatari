# 无尽藏托管与旧库存核查

库存常态存放在实际藏晶中。降级退出的晶位、结构失效、切换图案或拆除核心，只解除相应藏晶的托管并恢复可见和独立访问；库存与模式原位保留。升阶或重建时重新接入现场实际内容，不恢复旧快照。普通停机仍保持托管并隐藏。运行中发现晶位冲突会停机，清理后须重新启动。

## 历史记录

旧版核心的 `WujinzangVault.Orp` 只在兼容读取时接管至主世界 `data/gensokyou_wujinzang_recovery.dat`。记录含稳定 UUID、完整原始 NBT、原核心维度/位置、旧键、目标证据及状态；不要把这个文件当作可领取库存或删掉已完成记录。它与后续仪式迁移账本独立，但必须随整个世界一起备份。

实际旧版 `Orp` 条目通常只有 `Mode` 和 `Entries`。核心的 `Seg` 和 `Lvl` 可能已被后续升降级覆盖，不能用它们猜测旧条目的原晶位。这种记录会以 `missing_source_evidence` 冻结并完整保留，不自动重新发放。只有记录本身含可核验的来源维度和坐标证据时，兼容流程才尝试完整恢复；容量不足或目标冲突也不会截断导入。

## 诊断与中断

沿用 `/gs_debug wujinzang` 探针的定位参数。即使核心未成型，探针也输出来源关联的 `WUJINZANG-RECOVERY` 行，包含 `id`、`source`、`status` 和 `reason`。终端信息提示同一记录。未解决记录在核心换图案后仍可按来源查询，未来迁移预检应调用 `WujinzangRecovery.get(level).unresolved(level, corePos)` 并拒绝打包。

状态为 `PRESERVED`（已保全）、`APPLYING`（恢复中）、`COMPLETED`（已核销）和 `FROZEN`（冻结）。恢复中目标不开放菜单、自动化或核心聚合；确认目标库存和回执保存后才核销账本。回执及核销记录在库存取空后保留，防止旧源字段再次出现时重放库存。中断后若缺少回执或内容不能互相证明，冻结原记录供人工核查，不自动向空目标再次导入。账本写入失败时保留源库存并阻止可取消的核心破坏/清理。

历史全局强制加载条目与本仪式新票分开：新票按维度和核心持有；无法证明归属的旧全局条目只记录服务端警告，不能自动删除，避免撤销其他核心或 `/forceload` 的加载资格。

## 开发验证

- `python tools/lang_audit.py`
- `openspec validate fix-wujinzang-downgrade --strict`
- `.\tools\gradle_task.ps1 test --tests '*VaultPositionsTest' --tests '*WujinzangRecoveryTest'`
- `.\tools\gradle_task.ps1 build test --tests '*ritual.*' --tests '*Crystal*'`
- `.\tools\gradle_task.ps1 runGameTestServer --project-prop wujinzangTestsOnly`

GameTest 使用隔离的 `build/wujinzang-gametest-run`；可追加 `--project-prop gameTestDirectory=build/<独立目录>` 避开其他回归进程的世界锁。覆盖实际跨阶匹配、原位留存、构建器与旧代理权限、菜单和 capability 缓存失效、重载历史集合与冲突停机、兼容恢复中断和按所有者维护的区块票。测试模板和测试类均不进入发布 jar，`verifyNoTestContent` 同时检查专用测试命名空间。

恢复中断测试在账本接管、目标预留、目标库存与回执落盘、核销完成等边界中断流程，直接读回实际账本文件和区块 NBT 后对账。写盘失败测试只阻塞隔离世界的临时账本路径，验证源数据不清除、拆除被取消、新图案延后执行，以及后续重扫复用同一记录并完成清理。

JUnit 使用测试专用的自动引导扩展，确保按包或类过滤运行时不依赖其他测试先初始化 Minecraft 注册表。GameTest 完成后还须确认服务器正常保存并退出；仅看到用例通过、进程仍停在 `Saving worlds` 不能视为本轮验证通过。卸载释放票的归属检查使用 `getChunkNow`，避免在正在卸载的核心区块中同步请求加载自身。
