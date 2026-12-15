package com.bitsson.gensokyou.client.screen;

import com.bitsson.gensokyou.network.DollWorkshopStatePayload;
import com.bitsson.gensokyou.network.DollWorkshopSubmitPayload;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Client command state: one draft in flight, receipts define the confirmed version. */
final class DollTerminalConnection {
    final DollWorkshopStatePayload opened;
    JsonObject summary;
    long draftRevision, sequence;
    String confirmed = "", observed = "", sending = "", notice = "loading";
    boolean valid = true, conflict, draftLoaded;
    private long changedAt, lastHeartbeat;
    private UUID saving;
    private final Map<UUID, DollWorkshopSubmitPayload> pending = new HashMap<>();
    private long lastRetry;
    private String rejected = "";

    DollTerminalConnection(DollWorkshopStatePayload opened) {
        this.opened = opened; summary = JsonParser.parseString(opened.json()).getAsJsonObject(); sequence = opened.sequence();
        draftRevision = summary.get("draftRevision").getAsLong();
    }
    boolean matches(DollWorkshopStatePayload payload) {
        return payload.dimension().equals(opened.dimension()) && payload.pos().equals(opened.pos())
                && payload.workshop().equals(opened.workshop()) && payload.session().equals(opened.session());
    }
    UUID send(String operation, UUID task, long expected, String data) {
        return send(operation, task, expected, data, 0);
    }
    UUID send(String operation, UUID task, long expected, String data, int version) {
        UUID request = UUID.randomUUID();
        if (!valid) return request;
        var packet = new DollWorkshopSubmitPayload(opened.session(), opened.workshop(), request, operation, task, expected, data, version);
        PacketDistributor.sendToServer(packet);
        if (!java.util.List.of("heartbeat", "close", "draft", "task", "record", "doll").contains(operation)) pending.put(request, packet);
        return request;
    }
    void tick(String current, boolean stable) {
        long now = System.currentTimeMillis();
        if (!observed.equals(current)) {
            observed = current; changedAt = now;
            if (draftLoaded && !conflict && !saving()) notice = current.equals(confirmed) ? "saved" : "unsaved";
        }
        if (valid && now - lastHeartbeat >= 1000) { send("heartbeat", DollWorkshopSubmitPayload.NONE, 0, ""); lastHeartbeat = now; }
        if (valid && draftLoaded && stable && !conflict && saving == null && !current.equals(confirmed) && !current.equals(rejected) && now - changedAt >= 500) save(current);
        if (valid && now - lastRetry >= 2000) { pending.values().forEach(PacketDistributor::sendToServer); lastRetry = now; }
    }
    void save(String source) {
        if (!valid || !draftLoaded || conflict || saving != null || source.equals(confirmed) || source.equals(rejected)) return;
        if (com.bitsson.gensokyou.ritual.doll.DollTaskGraph.bytes(source) > DollWorkshopStatePayload.MAX_PROGRAM_BYTES) {
            notice = "graph_size"; rejected = source; return;
        }
        observed = sending = source; notice = "saving";
        saving = send("save", DollWorkshopSubmitPayload.NONE, draftRevision, source);
    }
    boolean applySummary(long nextSequence, JsonObject next) {
        if (nextSequence <= sequence || !next.has("revision")
                || next.get("revision").getAsLong() < summary.get("revision").getAsLong()) return false;
        sequence = nextSequence;
        summary = next;
        return true;
    }
    void receive(DollWorkshopStatePayload payload) {
        if (payload.kind().equals("invalid")) { valid = false; notice = "access_expired"; pending.clear(); saving = null; return; }
        if (!payload.kind().equals("ack")) return;
        var command = pending.remove(payload.request());
        JsonObject receipt = JsonParser.parseString(payload.json()).getAsJsonObject();
        if (payload.request().equals(saving)) {
            saving = null;
            if (payload.code().equals("saved")) {
                confirmed = sending; draftRevision = receipt.get("revision").getAsLong();
                notice = observed.equals(confirmed) ? "saved" : "unsaved";
            } else { conflict = payload.code().equals("conflict"); rejected = sending; notice = payload.code(); }
        } else if (command != null) notice = payload.code().equals("conflict") && !command.operation().equals("create")
                ? "run_conflict" : payload.code();
    }
    String statusText() {
        String code = notice.contains(":") ? notice.substring(0, notice.indexOf(':')) : notice;
        return Component.translatableWithFallback("gui.gensokyou.doll_terminal.live." + code,
                Component.translatable("gui.gensokyou.doll_terminal.live.command_invalid").getString()).getString();
    }
    void close() { if (valid) send("close", DollWorkshopSubmitPayload.NONE, 0, ""); valid = false; }
    DollWorkshopSubmitPayload pending(UUID request) { return pending.get(request); }
    boolean canClose(String source) { return !valid || conflict || saving == null && (source.equals(confirmed) || source.equals(rejected)); }
    boolean saving() { return saving != null; }
}
