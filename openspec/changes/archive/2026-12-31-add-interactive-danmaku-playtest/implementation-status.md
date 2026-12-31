# 实施记录

## 2026-12-30：M0–M1 首批内核

- 前置 `test --tests com.bitsson.gensokyou.danmaku.program.*` 通过，日志：`build/agent-logs/20261230-094251-test.log`。wrapper 等待超时后构建自行完成，未重复启动。
- 前置 `checkDanmakuPreview` 通过：21 个文件匹配，日志：`build/agent-logs/20261230-094907-checkDanmakuPreview.log`。静态基准保持原状。
- 最终内核/接口专项：46 tests，0 failures/errors；Python 代理/JSON Schema 检查 7 tests 通过。
- 最终联合验证：`checkDanmakuPlaytest checkDanmakuFlightCalibration checkDanmakuPreview verifyNoTestContent` 全部通过；日志：`build/agent-logs/20261230-103002-checkDanmakuPlaytest_checkDanmakuFlightCalibration_checkDanm.log`。
- 已有动态合成世界、正式程序/wire/replica、延迟动作、会话绑定观察、幂等/并发防护、同源碰撞、本地诊断接口、受限同源代理和诊断记录前缀。
- v1 schema、时序与采样说明、试点 hash 以及实机采样容差已落盘；试点难度保持 `NOT_EVALUATED`。

## M1 一致性报告

### 实机运动

- 采集命令：wrapper `runClient --project-prop danmakuFlightCalibration=true`；日志：`build/agent-logs/20261230-101534-runClient.log`。新建隔离生存世界，授予 1 阶飞行，按真实移动键完成采集，客户端已自动退出。
- 7 类输入 × 惯性开/关 = 14 例，每例 120 tick；1680 个客户端 PRE/POST、1681 个服务端 POST 样本。
- 逐例从首个 PRE 状态连续重放输入，中途不纠正模型位置。14 例均符合预先冻结的容差；最大位置误差 0.000987232 格，速度 0.000038770 格/tick，AABB 面 0.000842565 格；±2 tick 窗口内服务端 AABB 未匹配数为 0。
- 原始证据：`build/agent-temp/danmaku-playtest/calibration-client/traces/72d37460-e20a-4270-8d10-27944cd4761f/`。
- 逐例报告：`build/agent-temp/danmaku-playtest/calibration-client/analysis/72d37460-e20a-4270-8d10-27944cd4761f.json`。
- 接受摘要：`tools/data/danmaku_playtest_calibration_acceptance.json`。源码、参数、冻结计划、游戏版本与本地原始证据匹配时返回 `CALIBRATED_OPEN_AIR_V1`，其余环境为 `EXPERIMENTAL`；已通过 API manifest 实测核对。

### 碰撞与会话

- 用正式 `hitRadius`、curve sweep、球体/AABB 和激光/AABB 判据；覆盖静止接触、球体擦角、预警/隐藏门、激光间隔/墙裁剪、普通弹碰墙/命中移除、首触停止和曲线路径。
- 用正式生成事件确认出生重叠产生 clearance 拒绝；该用例保留真实拒绝，不以零接触伪造安全。
- 验证移动影响后续瞄准、已锁定批次不追踪、跨轮保留旧弹、观察无时间副作用、延迟窗口、会话/epoch 失效、重复请求、并发旧请求和服务重启。
- 核对真实 HTTP Host/Origin/能力凭证、请求大小/未知字段/路径限制、会话/动作配额、关闭回收与静态页面兼容；最终 jar 守卫通过。

## 2026-12-30：M2 交接竞态复测与收尾

### 实现与交接

- M2 已接入静态/交互双入口、实时投影源、第一人称玩家控制、独立人类调度档案、自由相机/判定叠层、三种观察角色、PNG/已绘制帧确认与 `window.__playtest`。
- 最后交接修正位于 `preview/playtest/bridge.js` 的操作序号检查和 `preview/playtest/app.js` 的串行控制交接：旧操作的成功与异常都按操作代次失效。复测覆盖旧 AI 请求在人工接管后才返回成功、`STALE_CONTROL` 和传输失败三种情况；旧请求均返回 `STALE_SESSION`，当前 HUMAN epoch 保持有效，归还 AI 后重新采图并继续推进。
- 本轮在 `tools/test_danmaku_playtest.mjs` 补充公共桥的两类延迟异常回归，同时检查当前控制权、确认帧清理和 UI failure 回调调用次数。
- 校准状态已贯通 API、页面、观察及 manifest；本地证据匹配时显示 `CALIBRATED_OPEN_AIR_V1`，其余环境沿用 `EXPERIMENTAL`。角色切换建立新运行，诊断访问与谱面先验分别留痕。

### 浏览器证据

汇总：`build/agent-temp/danmaku-playtest/m2/retest-20261230.json`，说明：同目录 `README.md`。`verification-20261230.json` 固定 JUnit 套件结果、4 张 PNG 的 SHA-256/尺寸、wrapper 退出码与保护标识核对结果。使用 browse / Chrome 159，输入先验为 `FAMILIAR_SCORE`。

| 检查 | 实际结果 |
|---|---|
| 冻结试点 | `rumia:1`，hash `e515a6accea788708e949f117b9a62351ab1f727dae3a58947aa6557476a8d8c` |
| 外部桥循环 | `agent-example.js` 中立输入回调，27 次 observe/step/capture，648 tick；循环长 192 tick；592 个几何接触 tick；保存 tick 192/384/576/648 的 4 张 PNG |
| 交接竞态 | 延迟成功/旧 epoch 拒绝/传输失败三例均通过；接管 epoch 为 3/7/11，归还后可推进至 tick 664/680/696 |
| 人工调度 | 页面接管后用浏览器 DOM 持键/转向事件推进 25 tick，位姿与朝向改变；失焦事件在 tick 722 暂停、清键并更新 epoch |
| 新帧 | 异会话/旧 revision 拒绝且 tick 保持；暂停 rAF 后显式桥仍从 tick 722 推到 730 并确认新 PNG |
| 接触定位 | 点击接触 tick 673，显示实际前/后采图 tick 672/680 与 `#contact=673`；此处为已有观察采样入口 |
| 可见辅助 | 独立 VISIBLE_ASSIST 运行在 tick 24 返回 28 个采样基元、2 帧历史，历史上限 8；已实现方向提示为空数组 |
| GPU 绘制 | `renderer-check.html` 的 7 项断言通过：正面/半透明/光束、背后/零 alpha/隐藏/零亮度排除、同相机墙遮挡、1500 成员扩容、静态切回、GL 错误 0 |
| 诊断相机 | tick 48 自由移动相机，身体与权威 tick 保持；显示 69 个判定叠层对象，回眼位生成新 epoch/观察 |
| 切卡/模式 | 旧 AI 响应在切至 `rumia:2` 后失效，旧会话返回 `UNKNOWN_SESSION`，新运行/帧为 tick 0；切回静态仅安装 `__preview` |
| 真实断连 | 正常关闭 Java 服务后 step 返回 `PLAYTEST_DISCONNECTED`，UI 显示暂停；末轮 manifest 封存为 `INVALID/service-stopped` |
| 静态回归 | 旧链接、正俯视、tick 50 跳转、存活绘制/曲线入口通过；后端停止后仍可重新加载静态页面 |

