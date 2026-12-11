package irysc.gachesefid.Service.psychology;

import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.JUST_ID;
import static irysc.gachesefid.Utility.StaticValues.STATICS_SERVER;

import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.UpdateOptions;
import irysc.gachesefid.DB.UserRepository;
import irysc.gachesefid.Dto.psychology.PsychologySettingsRequest;
import irysc.gachesefid.Dto.psychology.PsychologySettingsRequest.FaqEntry;
import irysc.gachesefid.Service.psychology.validation.PsychologyExamValidators;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class PsychologyService {

    private final PsychologyMedia mediaCache;
    private final PsychologyLookup lookup;
    private final PsychologyInterpretation interpretation;

    public JSONObject detail(String code) {
        return examJson(findExamByCode(code));
    }

    public JSONObject preview(String id, JSONObject request) {
        Document doc = findExamByCode(id);
        return validate(new JSONObject(doc.toJson()), request);
    }

    public JSONObject validate(JSONObject exam, JSONObject request) {
        JSONObject answers = request.optJSONObject("answers");
        JSONArray questions = exam.getJSONArray("questions");
        if (answers == null || answers.length() != questions.length()) throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST,
            "به همه سؤال‌ها پاسخ دهید"
        );
        int[] validatedAnswers = new int[questions.length()];
        for (int i = 0; i < validatedAnswers.length; i++) {
            JSONObject q = questions.getJSONObject(i);
            Object raw = answers.opt(q.getString("id"));
            if (
                !(raw instanceof Number) || ((Number) raw).doubleValue() != ((Number) raw).intValue()
            ) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "پاسخ نامعتبر است");
            validatedAnswers[i] = ((Number) raw).intValue();
            boolean valid = false;
            JSONArray choices = q.getJSONArray("choices");
            for (int j = 0; j < choices.length(); j++) if (
                choices.getJSONObject(j).getInt("value") == validatedAnswers[i]
            ) valid = true;
            if (!valid) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "گزینه نامعتبر است");
        }
        return PsychologyExamValidators.resolve(exam).interpret(
            exam, PsychologyExamValidators.resolve(exam).validate(exam, validatedAnswers, assessmentAge(exam, request)), interpretation
        );
    }

    Integer assessmentAge(JSONObject exam, JSONObject request) {
        JSONObject range = exam.optJSONObject("ageRange");
        if (range == null) return null;
        Object raw = request.opt("age");
        if (
            !(raw instanceof Number) ||
            ((Number) raw).doubleValue() != ((Number) raw).intValue() ||
            ((Number) raw).intValue() < range.getInt("min") ||
            ((Number) raw).intValue() > range.getInt("max")
        ) {
            throw error(
                HttpStatus.BAD_REQUEST,
                "سن شرکت‌کننده باید بین " + range.getInt("min") + " و " + range.getInt("max") + " سال باشد"
            );
        }
        return ((Number) raw).intValue();
    }

    public byte[] questionImage(Document exam, String questionId) {
        for (Document question : exam.getList("questions", Document.class)) {
            if (questionId.equals(question.getString("id"))) {
                return mediaCache.questionImage(
                        question.getString("image")
                );
            }
        }
        throw error(HttpStatus.NOT_FOUND, "تصویر سؤال پیدا نشد");
    }

    public ResponseEntity<byte[]> ownedQuestionImage(ObjectId id, ObjectId user, String questionId) {
        String path = lookup.attemptQuestionImages(id, user).get(questionId);
        if (path == null) throw error(HttpStatus.NOT_FOUND, "تصویر سؤال پیدا نشد");
        return questionImageResponse(mediaCache.questionImage(path));
    }

    public ResponseEntity<byte[]> adminQuestionImage(String id, String questionId) {
        return questionImageResponse(questionImage(findExamByCode(id), questionId));
    }

    private ResponseEntity<byte[]> questionImageResponse(byte[] image) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .contentType(MediaType.IMAGE_PNG)
            .body(image);
    }

    public ResponseEntity<byte[]> publicMedia(String id, String kind) {
        findExamByCode(id);
        if (!setting(id).getBoolean("visibility", true)) return ResponseEntity.notFound().build();
        return mediaCache.media(id, kind);
    }

    @Caching(
        evict = {
            @CacheEvict(cacheNames = PsychologyCache.LIST, allEntries = true),
            @CacheEvict(cacheNames = PsychologyCache.DETAILS, allEntries = true),
            @CacheEvict(cacheNames = PsychologyCache.MEDIA, key = "#id + ':' + #kind"),
        }
    )
    public String uploadMedia(String id, String kind, MultipartFile file) {
        findExamByCode(id);
        if (
            (!"cover".equals(kind) && !"banner".equals(kind)) || file.isEmpty() || file.getSize() > 3 * 1024 * 1024
        ) throw error(HttpStatus.BAD_REQUEST, "فایل نامعتبر است");
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(file.getBytes()));
            if (image == null || image.getWidth() > 8000 || image.getHeight() > 8000) throw error(
                HttpStatus.BAD_REQUEST,
                "تصویر نامعتبر است"
            );
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            ImageIO.write(image, "png", output);
            if (output.size() > 8 * 1024 * 1024) throw error(HttpStatus.BAD_REQUEST, "حجم تصویر بیش از حد مجاز است");
            String key = id + ":" + kind;
            psychologyMediaRepository.updateOne(
                and(eq("exam_code", id), eq("kind", kind)),
                new Document("$set", new Document("bytes", new Binary(output.toByteArray()))).append(
                    "$setOnInsert",
                    new Document("_id", new ObjectId()).append("exam_code", id).append("kind", kind)
                ),
                new UpdateOptions().upsert(true)
            );
            updateMediaFlag(id, kind, true);
            return key;
        } catch (IOException e) {
            throw error(HttpStatus.BAD_REQUEST, "تصویر نامعتبر است");
        }
    }

    @Caching(
        evict = {
            @CacheEvict(cacheNames = PsychologyCache.LIST, allEntries = true),
            @CacheEvict(cacheNames = PsychologyCache.DETAILS, allEntries = true),
            @CacheEvict(cacheNames = PsychologyCache.MEDIA, key = "#id + ':' + #kind"),
        }
    )
    public boolean removeMedia(String id, String kind) {
        findExamByCode(id);
        if (!"cover".equals(kind) && !"banner".equals(kind)) throw error(
            HttpStatus.BAD_REQUEST,
            "نوع تصویر نامعتبر است"
        );
        psychologyMediaRepository.deleteOne(and(eq("exam_code", id), eq("kind", kind)));
        updateMediaFlag(id, kind, false);
        return true;
    }

    private void updateMediaFlag(String id, String kind, boolean present) {
        Document defaults = new Document(setting(id));
        defaults.remove(kind + "Uploaded");
        defaults.remove("mediaVersion");
        defaults.remove("updated_at");
        Document fields = new Document("mediaVersion", System.currentTimeMillis()).append(
            "updated_at",
            System.currentTimeMillis()
        );
        Document update = new Document("$set", fields).append("$setOnInsert", defaults);
        if (present) fields.append(kind + "Uploaded", true);
        else update.append("$unset", new Document(kind + "Uploaded", ""));
        psychologySettingsRepository.updateOne(eq("exam_code", id), update, new UpdateOptions().upsert(true));
        lookup.invalidate(id);
    }

    public JSONObject report(ObjectId id) {
        Document attempt = psychologyAttemptRepository.findById(id);
        if (attempt == null) throw error(HttpStatus.NOT_FOUND, "آزمون پیدا نشد");
        return attemptView(attempt);
    }

    public JSONObject attempt(ObjectId key, ObjectId user) {
        return attemptView(owned(key, user));
    }

    public JSONObject result(ObjectId key, ObjectId user) {
        return resultView(owned(key, user));
    }

    public Document examForReference(ObjectId ref) {
        return psychologyExamRepository.findById(ref);
    }

    public boolean eligible(String code, ObjectId user) {
        return (
            psychologyAttemptRepository.countDocuments(
                and(eq("exam_code", code), eq("user_id", user), in("status", "active", "complete"))
            ) > 0
        );
    }

    public JSONObject rateSummary(String code) {
        long count = 0,
            total = 0;
        for (Document rate : psychologyRatingRepository.find(eq("exam_code", code))) {
            count++;
            total += rate.getInteger("rate");
        }

        return new JSONObject()
            .put("rateCount", count)
            .put("rate", count == 0 ? 0 : Math.round((total * 100.0) / count) / 100.0);
    }

    @CacheEvict(cacheNames = { PsychologyCache.LIST, PsychologyCache.DETAILS }, allEntries = true)
    public JSONObject rate(String id, ObjectId user, int value) {
        findExamByCode(id);
        if (!eligible(id, user)) {
            throw error(HttpStatus.FORBIDDEN, "برای امتیازدهی ابتدا در آزمون شرکت کنید");
        }

        psychologyRatingRepository.updateOne(
            and(eq("exam_code", id), eq("user_id", user)),
            new Document("$set", new Document("rate", value).append("updated_at", System.currentTimeMillis())).append(
                "$setOnInsert",
                new Document("_id", new ObjectId()).append("exam_code", id).append("user_id", user)
            ),
            new UpdateOptions().upsert(true)
        );
        return rateSummary(id);
    }

    public JSONObject mine(String code, ObjectId user) {
        findExamByCode(code);
        JSONObject out = rateSummary(code).put("canReview", eligible(code, user));
        Document rate = psychologyRatingRepository.find(and(eq("exam_code", code), eq("user_id", user))).first();
        return out.put("myRate", rate == null ? 0 : rate.getInteger("rate"));
    }

    public long participantCount(String code) {
        return psychologyAttemptRepository.countDocuments(
            and(eq("exam_code", code), in("status", "active", "complete"))
        );
    }

    public JSONArray recentParticipants(String code) {
        JSONArray rows = new JSONArray();
        for (Document attempt : psychologyAttemptRepository.aggregate(
            List.of(
                new Document(
                    "$match",
                    new Document("exam_code", code).append("status", new Document("$in", List.of("active", "complete")))
                ),
                new Document("$sort", new Document("created_at", -1).append("_id", -1)),
                new Document(
                    "$lookup",
                    new Document("from", "user")
                        .append("localField", "user_id")
                        .append("foreignField", "_id")
                        .append("as", "participant")
                ),
                new Document("$unwind", "$participant"),
                new Document("$limit", 4),
                new Document(
                    "$project",
                    new Document("participant._id", 1)
                        .append("participant.first_name", 1)
                        .append("participant.last_name", 1)
                        .append("participant.pic", 1)
                )
            )
        )) {
            Document user = attempt.get("participant", Document.class);
            rows.put(
                new JSONObject()
                    .put("id", user.getObjectId("_id").toHexString())
                    .put("name", user.getOrDefault("first_name", "") + " " + user.getOrDefault("last_name", ""))
                    .put("pic", STATICS_SERVER + UserRepository.FOLDER + "/" + user.getOrDefault("pic", ""))
            );
        }
        return rows;
    }

    ResponseStatusException error(HttpStatus status, String text) {
        return new ResponseStatusException(status, text);
    }

    public Document findExamByCode(String code) {
        return lookup.findExamByCode(code);
    }

    public Document setting(String code) {
        return lookup.setting(code);
    }

    private JSONObject examJson(Document definition) {
        Document exposed = new Document();
        for (String key : List.of(
            "code",
            "title",
            "source",
            "version",
            "questionCount",
            "questions",
            "issues",
            "ageRange"
        )) {
            if (definition.containsKey(key)) exposed.put(key, definition.get(key));
        }
        return new JSONObject(exposed.toJson()).put("id", definition.getString("code"));
    }

    public JSONObject metadata(String code, boolean admin) {
        Document d = findExamByCode(code),
            s = setting(code);
        JSONObject out = examJson(d);
        out.remove("questions");
        for (String k : s.keySet()) {
            if (k.equals("_id")) continue;

            out.put(k, s.get(k) instanceof List ? new JSONArray((List<?>) s.get(k)) : s.get(k));
        }
        out.put("slug", s.getString("slug")).put("price", s.getInteger("price", 0));

        JSONObject rating = rateSummary(code);
        out.put("rate", rating.get("rate")).put("rateCount", rating.get("rateCount"));
        if (admin) out.put("participantCount", participantCount(code));

        out.put("visibility", s.getBoolean("visibility", true));
        if (!admin) out.remove("issues");
        JSONArray faq = new JSONArray();
        for (Document item : s.getList("faq", Document.class, Collections.emptyList())) {
            faq.put(
                new JSONObject()
                    .put("question", item.getString("question"))
                    .put("answer", item.getString("answer"))
                    .put("priority", item.getInteger("priority", faq.length()))
            );
        }
        out.put("faq", faq);
        return out;
    }

    @Cacheable(cacheNames = PsychologyCache.LIST, key = "'public'", condition = "!#admin", sync = true)
    public JSONArray list(boolean admin) {
        JSONArray out = new JSONArray();
        for (Document d : psychologyExamRepository.find().sort(new Document("title", 1))) {
            String code = d.getString("code");
            if (admin || setting(code).getBoolean("visibility", true)) out.put(metadata(code, admin));
        }
        return out;
    }

    @Cacheable(cacheNames = PsychologyCache.DETAILS, key = "#slug", sync = true)
    public JSONObject publicExam(String slug) {
        Document s = psychologySettingsRepository.find(or(eq("slug", slug), eq("aliases", slug))).first();
        String id = s == null ? slug : s.getString("exam_code");
        JSONObject e = metadata(id, false);
        e.put("_id", findExamByCode(id).getObjectId("_id").toHexString());
        if (!e.getBoolean("visibility")) throw error(HttpStatus.NOT_FOUND, "آزمون پیدا نشد");
        e.put("lastParticipants", recentParticipants(id)).put("participantCount", participantCount(id));
        if (!e.getString("slug").equals(slug)) {
            e.put("redirect", e.getString("slug"));
        }
        return e;
    }

    @CacheEvict(cacheNames = { PsychologyCache.LIST, PsychologyCache.DETAILS }, allEntries = true)
    public JSONObject save(String id, PsychologySettingsRequest input) {
        findExamByCode(id);
        Document old = setting(id);
        Document next = new Document(old);
        Document text = new Document("slug", input.getSlug())
            .append("digest", input.getDigest())
            .append("introduction", input.getIntroduction())
            .append("seoTitle", input.getSeoTitle())
            .append("metaDescription", input.getMetaDescription())
            .append("coverAlt", input.getCoverAlt())
            .append("bannerAlt", input.getBannerAlt());
        text.forEach((key, value) -> {
            if (value != null) next.put(key, ((String) value).trim());
        });
        if (input.getPrice() != null) next.put("price", input.getPrice());
        if (input.getVisibility() != null) next.put("visibility", input.getVisibility());
        String slug = next.getString("slug");
        if (slug == null || !slug.matches("[\\p{L}\\p{N}_-]{1,120}")) throw error(
            HttpStatus.BAD_REQUEST,
            "نشانی نامعتبر است"
        );
        Document duplicate = psychologySettingsRepository
            .find(and(or(eq("slug", slug), eq("aliases", slug)), ne("_id", old.getObjectId("_id"))))
            .first();
        if (!slug.equals(id) && psychologyExamRepository.countDocuments(eq("code", slug)) > 0) throw error(
            HttpStatus.CONFLICT,
            "نشانی برای آزمون دیگری رزرو شده است"
        );
        if (duplicate != null) throw error(HttpStatus.CONFLICT, "نشانی تکراری است");
        if (!slug.equals(old.getString("slug"))) {
            List<String> aliases = new ArrayList<>((List<String>) old.getOrDefault("aliases", new ArrayList<String>()));
            aliases.add(old.getString("slug"));
            next.put("aliases", aliases);
        }
        if (input.getFaq() != null) {
            List<Document> faq = new ArrayList<>();
            for (FaqEntry entry : input.getFaq()) {
                faq.add(
                    new Document("question", entry.getQuestion())
                        .append("answer", entry.getAnswer())
                        .append("priority", entry.getPriority() == null ? faq.size() : entry.getPriority())
                );
            }
            faq.sort(Comparator.comparingInt(q -> q.getInteger("priority")));
            next.put("faq", faq);
        }
        List<Document> faqItems = new ArrayList<>();
        for (Document item : next.getList("faq", Document.class, Collections.emptyList())) {
            Document faqItem = new Document(item);
            faqItem.remove("visibility");
            faqItems.add(faqItem);
        }
        next.put("faq", faqItems);
        if (next.containsKey("introduction")) next.put(
            "introduction",
            Jsoup.clean(next.getString("introduction"), Safelist.relaxed())
        );
        next.put("updated_at", System.currentTimeMillis());
        psychologySettingsRepository.createIndex(Indexes.ascending("slug"), new IndexOptions().unique(true));
        psychologySettingsRepository.replaceOne(
            eq("_id", old.getObjectId("_id")),
            next,
            new ReplaceOptions().upsert(true)
        );
        lookup.invalidate(id);
        return metadata(id, true);
    }

    public Document owned(ObjectId id, ObjectId user) {
        Document d = psychologyAttemptRepository.find(and(eq("_id", id), eq("user_id", user))).first();
        if (d == null) throw error(HttpStatus.NOT_FOUND, "آزمون پیدا نشد");
        return d;
    }

    public JSONObject attemptView(Document d) {
        if ("complete".equals(d.getString("status"))) return resultView(d);

        JSONObject out = new JSONObject()
            .put("id", d.getObjectId("_id").toString())
            .put("examId", d.getString("exam_code"))
            .put("status", d.getString("status"))
            .put("answers", new JSONObject(((Document) d.getOrDefault("answers", new Document())).toJson()));

        if (d.containsKey("age")) out.put("age", d.getInteger("age"));
        if (d.containsKey("result")) out.put("result", renderStored(d));
        if (!d.getString("status").equals("pending")) {
            out.put("exam", examJson(d.get("snapshot", Document.class)));
        }
        return out;
    }

    private JSONObject renderStored(Document attempt) {
        JSONObject exam = new JSONObject(attempt.get("snapshot", Document.class).toJson());
        if (attempt.containsKey("age")) exam.put("age", attempt.get("age"));
        return PsychologyExamValidators.resolve(exam).interpret(
            exam, new JSONObject(attempt.get("result", Document.class).toJson()), interpretation
        );
    }

    public JSONObject resultView(Document attempt) {
        if (!"complete".equalsIgnoreCase(attempt.getString("status")) || !attempt.containsKey("result")) {
            throw error(HttpStatus.CONFLICT, "نتیجه این آزمون هنوز آماده نیست");
        }

        Document snapshot = attempt.get("snapshot", Document.class);
        String examCode = attempt.getString("exam_code");

        JSONObject rating = rateSummary(examCode);
        JSONObject exam = new JSONObject()
            .put("id", examCode)
            .put("code", examCode)
            .put("title", snapshot.getString("title"))
            .put("questionCount", snapshot.getOrDefault("questionCount", 0))
            .put("version", snapshot.getOrDefault("version", 1))
            .put("rate", rating.get("rate"))
            .put("rateCount", rating.get("rateCount"))
            .put("lastParticipants", recentParticipants(examCode))
            .put("participantCount", participantCount(examCode));

        return new JSONObject()
            .put("id", attempt.getObjectId("_id").toHexString())
            .put("examId", examCode)
            .put("status", "complete")
            .put("exam", exam)
            .put("completedAt", attempt.get("completed_at"))
            .put("result", renderStored(attempt));
    }

    public JSONArray mine(ObjectId user) {
        JSONArray rows = new JSONArray();
        for (Document attempt : psychologyAttemptRepository
            .find(eq("user_id", user))
            .projection(new Document("exam_code", 1).append("status", 1))
            .sort(new Document("created_at", -1))) {
            rows.put(
                new JSONObject()
                    .put("id", attempt.getObjectId("_id").toHexString())
                    .put("examId", attempt.getString("exam_code"))
                    .put("status", attempt.getString("status"))
            );
        }
        return rows;
    }

    public JSONArray completedResults(ObjectId user) {
        JSONArray rows = new JSONArray();
        for (Document d : psychologyAttemptRepository
            .find(and(eq("user_id", user), eq("status", "complete")))
            .projection(new Document("exam_code", 1).append("snapshot.title", 1).append("completed_at", 1))
            .sort(new Document("completed_at", -1).append("_id", -1))) {
            rows.put(
                new JSONObject()
                    .put("id", d.getObjectId("_id").toHexString())
                    .put("examId", d.getString("exam_code"))
                    .put("title", d.get("snapshot", Document.class).getString("title"))
                    .put("completedAt", d.get("completed_at"))
            );
        }
        return rows;
    }

    @CacheEvict(
        cacheNames = PsychologyCache.ATTEMPT_IMAGES,
        key = "#user.toHexString() + ':' + #key.toHexString()",
        condition = "#finish"
    )
    public JSONObject saveAnswers(ObjectId key, ObjectId user, JSONObject answers, boolean finish) {
        Document d = owned(key, user);
        if (d.getString("status").equals("complete")) return resultView(d);
        if (!d.getString("status").equals("active")) throw error(HttpStatus.CONFLICT, "پرداخت تکمیل نشده است");
        Document snapshot = d.get("snapshot", Document.class);
        JSONObject merged = new JSONObject(d.get("answers", Document.class).toJson());
        Iterator<String> keys = answers.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            boolean valid = false;
            for (Document q : (List<Document>) snapshot.get("questions"))
                if (q.getString("id").equals(k)) for (Document c : (List<Document>) q.get("choices")) {
                    Object raw = answers.get(k);
                    if (raw instanceof Number && ((Number) raw).doubleValue() == c.getInteger("value")) valid = true;
                }
            if (!valid) throw error(HttpStatus.BAD_REQUEST, "پاسخ نامعتبر است");
            merged.put(k, answers.get(k));
        }
        Document update = new Document("answers", Document.parse(merged.toString())).append(
            "updated_at",
            System.currentTimeMillis()
        );
        if (finish) {
            JSONObject result = validate(
                new JSONObject(snapshot.toJson()),
                new JSONObject().put("answers", merged).put("age", d.get("age"))
            );
            update
                .append("status", "complete")
                .append("result", Document.parse(interpretation.facts(result).put("scoringVersion", 1).toString()))
                .append("completed_at", System.currentTimeMillis());
        }
        if (
            psychologyAttemptRepository
                .updateOne(
                    and(eq("_id", key), eq("status", "active"), eq("updated_at", d.get("updated_at"))),
                    new Document("$set", update)
                )
                .getMatchedCount() == 0
        ) throw error(HttpStatus.CONFLICT, "پاسخ‌ها در صفحه دیگری تغییر کردند؛ صفحه را تازه کنید");
        Document current = owned(key, user);
        return "complete".equals(current.getString("status")) ? resultView(current) : attemptView(current);
    }

    public JSONObject reports(String exam, String status, String query, int page, Long from, Long to) {
        List<Bson> fs = new ArrayList<>();
        findExamByCode(exam);
        fs.add(eq("exam_code", exam));
        if (from != null) fs.add(gte("created_at", from));
        if (to != null) fs.add(lte("created_at", to));
        if (status != null && !status.isEmpty()) fs.add(eq("status", status));
        if (query != null && !query.trim().isEmpty()) {
            if (ObjectId.isValid(query)) fs.add(eq("user_id", new ObjectId(query)));
            else {
                List<Bson> names = new ArrayList<>();
                for (String word : query.trim().split("\\s+"))
                    names.add(
                        or(regex("first_name", Pattern.quote(word), "i"), regex("last_name", Pattern.quote(word), "i"))
                    );
                List<ObjectId> ids = new ArrayList<>();
                for (Document user : userRepository.find(and(names), JUST_ID))
                    ids.add(user.getObjectId("_id"));
                fs.add(in("user_id", ids));
            }
        }
        Bson f = and(fs);
        JSONArray rows = new JSONArray();
        for (Document d : psychologyAttemptRepository
            .find(f)
            .sort(new Document("created_at", -1))
            .skip(Math.max(0, page) * 25)
            .limit(25)) {
            Document user = userRepository.findById(d.getObjectId("user_id"));
            Object created = d.get("created_at"),
                finished = d.get("completed_at");
            Object createdAt = created instanceof Number ? ((Number) created).longValue() : JSONObject.NULL;
            Object completedAt = finished instanceof Number ? ((Number) finished).longValue() : JSONObject.NULL;
            JSONObject row = new JSONObject()
                .put("id", d.getObjectId("_id").toHexString())
                .put(
                    "name",
                    user == null ? "" : user.getOrDefault("first_name", "") + " " + user.getOrDefault("last_name", "")
                )
                .put("status", d.getString("status"))
                .put("paymentStatus", d.getOrDefault("payment_status", "pending"))
                .put("paid", d.getOrDefault("paid", 0))
                .put("createdAt", createdAt)
                .put("completedAt", completedAt)
                .put("finishAt", completedAt)
                .put("created_at", createdAt)
                .put("completed_at", completedAt);
            if (d.containsKey("result")) row.put("result", renderStored(d));
            rows.put(row);
        }
        return new JSONObject().put("rows", rows).put("total", psychologyAttemptRepository.countDocuments(f));
    }
}
