# 模型仪式逐阶覆盖台账

以当前版本化模型布局为准；运行登记集合另由 `ModelRitualCompatibilityTest` 校验。
共 **29 类 / 95 阶**：**71** 条正式灵仪工坊配方（61 条低阶、10 条高阶选材待复核）、**23** 个生存阶级待独立配方设计、**1** 个创造专用阶级。

模型接线、行为和迁移证据见逐行交付入口及本次归档收尾记录；2026-12-06 用户授权将实机、第三方兼容和性能验收任务按授权结项，本轮未补跑这些验收。历史日志、截图及各接入记录保留实际执行范围。配方规范见[仪式物品合成配方制定规范](ritual-crafting-guidelines.md)；其余高阶配方按后续材料政策独立制定。

更新后运行 `python tools/audit_model_ritual_coverage.py --write`，只读核对用 `python tools/audit_model_ritual_coverage.py --check`。审计同时核对全部布局、逐阶配方状态、实际配方、书页和物品外观枚举。

| 业务 ID | 阶级 | layout ID | 供位数 | 获取状态 | 交付入口 |
|---|---:|---|---:|---|---|
| `bafang_guiyuan_circle` | 2 | `gensokyou:bafang_guiyuan_t2` | 4 | 灵仪工坊正式配方 | [接入记录](../design/bafang-guiyuan/integration-status.md) |
| `bafang_guiyuan_circle` | 3 | `gensokyou:bafang_guiyuan_t3` | 8 | 待独立配方设计 | [接入记录](../design/bafang-guiyuan/integration-status.md) |
| `bafang_guiyuan_circle` | 4 | `gensokyou:bafang_guiyuan_t4` | 16 | 待独立配方设计 | [接入记录](../design/bafang-guiyuan/integration-status.md) |
| `bafang_guiyuan_circle` | 5 | `gensokyou:bafang_guiyuan_t5` | 24 | 待独立配方设计 | [接入记录](../design/bafang-guiyuan/integration-status.md) |
| `barrier_break_circle` | 2 | `gensokyou:barrier_break_circle` | 8 | 灵仪工坊正式配方 | [接入记录](../design/barrier-break-circle/integration-status.md) |
| `bousen_circle` | 1 | `gensokyou:bousen_circle` | 16 | 灵仪工坊正式配方 | [接入记录](../design/bousen-lantern-altar/integration-status.md) |
| `bousen_circle` | 2 | `gensokyou:bousen_circle_t2` | 32 | 灵仪工坊正式配方 | [接入记录](../design/bousen-lantern-altar/integration-status.md) |
| `bousen_circle` | 3 | `gensokyou:bousen_circle_t3` | 64 | 待独立配方设计 | [接入记录](../design/bousen-lantern-altar/integration-status.md) |
| `chinkon_hanshou_circle` | 1 | `gensokyou:chinkon_monument` | 4 | 灵仪工坊正式配方 | [接入记录](../design/chinkon-monument/runtime.md) |
| `chinkon_hanshou_circle` | 2 | `gensokyou:chinkon_monument_t2` | 4 | 灵仪工坊正式配方 | [接入记录](../design/chinkon-monument/runtime.md) |
| `chinkon_hanshou_circle` | 3 | `gensokyou:chinkon_monument_t3` | 4 | 灵仪工坊配方（高阶选材待复核） | [接入记录](../design/chinkon-monument/runtime.md) |
| `chinkon_hanshou_circle` | 4 | `gensokyou:chinkon_monument_t4` | 4 | 灵仪工坊配方（高阶选材待复核） | [接入记录](../design/chinkon-monument/runtime.md) |
| `chinkon_hanshou_circle` | 5 | `gensokyou:chinkon_monument_t5` | 4 | 灵仪工坊配方（高阶选材待复核） | [接入记录](../design/chinkon-monument/runtime.md) |
| `doll_orchestration_circle` | 3 | `gensokyou:doll_orchestration_t3` | 16 | 灵仪工坊配方（高阶选材待复核） | [接入记录](../design/doll-orchestration/integration-status.md) |
| `doll_orchestration_circle` | 4 | `gensokyou:doll_orchestration_t4` | 32 | 灵仪工坊配方（高阶选材待复核） | [接入记录](../design/doll-orchestration/integration-status.md) |
| `doll_orchestration_circle` | 5 | `gensokyou:doll_orchestration_t5` | 64 | 灵仪工坊配方（高阶选材待复核） | [接入记录](../design/doll-orchestration/integration-status.md) |
| `haniyasu_circle` | 0 | `gensokyou:haniyasu_kiln` | 4 | 灵仪工坊正式配方 | [接入记录](../design/haniyasu-kiln/integration-status.md) |
| `haniyasu_circle` | 1 | `gensokyou:haniyasu_kiln_t1` | 8 | 灵仪工坊正式配方 | [接入记录](../design/haniyasu-kiln/integration-status.md) |
| `haniyasu_circle` | 2 | `gensokyou:haniyasu_kiln_t2` | 12 | 灵仪工坊正式配方 | [接入记录](../design/haniyasu-kiln/integration-status.md) |
| `houjouno_teihou_circle` | 0 | `gensokyou:houjouno_teihou` | 4 | 灵仪工坊正式配方 | [接入记录](../design/houjouno-teihou/integration-status.md) |
| `houjouno_teihou_circle` | 1 | `gensokyou:houjouno_teihou_t1` | 8 | 灵仪工坊正式配方 | [接入记录](../design/houjouno-teihou/integration-status.md) |
| `houjouno_teihou_circle` | 2 | `gensokyou:houjouno_teihou_t2` | 12 | 灵仪工坊正式配方 | [接入记录](../design/houjouno-teihou/integration-status.md) |
| `hyakki_yagyo_circle` | 1 | `gensokyou:hyakki_yagyo` | 4 | 灵仪工坊正式配方 | [接入记录](../design/hyakki-yagyo/integration-status.md) |
| `hyakki_yagyo_circle` | 2 | `gensokyou:hyakki_yagyo_t2` | 8 | 灵仪工坊正式配方 | [接入记录](../design/hyakki-yagyo/integration-status.md) |
| `hyakki_yagyo_circle` | 3 | `gensokyou:hyakki_yagyo_t3` | 8 | 待独立配方设计 | [接入记录](../design/hyakki-yagyo/integration-status.md) |
| `kagutsuchi_flame_circle` | 0 | `gensokyou:kagutsuchi_hearth` | 4 | 灵仪工坊正式配方 | [接入记录](../design/kagutsuchi-flame/runtime.md) |
| `kagutsuchi_flame_circle` | 1 | `gensokyou:kagutsuchi_hearth_t1` | 4 | 灵仪工坊正式配方 | [接入记录](../design/kagutsuchi-flame/runtime.md) |
| `kagutsuchi_flame_circle` | 2 | `gensokyou:kagutsuchi_hearth_t2` | 4 | 灵仪工坊正式配方 | [接入记录](../design/kagutsuchi-flame/runtime.md) |
| `kagutsuchi_flame_circle` | 3 | `gensokyou:kagutsuchi_hearth_t3` | 4 | 灵仪工坊配方（高阶选材待复核） | [接入记录](../design/kagutsuchi-flame/runtime.md) |
| `kami_no_megumi_circle` | 1 | `gensokyou:kami_no_megumi` | 4 | 灵仪工坊正式配方 | [接入记录](../design/kami-no-megumi/integration-status.md) |
| `kami_no_megumi_circle` | 2 | `gensokyou:kami_no_megumi_t2` | 8 | 灵仪工坊正式配方 | [接入记录](../design/kami-no-megumi/integration-status.md) |
| `kami_no_megumi_circle` | 3 | `gensokyou:kami_no_megumi_t3` | 12 | 待独立配方设计 | [接入记录](../design/kami-no-megumi/integration-status.md) |
| `kami_no_megumi_circle` | 4 | `gensokyou:kami_no_megumi_t4` | 16 | 待独立配方设计 | [接入记录](../design/kami-no-megumi/integration-status.md) |
| `kami_no_megumi_circle` | 5 | `gensokyou:kami_no_megumi_t5` | 20 | 待独立配方设计 | [接入记录](../design/kami-no-megumi/integration-status.md) |
| `kanayamahiko_circle` | 0 | `gensokyou:kanayamahiko_forge` | 8 | 灵仪工坊正式配方 | [接入记录](../design/kanayamahiko-forge/integration-status.md) |
| `kanayamahiko_circle` | 1 | `gensokyou:kanayamahiko_forge_t1` | 16 | 灵仪工坊正式配方 | [接入记录](../design/kanayamahiko-forge/integration-status.md) |
| `kanayamahiko_circle` | 2 | `gensokyou:kanayamahiko_forge_t2` | 32 | 灵仪工坊正式配方 | [接入记录](../design/kanayamahiko-forge/integration-status.md) |
| `kaya_no_hime_circle` | 0 | `gensokyou:kayanohime_arbor` | 4 | 灵仪工坊正式配方 | [接入记录](../design/kayanohime-arbor/integration-status.md) |
| `kaya_no_hime_circle` | 1 | `gensokyou:kayanohime_arbor_t1` | 8 | 灵仪工坊正式配方 | [接入记录](../design/kayanohime-arbor/integration-status.md) |
| `kaya_no_hime_circle` | 2 | `gensokyou:kayanohime_arbor_t2` | 12 | 灵仪工坊正式配方 | [接入记录](../design/kayanohime-arbor/integration-status.md) |
| `kukunochi_circle` | 0 | `gensokyou:kukunochi_grove` | 4 | 灵仪工坊正式配方 | [接入记录](../design/kukunochi-grove/integration-status.md) |
| `kukunochi_circle` | 1 | `gensokyou:kukunochi_grove_t1` | 8 | 灵仪工坊正式配方 | [接入记录](../design/kukunochi-grove/integration-status.md) |
| `kukunochi_circle` | 2 | `gensokyou:kukunochi_grove_t2` | 12 | 灵仪工坊正式配方 | [接入记录](../design/kukunochi-grove/integration-status.md) |
| `nichirin_circle` | 0 | `gensokyou:nichirin_circle` | 0 | 灵仪工坊正式配方 | [接入记录](../design/nichirin-circle/integration-status.md) |
| `nichirin_circle` | 1 | `gensokyou:nichirin_circle_t1` | 4 | 灵仪工坊正式配方 | [接入记录](../design/nichirin-circle/integration-status.md) |
| `oyamatsumi_circle` | 0 | `gensokyou:oyamatsumi_shrine` | 4 | 灵仪工坊正式配方 | [接入记录](../design/oyamatsumi-shrine/integration-status.md) |
| `oyamatsumi_circle` | 1 | `gensokyou:oyamatsumi_shrine_t1` | 8 | 灵仪工坊正式配方 | [接入记录](../design/oyamatsumi-shrine/integration-status.md) |
| `oyamatsumi_circle` | 2 | `gensokyou:oyamatsumi_shrine_t2` | 12 | 灵仪工坊正式配方 | [接入记录](../design/oyamatsumi-shrine/integration-status.md) |
| `reiyoku_circle` | 1 | `gensokyou:reiyoku_circle` | 0 | 灵仪工坊正式配方 | [接入记录](../design/reiyoku-circle/integration-status.md) |
| `reiyoku_circle` | 2 | `gensokyou:reiyoku_circle_t2` | 0 | 灵仪工坊正式配方 | [接入记录](../design/reiyoku-circle/integration-status.md) |
| `reiyoku_circle` | 3 | `gensokyou:reiyoku_circle_t3` | 0 | 待独立配方设计 | [接入记录](../design/reiyoku-circle/integration-status.md) |
| `reiyoku_circle` | 4 | `gensokyou:reiyoku_circle_t4` | 0 | 待独立配方设计 | [接入记录](../design/reiyoku-circle/integration-status.md) |
| `reiyoku_circle` | 5 | `gensokyou:reiyoku_circle_t5` | 0 | 待独立配方设计 | [接入记录](../design/reiyoku-circle/integration-status.md) |
| `resonance_relay` | 2 | `gensokyou:resonance_relay_t2` | 0 | 灵仪工坊正式配方 | [接入记录](../design/resonance-relay/integration-status.md) |
| `resonance_relay` | 3 | `gensokyou:resonance_relay_t3` | 0 | 待独立配方设计 | [接入记录](../design/resonance-relay/integration-status.md) |
| `resonance_relay` | 4 | `gensokyou:resonance_relay_t4` | 0 | 待独立配方设计 | [接入记录](../design/resonance-relay/integration-status.md) |
| `resonance_relay` | 5 | `gensokyou:resonance_relay_t5` | 0 | 待独立配方设计 | [接入记录](../design/resonance-relay/integration-status.md) |
| `sair_energy_circle` | 0 | `gensokyou:sair_energy` | 0 | 创造专用 | [接入记录](../design/sair-energy/integration-status.md) |
| `seii_circle` | 1 | `gensokyou:seii_circle` | 4 | 灵仪工坊正式配方 | [接入记录](../design/seii/integration-status.md) |
| `seii_circle` | 3 | `gensokyou:seii_circle_t3` | 12 | 待独立配方设计 | [接入记录](../design/seii/integration-status.md) |
| `seii_circle` | 5 | `gensokyou:seii_circle_t5` | 20 | 待独立配方设计 | [接入记录](../design/seii/integration-status.md) |
| `shiken_circle` | 1 | `gensokyou:shiken_circle` | 4 | 灵仪工坊正式配方 | [接入记录](../design/shiken-circle/integration-status.md) |
| `shiken_circle` | 2 | `gensokyou:shiken_circle_t2` | 4 | 灵仪工坊正式配方 | [接入记录](../design/shiken-circle/integration-status.md) |
| `shiken_circle` | 3 | `gensokyou:shiken_circle_t3` | 4 | 待独立配方设计 | [接入记录](../design/shiken-circle/integration-status.md) |
| `shujou_yoroku_circle` | 0 | `gensokyou:shujou_yoroku` | 4 | 灵仪工坊正式配方 | [接入记录](../design/shujou-yoroku/integration-status.md) |
| `shujou_yoroku_circle` | 1 | `gensokyou:shujou_yoroku_t1` | 8 | 灵仪工坊正式配方 | [接入记录](../design/shujou-yoroku/integration-status.md) |
| `shujou_yoroku_circle` | 2 | `gensokyou:shujou_yoroku_t2` | 12 | 灵仪工坊正式配方 | [接入记录](../design/shujou-yoroku/integration-status.md) |
| `sukima_ferry` | 3 | `gensokyou:sukima_ferry` | 0 | 待独立配方设计 | [接入记录](../design/sukima-ferry/integration-status.md) |
| `sukima_ferry` | 4 | `gensokyou:sukima_ferry_t4` | 0 | 待独立配方设计 | [接入记录](../design/sukima-ferry/integration-status.md) |
| `sunako_circle` | 1 | `gensokyou:sunako_apothecary` | 4 | 灵仪工坊正式配方 | [接入记录](../design/sunako-apothecary/integration-status.md) |
| `sunako_circle` | 2 | `gensokyou:sunako_apothecary_t2` | 4 | 灵仪工坊正式配方 | [接入记录](../design/sunako-apothecary/integration-status.md) |
| `sunako_circle` | 3 | `gensokyou:sunako_apothecary_t3` | 8 | 待独立配方设计 | [接入记录](../design/sunako-apothecary/integration-status.md) |
| `tsukikage_circle` | 0 | `gensokyou:tsukikage_circle` | 0 | 灵仪工坊正式配方 | [接入记录](../design/tsukikage-circle/integration-status.md) |
| `tsukikage_circle` | 1 | `gensokyou:tsukikage_circle_t1` | 4 | 灵仪工坊正式配方 | [接入记录](../design/tsukikage-circle/integration-status.md) |
| `tsukumogami_no_tsuka` | 0 | `gensokyou:tsukumogami_mound` | 4 | 灵仪工坊正式配方 | [接入记录](../design/tsukumogami-mound/integration-status.md) |
| `tsukumogami_no_tsuka` | 1 | `gensokyou:tsukumogami_mound_t1` | 8 | 灵仪工坊正式配方 | [接入记录](../design/tsukumogami-mound/integration-status.md) |
| `tsukumogami_no_tsuka` | 2 | `gensokyou:tsukumogami_mound_t2` | 12 | 灵仪工坊正式配方 | [接入记录](../design/tsukumogami-mound/integration-status.md) |
| `watatsumi_circle` | 0 | `gensokyou:watatsumi_sanctuary` | 4 | 灵仪工坊正式配方 | [接入记录](../design/watatsumi-sanctuary/integration-status.md) |
| `watatsumi_circle` | 1 | `gensokyou:watatsumi_sanctuary_t1` | 4 | 灵仪工坊正式配方 | [接入记录](../design/watatsumi-sanctuary/integration-status.md) |
| `watatsumi_circle` | 2 | `gensokyou:watatsumi_sanctuary_t2` | 4 | 灵仪工坊正式配方 | [接入记录](../design/watatsumi-sanctuary/integration-status.md) |
| `wujinzang_circle` | 0 | `gensokyou:wujinzang_vault` | 4 | 灵仪工坊正式配方 | [接入记录](../design/wujinzang-vault/integration-status.md) |
| `wujinzang_circle` | 1 | `gensokyou:wujinzang_vault_t1` | 8 | 灵仪工坊正式配方 | [接入记录](../design/wujinzang-vault/integration-status.md) |
| `wujinzang_circle` | 2 | `gensokyou:wujinzang_vault_t2` | 16 | 灵仪工坊正式配方 | [接入记录](../design/wujinzang-vault/integration-status.md) |
| `wujinzang_circle` | 3 | `gensokyou:wujinzang_vault_t3` | 32 | 待独立配方设计 | [接入记录](../design/wujinzang-vault/integration-status.md) |
| `wujinzang_circle` | 4 | `gensokyou:wujinzang_vault_t4` | 64 | 待独立配方设计 | [接入记录](../design/wujinzang-vault/integration-status.md) |
| `wujinzang_circle` | 5 | `gensokyou:wujinzang_vault_t5` | 128 | 待独立配方设计 | [接入记录](../design/wujinzang-vault/integration-status.md) |
| `yumewatari_circle` | 0 | `gensokyou:yumewatari_circle` | 0 | 灵仪工坊正式配方 | [接入记录](../design/yumewatari-circle/integration-status.md) |
| `yumewatari_circle` | 1 | `gensokyou:yumewatari_circle_t1` | 4 | 灵仪工坊正式配方 | [接入记录](../design/yumewatari-circle/integration-status.md) |
| `yumewatari_circle` | 2 | `gensokyou:yumewatari_circle_t2` | 8 | 灵仪工坊正式配方 | [接入记录](../design/yumewatari-circle/integration-status.md) |
| `zaohua_circle` | 0 | `gensokyou:zaohua_orrery` | 8 | 灵仪工坊正式配方 | [接入记录](../design/zaohua-orrery/integration-status.md) |
| `zaohua_circle` | 1 | `gensokyou:zaohua_orrery_t1` | 16 | 灵仪工坊正式配方 | [接入记录](../design/zaohua-orrery/integration-status.md) |
| `zaohua_circle` | 2 | `gensokyou:zaohua_orrery_t2` | 24 | 灵仪工坊正式配方 | [接入记录](../design/zaohua-orrery/integration-status.md) |
| `zaohua_circle` | 3 | `gensokyou:zaohua_orrery_t3` | 32 | 灵仪工坊配方（高阶选材待复核） | [接入记录](../design/zaohua-orrery/integration-status.md) |
| `zaohua_circle` | 4 | `gensokyou:zaohua_orrery_t4` | 40 | 灵仪工坊配方（高阶选材待复核） | [接入记录](../design/zaohua-orrery/integration-status.md) |
| `zaohua_circle` | 5 | `gensokyou:zaohua_orrery_t5` | 48 | 灵仪工坊配方（高阶选材待复核） | [接入记录](../design/zaohua-orrery/integration-status.md) |