主证据运行：`build/agent-temp/danmaku-playtest/runs/0f2e9b07-1cb5-4548-aba7-423e3e34e0f1/`，随后交接/人工/帧检查记录到 tick 730。辅助与诊断运行 id 见汇总。当前记录级别为 `M2_OBSERVATIONS`，完整检查点、逐 tick 投影回放与 fork 进入 M3。

页面错误与网络结果按实际捕获保留：

- 主循环/交接首批：286 请求/286 响应、0 HTTP 错误、0 console 错误、2 次请求失败计数。该批包含页面重载，失败请求明细未保留；计数如实记入汇总。
- 后续独立批：115 请求/115 响应、0 传输失败；出现 401（测试调用 capabilities 时漏带凭证）与 404（主动读取已关闭旧会话），console 同步记录 2 条网络错误。
- GPU 与静态独立批分别为 16/13 个请求，传输失败及 console 错误均为 0；静态全部 HTTP 请求位于本机。
- 真实关闭批 6 请求/6 响应、0 传输失败；step 与恢复性暂停请求各返回一次预期 502，console 记录对应 2 条网络错误。各批未捕获到页面脚本异常。
- rAF 实测存在节流，诊断移动采样 1.2 秒内仅有 1 次动画回调；显式采图桥的有效性按权威 tick/帧绑定单独核对。

### 自动验证

- `node --test tools/test_danmaku_playtest.mjs`：13 tests 全通过。
- `python tools/test_danmaku_playtest.py`：8 tests 全通过。
- wrapper `test --tests com.bitsson.gensokyou.danmaku.program.* --rerun`：47 suites / 324 tests（含试玩 58 tests），0 failures/errors/skipped，覆盖正式程序、碰撞与网络。日志：`build/agent-logs/20261230-120943-test.log`。
- wrapper `checkDanmakuPlaytest checkDanmakuFlightCalibration checkDanmakuPreview verifyNoTestContent`：通过；试玩专项结果 58 tests，校准 14 例通过，静态 21 文件匹配。日志：`build/agent-logs/20261230-114959-checkDanmakuPlaytest_checkDanmakuFlightCalibration_checkDanm.log`。该次试玩 task 命中 up-to-date，随后上述 `test --rerun` 实际重跑全部 58 项。
- 最终 `gensokyou-1.1.0.jar` 守卫通过，另检查 jar 条目，试玩、导出器、网页和飞行校准测试台匹配项为 0。`preview/data/` 的 git diff 为空。
- `openspec validate add-interactive-danmaku-playtest --strict` 通过。
- 一次命令装配错误单列：`20261230-114932-checkDanmakuPlaytest_checkDanmakuFlightCalibration_test_chec.log` 将 `--tests` 放到末尾非 Test task 后，配置阶段拒绝；已分开重跑，见以上通过日志。

### 任务与清理交接

- 新勾选 3.5、6.1–6.6、7.1–7.7、12.3–12.4，累计 **44/76**。
- M2 汇总目录、19 份浏览器运行与 3 份交付 wrapper 日志逐项登记保护，校准原始轨迹/报告沿用已有保护；测试目录、代理临时目录、服务目录与其他 wrapper 日志按项目规则登记。
- 已按用户确认正常关闭 Java 服务并停止 Python 站点，关闭本轮 browse 标签页；核对 8787/8788 均无监听，连接描述已移除，服务 wrapper 退出码为 0。`clean_build.py --verbose` 预览及 `--apply` 均为 0 份到期产物（0 MiB）。
- 2.5 的恢复首帧对齐随完整 checkpoint 实现后验收；8.x 的现有记录前缀按 M2 覆盖保留，完整恢复/回放/fork 从 8.1 继续。
- 12.1 的 M3 使用说明、12.2 的设计证据流程、12.5 的旧记录/完整受击回放浏览器矩阵、12.6 的 M0–M4 全门槛及 12.7 的最终交付回放登记仍待后续阶段；本轮清理登记已收尾。

## 2026-12-30：M3 记录、回放与分支验收续接

本轮完成 8.4、8.6，累计 **51/76**；8.1–8.6 已全部勾选。路线策略和分项报告继续按第 9、10 节实施。

### 实现与专项

- 独立固定输入重仿真校验协议/runtime/源码/程序版本、场景及运动/反应摘要、初始 checkpoint 和各核心流；首差定位 tick/字段。旧运行保留可读投影，缺块、校验不符与未封存前缀分别报告。
- 回放切换清空旧画面和附件，延迟读取按代次失效；缺块/损坏隐藏画面并显示请求 tick、上次有效 tick 和具体错误。旧 M2 切回 M3 后恢复播放操作，校验首请求在途时也可切换记录并回收旧作业。
- 接手时专项 79 项中有一个既有失败：首触记录 fixture 在玩家体内出生，被正式 clearance 取消。改为通过正常输入接近弹体，实测在首触边界结束，并保存/读取末帧 PNG；关闭后写入被拒绝且所有文件保持原样。
- 增补 manifest 版本/档案摘要失配、中间块缺失、附件索引缺失、分支父链/先验及关闭后只读回归。父记录按整目录文件 hash 核对，API 诊断访问记录写在目录外。

### 浏览器与交付证据

汇总：`build/agent-temp/danmaku-playtest/m3/resume-20261230/verification.json`；父文件原始 hash：同目录 `parent-before-fork.json`。这些证据及下面两个运行已登记保护。

