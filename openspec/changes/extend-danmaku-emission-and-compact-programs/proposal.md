## Why

BOSS card authors currently need separate groups for same-tick emissions because the compiler treats every emission as an exclusive write to one channel. Repeated and per-target content also repeats operation data in the serialized definition, bringing complex but regular cards close to the definition payload limit. These constraints make ordinary compositions harder to author and review than their runtime behavior warrants.

## What Changes

- Allow independent emission plans to be added to the same group at the same tick, while retaining conflict checks for overlapping mutations of existing members.
- Give emitted batches stable author-facing identities or selectors so later release, retarget, replacement, and lifecycle operations can address the intended batch without splitting groups.
- Add compact, bounded ways to reuse member-program definitions and express repeated/per-target schedules and stable index-based variation without serializing a full copy for every occurrence.
- Keep compile-time definition bounds separate from expanded runtime work, births, live members, and network/checkpoint budgets; enforce each at its existing authority boundary.
- Preserve deterministic ordering, target-slot semantics, save/recovery behavior, and existing program decoding where practical; define an explicit schema/version compatibility path where the representation must change.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `danmaku-program-core`: define compact shared program references, bounded repeated/indexed composition, stable definitions, and compile-time/runtime expansion limits.
- `danmaku-program-operations`: permit independent same-tick emissions and define explicit conflict semantics for operations that mutate existing batch/member state.
- `danmaku-program-server`: preserve independent batches within one group and make batch-scoped operations, admission, ordering, and lifecycle behavior deterministic.
- `danmaku-program-network`: synchronize and restore shared definitions and multiple same-tick batch facts within existing bounded transfer/checkpoint rules.

## Impact

Likely code areas include `ProgramNode`/`ProgramCompiler`/`ProgramCodec`, author builders and operation descriptions, `Selection` and batch handles, `ProgramSchedule`/`ProgramExecution`, `DanmakuWorldRuntime`, `ProgramSessionCodec`, `ReplicaState`/`ProgramWire`, author guidance, and focused core/server/network tests. No BOSS content migration is required to establish the new APIs; a small representative fixture can demonstrate the new composition.
