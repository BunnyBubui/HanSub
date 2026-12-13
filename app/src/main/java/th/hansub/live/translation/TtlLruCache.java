package th.hansub.live.translation;

import java.util.LinkedHashMap;
import java.util.function.LongSupplier;

/** In-memory LRU cache whose entries also expire after a fixed time. Counts hits and misses for diagnostics. */
public final class TtlLruCache<K, V> {
    private static final class Item<V> {
        final V value;
        final long at;

        Item(V value, long at) {
            this.value = value;
            this.at = at;
        }
    }

    private final int capacity;
    private final long ttl;
    private final LongSupplier clock;
    private final LinkedHashMap<K, Item<V>> map = new LinkedHashMap<>(32, 0.75f, true);
    private long hits, misses;

    public TtlLruCache(int capacity, long ttlMs, LongSupplier clock) {
        if (capacity < 1 || ttlMs <= 0 || clock == null) throw new IllegalArgumentException("cache settings");
        this.capacity = capacity;
        this.ttl = ttlMs;
        this.clock = clock;
    }

    public synchronized V get(K key) {
        Item<V> it = map.get(key);
        if (it != null && clock.getAsLong() - it.at <= ttl) {
            hits++;
            return it.value;
        }
        if (it != null) map.remove(key);
        misses++;
        return null;
    }

    public synchronized void put(K key, V value) {
        if (key == null || value == null) return;
        map.put(key, new Item<>(value, clock.getAsLong()));
        while (map.size() > capacity) map.remove(map.keySet().iterator().next());
    }

    public synchronized void clear() { map.clear(); }

    public synchronized int size() { return map.size(); }

    public synchronized long hits() { return hits; }

    public synchronized long misses() { return misses; }
}