| 检查 | 实际结果 |
|---|---|
| 父运行 | `0f801db2-c663-4ced-b3ed-e1a7481a8e75`，PLAYER_VIEW / FAMILIAR_SCORE，中立输入推进到 tick 216，217 个边界独立重仿真 `VERIFIED` |
| 合法分支 | `e62c1c72-f2aa-4b3c-a561-51f4e35e1038`，从 tick 80 完整检查点建立 DIAGNOSTIC / REVIEW_CORRECTION，正常交接后右移至 tick 152；73 个边界 `VERIFIED` |
| 分支边界 | 原始身体/投影恢复到 tick 80，之后独立计算；末位置 x=31.5263，域外 6 tick，如实保留越界事实 |
| 父记录不变 | 封存后全部 23 份文件在回放、校验、分支及服务退出后 hash 保持一致 |
| 只读回放 | 眼位/自由机位、整数 tick 跳转、实际 PNG 读取通过；分支 PNG 位于 tick 152，735×720 |
| 旧记录 | M2 展示 4 张历史采图与原始缺项；旧 M3 在 tick 80 可读，重仿真给出 `INCOMPATIBLE/runtime-source-fingerprint` |
| 缺失/损坏 | 独立复制的 fixture 在 tick 80 返回 `MISSING_BLOCK` / `CHECKSUM_MISMATCH`，画面隐藏；原始父记录保持完整 |
| 截断前缀 | 未封存副本的 217 个边界可检查，最终状态保持 `INCOMPLETE` |
| 读取竞态 | 旧 manifest 延迟返回为 `STALE_REPLAY_READ`；校验首请求在途时切换记录，旧作业取消且新记录保持当前状态 |

browse 本批捕获 256 请求/256 响应，传输失败和丢弃条目均为 0。损坏 fixture 的两次预期 HTTP 400 对应两条网络 console error；页面脚本异常为 0。相关副本按临时产物登记。

### 回归与清理

- wrapper `test --tests com.bitsson.gensokyou.danmaku.program.* --rerun`：50 suites / 349 tests，含试玩 83 tests，failures/errors/skipped 均为 0。日志：`build/agent-logs/20261230-135436-test.log`。
- `checkDanmakuPlaytest` 83 项通过：`build/agent-logs/20261230-135033-checkDanmakuPlaytest.log`；Node 14 tests、Python 9 tests 全通过。
- 服务关闭后重跑 `checkDanmakuFlightCalibration checkDanmakuPreview verifyNoTestContent` 通过：14 例校准通过、静态 21 文件匹配、最终 jar 中开发内容匹配项为 0。日志：`build/agent-logs/20261230-140103-checkDanmakuFlightCalibration.log`。`preview/data/` 的 git diff 为空。
- 先前联合检查 `20261230-135756-checkDanmakuPlaytest.log` 也成功，期间服务占用 `logs/debug.log` 导致 Log4j 轮转报错；服务关闭后的上述重跑日志正常，单独保留该工程现象。
- `openspec validate add-interactive-danmaku-playtest --strict` 通过。交付回放/汇总和三份最终 wrapper 日志登记 `false`，开发失败日志、测试目录、服务目录和损坏副本登记 `true`。
- 本轮 Java 服务正常退出（wrapper exit 0），Python 代理和本轮 browse 标签已停止，8787/8788 无监听，连接描述已移除。清理预览及 `--apply` 均为 0 份到期产物。

## M3 记录阶段的后续计划（历史交接）

从 9.5 继续冻结快速 smoke / 标准长窗矩阵，补齐 fixture 能力对照和正式试点矩阵，再实现第 10 节的受击调查/配对报告。M4 的注册卡/BOSS 轨迹/1–5 合成目标矩阵随后实施。试点难度保持 `NOT_EVALUATED`，工具证据、卡设计问题与实机战斗状态分别管理；12.5–12.7 的全范围门槛保留待办。

## 2026-12-30：M3 局部策略、个人来源对照与可见参考控制器

接手进度为 52/76，9.1 已勾选；本轮验收 9.2–9.4，累计 **55/76**。

### 实现与合同

- `local_2m` / `visible_reactive` 使用 VISIBLE_ASSIST 当前已确认 PNG 的可见基元与最多一张历史采图；固定 125 候选和稳定 tie-break。自身运动复用 `PlaytestMotion`，普通动作保留反应延迟、输入预算和完整逐 tick 推进。
- 每张最多 128 基元、历史跨度最多 320 tick；超额、未来字段、非有限坐标、异会话/过期帧原子拒绝。建议留存完整候选、预测余量/局部距离、空中与留区可行性、原因和使用的采样。
- 局部距离按固定站立身体中心相对初始中心测量，每个边界记录首次离区，检查点恢复与回区后保持该事实。回归覆盖惯性开/关、逐 tick 无瞬移、延迟输入和开放战斗域的独立统计。
- 浏览器工程 smoke 暴露了局部约束使用软惩罚的问题。改为优先空中/全预测时域留区可行性，再比较视觉风险；独立包围威胁 fixture 锁定“接触风险不能覆盖可满足的局部约束”，初始惯性导致全候选离区时继续记录真实运动。正式卡定义保持原状。
- `personal_only` 固定为 DIAGNOSTIC，映射见 `tools/data/danmaku_playtest_sources.json`。源码审阅将共享的 `moonWeb` 与逐槽发射的 `moonCross` 分开，绑定试点完整定义 hash，附方法位置与理由；标签缺项、冲突、定义失配单列 UNKNOWN。映射数据进入运行器源码指纹，访问与映射摘要进入 provenance。
- `boundary.sources` 逐完成边界统计公共/个人/未知的实际生成成员和原始接触成员。原子替换按真实 children 计出生；玩家/可见辅助观察保持白名单。个人参考输入仅使用当前有害个人成员的全局位置、当前速度和光束方向，代理范围为 `DIAGNOSTIC_REVIEWED_PERSONAL_CURRENT_V1`。
- 可见辅助的预警基元补齐当前已绘制的光束端点/宽度；GPU 筛选与正式投影继续作为呈现来源。指南补充角色、策略入口、预算、离区与来源统计口径。

### 浏览器与记录证据

汇总与校验脚本：`build/agent-temp/danmaku-playtest/m3/strategies-20261230/`。
以下均为 **128 tick 功能 smoke**，FAMILIAR_SCORE、restricted-v1、惯性开启和本机已校准运动；标准长窗及配对评估从 9.5 继续。

