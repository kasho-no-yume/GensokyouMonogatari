## 1. Operation access contracts and conflict analysis

- [ ] 1.1 Add typed append-versus-mutation access metadata to operation contracts, retaining exclusive-write behavior as the default for existing operations.
- [ ] 1.2 Classify fire, surface fire, and emitter operations as append effects; classify replace, re-aim, release, and lifecycle operations by the state and channels they mutate.
- [ ] 1.3 Update compiler conflict analysis to permit concurrent independent appends while rejecting overlapping exclusive writes; include batch identity in conflict scopes and keep whole-group writes conservative.
- [ ] 1.4 Add compiler tests for same-group same-tick appends, stable order, same-batch mutation conflicts, distinct-batch mutations, and explicit composition.

## 2. Compact definitions and bounded schedule representation

- [ ] 2.1 Add a canonical definition-local member-program table with typed references, recursive interning, cycle/type validation, and hash inclusion.
- [ ] 2.2 Update operation descriptions and runtime resolution to reference interned member programs while preserving inline author convenience methods.
- [ ] 2.3 Add bounded serializable repeat and indexed iteration nodes for repeat ordinal, captured target slot, and stable member index; preserve fixed target-slot identity when slots are absent.
- [ ] 2.4 Evaluate compact nodes lazily within the requested schedule interval and preserve deterministic `(tick, node order, occurrence)` event ordering.
- [ ] 2.5 Add a finite expanded-operation budget and compile report fields that distinguish definition bytes/nodes, expanded operations, per-tick events, and member bounds.
- [ ] 2.6 Version the definition codec, decode the current legacy schema into the new internal representation, and verify canonical encoding/hash stability for both paths.
- [ ] 2.7 Add core tests for shared descriptions, nested interning, indexed values after member removal, target-slot holes, occurrence limits, codec round trips, and legacy decoding.

## 3. Batch handles and author API

- [ ] 3.1 Add author-facing batch handles produced by explicit batch-emission calls while retaining the current fluent anonymous `fire` API.
- [ ] 3.2 Add batch-scoped overloads for supported motion, release, replacement, and lifecycle operations; compose them with stable member selections.
- [ ] 3.3 Validate batch-handle producer references, repeat occurrence scope, and control timing against the referenced batch's scheduled birth boundary.
- [ ] 3.4 Add compact author builders for finite repetition and captured target-slot iteration, plus approved stable-index parameter expressions; keep legacy `every` callback invocation semantics unchanged.
- [ ] 3.5 Add author tests covering shared member-program reuse, same-tick batches, repeated batch references, target-slot iteration, stable index expressions, and pre-birth reference rejection.

## 4. Runtime batch identity, admission, and persistence

- [ ] 4.1 Resolve occurrence-scoped batch handles to stable group/batch identities in the authority runtime and apply batch-scoped controls only to the referenced batch.
- [ ] 4.2 Preserve deterministic same-tick admission order and treat each batch as an independent atomic unit against shared births, live-member, density, and evaluation budgets.
- [ ] 4.3 Bound and reclaim batch-handle mappings when no later operation can reference them; ensure group cleanup still covers all plans and batches.
- [ ] 4.4 Persist or deterministically reconstruct unresolved batch-handle mappings in session checkpoints and advance the session codec version only if required.
- [ ] 4.5 Add runtime and session tests for independent coexisting batches, rejection without partial members, batch-local controls, group-wide cleanup, handle reclamation, and save/load followed by a batch control.

## 5. Network definition delivery and recovery

- [ ] 5.1 Verify that definition transfer includes the complete shared member-program table and occurs before any start/checkpoint that references it; preserve canonical hash caching.
- [ ] 5.2 Verify compact definitions and multi-batch checkpoints remain within existing message, chunk, snapshot, entry, and member limits without partial installation.
- [ ] 5.3 Add network tests for first subscription, late join, cache reuse, chunk assembly, missing definition recovery, and supported legacy definition decoding.

## 6. Documentation and acceptance fixture

- [ ] 6.1 Update the author guide with batch handles, append-versus-mutation semantics, compact repeat/target/member iteration, bounds, and migration guidance.
- [ ] 6.2 Add one representative preview or test fixture that emits multiple distinct batches into one group at the same tick, reuses a shared member program across compact occurrences, and controls one batch independently.
- [ ] 6.3 Update the operation ledger and relevant OpenSpec requirements with implementation links and verified evidence; state explicitly that dynamic target tracking remains outside this change.
