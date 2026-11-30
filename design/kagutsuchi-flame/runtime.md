# 迦具土炎祭：零至三阶游戏入口

创造模式在独立「仪式核心」栏领取四阶全新核心，按仪式分组、阶级升序排列。生存模式在工作台使用九格无序配方；JEI 和指导书炎祭条目均可查阅。升级仅接受上一阶全新核心，不接受有状态的迁移包。

| 阶级 | 核心物品 |
|---|---|
| 0 | `gensokyou:kagutsuchi_hearth` |
| 1 | `gensokyou:kagutsuchi_hearth_t1` |
| 2 | `gensokyou:kagutsuchi_hearth_t2` |
| 3 | `gensokyou:kagutsuchi_hearth_t3` |

放下只生成休眠核心与全尺寸投影，右击后服务端复验再展开。普通冲突标红并需二次确认；容器、其他仪式与保护位置不可强替。固定朝南（+Z），16 模型单位等于 1 格。高空装饰仅保留动画净空，不生成实体代理；台基、桥、主体和盘区分别具有碰撞与命中数据。

每阶均为北、西、东、南四个真实供位。点盘沿或显示物操作对应供品，点主体打开原仪式界面；放入燃料并点「启动」，燃料点火即吞，熔岩桶的空桶回到原台。灵力先进入原缓存，再按槽中灵力核心的速率注灵；供灵路由仍使用独立输出上限。没有燃料不产灵，停机冻结批次；缓存满时继续空烧，本批结束后停等。

二阶双层万向炎轮、三阶日轮/内环与悬浮重檐顶盖（含檐铃）已删除；晶核、火羽、神剑、鸟居和四供台保留。待机播 `idle`，真正燃烧时播 `burning`；真实供物与主体动画同步。

展开后普通挖掘不能拆卸，请用原 GUI「迁移」。燃烧中的批次先提示有损确认；确认后剩余燃烧作废，不退已吞燃料。尚在供台与核心槽中的物品原地退还，普通缓存保存在世界唯一记录中，再展开不复制退还物。旧多方块阵与旧迁移凭证仍恢复原阵，不转换成模型。

复现与验证：

```text
python design/kagutsuchi-flame/build_kagutsuchi.py
python design/kagutsuchi-flame/export_runtime.py
python design/kagutsuchi-flame/export_runtime.py --check
python tools/gen_ritual_book_entries.py --only kagutsuchi_flame_circle
python tools/lang_audit.py
.\tools\gradle_task.ps1 runGameTestServer -PritualRegressionAll
.\tools\gradle_task.ps1 runClient -PkagutsuchiModelPreview
```

设计构建重用既有共享图集，不重绘。隔离客户端自动创建一次性平坦世界，逐阶从创造栏取核、放投影、展开、执行原 GUI 烧料充核、确认迁移并回放；截图写在 `build/kagutsuchi-model-preview/screenshots/`。不操作玩家日常存档。