| 策略 | 运行 id | 角色 | 原始接触 tick | 独立重仿真 |
|---|---|---|---|---|
| local_2m | `246185d3-9320-4a9a-88a5-0d7f83cbf337` | VISIBLE_ASSIST | 43 | 129 边界 VERIFIED |
| visible_reactive | `aca9f38a-b020-452d-abdd-2ee946bc6d85` | VISIBLE_ASSIST | 39 | 129 边界 VERIFIED |
| personal_only | `0d05bcd4-4449-4b50-be3c-54ee4d071358` | DIAGNOSTIC | 88 | 129 边界 VERIFIED |

- 三轮各 16 次参考输入，均保存 tick 128 的实际 PNG（769×720）；51 份索引产物的长度/hash 与 3 张 PNG 校验通过。每轮实际生成共享成员 112、个人成员 4、未知 0；原始接触成员数与接触 tick 分开保存在汇总。
- 局部策略在 tick 40 的有限候选预测中已无全时域留区候选，首次实际离区为 tick 45；全程处于 32 格战斗域内。这是该控制器/时域的失败轨迹，整卡可行性仍待独立调查。
- 主批 350 请求/350 响应，HTTP 错误、传输失败、丢弃条目、外站请求、console 错误和页面脚本异常均为 0。一次测试脚本在建会话采图未完成时提前调用，收到 `BRIDGE_BUSY`；等待页面 settle 后从 tick 0 正常继续。
- GPU fixture 的 9 项断言通过，包含预警端点、同相机遮挡、透明/背后筛选、1500 成员扩容、静态切回和 GL error 0。
- 旧静态链接核对正俯视与 tick 50：实际绘制 16，bad=0，仅静态 hook；13 请求/13 响应，HTTP/传输/console/页面错误与外站请求均为 0。
- 约束修正前的工程记录 `42d26378-6fed-43dd-a0c1-7a6925304a04` 单独标为 superseded 并保留；该批 116 请求/116 响应、传输和 console 错误 0。它与最终三轮分母分开。

### 自动验证与收尾

- 最新试玩专项：14 suites / **106 tests**，0 failures/errors/skipped，日志 `build/agent-logs/20261230-144813-checkDanmakuPlaytest.log`。
- 最终正式程序/碰撞/网络与试玩联合回归：54 suites / **372 tests**，0 failures/errors/skipped，日志 `build/agent-logs/20261230-145747-test.log`。
- Node **19 tests**、Python **10 tests** 通过；`openspec validate add-interactive-danmaku-playtest --strict` 通过。
- 校准 14 例与静态 21 文件匹配通过，日志 `build/agent-logs/20261230-143956-checkDanmakuPlaytest.log`。该联合任务的现有 Log4j 轮转警告保留在日志。
- 最终 jar 守卫通过：`build/agent-logs/20261230-150125-verifyNoTestContent.log`。`preview/data/` 和正式程序目录 git diff 均为空。
- 首次来源单测 fixture 在同组同 tick 排了多次 fire，正式编译器按通道冲突拒绝；改为三个独立组后通过。Python 新 schema 单测的根约束组合写法也已修正并通过。首次全量 wrapper 等待超时的构建自行以 0 退出，随后最终全量按最新代码重跑完成。
- 两次 Java 服务均正常关闭（wrapper exit 0），Python 代理与本轮 browse 标签已停止；8787/8788 无监听，连接描述已移除。本轮交付记录/汇总与最终验证日志按保护项登记，其余临时项按清理规则登记；12.7 的全阶段交付门槛留待 M4 汇总。
- 本轮 11 项交付保护标识已逐项核对；清理预览及 `--apply` 均为 0 项到期产物（0 MiB）。CocoIndex 增量索引完成，错误 0。

## 2026-12-30：M3 冻结矩阵与报告验收

本轮完成 **9.5–9.7、10.2、10.4、12.2**，累计 **61/76**。受击调查、完整分项/配对报告与 M4 扩展继续按任务表实施。

### 冻结条件与报告修正

- `tools/data/danmaku_playtest_matrix.json` 定义 10 个 128 tick smoke＋24 个 720 tick 标准样本；试点循环 192 tick，保守寿命合同 66 tick，标准下限 `3×192+66=642`。包含惯性开/关、2/4/6 tick 延迟敏感性和最后开放的 4 个起点/相位复核样本。
- 正式执行前冻结计划：`6e0486504ad61708c1dec0cf9cdff035c255d26bfce06a3887f9768ae736d9bc`；配置摘要 `14a3331cc2041e5805007f59eaa891d255c060bf46304222a3e13483ef63c3af`；评估摘要 `f37d6dd138b1794f04f9ce11eedeeae659aa44051e08dede75a0b2080bb90f64`。原 `frozen/plan.json` 是加入重仿真回执要求前的前置快照，按临时产物登记；实际执行与报告共同使用 `execution/plan.json`。
- 报告修正了投影分块连续覆盖、核心流 tick/游标、策略/观察绑定、当前运行重仿真回执、缺失绑定与重复尝试分母；计划和阈值通过 Node 共用规范编码验证。安全取消、预算/世界拒绝、丢帧和缺记录分别关联受影响指标。损坏/缺失/未封存前缀保留在分母中。
- 评估规则冻结近失带 0.35 格、episode 最大接触间隔 1 tick；输出机会使用域内、6–24 格与朝向半角 45° 的代理；clearance 至少 1 批且占尝试至少 5% 时进入安全性 review。可读性保留实际 first-observed/采样区间、未关联预警和演出缺项。
- 更新试玩指南、三维设计契约与 `playtest-pilot-evidence.md`，接入“盲飞/局部/个人对照 → 主动读图 → 受击复盘 → 同条件复测”；归档交接注明同步 `danmaku-preview` Purpose 的双模式范围。

### fixture 能力对照

交付：`build/agent-temp/danmaku-playtest/m3/matrix-20261230/execution/fixture-summary.json` 与 `fixtures/`。

- 共 11 个原始运行，全部文件长度/hash 核对、独立重仿真通过；保留惯性开/关。
- 永久逃课 2 例：280 tick 域内无接触，覆盖 3 循环及残留寿命。
- 合法变向 2 例：88 tick 域内无接触；同方向 2 例及 own-state 固定站位参考 2 例均有接触。已知合法输入脚本与该参考控制器能力分别留痕。
- 无预警 3 例：tick 1 接触，早于受测动作的合法反应边界；原始状态、输入与投影继续保留。

