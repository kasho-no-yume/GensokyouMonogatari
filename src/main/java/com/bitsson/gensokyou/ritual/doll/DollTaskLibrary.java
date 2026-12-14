package com.bitsson.gensokyou.ritual.doll;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** Durable definitions are independent of the old runner's bounded execution queue. */
public final class DollTaskLibrary {
    public static final int MAX_TASKS = 64;
    public static final int MAX_LIBRARY_BYTES = 512 * 1024;
    public record Definition(UUID id, UUID workshopId, UUID requestId, int version, String name,
                             String mode, String graph, boolean legacy, String reason,
                             long legacyId, String original, CompoundTag record) {
        public Definition { record = record.copy(); }
        @Override public CompoundTag record() { return record.copy(); }
    }
    public record Result(String code, long revision, @Nullable UUID taskId) {
        public boolean success() { return switch (code) {
            case "saved", "created", "updated", "deleted" -> true;
            default -> false;
        }; }
    }
    private record Commit(Result result, @Nullable UUID originalCreate) { }
    private final LinkedHashMap<UUID, Commit> commits = new LinkedHashMap<>();

    private UUID id = UUID.randomUUID();
    private long revision, draftRevision;
    private String draft = DollTaskGraph.blank();
    private final List<Definition> definitions = new ArrayList<>();
    private CompoundTag compatibility = new CompoundTag();

    public UUID id() { return id; }
    public long revision() { return revision; }
    public long draftRevision() { return draftRevision; }
    public String draft() { return draft; }
    public List<Definition> definitions() { return List.copyOf(definitions); }
    @Nullable public Definition find(UUID taskId) { return definitions.stream().filter(d -> d.id().equals(taskId)).findFirst().orElse(null); }
    public CompoundTag compatibility() { return compatibility.copy(); }

    public Result saveDraft(long expected, String source, Predicate<ResourceLocation> dimensions) {
        if (expected != draftRevision) return new Result("conflict", draftRevision, null);
        if (draftRevision == Long.MAX_VALUE || revision == Long.MAX_VALUE) return new Result("revision_limit", draftRevision, null);
        DollTaskGraph.read(source, false, dimensions);
        if (libraryBytes() - DollTaskGraph.bytes(draft) + DollTaskGraph.bytes(source) > MAX_LIBRARY_BYTES)
            return new Result("library_full", draftRevision, null);
        draft = source; draftRevision++; revision++; changed.run();
        return new Result("saved", draftRevision, null);
    }

    public Result create(UUID requestId, long expected, String source, Predicate<ResourceLocation> dimensions) {
        // Persistent association is checked before revision: an acknowledged commit can be retried after reload.
        for (Definition definition : definitions) if (definition.requestId().equals(requestId))
            return new Result("created", revision, definition.id());
        for (var commit : commits.values()) if (requestId.equals(commit.originalCreate()))
            return new Result("created", commit.result().revision(), commit.result().taskId());
        if (commits.containsKey(requestId)) return new Result("conflict", revision, null);
        if (expected != revision) return new Result("conflict", revision, null);
        if (revision == Long.MAX_VALUE) return new Result("revision_limit", revision, null);
        if (definitions.size() >= MAX_TASKS || libraryBytes() + DollTaskGraph.bytes(source) > MAX_LIBRARY_BYTES)
            return new Result("library_full", revision, null);
        DollTaskGraph graph = DollTaskGraph.read(source, true, dimensions);
        Definition definition = new Definition(UUID.randomUUID(), id, requestId, 1, graph.name().trim(),
                graph.mode(), source, false, "", 0, "", new CompoundTag());
        definitions.add(definition); revision++; changed.run();
        return new Result("created", revision, definition.id());
    }

    @Nullable Result replay(UUID request, String operation, UUID task) {
        Commit commit = commits.get(request);
        if (commit != null && commit.result.taskId().equals(task) && commit.result.code().equals(operation + "d"))
            return commit.result;
        if (commit != null || commits.values().stream().anyMatch(c -> request.equals(c.originalCreate))
                || definitions.stream().anyMatch(d -> request.equals(d.requestId()))) return new Result("conflict", revision, null);
        return null;
    }

    // Called only after checking execution eligibility on the server thread. The commit travels with the library on migration.
    Result replace(UUID request, Definition old, @Nullable String source, Predicate<ResourceLocation> dimensions, Runnable removeJob) {
        if (revision == Long.MAX_VALUE || source != null && old.version() == Integer.MAX_VALUE)
            return new Result("revision_limit", revision, null);
        int index = definitions.indexOf(old);
        if (source == null) {
            definitions.remove(index);
            removeJob.run();
        } else {
            var graph = DollTaskGraph.read(source, true, dimensions);
            if (libraryBytes() - DollTaskGraph.bytes(old.graph()) + DollTaskGraph.bytes(source) > MAX_LIBRARY_BYTES)
                return new Result("library_full", revision, null);
            definitions.set(index, new Definition(old.id(), id, old.requestId(), old.version() + 1, graph.name().trim(),
                    graph.mode(), source, false, "", 0, "", new CompoundTag()));
        }
        Result result = new Result(source == null ? "deleted" : "updated", ++revision, old.id());
        if (commits.size() >= DollWorkshop.MAX_RECEIPTS) commits.pollFirstEntry();
        commits.put(request, new Commit(result, source == null ? old.requestId() : null));
        changed.run();
        return result;
    }

