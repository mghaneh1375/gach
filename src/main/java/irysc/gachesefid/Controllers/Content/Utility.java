package irysc.gachesefid.Controllers.Content;

import com.mongodb.BasicDBObject;
import irysc.gachesefid.Controllers.Quiz.QuizAbstract;
import irysc.gachesefid.DB.ContentRepository;
import irysc.gachesefid.DB.PackageLevelRepository;
import irysc.gachesefid.DB.UserRepository;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Models.OffCodeTypes;
import org.bson.Document;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static irysc.gachesefid.Controllers.Certification.AdminCertification.addUserToContentCert;
import static irysc.gachesefid.Controllers.Quiz.AdminReportController.buildContentQuizTaraz;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.*;

public class Utility {

    static class SessionExamProgress {
        String status = "not_started";
        Double score;
        int minMark = 50;
        boolean locked;
        ObjectId blockingSessionId;
        String blockingSessionTitle;

        boolean isPassed() {
            return "passed".equals(status);
        }
    }

    static Double calculateContentQuizScore(ObjectId quizId, ObjectId userId) {
        Document quiz = contentQuizRepository.findById(quizId);
        if (quiz == null)
            return null;

        Document student = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                quiz.getList("students", Document.class), "_id", userId
        );

        if (student == null || student.get("finish_at") == null)
            return null;

        try {
            if (!student.containsKey("lessons") || !student.containsKey("subjects")) {
                student.put("last_build", System.currentTimeMillis());
                buildContentQuizTaraz(quiz, student);
                quiz = contentQuizRepository.findById(quizId);
                student = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                        quiz.getList("students", Document.class), "_id", userId
                );
            }

            if (student == null || !student.containsKey("lessons"))
                return null;

            if (student.get("score") instanceof Number)
                return ((Number) student.get("score")).doubleValue();

            int totalCorrect = 0;
            int totalIncorrect = 0;
            int totalWhites = 0;

            for (Document lesson : student.getList("lessons", Document.class)) {
                Object[] stats = QuizAbstract.decodeCustomQuiz(
                        lesson.get("stat", Binary.class).getData()
                );
                totalWhites += (int) stats[0];
                totalCorrect += (int) stats[1];
                totalIncorrect += (int) stats[2];
            }

            int total = totalCorrect + totalIncorrect + totalWhites;
            double score = 0;
            if (total > 0) {
                if ((boolean) quiz.getOrDefault("minus_mark", true))
                    score = ((totalCorrect * 3.0 - totalIncorrect) * 100.0) / (3.0 * total);
                else
                    score = totalCorrect * 100.0 / total;
            }

            student.put("score", score);
            contentQuizRepository.replaceOne(quizId, quiz);
            return score;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static SessionExamProgress getSingleSessionExamProgress(Document session, ObjectId userId) {
        SessionExamProgress progress = new SessionExamProgress();
        Object minMark = session.getOrDefault("min_mark", 50);
        if (minMark instanceof Number)
            progress.minMark = ((Number) minMark).intValue();

        if (!session.containsKey("exam_id") || userId == null)
            return progress;

        Document quiz = contentQuizRepository.findById(session.getObjectId("exam_id"));
        if (quiz == null)
            return progress;

        Document student = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                quiz.getList("students", Document.class), "_id", userId
        );

        if (student == null)
            return progress;

        if (student.get("finish_at") == null) {
            long expireAt = student.get("expire_at") instanceof Number
                    ? ((Number) student.get("expire_at")).longValue() : 0;
            progress.status = expireAt >= System.currentTimeMillis()
                    ? "in_progress" : "failed";
            return progress;
        }