### 正式单人矩阵

批次：`73b06806-625e-44aa-9fff-69cf01bac23a`。

| 范围 | 计划 | 完成 | 无效 | 不完整 | 缺失 |
|---|---:|---:|---:|---:|---:|
| 全部 | 34 | 33 | 0 | 1 | 0 |
| smoke | 10 | 10 | 0 | 0 | 0 |
| 标准长窗 | 24 | 23 | 0 | 1 | 0 |
| 起点/相位复核子集 | 4 | 4 | 0 | 0 | 0 |

- 报告：`execution/summary/report.json` / `report.md`；回执：`execution/browser-receipts.json`；复核脚本与汇总：同任务目录 `verify-delivery.py` / `execution/delivery-verification.json`。
- 34 个已封存前缀全部独立重仿真 `VERIFIED`；离线重审 1417 份索引文件，核对 171 张实际 PNG 的 SHA-256 与 640×360 尺寸。实际成员 life 最大值 46 tick，跨轮残弹峰值 48；720 tick 标准样本满足冻结的保守长窗下限。
- 不完整项为 `standard-sensitivity-visible_reactive-i1-r6`，运行 `49ff789f-cc87-4dcf-bef2-6c7dbf5a3397`：浏览器出现 `net::ERR_NO_BUFFER_SPACE`，API 桥返回 `PLAYTEST_DISCONNECTED`。服务端已完成到 tick 390，391 个边界重仿真通过；该样本按不完整保留，后续样本照冻结顺序尝试，参数保持原样。
- 本批域内无接触逃课候选为 0。主组绕圈接触 249 tick；局部策略首次离区 tick 45、接触 311 tick；可见参考接触 206 tick。直飞/冲刺直飞分别域外 607/672 tick，独立列出参与范围。以上均为指定控制器/条件事实，卡难度仍为 `NOT_EVALUATED`。
- 所有样本的安全取消阈值状态为 `MEASURED`；不完整样本的完成度与受影响指标单独保留。精确路线净距、严格配对归因和独立审美意见继续由 10.3/10.5 补齐。

### 浏览器与自动回归

- browse 命名标签持续 busy，导航与停止网络采集被拒绝；后续关闭返回标签已不存在。已安装 CLI 的 `browse doctor` 返回 unknown command。本批采用 Chrome DevTools / Chrome 159，实际 GPU 为 NVIDIA RTX 4060 / ANGLE D3D11；该回退与范围写入 `environment.json` / `browser-checks.json`，12.5 的 browse 全矩阵继续保留待办。
- GPU fixture 的 9 项断言通过、console 错误 0；旧静态链接正俯视实际采样 tick 51，绘制 34、bad=0、仅静态 hook；13 个静态请求均本机 HTTP 200，console 错误 0。
- 矩阵 console 保留 2 条资源错误：首载 favicon.ico HTTP 404 和上述 `ERR_NO_BUFFER_SPACE`。favicon 已改用 data URI。CDP 最后保留的 1000 个请求均为本机 2xx；全批网络总数未保存，按该范围记录。批处理/等待工具超时后读取实际状态，原队列继续，未重复启动样本。
- 最终 wrapper 联合检查实际重跑：试玩 **16 suites / 113 tests**；正式程序/碰撞/网络联合 **56 suites / 379 tests**，failures/errors/skipped 均为 0；14 例校准通过、静态 21 文件匹配、jar 守卫通过。日志 `build/agent-logs/20261230-165156-checkDanmakuPlaytest.log`，exit 0。
- 最终 Node **25 tests**、Python **37 tests**（含报告 27 项）全部通过；`openspec validate add-interactive-danmaku-playtest --strict` 通过。正式程序目录与 `preview/data/` 的 git diff 为空。

### 登记与下一步

- 34 份原始矩阵运行、fixture 交付副本、计划/回执、PNG/静态/GPU 汇总、报告、复核脚本和最终 wrapper 日志均登记保护；原始测试目录、报告测试临时目录、前置快照和 GPU fixture 原始初始化运行按临时产物登记。
- 补登记上一会话的 fixture 首次失败日志 `20261230-153107-checkDanmakuPlaytest.log` 为临时项，通过日志 `20261230-153607-checkDanmakuPlaytest.log` 为保护项。最终交付复核通过；清理预览与 `--apply` 均为 0 项到期产物（0 MiB），CocoIndex 增量索引错误 0。
- Java 服务正常关闭（wrapper exit 0）；本轮 Python 代理明确停止，shell exit 1 如实作为终止结果保留。Chrome 2/3 两个代理创建页面关闭，8787/8788 均无监听，连接描述已移除。
- 下一步从 **10.1 受击调查面板与前后 60/20 tick 深链接**继续，随后补 10.3、10.5、10.6；M4 与最终全阶段交付门槛仍按任务表推进。

## 2026-12-30：10.1 接触调查与深链接

本轮完成 **10.1**，累计 **62/76**。下一项为 10.3 完整分项报告；10.5、10.6 与 M4 按原任务表继续。

### 实现

- 新增独立诊断调查接口与分页接触列表，每页 50 项；稳定事件 id 指向原始 `events.jsonl` 的 tick／contact 数组下标，同 tick 多成员、raw contact／episode／命中机会分别保留。
- 点击事件定位前 60／后 20 tick 的整数窗口，显示起止／分支边界裁剪；支持从窗口起点播放、单步、变速／循环、回接触边界和查看整轮。深链接保存事件、tick、机位与叠层状态，试玩采样提供封存调查入口。
- 判定显示直接使用接触记录的 AABB、半径、伤害门与扫掠子段；普通弹命中移除后仍能查看其球扫掠体，激光呈现正式窄相位对应的半径扩张 AABB。玩家眼位、诊断机位和原始 PNG 分别标识，回玩家眼位清理叠层。
- 输入逐完成边界合并为实际生效区间，关联去重的原请求、观察／生效 tick、frameId、控制者与 epoch；控制重置与初态／缺失归因单列。来源审阅须匹配记录映射 hash，历史缺项保持 UNKNOWN；来源事件保留最近 64 条及总数。
- 关联实际确认帧／PNG／可见辅助采样，预警保留未关联成员状态；索引长度/hash 与事件／边界／输入交叉检查，窗口缺块列出区间，缺帧跳转隐藏画面。旧事件／图像／会话读取按代次失效，诊断访问写在原运行目录外。

