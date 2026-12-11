package irysc.gachesefid.DB;

import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import irysc.gachesefid.Service.Quiz.ExamCacheConfiguration;
import irysc.gachesefid.Service.Quiz.ExamReadCache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

public final class ExamCacheFixture {
    private static final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(
            ConfigurationForTest.class, ExamCacheConfiguration.class, ExamReadCache.class);

    private ExamCacheFixture() { }
    public static ExamReadCache cache() { return context.getBean(ExamReadCache.class); }

    public static ConcurrentMapCache metadataCache() {
        return (ConcurrentMapCache) ReflectionTestUtils.getField(context.getBean("examCaches"), "metadata");
    }

    @Configuration
    @EnableCaching
    public static class ConfigurationForTest {
        @Bean public CacheManager cacheManager() { return new ConcurrentMapCacheManager(); }
    }
}
