package com.bitsson.gensokyou.client.renderer;

import java.util.LinkedHashMap;
import java.util.function.Consumer;

/** Render-thread owned, byte-bounded LRU. The disposer also runs on replacement and clear. */
final class BoundedMeshCache<K, V> {
    private record Entry<V>(V value, long bytes) {}
    private final LinkedHashMap<K, Entry<V>> entries = new LinkedHashMap<>(16, .75F, true);
    private final long limit;
    private final Consumer<V> dispose;
    private long bytes;

    BoundedMeshCache(long limit, Consumer<V> dispose) {
        if (limit < 0) throw new IllegalArgumentException("Negative mesh budget");
        this.limit = limit;
        this.dispose = dispose;
    }

    V get(K key) {
        var entry = entries.get(key);
        return entry == null ? null : entry.value();
    }

    boolean put(K key, V value, long cost) {
        if (cost <= 0 || cost > limit) { dispose.accept(value); return false; }
        var old = entries.remove(key);
        if (old != null) { bytes -= old.bytes(); dispose.accept(old.value()); }
        while (bytes > limit - cost) {
            var eldest = entries.pollFirstEntry().getValue();
            bytes -= eldest.bytes();
            dispose.accept(eldest.value());
        }
        entries.put(key, new Entry<>(value, cost));
        bytes += cost;
        return true;
    }

    void clear() {
        entries.values().forEach(entry -> dispose.accept(entry.value()));
        entries.clear();
        bytes = 0;
    }

    long bytes() { return bytes; }
    int size() { return entries.size(); }
}