### 浏览器证据

汇总与复核：`build/agent-temp/danmaku-playtest/m3/investigation-20261230/` 中的 `browser-checks.json`、`verify-delivery.py`、`before.json` 与 `delivery-verification.json`。

- 新运行 `baec626d-1535-43cd-9e6f-dc31d66766db`：PLAYER_VIEW／FAMILIAR_SCORE，中立真实输入推进 120 tick，保存 2 张 PNG；独立重仿真 **121 边界 VERIFIED**。从试玩接触 tick 100 封存进入 `c100-0`，窗口 **40–120**，来源 PUBLIC／moonWeb／匹配记录映射，LASER 半径 **0.32**。
- 输入关联：接触时使用观察 tick **72**、生效 tick **77** 的区间 **77–100**；下一请求观察 **96**、生效 **101**，区间 **101–120**。原始 PNG tick 120 为 **1280×607**；封存调查、重仿真、附件读取与服务退出后，原目录 **19 份文件** hash 保持一致，18 份索引产物长度/hash 全部匹配。
- 旧 M3 运行 `0f801db2-c663-4ced-b3ed-e1a7481a8e75`：`c33-0` 起点裁剪 27 tick，窗口 **0–53**；深链接刷新保留侧视、tick 33 与 5 个判定对象。末尾事件 `c216-6` 窗口 **156–216**、终点裁剪 20 tick，越界 seek 按窗口裁剪，查看整轮恢复 **0–216**。原记录来源字段缺项展示 UNKNOWN，重仿真源码指纹差异保持可见。
- 故意缺失投影的独立副本 `4a44a80f-79dd-45f9-bf64-f0fd6b43fa23` 展示 **40–79** 缺口；跳入 tick 50 返回 MISSING_BLOCK 并隐藏画面，返回 tick 100 恢复。M2 观察记录继续显示原始缺项与 PNG，切回新 M3 正常。
- 延迟返回的旧接触读取得到 STALE_REPLAY_READ，当前选择保持 `c100-0`。从窗口起点播放定位 tick 40，回接触 tick 100 恢复 5 个判定对象；玩家眼位清理叠层。
- browse／Chrome 159：主批 **229 请求／229 响应**，传输失败与丢弃条目 **0**；console 仅记录故意缺块 `frames/50` 的预期 HTTP 400，页面脚本异常 **0**。初始化时一次 BRIDGE_BUSY 原子拒绝后，同一运行从 tick 0 继续。截图输出被 browse 文件根策略拒绝，本轮交付 DOM／API／GPU 断言证据。
- GPU fixture **12 项断言通过**，包括已移除普通弹判定、激光扩张盒、回眼位清理、1500 成员扩容、静态切回与 GL error 0。旧静态链接正俯视实际采样 tick **51.6**，绘制 **34**、bad=0、仅静态 hook；独立 **13 请求／13 响应**，HTTP／传输／console／外站请求均为 0。

### 回归与收尾

- `checkDanmakuPlaytest`：**17 suites／119 tests**，failures/errors/skipped 均为 0；日志 `build/agent-logs/20261230-171637-checkDanmakuPlaytest.log`。首次分页测试将 fixture 寿命末边界误写为 99，按真实 100 次接触修正期望后通过，运行规则保持原样。
- 最终正式程序／碰撞／网络／试玩联合：**57 suites／385 tests**，failures/errors/skipped 均为 0；同次校准 **14 例通过**、静态基准 **21 文件匹配**、jar 守卫通过。日志 `build/agent-logs/20261230-173312-test.log`，exit 0。
- Node **29 tests**、Python **37 tests** 通过。正式程序目录与 `preview/data/` 的 git diff 为空；本轮沿用既有正式卡定义和数值。
- Java 服务正常关闭（`20261230-171840-runDanmakuPlaytest.log.exit` 为 0）；Python 代理明确停止，后台 shell exit 1；本轮 browse 标签已关闭，8787／8788 无监听，连接描述已移除。交付汇总／原始运行与最终日志登记保护，其余本轮产物按清理规则登记。
- `openspec validate add-interactive-danmaku-playtest --strict` 通过；CocoIndex 增量索引错误 0。交付目录、原始运行与三份最终 wrapper 日志共 5 项保护；清理预览与 `--apply` 均为 0 项到期产物（0 MiB）。

## 2026-12-30：M3 配对比较、试点闭环与 M4 注册卡 smoke

接手时 10.3 已收尾、累计 63/76。本轮完成 **10.5、10.6、11.1**，累计 **66/76**。

### 配对与试点

- `tools/danmaku_playtest_compare.py` 与 comparison schema v1 分开固定输入回归、自适应版本比较、同观察角色读图收益和同检查点复盘分支。共同场景／档案／viewport／先验／期限／种子语义差异逐项输出，状态与缺失分母保留。
- 比较重新读取索引文件并重算测量；固定输入同时检查边界、状态摘要和投影，保留首差 tick／字段。首触／离区删失、未采净距和重复使用的运行有独立计数，汇总范围为配对样本的描述性差值。
- manifest 新增可选 `evidence.comparisonContext`，保留旧证据兼容格式。比较指纹覆盖 native 源码、环境和测量规则，排除正式内容定义目录；`codeHash` 继续保守约束重仿真。旧记录按一致的整份源码指纹与固定定义进行保守配对。
- 交付 `build/agent-temp/danmaku-playtest/m3/comparison-20261230/`：四份分项报告、三份比较报告、完整计划／回执／源索引与复核脚本。冻结矩阵比较共 13 对：10 配对、2 非配对、1 不完整；原 1455 份文件 hash 一致。
- 正式试点原始／独立复跑各 129 边界 VERIFIED；同一 tick 16 检查点的中立／修正分支各 113 边界 VERIFIED。独立中立复跑 IDENTICAL；中立控制分支逐边界复现原始未来，修正分支后续 TARGET_SAMPLE 改变，父目录 17 文件 hash 一致。
- 横移／返回分支接触 92→39 tick、episode 94→30，但首触 33→29；域外 0→0 tick、最小半径余量 −0.32→−0.32 格。工具演示、短窗事实和待实机状态分别保留，冻结正式定义沿用原 hash。

### 注册表 smoke

