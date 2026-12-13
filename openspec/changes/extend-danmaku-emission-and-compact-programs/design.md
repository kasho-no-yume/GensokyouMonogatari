## Context

The live BOSS backend is the typed `ProgramDefinition` → `ProgramSchedule` → `ProgramExecution` → `DanmakuWorldRuntime` pipeline. Groups already own multiple runtime plans and identify each member by `(group, batch ordinal, stable member index)`. The current author builder is more restrictive: it models `Fire`, `Emitter`, and `Replace` as exclusive writes to the group's `EMISSION` channel, and its `every(first, period, count, body)` invokes the author callback once per occurrence. Operation parameters recursively encode full `ChildProgram` descriptions into string maps, even when many operations use identical descriptions.

The standard definition budget is 512 KiB, while network snapshots have a separate 4 MiB cap. The definition codec and runtime schedule already have bounded structures and repeat nodes, so the extension should reuse those boundaries rather than increase limits or add content-specific execution paths.

## Goals / Non-Goals

**Goals:**

- Append multiple independent emission plans to one group at the same tick, with distinct batch identities and deterministic execution/admission order.
- Expose a batch handle that later operations can use to address exactly one emitted batch, including batches created inside compact repeated scopes.
- Keep mutations of the same batch/channel subject to explicit conflict or composition rules; distinguish append-only emission from mutation of existing state.
- Add a serializable member-program pool and compact repeat/iteration constructs for repeated operations, target slots, and stable member-index variation.
- Keep structural definition size, expanded schedule work, generated members, live members, and network/checkpoint sizes as separate bounded quantities.
- Preserve old authoring behavior and read existing saved sessions and supported program definitions.

**Non-Goals:**

- Continuous target tracking, moving focus, predictive interception, or new target-sampling behavior.
- Rewriting existing BOSS cards to use the new APIs.
- Raising the 512 KiB standard definition limit or runtime/network budgets without separate measured evidence.
- Arbitrary Java callbacks, lambdas, or unbounded user expressions in serialized programs.
- Changing collision, rendering, damage, target qualification, or BOSS phase behavior.

## Decisions

### 1. Model append and mutation as different access intents

Emission requests are append-only effects: each successful request adds a new plan/batch and does not replace another request's state. The compiler will allow multiple append effects to the same group at the same tick. Replace, release, re-aim, lifecycle, and other operations that alter existing state remain writes. Their access contracts identify the addressed group or batch and channel. Overlapping writes to the same addressed state remain compile errors unless an explicit composition operation defines their order. A whole-group write is conservatively considered to overlap every batch in that group.

The operation contract will carry typed access metadata rather than infer all behavior from the legacy `writes` set. Existing exclusive channel checks remain the default for unclassified operations. `Fire`, `SurfaceFire`, and `Emitter` declare append access; `Replace` declares both its append effect and its mutation of selected parents. Same-tick ordering remains `(tick, definition node order, occurrence path)`, and independent batch admission is evaluated in that order against shared runtime budgets.

**Alternative considered:** remove `EMISSION` from all writer contracts. Rejected because it would also hide genuine replacement and lifecycle conflicts.

### 2. Give each authored emission an occurrence-scoped batch handle

Add an author-facing `Batch` handle produced by an explicit batch-emission method. Existing `fire(...)` remains source-compatible and creates an anonymous batch. Batch-aware operations reference the producer node and its lexical occurrence, not a mutable list position or a newly allocated Minecraft entity. The runtime resolves the reference to the group's stable batch ordinal. Repeated occurrences of one producer therefore have distinct handles.

Batch handles become usable after the batch's scheduled birth boundary. The compiler rejects a batch mutation scheduled before that boundary; a batch rejected by runtime admission remains a valid terminal result, so later operations resolve deterministically to no-op. Handles are retained only while a later scheduled operation can reference them, then are reclaimed with the occurrence/group. Runtime checkpoint persistence must preserve or reconstruct unresolved handles after a save/load.

Group-level cancellation and cleanup continue to affect all children. Existing group-targeted APIs retain their group-wide meaning; overloads taking a `Batch` apply only to that batch. The batch selector composes with existing stable member selections.

**Alternative considered:** make every emission create a child group. Rejected because it duplicates shared frame, target, clock, and cleanup state and makes the desired same-group composition only nominal.

### 3. Intern immutable member programs in the compiled definition

`ProgramDefinition` will contain a canonical, definition-local table of immutable member-program descriptions. Fire-like operations refer to an entry by a typed, stable reference. Compilation interns identical descriptions (including nested child programs) by canonical encoded value; explicit author declarations may additionally name a reusable description. The definition hash includes both the table and references. A missing, cyclic, out-of-range, or incompatible reference is rejected before runtime.

This removes repeated member-program payload from operation nodes while preserving a self-contained definition for transfer, hashing, and restore. It does not deduplicate genuinely different programs or reduce the runtime member/event budgets. Existing inline author methods remain available and are interned automatically.

