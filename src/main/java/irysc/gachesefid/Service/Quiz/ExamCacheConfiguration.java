package irysc.gachesefid.Service.Quiz;

import java.util.Objects;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.interceptor.CacheResolver;
import org.springframework.cache.interceptor.SimpleCacheResolver;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.util.Arrays;
import java.util.Map;
import java.util.Iterator;
import java.util.concurrent.Callable;

@Configuration
public class ExamCacheConfiguration {
    @Bean
    public ExamCaches examCaches() { return new ExamCaches(); }

    @Bean("examCacheResolver")
    public CacheResolver examCacheResolver(ExamCaches caches) {
        SimpleCacheManager manager = new SimpleCacheManager();
        manager.setCaches(Arrays.asList(caches.metadata, caches.tags));
        manager.initializeCaches();
        return new SimpleCacheResolver(manager);
    }

    // Keep these caches behind their resolver, preserving the application's default cache manager.
    static final class ExamCaches {
        final MetadataCache metadata = new MetadataCache();
        final ConcurrentMapCache tags = new ConcurrentMapCache(ExamReadCache.TAGS);
    }

    /** Bound metadata memory without serializing unrelated cold reads behind one global lock. */
    static final class MetadataCache extends ConcurrentMapCache {
        // Bound coordination state while keeping cache hits and database reads free of these monitors.
        // Colliding keys may cancel an unrelated fill; unrelated groups can fill/evict concurrently.
        private final FillFence[] fillFences = new FillFence[256];

        MetadataCache() {
            super(ExamReadCache.METADATA);
            for (int i = 0; i < fillFences.length; i++) fillFences[i] = new FillFence();
        }

        private static final class FillFence { volatile long generation; }

        private FillFence fence(Object key) { return fillFences[Math.floorMod(key.hashCode(), fillFences.length)]; }

        @Override public <T> T get(Object key, Callable<T> loader) {
            T value = super.get(key, loader);
            trim(key);
            return value;
        }

        long generation(Object key) { return fence(key).generation; }

        ValueWrapper putIfUnchanged(Object key, Object value, long expectedGeneration) {
            FillFence fence = fence(key);
            synchronized (fence) {
                // An edit during the batch query cancels its cache fill; its in-flight result may still be returned.
                if (fence.generation != expectedGeneration) return null;
                ValueWrapper existing = super.putIfAbsent(key, value);
                trim(key);
                return existing;
            }
        }

        @Override public void evict(Object key) {
            FillFence fence = fence(key);
            synchronized (fence) {
                fence.generation++;
                super.evict(key);
            }
        }

        @Override public boolean evictIfPresent(Object key) {
            FillFence fence = fence(key);
            synchronized (fence) {
                fence.generation++;
                return super.evictIfPresent(key);
            }
        }

        @Override public void clear() {
            advanceAll();
            super.clear();
        }

        @Override public boolean invalidate() {
            advanceAll();
            return super.invalidate();
        }

        private void advanceAll() {
            for (FillFence fence : fillFences) synchronized (fence) { fence.generation++; }
        }

        private void trim(Object retainedKey) {
            Map<Object, Object> values = getNativeCache();
            while (values.size() > 512) {
                Iterator<Object> keys = values.keySet().iterator();
                if (!keys.hasNext()) break;
                Object candidate = keys.next();
                // Keep the entry whose load/insert triggered this trim.
                if (Objects.equals(candidate, retainedKey)) {
                    if (!keys.hasNext()) break;
                    candidate = keys.next();
                }
                values.remove(candidate);
            }
        }
    }
}