- `PlaytestRegistrySmokeTest` 从正式注册表计算卡数，逐卡推进至少一个循环，输出场景、定义 hash、生成／拒绝、真实目标捕获和终态。**20 计划／20 完成／0 失败**，交付 `build/agent-temp/danmaku-playtest/m4/registry-20261230/`。
- 首次工程断言把点采样 TARGET_SAMPLE 的空目标列表当成缺少玩家。按正式事件合同改为检查 TARGETS 捕获及实际目标后全部通过；生产发射与卡内容保持现状。蓝四符的 2 次 clearance 拒绝保留在逐卡报告中。

### 验证与交接

- wrapper `checkDanmakuPlaytest` 通过：`build/agent-logs/20261230-183154-checkDanmakuPlaytest.log`；新增注册卡专项通过：`20261230-184245-checkDanmakuPlaytest.log`。
- 最终 wrapper `test --tests com.bitsson.gensokyou.danmaku.program.* checkDanmakuFlightCalibration checkDanmakuPreview verifyNoTestContent` 全部通过：**394 tests**，failures／errors／skipped 均为 0；14 例校准通过、静态 21 文件匹配、jar 守卫通过。日志 `build/agent-logs/20261230-184356-test.log`，exit 0。
- Python **78 tests**、Node **29 tests** 通过；4 份分项／3 份比较 JSON 校验通过，57 份新 native 索引文件长度／hash 通过。`openspec validate --strict` 通过，CocoIndex 增量索引错误 0。
- 四份新交付运行、M3 比较目录、M4 smoke 目录与最终验证日志登记保护；工程中间／失败日志按临时项登记。服务与浏览器页面本轮均未启动。
- 后续从 **11.2** 的移动 BOSS／运动球心继续：当前受限控制器只使用初始 BOSS 坐标，移动后对 BOSS 位置的可知性需要确认观察口径；随后推进 11.3–11.7 与最终 M4 浏览器／交付门槛。

## 2026-12-31：M4 移动球心、合成多人和最终验收

接手进度 66/76。本轮处理 **11.2–11.7、12.1、12.5–12.7**。下方路径省略共同前缀 `build/agent-temp/danmaku-playtest/`，日志在 `build/agent-logs/`。

### 世界、控制和版本

- 保留默认静止、单玩家设置。`SWAY_160_V1` 以绝对 tick 提供 BOSS 坐标与速度；球心、采样、记录、只读机位与输出机会采用当时位置。受限策略使用初始锚点，诊断策略可读当前球心。方向固定 +Z；合成路径与实机寻路分别验收。
- 主玩家与 0／1／4 名同行玩家共享一次授权推进和延迟窗口。同行玩家可使用独立脚本或 JOINT；交接清除全部输入，超出开阔空中档案时保留上一完整世界。正式目标槽按采样顺序记录，名单 UUID 固定；同成员换目标时重开接触段。主玩家首触、HUD 和采图只归主玩家；诊断调查切换到事件所属身体与输入。
- `extend-danmaku-emission-and-compact-programs` 的定义和 session 编码迁移仍按其任务 2.6／4.4 管理。当前用正式 registry 与 codec 回环全部卡定义，记录定义 schema 1、各操作版本、正式 session 3 和试玩 checkpoint 2。旧 M3 投影继续可读，重仿真及 fork 核对源码、定义、格式。服务停止时先关闭会话再封存终态；记录截断和停止原因分开记录。

### 冻结矩阵

- 初次 `m4/ee690ab7-a0b5-4143-8b88-f075740c0a23/`：计划 7、完成 6、无效 1。`yamame:3` 遇到 `unsupported evidence value: Paths$Segments`，该运行的旧 manifest 与 wrapper 成功退出码均不足以证明完成，按无效保留。改用正式 `OperationLibrary.PathSpec` 的分段表达、按边界复用不可变计划摘要，补齐分段恢复测试、记录游标检查和矩阵失败退出码。原始与复跑计划逐字段比较仅 `codeHash` 改变。
- 最终 `m4/1a2b3636-db14-4bde-a19b-8dbd718cd96b/`：`plan.json` SHA-256（规范 JSON）`162911daf290b7c413b2f523b7cb7f821b446a2d147717b446fc5471bedabebe`；`report.json`、`report.md` 及逐例原始运行已保留。7 计划／7 完成／0 无效／0 不完整／0 缺失。6 个标准窗各 721 个边界、1 个 smoke 265 个边界，共 4,591 个边界独立复现，真实拒绝与未解析曲线均为 0。
- 试点 1／2／5 人 × 惯性开关：每例 720 tick，实际最长成员寿命 46 tick，跨轮残弹峰值 48；公共出生均为 704，个人出生 28／56／140。两档惯性的主玩家接触均为 657／558／467 tick。已映射个人攻击跨槽接触为 0，截弹与其他玩家引发 clearance 由独立 fixture 复现。
- 高负载卡按注册表 smoke 的存活峰值选择 `yamame:3`。5 人惯性开、264 tick，存活峰值 1,607；正式推进扣碰撞 595.78 ms，碰撞含净距 1,013.93 ms，wire／replica 投影 1,827.21 ms，投影后采样 JVM 堆峰值 282.90 MiB，记录 18.32 MiB。各项为此样本累计测量；最长成员寿命 400 tick，归类为 smoke。来源未经专项审阅，保留 UNKNOWN。

### browse 与自动回归