**Alternative considered:** raise `maxPayloadBytes`. Rejected because it increases transfer and parse costs while leaving repeated data and runtime schedule expansion untouched.

### 4. Add compact serializable iteration; retain eager callback semantics

Add typed bounded schedule nodes for finite repetition and iteration over a captured target-slot domain or a batch's stable member-index domain. Builders construct each body once. Member iteration traverses the immutable template index domain, not a compacted live-member list; a control for a member that has already ended resolves to no-op. An occurrence context exposes only supported typed values, such as repeat ordinal, target slot, or stable member index. Those values may feed approved fields such as a group target slot, deterministic seed lineage, scalar phase/angle/offset parameters, and stable selections. Missing target slots are skipped without reassignment. Existing `every(...)` keeps invoking its callback once per occurrence so code that intentionally computes distinct Java-side values is not silently changed; new compact APIs express regular repetition and indexed variants.

Schedule evaluation expands only occurrences inside the current bounded tick query. The compiler uses checked arithmetic to calculate finite expanded operation counts and reports them separately from AST nodes and member counts. Finite counts are checked against an explicit schedule-occurrence budget. Infinite playback remains bounded by the per-query/per-tick event budget. Iteration is data-only: no world reads occur in the schedule node; target lists and runtime members are supplied by their existing authoritative captures.

**Alternative considered:** allow arbitrary callbacks to run in the scheduler. Rejected because callbacks cannot be encoded, hashed, statically bounded, or replayed after restore.

### 5. Keep budget domains and admission behavior explicit

The compiled report distinguishes unique definition bytes, structural node/depth counts, maximum events in one tick, finite expanded operation count, members per batch, descendant upper bound, and lifetime. At runtime, all same-tick emissions still pass through the existing server admission checks for births, live members, near density, evaluations, and event capacity. Each batch is an atomic admission unit; multiple batches are not one implicit all-or-nothing transaction. A rejected batch does not consume the capacity reserved by a later independently admitted batch.

No budget is raised as part of this change. Defaults for new compile-time occurrence bounds must be selected from current content and fixtures and stay configurable through the existing limits model.

### 6. Version the compact definition while retaining legacy decoding

The new canonical encoding has an explicit schema version and includes the interned program table and compact iteration nodes. The decoder continues to accept the currently supported legacy definition schema and converts inline child programs into the new internal table before compilation. Session snapshot format advances only if batch-handle state cannot be reconstructed; prior session versions remain readable. Network definition transfer already sends a definition before the image that references it, so the same ordered transfer and bounded chunk rules apply.

If implementation proves a full legacy decoder too risky, the change must explicitly document the minimum compatible save/version boundary and provide a safe rejection message; silently dropping a saved battle is not acceptable.

## Risks / Trade-offs

- [Occurrence-scoped handles add runtime and persistence state] → Store only handles that have future references, bound their count by existing operation/group/event limits, and test save/load and cleanup.
- [Compact loops can describe very large runtime work in a small definition] → Enforce a finite expanded-operation budget and per-tick event budget independently; report both during compilation.
- [Same-tick order can affect which batch wins scarce admission capacity] → Define and test stable node/occurrence ordering; make each batch an independent atomic admission unit.
- [Program interning changes canonical hashes and definition encoding] → Version the schema, retain legacy decoding, and test deterministic hashes and network cache identity.
- [Overly broad access declarations could block valid combinations or permit races] → Require operation-specific access metadata, keep conservative overlap for unknown scopes, and add focused conflict matrix tests.
- [Compact index expressions may become a scripting language] → Restrict values to a small typed set of bounded deterministic expressions; reject unsupported fields and arbitrary evaluators.

## Migration Plan

1. Extend core access metadata, schedule representation, member-program table, codec, and compile report while preserving old decoding.
2. Add author APIs for named batch emission, batch-scoped operations, compact repetition, target-slot iteration, and stable member-index values. Keep existing methods and examples valid.
3. Connect execution and runtime batch-handle resolution; persist any unresolved handle map needed by later operations.
4. Verify network definition ordering and session restoration with the new schema; retain current chunk and snapshot limits.
5. Update author guidance and add one representative fixture demonstrating same-group simultaneous emissions, repeated shared programs, target iteration, member-index variation, and independent batch control.
6. No existing BOSS content migration is required. Rollback consists of reverting to the previous mod build; saves written with the new session format must remain readable by the new code's legacy readers, while running them on an older build is not promised unless the format can be kept backward-writable.

## Open Questions

- Select the finite expanded-operation default after measuring representative five-target and high-frequency fixtures; keep the configured bound explicit in `ProgramLimits`.
- Decide whether batch handles use an explicit named `fireBatch` builder call or a returned value from an overloaded `fire`; preserve the current fluent `fire` signature either way.