    private Runnable changed = () -> {};
    void onChange(Runnable callback) { changed = callback; }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag(); tag.putInt("Version", 3); tag.putUUID("Id", id);
        tag.putLong("Revision", revision); tag.putLong("DraftRevision", draftRevision); tag.putString("Draft", draft);
        ListTag list = new ListTag();
        for (Definition definition : definitions) {
            CompoundTag d = new CompoundTag(); d.putUUID("Id", definition.id()); d.putUUID("Workshop", definition.workshopId());
            d.putUUID("Request", definition.requestId()); d.putInt("Version", definition.version());
            d.putString("Name", definition.name()); d.putString("Mode", definition.mode()); d.putString("Graph", definition.graph());
            d.putBoolean("Legacy", definition.legacy()); d.putString("Reason", definition.reason());
            d.putLong("LegacyId", definition.legacyId()); d.putString("Original", definition.original()); d.put("Record", definition.record());
            list.add(d);
        }
        if (!commits.isEmpty()) {
            var entries = new ListTag();
            commits.forEach((request, commit) -> {
                var entry = new CompoundTag();
                entry.putUUID("Request", request);
                entry.putUUID("Task", commit.result.taskId());
                entry.putLong("Revision", commit.result.revision());
                if (commit.originalCreate != null) entry.putUUID("Create", commit.originalCreate);
                entries.add(entry);
            });
            tag.put("Commits", entries);
        }
        tag.put("Definitions", list); tag.put("Compatibility", compatibility.copy()); return tag;
    }

    public void load(CompoundTag tag) {
        id = tag.hasUUID("Id") ? tag.getUUID("Id") : UUID.randomUUID();
        revision = Math.max(0, tag.getLong("Revision")); draftRevision = Math.max(0, tag.getLong("DraftRevision"));
        draft = tag.contains("Draft") ? tag.getString("Draft") : DollTaskGraph.blank();
        compatibility = tag.getCompound("Compatibility").copy(); definitions.clear();
        commits.clear();
        long previous = 0;
        for (var value : tag.getList("Commits", CompoundTag.TAG_COMPOUND)) {
            var entry = (CompoundTag) value;
            UUID create = entry.hasUUID("Create") ? entry.getUUID("Create") : null;
            long at = entry.getLong("Revision");
            if (at <= previous || at > revision || commits.size() >= DollWorkshop.MAX_RECEIPTS)
                throw new IllegalArgumentException("Invalid library commit");
            previous = at;
            var result = new Result(create == null ? "updated" : "deleted", at, entry.getUUID("Task"));
            commits.put(entry.getUUID("Request"), new Commit(result, create));
        }
        // Never trim existing input to make room for a new write. Oversize legacy input remains in the save.
        for (var value : tag.getList("Definitions", CompoundTag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) value;
            if (!d.hasUUID("Id") || !d.hasUUID("Request") || !d.hasUUID("Workshop")) continue;
            definitions.add(new Definition(d.getUUID("Id"), d.getUUID("Workshop"), d.getUUID("Request"),
                    d.getInt("Version"), d.getString("Name"), d.getString("Mode"), d.getString("Graph"),
                    d.getBoolean("Legacy"), d.getString("Reason"), d.getLong("LegacyId"), d.getString("Original"), d.getCompound("Record")));
        }
    }

    void preserveLegacy(CompoundTag original) { compatibility = original.copy(); }
    void updateLegacyRecord(long legacyId, CompoundTag record) {
        for (int i = 0; i < definitions.size(); i++) {
            Definition d = definitions.get(i);
            if (d.legacy() && d.legacyId() == legacyId) definitions.set(i, new Definition(d.id(), d.workshopId(),
                    d.requestId(), d.version(), d.name(), d.mode(), d.graph(), true, d.reason(), d.legacyId(), d.original(), record));
        }
    }
    void legacyDraft(String graph) { draft = graph; }
    void importDefinition(long oldId, int version, String source, String graph, String name, String reason, CompoundTag record) {
        UUID taskId = UUID.nameUUIDFromBytes((id + ":legacy:" + oldId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (find(taskId) == null) definitions.add(new Definition(taskId, id, taskId, version, name, "once", graph,
                true, reason, oldId, source, record));
    }
    private long libraryBytes() {
        long size = DollTaskGraph.bytes(draft);
        for (Definition d : definitions) size += (long) DollTaskGraph.bytes(d.graph()) + DollTaskGraph.bytes(d.original());
        return size;
    }
}