- `m4/acceptance-20261231/browser-checks.json`：browse／Chrome 159，站点资源限本机来源，主机网卡保持启用。旧静态链接 tick 51 正俯视绘制 16、bad=0；真实服务停止后 step／恢复暂停各返回一次预期 502，页面明确暂停，静态可重新加载。该断连运行 `36a36629-cc35-43dc-a814-c41fd02a7c2b` 以 `INVALID/service-stopped` 封存。
- 5 人移动球心运行 `349be584-946e-467e-bf36-0ec246dbcd7a`：PLAYER_VIEW／FAMILIAR_SCORE，27 次视觉动作推进 648 tick，保存 4 张 1280×607 实际 PNG；34.376 秒间 rAF 32 次，显式停用新 rAF 调度时桥仍能从 648 推到 656、拒绝旧帧。DOM 持键使身体移动，积压在 tick 658 暂停，二次接管后模拟失焦清键，epoch 6 归还 AI，tick 666 封存。`browser-verification.json` 为 667 边界 VERIFIED，`sections/` 保存主玩家分项报告。
- `c152-0` 深链接刷新后仍显示第三人眼位对应的身体、92–172 窗口、侧视与 5 个判定对象；观察 144 → 生效 149，脚本 `VERTICAL_V1`；主玩家 `t100` 精确选到 `c100-17`。旧 M2 显示 4 张 PNG 入口，旧 M3 tick 80 绘制 48、重仿真提示源码指纹和旧检查点差异；切回本轮 tick 576 正常。按住 W 切卡后新会话 tick 0 中立，切回静态仅保留静态入口。GPU fixture 的 12 项断言通过。诊断 5 人 tick 48，球心 (4.8,80,0)，各人接触 16／7／0／0／0 tick，主玩家采图关联 16 tick。
- 主批、兼容／切卡、诊断三批分别 305／66／79 请求，均全数响应，外站、HTTP 错误、传输失败、丢弃、console 错误 0。独立断连批 24 请求、24 响应，浏览器记录上述两条预期网络错误；各批无页面脚本异常。起始两个具名标签命令遇 busy，后续用同一标签数字 id 串行完成。
- `verify-delivery.py` 审核复跑与首批的条件、7 份矩阵及 2 份浏览器记录，348 份索引文件长度和摘要、140 个完整检查点 schema、4 个 PNG 尺寸以及报告分母均通过，结果 `delivery-verification.json`。静态基准及正式程序 git diff 为空。
- 联合 wrapper `20261231-093308-checkDanmakuPlaytest.log`：`checkDanmakuPlaytest --rerun` 24 suites／141 tests，`test --tests com.bitsson.gensokyou.danmaku.program.* --rerun` 64 suites／407 tests，均 0 failures/errors/skipped；14 例实机飞行轨迹复核通过，`checkDanmakuPreview` 匹配 21 文件，`verifyNoTestContent` 通过，复查最终 jar 8,292 条目无开发内容。补充 3 项测试后，`20261231-093921-test.log` 重跑 `PlaytestPartyTest`、`PlaytestBossPathTest` 共 12 项通过（含曲线超预算、同行玩家离开档案、受限策略锚点）。Python 80 tests、Node 31 tests 通过。
- 首次移动测试把 180° 与 −180° 的等价角度纳入全对象静止断言，改查位置和速度；首次联合检查指出 checkpoint schema 缺少同行输入，已补字段和测试。两次服务 wrapper exit 0，两个 Python 代理进程按本轮 PID 结束（shell exit 1），browse 标签关闭，8787／8788 无监听，连接描述移除。

### M0–M4 与 85 个规格场景核对

下表按各 delta 文件内 `#### Scenario` 的出现顺序编号。标明条件的场景核对接口限制或已知 fixture，正式卡结论继续以实际发生的事件为准。

| 规格与场景 | 覆盖入口、结果或适用边界 |
|---|---|
| runtime 1–3 | M0/M1 `PlaytestRuntimeTest` 瞄准、锁定与 M4 服务断连；静态服务单独请求交互时返回不可用 |
| runtime 4–8 | M1 固定时间、跨轮、多边界与 M2/M4 失焦；定义内种子固定，场景无额外随机源；`PlaytestBossPathTest` 双运行和转折恢复 |
| runtime 9–11 | `PlaytestMotionTest`、`PlaytestProtocolTest`，14 例开阔生存飞行校准、参数变化降为 EXPERIMENTAL |
| runtime 12–18 | `PlaytestCollisionTest`、`PlaytestMarginTest`、`PlaytestPartyTest`：静止接触、角落、隐藏、激光间隔、曲线终止与逐人 episode／移除 |
| runtime 19–21 | M3 域外直飞、移动球心进出与 M4 正式公共组／逐人槽、最近命中和交叉截弹 |
| runtime 22–26 | `PlaytestServerTest`、`PlaytestArchiveApiTest`、`PlaytestRecordingTest`、Python 代理合同、jar 守卫与本次封存 |
| agent 1–5 | M1 请求重试、过期、非法位置、延迟与确定性测试；M4 联合 step 原子校验 |
| agent 6–9 | `PlaytestVisualTest` 白名单、未实现提示空数组、角色审计与 GPU 深度；DIAGNOSTIC 结果按角色留痕，未声称真实方向提示已呈现 |
| agent 10–13 | M2 交接三种在途竞态与异帧，M4 显式帧、节流、人工／AI 交接、诊断自由机位 |
| agent 14–18 | M3 路线、局部离区、个人来源和可见控制器测试；固定历史重复决定、能力失败与已知路线分别记录 |
| agent 19–20 | M3 34 例矩阵含 1 个截断前缀；M4 初次失败和复跑分批保存，短窗、标准窗和未覆盖组合标明 |
| evidence 1–4 | M3 核心字节、固定输入与状态语义摘要；延迟／激光恢复和 M4 多人延迟恢复。跨机器隔离由规范编码及 provenance 核对，本机实测 |
| evidence 5–8 | M3 缺块／旧记录、分支重新采样与父链不变；M4 格式差异、只读兼容与重仿真拒绝 |
| evidence 9–12 | M3/M4 `PlaytestInvestigationTest` 与实际接触链接；净距限实际轨迹，预警 first-observed 使用已确认采样，缺失演出单列 |
| evidence 13–16 | M3 矩阵、fixture 与 Python 报告回归覆盖缺失分母、安全候选、clearance review、无效测量与预算耗尽 |
| evidence 17–20 | `test_danmaku_playtest_compare.py` 版本与运动条件、M3 同边界复盘、永久逃课 fixture 和分项报告门槛；正式试点未发现域内无伤逃课候选 |
| preview 1–7 | 同源 wire／replica、`PlaytestProjection`、静态导出与 20 卡注册 smoke、前端投影源和 GPU fixture |
| preview 8–14 | 本机资源请求、旧链接与时间轴、GPU 扩容和计数、接触窗口、真实服务断连与静态再载 |
| preview 15–19 | jar 守卫、正式代码与基准 diff、旧 URL、持键切卡、新会话和静态 21 文件字节回归 |

工具门槛为 M0 合同、M1 运动与碰撞校准、M2 人机桥、M3 记录与分支、M4 注册和合成多人。试点未改正式内容，卡难度保留 `NOT_EVALUATED`。M3 有 1 个不完整样本；局部策略离区、直飞越界、修正路线首触提前分别保留。真实生存伤害、复杂地形、BOSS 寻路、联网延迟／多人遮挡、音效及专属演出继续实机验收。归档同步 `danmaku-preview` Purpose 的双模式范围，见试点证据归档交接。