        progress.score = calculateContentQuizScore(
                session.getObjectId("exam_id"), userId
        );
        progress.status = progress.score != null && progress.score >= progress.minMark
                ? "passed" : "failed";
        return progress;
    }

    static Map<ObjectId, SessionExamProgress> getSessionExamProgress(
            Document content, ObjectId userId
    ) {
        List<Document> sessions = new ArrayList<>(
                content.getList("sessions", Document.class)
        );
        sessions.sort(Comparator.comparingInt(
                session -> ((Number) session.getOrDefault("priority", 0)).intValue()
        ));

        Map<ObjectId, SessionExamProgress> result = new LinkedHashMap<>();
        Document blocker = null;

        for (Document session : sessions) {
            SessionExamProgress progress = getSingleSessionExamProgress(session, userId);
            if (blocker != null) {
                progress.locked = true;
                progress.blockingSessionId = blocker.getObjectId("_id");
                progress.blockingSessionTitle = blocker.get("title").toString();
            }
            result.put(session.getObjectId("_id"), progress);

            boolean visible = (boolean) session.getOrDefault("visibility", true);
            if (blocker == null && visible && session.containsKey("exam_id") && !progress.isPassed())
                blocker = session;
        }

        return result;
    }

    static SessionExamProgress getSessionExamProgress(
            Document content, ObjectId sessionId, ObjectId userId
    ) {
        return getSessionExamProgress(content, userId).get(sessionId);
    }

    static SessionExamProgress getFinalExamProgress(Document content, ObjectId userId) {
        Map<ObjectId, SessionExamProgress> allProgress = getSessionExamProgress(content, userId);
        List<Document> sessions = new ArrayList<>(content.getList("sessions", Document.class));
        sessions.sort(Comparator.comparingInt(
                session -> ((Number) session.getOrDefault("priority", 0)).intValue()
        ));

        for (Document session : sessions) {
            boolean visible = (boolean) session.getOrDefault("visibility", true);
            SessionExamProgress progress = allProgress.get(session.getObjectId("_id"));
            if (visible && session.containsKey("exam_id") && progress != null && !progress.isPassed()) {
                SessionExamProgress finalProgress = new SessionExamProgress();
                finalProgress.locked = true;
                finalProgress.blockingSessionId = session.getObjectId("_id");
                finalProgress.blockingSessionTitle = session.get("title").toString();
                return finalProgress;
            }
        }

        return new SessionExamProgress();
    }

    private static void addSessionExamProgress(
            JSONObject jsonObject, SessionExamProgress progress
    ) {
        if (progress == null)
            return;

        jsonObject.put("examStatus", progress.status)
                .put("minMark", progress.minMark)
                .put("isLocked", progress.locked);

        if (progress.score != null)
            jsonObject.put("examScore", progress.score);

        if (progress.blockingSessionId != null)
            jsonObject.put("blockingSessionId", progress.blockingSessionId.toString())
                    .put("blockingSessionTitle", progress.blockingSessionTitle);
    }

    static Document returnIfNoRegistry(ObjectId id) throws InvalidFieldsException {

        Document doc = contentRepository.findById(id);
        if (doc == null)
            throw new InvalidFieldsException("id is not valid");

        if (!doc.getList("users", Document.class).isEmpty())
            throw new InvalidFieldsException("بسته موردنظر خریده شده است و این امکان وجود ندارد.");

        return doc;

    }

    static JSONObject convertFAQDigest(Document item, boolean isAdmin) {
        JSONObject jsonObject = new JSONObject()
                .put("question", item.get("question"))
                .put("priority", item.get("priority"))
                .put("answer", item.get("answer"));

        if (isAdmin) {
            jsonObject.put("id", item.getObjectId("_id").toString())
                    .put("visibility", item.get("visibility"));
        }

        return jsonObject;
    }

    public static JSONObject convertDigest(Document doc, boolean isAdmin) {

        JSONObject jsonObject = new JSONObject()
                .put("price", doc.get("price"))
                .put("title", doc.get("title"))
                .put("slug", doc.get("slug"))
                .put("priority", doc.get("priority"))
                .put("rate", doc.getOrDefault("rate", 5))
                .put("tags", doc.get("tags"))
                .put("id", doc.getObjectId("_id").toString())
                .put("level", doc.containsKey("level") ? doc.get("level", Document.class).getString("title") : "")
                .put("teacher", doc.getString("teacher").split("__"))
                .put("hasCert", doc.containsKey("cert_id"))
                .put("hasFinalExam", doc.containsKey("final_exam_id"))
                .put("certDuration", doc.getOrDefault("cert_duration", ""))
                .put("duration", doc.getInteger("duration"))
                .put("sessionsCount", doc.getInteger("sessions_count"));

        if (!isAdmin && doc.containsKey("img"))
            jsonObject.put("img", STATICS_SERVER + ContentRepository.FOLDER + "/" + doc.get("img"));

        if (doc.containsKey("off")) {
            long curr = System.currentTimeMillis();

            if (doc.getLong("off_start") <= curr && doc.getLong("off_expiration") >= curr) {
                int val = doc.getInteger("off");
                String type = doc.getString("off_type");

                int offAmount = type.equalsIgnoreCase(OffCodeTypes.PERCENT.getName()) ?
                        (doc.getInteger("price") * val) / 100 : val;

                jsonObject.put("off", val)
                        .put("offType", type)
                        .put("afterOff", doc.getInteger("price") - offAmount);
            }
        }

        if (isAdmin) {
            jsonObject.put("visibility", doc.getBoolean("visibility"))
                    .put("createdAt", irysc.gachesefid.Utility.Utility.getSolarDate(doc.getLong("created_at")))
                    .put("buyers", doc.getList("users", Document.class).size());
        }

        return jsonObject;
    }

    static JSONObject convert(
            Document doc, boolean isAdmin, boolean afterBuy,
            boolean includeFAQ, Document stdDoc, boolean isSessionsNeeded,
            Document user
    ) throws InvalidFieldsException {

        JSONObject jsonObject = new JSONObject()
                .put("price", doc.get("price"))
                .put("description", doc.getString("description"))
                .put("teacherBio", doc.getOrDefault("teacher_bio", ""))
                .put("title", doc.get("title"))
                .put("slug", doc.get("slug"))
                .put("rate", doc.getOrDefault("rate", 5))
                .put("tags", doc.getOrDefault("tags", new ArrayList<>()))
                .put("id", doc.getObjectId("_id").toString())
                .put("level", doc.containsKey("level") ? doc.get("level", Document.class).getString("title") : "")
                .put("icon", doc.containsKey("level") ? STATICS_SERVER + PackageLevelRepository.PACKAGE_LEVEL_FOLDER + "/" + doc.get("level", Document.class).getString("icon") : "")
                .put("teacher", doc.getString("teacher").split("__"))
                .put("hasFinalExam", doc.containsKey("final_exam_id"))
                .put("hasCert", doc.containsKey("cert_id"))
                .put("certDuration", doc.getOrDefault("cert_duration", ""))
                .put("duration", doc.getInteger("duration"))
                .put("preReq", doc.get("pre_req"))
                .put("sessionsCount", doc.getInteger("sessions_count"));

        List<Document> students = doc.getList("users", Document.class);

        if (students.size() > 10)
            jsonObject.put("buyers", students.size());

        JSONArray lastBuyers = new JSONArray();
        ArrayList<Document> buyers = userRepository.findByIds(
                students
                        .stream()
                        .sorted((o1, o2) -> o2.getLong("register_at").compareTo(o1.getLong("register_at")))
                        .limit(4)
                        .map(document -> document.getObjectId("_id"))
                        .collect(Collectors.toList()),
                false,
                new BasicDBObject("first_name", 1).append("last_name", 1).append("pic", 1)
        );

        if (buyers != null) {
            buyers.forEach(buyer ->
                    lastBuyers.put(new JSONObject()
                            .put("id", buyer.getObjectId("_id").toString())
                            .put("name", buyer.getString("first_name") + " " + buyer.getString("last_name"))
                            .put("pic", STATICS_SERVER + UserRepository.FOLDER + "/" + buyer.getString("pic"))
                    ));
        }

        jsonObject.put("lastBuyers", lastBuyers);

        if (includeFAQ) {
            List<JSONObject> faqJSON = new ArrayList<>();

            Document config = contentConfigRepository.findBySecKey("first");
            if (config != null) {
                config.getList("faq", Document.class)
                        .stream()
                        .filter(faq -> isAdmin || faq.getBoolean("visibility"))
                        .forEach(faq -> faqJSON.add(convertFAQDigest(faq, isAdmin)));
            }
            if(doc.containsKey("faq") && !doc.getList("faq", Document.class).isEmpty()) {
                doc.getList("faq", Document.class)
                        .stream()
                        .filter(faq -> isAdmin || faq.getBoolean("visibility"))
                        .forEach(faq -> faqJSON.add(convertFAQDigest(faq, isAdmin)));
            }

            faqJSON.sort(Comparator.comparing(o1 -> o1.getInt("priority")));
            jsonObject.put("faqs", faqJSON);
        }

        if (doc.containsKey("img"))
            jsonObject.put("img", STATICS_SERVER + ContentRepository.FOLDER + "/" + doc.get("img"));

        if ((!afterBuy || isAdmin) && doc.containsKey("off")) {
            long curr = System.currentTimeMillis();

            if (doc.getLong("off_start") <= curr && doc.getLong("off_expiration") >= curr) {
                int val = doc.getInteger("off");
                String type = doc.getString("off_type");

                int offAmount = type.equalsIgnoreCase(OffCodeTypes.PERCENT.getName()) ?
                        (doc.getInteger("price") * val) / 100 : val;

                jsonObject.put("off", val)
                        .put("offType", type)
                        .put("afterOff", doc.getInteger("price") - offAmount);
            }
        }

        if (afterBuy && stdDoc != null && stdDoc.containsKey("rate"))
            jsonObject.put("stdRate", stdDoc.get("rate"));

        if (afterBuy && doc.containsKey("final_exam_id") && stdDoc != null) {
            ObjectId quizId = doc.getObjectId("final_exam_id");
            long curr = System.currentTimeMillis();
            SessionExamProgress finalExamProgress = getFinalExamProgress(
                    doc, stdDoc.getObjectId("_id")
            );
            boolean finalExamLocked = finalExamProgress.locked && !stdDoc.containsKey("start_at");

            if (stdDoc.containsKey("start_at") &&
                    !stdDoc.containsKey("check_cert") &&
                    doc.containsKey("cert_id")
            ) {
                boolean needCheck = true;
                int diffDay = 0;

                if (doc.containsKey("cert_duration")) {

                    long registerAt = stdDoc.getLong("register_at");
                    diffDay = (int) Math.floor((curr - registerAt) * 1.0 / ONE_DAY_MIL_SEC);

                    if (diffDay > doc.getInteger("cert_duration")) {
                        stdDoc.put("check_cert", false);
                        contentRepository.replaceOne(doc.getObjectId("_id"), doc);
                        needCheck = false;
                    }
                }

                if (needCheck) {
                    double percent = -1;
                    if (doc.containsKey("final_exam_min_mark")) {
                        ObjectId userId = stdDoc.getObjectId("_id");
                        Double calculatedScore = calculateContentQuizScore(quizId, userId);
                        if (calculatedScore != null) {
                            percent = calculatedScore;
                            stdDoc.put("check_cert", percent >= doc.getInteger("final_exam_min_mark"));
                            contentRepository.replaceOne(doc.getObjectId("_id"), doc);
                        }
                    } else {
                        stdDoc.put("check_cert", true);
                        contentRepository.replaceOne(doc.getObjectId("_id"), doc);
                    }

                    if ((boolean) stdDoc.getOrDefault("check_cert", false)) {

                        JSONObject params = new JSONObject()
                                .put("std_name", user.getString("first_name") + " " + user.getString("last_name"))
                                .put("NID", user.getString("NID"))
                                .put("cert_title", doc.getString("title"))
                                .put("issue_at", irysc.gachesefid.Utility.Utility.getToday("/"))
                                .put("diff_day", diffDay + "");

                        if (percent != -1)
                            params.put("mark", String.format("%.2f", percent / 5));

                        addUserToContentCert(doc.getObjectId("cert_id"), params);
                    }
                }
            }

            jsonObject
                    .put("quizStatus", stdDoc.containsKey("start_at")
                            ? "result" : finalExamLocked ? "locked" : "start")
                    .put("finalExamLocked", finalExamLocked)
                    .put("finalExamId", quizId.toString())
            ;

            if (finalExamLocked)
                jsonObject.put("blockingSessionId", finalExamProgress.blockingSessionId.toString())
                        .put("blockingSessionTitle", finalExamProgress.blockingSessionTitle);

            if ((boolean) stdDoc.getOrDefault("check_cert", false))
                jsonObject.put("certStatus", "ready")
                        .put("certId", doc.getObjectId("cert_id").toString());

        }

        if (isAdmin) {
            jsonObject.put("visibility", doc.getBoolean("visibility"))
                    .put("priority", doc.getOrDefault("priority", 1))
                    .put("finalExamMinMark", doc.getOrDefault("final_exam_min_mark", -1))
                    .put("buyers", doc.getList("users", Document.class).size());

            if (doc.containsKey("off")) {
                jsonObject.put("off", doc.get("off"));
                jsonObject.put("offType", doc.get("off_type"));
                jsonObject.put("offExpiration", doc.get("off_expiration"));
                jsonObject.put("offStart", doc.get("off_start"));
            }

            if (doc.containsKey("cert_id"))
                jsonObject.put("certId", doc.getObjectId("cert_id").toString());

            if (doc.containsKey("final_exam_id"))
                jsonObject.put("finalExamId", doc.getObjectId("final_exam_id").toString());

            if (doc.containsKey("final_exam_min_mark"))
                jsonObject.put("finalExamMinMark", doc.get("final_exam_min_mark"));

        } else
            jsonObject.put("afterBuy", afterBuy);

        if (isSessionsNeeded) {
            List<Document> sessions = doc.getList("sessions", Document.class);
            JSONArray sessionsJSON = new JSONArray();
            ObjectId progressUserId = afterBuy && stdDoc != null
                    ? stdDoc.getObjectId("_id") : null;
            Map<ObjectId, SessionExamProgress> progressBySession = getSessionExamProgress(
                    doc, progressUserId
            );

            for (Document session : sessions) {
                if (!isAdmin && !afterBuy && !session.getBoolean("visibility")) continue;
                sessionsJSON.put(
                        sessionDigest(
                                session, false, afterBuy,
                                doc.getInteger("price") == 0, true, progressUserId,
                                isAdmin ? null : progressBySession.get(session.getObjectId("_id"))
                        )
                );
            }
            jsonObject.put("sessions", sessionsJSON);
        }

        List<Document> chapters = (List<Document>) doc.getOrDefault("chapters", new ArrayList<>());
        JSONArray chaptersJSON = new JSONArray();

        for (Document chapter : chapters)
            chaptersJSON.put(chapterDigest(chapter));

        jsonObject.put("chapters", chaptersJSON);

        Document config = contentConfigRepository.findBySecKey("first");
        if (config != null) {
            List<Document> advs = config.getList("advs", Document.class);

            List<Document> visible_advs = new ArrayList<>();
            for (Document itr : advs) {
                if (itr.getBoolean("visibility"))
                    visible_advs.add(itr);
            }

            if (visible_advs.size() > 0) {
                int idx = irysc.gachesefid.Utility.Utility.getRandIntForGift(visible_advs.size());
                jsonObject.put("adv", STATICS_SERVER + ContentRepository.FOLDER + "/" + visible_advs.get(idx).getString("file"));
            }
        }

        return jsonObject;
    }

    static JSONObject sessionDigest(
            Document doc, boolean isAdmin,
            boolean afterBuy, boolean isFree, boolean returnFree,
            ObjectId userId, SessionExamProgress progress
    ) {

        if (doc == null)
            return new JSONObject();

        List<Document> attaches = doc.containsKey("attaches")
                ? doc.getList("attaches", Document.class)
                : new ArrayList<>();

        JSONObject jsonObject = new JSONObject()
                .put("id", doc.getObjectId("_id").toString())
                .put("title", doc.get("title"))
                .put("duration", doc.get("duration"))
                .put("chapter", doc.get("chapter"))
                .put("price", doc.getOrDefault("price", -1))
                .put("description", doc.get("description"))
                .put("attachesCount", attaches.size());

        if (doc.containsKey("exam_id") && (afterBuy || isAdmin || isFree)) {
            jsonObject
                    .put("examId", doc.getObjectId("exam_id").toString())
                    .put("hasExam", true)
                    .put("minMark", doc.getOrDefault("min_mark", 50))
            ;

            addSessionExamProgress(jsonObject, progress);
            boolean canDoQuiz = userId != null && progress != null && !progress.locked &&
                    !"passed".equals(progress.status);
            jsonObject.put("canDoQuiz", canDoQuiz)
                    .put("canReviewQuiz", progress != null && progress.score != null);
        } else
            jsonObject.put("hasExam", false);

        if (progress != null && !jsonObject.has("isLocked"))
            addSessionExamProgress(jsonObject, progress);

        if (isAdmin)
            jsonObject.put("visibility", doc.get("visibility"))
                    .put("priority", doc.get("priority"))
                    .put("hasVideo", doc.containsKey("video") && doc.get("video") != null);

        boolean isUnlocked = progress == null || !progress.locked;
        if ((isAdmin || afterBuy || doc.getInteger("price") == 0 || isFree) && isUnlocked) {

            if (!returnFree && !afterBuy && isFree && doc.getInteger("price") > 0) {
                return jsonObject;
            }

            JSONArray attachesJSONArr = new JSONArray();
            for (Document itr : attaches)
                attachesJSONArr.put(new JSONObject()
                        .put("filename", STATICS_SERVER + ContentRepository.FOLDER + "/" + itr.getString("filename"))
                        .put("title", itr.getString("title"))
                );

            jsonObject.put("attaches", attachesJSONArr);
            String video = null;

            if (isAdmin)
                video = doc.containsKey("video") ? doc.getString("video") : null;
            else if (doc.containsKey("chunk_at") && doc.containsKey("video")) {
                if (!(Boolean) doc.getOrDefault("external_link", false)) {
                    String folderName = doc.getString("video").split("\\.mp4")[0];
                    video = VIDEO_STATICS_SERVER + "videos/" + folderName + "/playlist.m3u8";
                } else
                    video = doc.getString("video");
            }

            jsonObject.put("video", video);
        }

        return jsonObject;

    }

    static JSONObject chapterDigest(Document doc) {
        return new JSONObject()
                .put("title", doc.get("title"))
                .put("duration", doc.get("duration"))
                .put("sessions", doc.get("sessions"))
                .put("price", doc.getOrDefault("price", -1))
                .put("description", doc.get("desc"));
    }

}
