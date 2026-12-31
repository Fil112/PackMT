package mt.pack.util;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Простой per-IP ограничитель частоты HTTP-запросов (скользящее окно 60 секунд).
 */
public final class RateLimiter {

    private static final long WINDOW_MS = 60_000L;

    private static final class Bucket {
        volatile long windowStartMs;
        final AtomicInteger count = new AtomicInteger(0);

        Bucket(long now) {
            this.windowStartMs = now;
        }
    }

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final AtomicInteger opsSinceCleanup = new AtomicInteger(0);

    public boolean allow(String ip, int maxPerMinute) {
        if (maxPerMinute <= 0 || ip == null) {
            return true;
        }
        long now = System.currentTimeMillis();
        Bucket bucket = buckets.computeIfAbsent(ip, k -> new Bucket(now));
        synchronized (bucket) {
            if (now - bucket.windowStartMs >= WINDOW_MS) {
                bucket.windowStartMs = now;
                bucket.count.set(0);
            }
            if (bucket.count.incrementAndGet() > maxPerMinute) {
                return false;
            }
        }

        if (opsSinceCleanup.incrementAndGet() >= 200) {
            opsSinceCleanup.set(0);
            cleanup(now);
        }
        return true;
    }

    private void cleanup(long now) {
        Iterator<Map.Entry<String, Bucket>> it = buckets.entrySet().iterator();
        while (it.hasNext()) {
            if (now - it.next().getValue().windowStartMs >= WINDOW_MS * 2) {
                it.remove();
            }
        }
    }
}
