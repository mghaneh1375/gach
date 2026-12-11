package irysc.gachesefid.Service.Quiz;

import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.entity.quiz.separated.ImmutableExamMetadata;
import irysc.gachesefid.entity.quiz.separated.ExamMetadata;
import irysc.gachesefid.Service.Quiz.ExamCacheConfiguration.ExamCaches;
import irysc.gachesefid.Service.Quiz.ExamCacheConfiguration.MetadataCache;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import static irysc.gachesefid.Main.GachesefidApplication.examStorage;

/** Shared immutable metadata and tags; repository mutations invalidate these entries. */
@Service
public class ExamReadCache {
    public static final String METADATA = "exam-metadata";
    public static final String TAGS = "exam-tags";
    private final MetadataCache metadataCache;

    public ExamReadCache(ExamCaches caches) { metadataCache = caches.metadata; }

    @Cacheable(cacheNames = METADATA, cacheResolver = "examCacheResolver", key = "{#type, #id}", sync = true)
    public ImmutableExamMetadata metadata(AllKindQuiz type, Object id) {
        ExamMetadata metadata = examStorage.findExamMetadata(type, id);
        return metadata == null ? null : ImmutableExamMetadata.from(metadata);
    }

    /** Shares single-ID entries, loads complete metadata for misses in one query, and omits missing exams. */
    public List<ImmutableExamMetadata> metadataByIds(AllKindQuiz type, Collection<?> ids) {
        Set<Object> requested = new LinkedHashSet<>(ids);
        Map<Object, ImmutableExamMetadata> found = new LinkedHashMap<>();
        Map<Object, Long> missing = new LinkedHashMap<>();
        for (Object id : requested) {
            Cache.ValueWrapper cached = metadataCache.get(Arrays.asList(type, id));
            if (cached == null) missing.put(id, metadataCache.generation(Arrays.asList(type, id)));
            else found.put(id, (ImmutableExamMetadata) cached.get());
        }
        if (!missing.isEmpty()) {
            Map<Object, ImmutableExamMetadata> loaded = new LinkedHashMap<>();
            for (ExamMetadata metadata : examStorage.findExamMetadataByIds(type, missing.keySet()))
                loaded.put(metadata.getId(), ImmutableExamMetadata.from(metadata));
            for (Object id : missing.keySet()) {
                ImmutableExamMetadata value = loaded.get(id);
                Cache.ValueWrapper existing = metadataCache.putIfUnchanged(Arrays.asList(type, id), value, missing.get(id));
                found.put(id, existing == null ? value : (ImmutableExamMetadata) existing.get());
            }
        }
        List<ImmutableExamMetadata> result = new ArrayList<>();
        for (Object id : requested) if (found.get(id) != null) result.add(found.get(id));
        return result;
    }

    @Cacheable(cacheNames = TAGS, cacheResolver = "examCacheResolver", key = "#type", sync = true)
    public List<String> tags(AllKindQuiz type) {
        return List.copyOf(examStorage.tags(type));
    }

    @Caching(evict = {
        @CacheEvict(cacheNames = METADATA, cacheResolver = "examCacheResolver", key = "{#type, #id}", beforeInvocation = true),
        @CacheEvict(cacheNames = TAGS, cacheResolver = "examCacheResolver", key = "#type", beforeInvocation = true)
    })
    public void invalidate(AllKindQuiz type, Object id) { }
}
