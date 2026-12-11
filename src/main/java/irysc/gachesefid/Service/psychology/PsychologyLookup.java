package irysc.gachesefid.Service.psychology;

import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Main.GachesefidApplication.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PsychologyLookup {

    @Cacheable(cacheNames = PsychologyCache.EXAMS, key = "#code", sync = true)
    public Document findExamByCode(String code) {
        Document exam = psychologyExamRepository.findByCode(code);
        if (exam == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "آزمون پیدا نشد");
        return exam;
    }

    @Cacheable(cacheNames = PsychologyCache.SETTINGS, key = "#code", sync = true)
    public Document setting(String code) {
        Document settings = psychologySettingsRepository.find(eq("exam_code", code)).first();
        return settings == null
            ? new Document("_id", new ObjectId())
                  .append("exam_code", code)
                  .append("slug", code)
                  .append("visibility", true)
                  .append("price", 0)
                  .append("faq", new ArrayList<Document>())
            : settings;
    }

    @Cacheable(
        cacheNames = PsychologyCache.ATTEMPT_IMAGES,
        key = "#user.toHexString() + ':' + #id.toHexString()",
        sync = true
    )
    public Map<String, String> attemptQuestionImages(ObjectId id, ObjectId user) {
        Document attempt = psychologyAttemptRepository
            .find(and(eq("_id", id), eq("user_id", user)))
            .projection(
                new Document("status", 1).append("snapshot.questions.id", 1).append("snapshot.questions.image", 1)
            )
            .first();
        if (attempt == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "آزمون پیدا نشد");
        if (!"active".equals(attempt.getString("status"))) throw new ResponseStatusException(
            HttpStatus.FORBIDDEN,
            "شرکت در آزمون فعال نیست"
        );
        Map<String, String> images = new HashMap<>();
        for (Document question : attempt.get("snapshot", Document.class).getList("questions", Document.class)) {
            if (question.getString("image") != null) images.put(question.getString("id"), question.getString("image"));
        }
        return Map.copyOf(images);
    }

    @CacheEvict(cacheNames = { PsychologyCache.SETTINGS, PsychologyCache.EXAMS }, key = "#code")
    public void invalidate(String code) {}
}
