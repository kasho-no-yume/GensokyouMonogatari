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
    private final Map<UUID, String> operations = new HashMap<>();
    private final Map<UUID, DollWorkshopSubmitPayload> pending = new HashMap<>();
    private long lastRetry;
    private String queuedCreate;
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
        UUID request = UUID.randomUUID();
        if (!valid) return request;
        var packet = new DollWorkshopSubmitPayload(opened.session(), opened.workshop(), request, operation, task, expected, data);
        PacketDistributor.sendToServer(packet);
        if (!java.util.List.of("heartbeat", "close", "draft", "task", "doll").contains(operation)) operations.put(request, operation);
        if (operations.containsKey(request)) pending.put(request, packet);
        return request;
    }
    void tick(String current, boolean stable) {
        long now = System.currentTimeMillis();
        if (!observed.equals(current)) { observed = current; changedAt = now; if (!conflict) notice = "unsaved"; }
        if (valid && now - lastHeartbeat >= 1000) { send("heartbeat", DollWorkshopSubmitPayload.NONE, 0, ""); lastHeartbeat = now; }
        if (valid && draftLoaded && stable && !conflict && saving == null && !current.equals(confirmed) && !current.equals(rejected) && now - changedAt >= 500) save(current);
        if (valid && queuedCreate != null && saving == null) {
            send("create", DollWorkshopSubmitPayload.NONE, summary.get("revision").getAsLong(), queuedCreate);
            queuedCreate = null; notice = "saving";
        }
        if (valid && now - lastRetry >= 2000) { pending.values().forEach(PacketDistributor::sendToServer); lastRetry = now; }
    }
    void save(String source) {
        if (!valid || !draftLoaded || conflict || saving != null || source.equals(confirmed) || source.equals(rejected)) return;
        sending = source; notice = "saving";
        saving = send("save", DollWorkshopSubmitPayload.NONE, draftRevision, source);
    }
    void receive(DollWorkshopStatePayload payload) {
        sequence = Math.max(sequence, payload.sequence());
        if (payload.kind().equals("invalid")) { valid = false; notice = "access_expired"; pending.clear(); return; }
        if (!payload.kind().equals("ack")) return;
        pending.remove(payload.request()); String operation = operations.remove(payload.request());
        JsonObject receipt = JsonParser.parseString(payload.json()).getAsJsonObject();
        if (receipt.has("stateRevision") && receipt.get("stateRevision").getAsLong() > summary.get("revision").getAsLong())
            summary.addProperty("revision", receipt.get("stateRevision").getAsLong());
        if (payload.request().equals(saving)) {
            saving = null;
            if (payload.code().equals("saved")) {
                confirmed = sending; draftRevision = JsonParser.parseString(payload.json()).getAsJsonObject().get("revision").getAsLong(); notice = "saved";
            } else { conflict = payload.code().equals("conflict"); rejected = sending; notice = payload.code(); }
        } else if (operation != null) notice = payload.code().equals("conflict") && !operation.equals("create")
                ? "run_conflict" : payload.code();
    }
    String statusText() {
        String code = notice.contains(":") ? notice.substring(0, notice.indexOf(':')) : notice;
        return Component.translatableWithFallback("gui.gensokyou.doll_terminal.live." + code, notice).getString()
                + (notice.contains(":") ? " · " + notice.substring(notice.indexOf(':') + 1) : "");
    }
    void close() { if (valid) send("close", DollWorkshopSubmitPayload.NONE, 0, ""); valid = false; }
    boolean awaiting(UUID request) { return operations.containsKey(request); }
    boolean canClose(String source) { return !valid || conflict || saving == null && (source.equals(confirmed) || source.equals(rejected)); }
    void create(String source) {
        if (!valid || queuedCreate != null || pending.values().stream().anyMatch(p -> p.operation().equals("create"))) return;
        queuedCreate = source; save(source); notice = "saving";
    }
}
