package irysc.gachesefid.Service.psychology;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class PsychologyCache {

    public static final String SETTINGS = "psychology-settings";
    public static final String EXAMS = "psychology-exams";
    public static final String LIST = "psychology-public-list";
    public static final String DETAILS = "psychology-public-details";
    public static final String MEDIA = "psychology-media";
    public static final String QUESTIONS = "psychology-question-images";
    public static final String ATTEMPT_IMAGES = "psychology-attempt-images";

    @Scheduled(fixedDelay = 3000000)
    @CacheEvict(cacheNames = ATTEMPT_IMAGES, allEntries = true)
    public void evictAttemptImages() {}

    @Scheduled(fixedDelay = 36000000)
    @CacheEvict(cacheNames = { LIST, DETAILS, SETTINGS, EXAMS }, allEntries = true)
    public void evictPublicExams() {}
}
