package irysc.gachesefid.Controllers.Content;


import com.mongodb.BasicDBObject;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.WriteModel;
import irysc.gachesefid.Controllers.Badge.BadgeController;
import irysc.gachesefid.Controllers.Point.PointController;
import irysc.gachesefid.Controllers.Quiz.ContentQuizController;
import irysc.gachesefid.Controllers.Quiz.QuizAbstract;
import irysc.gachesefid.Controllers.Quiz.StudentQuizController;
import irysc.gachesefid.DB.ContentQuizRepository;
import irysc.gachesefid.DB.ContentRepository;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Kavenegar.utils.PairValue;
import irysc.gachesefid.Models.Action;
import irysc.gachesefid.Models.OffCodeSections;
import irysc.gachesefid.Models.OffCodeTypes;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.Binary;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Controllers.Finance.PayPing.goToPayment;
import static irysc.gachesefid.Controllers.Quiz.Utility.saveStudentAnswers;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.*;
import static irysc.gachesefid.Utility.Utility.*;

public class StudentContentController {

    public static String changeTeacherName(JSONObject jsonObject) {
        String oldName = jsonObject.getString("oldName");
        String newName = jsonObject.getString("newName");
        String nid = jsonObject.has("NID") ? jsonObject.getString("NID") : null;
        if (nid != null && !irysc.gachesefid.Utility.Utility.validationNationalCode(nid))
            return generateErr("کد ملی وارد شده معتبر نمی باشد");

        Document teacherBio = teacherBioRepository.findBySecKey(oldName);

        if(!Objects.equals(oldName, newName) ||
                !Objects.equals(nid, teacherBio.getOrDefault("nid", ""))
        ) {
            List<Document> docs = contentRepository.find(
                    regex("teacher", Pattern.compile(Pattern.quote(oldName))),
                    new BasicDBObject("teacher", 1).append("nids", 1)
            );
            List<WriteModel<Document>> writes = new ArrayList<>();
            List<Object> ids = new ArrayList<>();

            for (Document doc : docs) {
                String[] splited = doc.getString("teacher").split("__");

                if (!doc.containsKey("nids")) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < splited.length; i++) {
                        if (i == 0)
                            sb.append("*");
                        else
                            sb.append("__").append("*");
                    }
                    doc.put("nids", sb.toString());
                }
                String[] nidSplited = doc.getString("nids").split("__");

                List<String> newList = new ArrayList<>();
                List<String> nids = new ArrayList<>();
                int idx = 0;

                for (String itr : splited) {
                    if (itr.equals(oldName)) {
                        newList.add(newName);
                        nids.add(nid == null ? "*" : nid);
                    } else {
                        newList.add(itr);
                        nids.add(nidSplited[idx]);
                    }
                    idx++;
                }

                List<ObjectId> teacherIds = userRepository.find(in("NID",
                                nids.stream().filter(s -> !s.equals("*")).distinct().collect(Collectors.toList())),
                        JUST_ID
                ).stream().map(document -> document.getObjectId("_id")).collect(Collectors.toList());

                writes.add(new UpdateOneModel<>(
                        eq("_id", doc.getObjectId("_id")),
                        new BasicDBObject("$set", new BasicDBObject("teacher", String.join("__", newList))
                                .append("nids", String.join("__", nids))
                                .append("teacher_ids", teacherIds)
                        )
                ));
                ids.add(doc.getObjectId("_id"));
            }

            contentRepository.bulkWrite(writes);
            contentRepository.clearBatchFromCache(ids);
        }

        if(jsonObject.has("birthDay")) {
            teacherBio.put("birth_day", jsonObject.getLong("birthDay"));
        }

        if(jsonObject.has("NID")) {
            teacherBio.put("nid", jsonObject.get("NID"));
        }

        if (jsonObject.has("bio")) {
            if (teacherBio != null) {
                teacherBio.put("name", newName);
                teacherBio.put("bio", jsonObject.getString("bio"));
                teacherBioRepository.replaceOne(
                        eq("name", oldName), teacherBio
                );
            } else {
                teacherBioRepository.insertOne(
                        new Document("name", newName)
                                .append("bio", jsonObject.getString("bio"))
                );
            }
        }

        return JSON_OK;
    }

    public static String distinctTags() {
        return generateSuccessMsg("data", contentRepository.distinctTags("tags"));
    }

    public static String chapters(ObjectId contentId) {

        Document doc = contentRepository.findById(contentId);
        if (doc == null)
            return JSON_NOT_VALID_ID;

        List<Document> chapters = (List<Document>) doc.getOrDefault("chapters", new ArrayList<>());
        JSONArray jsonArray = new JSONArray();

        for (Document chapter : chapters) {
            jsonArray.put(new JSONObject()
                    .put("title", chapter.getString("title"))
                    .put("desc", chapter.getString("desc"))
            );
        }

        return generateSuccessMsg("data", jsonArray);
    }

    public static String distinctTeachers() {
        return generateSuccessMsg("data", findDistinctTeachers());
    }

    public static String distinctTeachersForAdmin() {
        JSONArray jsonArray = new JSONArray();
        ArrayList<Document> teachersBio = teacherBioRepository.find(null, null);
        for (Document document : teachersBio) {
            jsonArray.put(new JSONObject()
                    .put("id", document.getObjectId("_id").toString())
                    .put("teacher", document.getString("name"))
                    .put("nid", document.getOrDefault("nid", ""))
                    .put("bio", document.getOrDefault("bio", ""))
                    .put("birthDay", document.getOrDefault("birth_day", ""))
                    .put("pic", document.getOrDefault("pic", ""))
            );
        }

        return generateSuccessMsg("data", jsonArray);
    }

    public static String teacherPackages(String teacher) {

        List<Document> docs = contentRepository.find(
                and(
                        regex("teacher", Pattern.compile(Pattern.quote(teacher))),
                        eq("visibility", true)
                ),
                CONTENT_DIGEST,
                Sorts.ascending("priority")
        );

        JSONArray data = new JSONArray();

        for (Document doc : docs)
            data.put(irysc.gachesefid.Controllers.Content.Utility.convertDigest(doc, false));

        Document doc = contentRepository.findOne(and(
                regex("teacher", Pattern.compile("^" + teacher + "(__|$)")),
                eq("visibility", true),
                exists("teacher_bio")
        ), new BasicDBObject("teacher_bio", 1));

        String teacherBio = "";
        if (doc == null) {
            Document teacherBioDoc = teacherBioRepository.findBySecKey(teacher);
            if (teacherBioDoc != null)
                teacherBio = teacherBioDoc.getString("bio");
        } else
            teacherBio = doc.getString("teacher_bio");

        return generateSuccessMsg("data",
                new JSONObject()
                        .put("packages", data)
                        .put("bio", teacherBio)
        );
    }

    public static String getTeacherBio(JSONObject jsonObject) {
        String teacherName = jsonObject.getString("teacher");
        String contentName = jsonObject.has("contentName")
                ? jsonObject.getString("contentName")
                : null;

        Bson filter = and(
                regex("teacher", Pattern.compile("^" + teacherName + "(__|$)")),
                eq("visibility", true),
                exists("teacher_bio")
        );
        Document doc = contentRepository.findOne(
                contentName == null ? filter : and(filter, eq("title", contentName)),
                new BasicDBObject("teacher_bio", 1));
        String bio = "";

        if (doc == null) {
            Document bioDoc = teacherBioRepository.findBySecKey(teacherName);
            if (bioDoc != null)
                bio = bioDoc.getString("bio");
        } else
            bio = doc.getString("teacher_bio");

        return generateSuccessMsg("data", bio);
    }

    public static String getAll(
            ObjectId userId,
            boolean isAdmin,
            Boolean allMode,
            String tag,
            String title,
            String teacher,
            Boolean visibility,
            Boolean hasCert,
            Integer minPrice,
            Integer maxPrice,
            Integer minDurationFilter,
            Integer maxDurationFilter,
            String level
    ) {
        ArrayList<Bson> filters = new ArrayList<>();

        if (!isAdmin)
            filters.add(eq("visibility", true));

        if (!isAdmin && userId != null)
            filters.add(nin("users._id", userId));

        if (title != null)
            filters.add(regex("title", Pattern.compile(Pattern.quote(title), Pattern.CASE_INSENSITIVE)));

        if (tag != null)
            filters.add(in("tags", tag.replace("-", " ")));

        if (hasCert != null)
            filters.add(exists("cert_id", hasCert));

        if (minPrice != null)
            filters.add(gte("price", minPrice));

        if (maxPrice != null)
            filters.add(lte("price", maxPrice));

        if (minDurationFilter != null)
            filters.add(gte("duration", minDurationFilter));

        if (maxDurationFilter != null)
            filters.add(lte("duration", maxDurationFilter));

        if (teacher != null)
            filters.add(regex("teacher", Pattern.compile(Pattern.quote(teacher))));

        if(level != null)
            filters.add(eq("level._id", new ObjectId(level)));

        if (isAdmin) {
            if (visibility != null)
                filters.add(eq("visibility", visibility));
        }

        JSONArray data = new JSONArray();
        ArrayList<Document> docs = contentRepository.find(
                filters.size() == 0 ? null : and(filters),
                isAdmin ? CONTENT_DIGEST_FOR_ADMIN : CONTENT_DIGEST,
                Sorts.orderBy(new BasicDBObject("priority", 1), new BasicDBObject("created_at", -1))
        );

        if (!isAdmin && (filters.size() <= 2 || Objects.equals(allMode, Boolean.TRUE))) {
            int min = 1000000000;
            int max = -1;

            int maxDuration = -1;
            int minDuration = 10000000;

            for (Document doc : docs) {
                int price = doc.getInteger("price");
                int duration = doc.getInteger("duration");

                if (price < min)
                    min = price;

                if (price > max)
                    max = price;

                if (duration < minDuration)
                    minDuration = duration;

                if (duration > maxDuration)
                    maxDuration = duration;

                data.put(irysc.gachesefid.Controllers.Content.Utility.convertDigest(doc, false));
            }

            return generateSuccessMsg("data", data,
                    new PairValue("min", min),
                    new PairValue("max", max),
                    new PairValue("minDuration", minDuration),
                    new PairValue("maxDuration", maxDuration),
                    new PairValue("tags", tag == null ? contentRepository.distinctTags("tags") : new ArrayList<>()),
                    new PairValue("teachers", tag != null
                            ? docs
                            .stream()
                            .map(doc -> Arrays.stream(doc.getString("teacher").split("__")).collect(Collectors.toList()))
                            .flatMap(Collection::stream)
                            .distinct().collect(Collectors.toList())
                            : findDistinctTeachers()
                    )
            );
        }

        for (Document doc : docs)
            data.put(irysc.gachesefid.Controllers.Content.Utility.convertDigest(doc, isAdmin));

        return generateSuccessMsg("data", data);
    }

    private static List<String> findDistinctTeachers() {
        JSONArray jsonArray = contentRepository.distinctTags("teacher");
        List<String> distincts = new ArrayList<>();

        for (int i = 0; i < jsonArray.length(); i++) {
            String[] splited = jsonArray.getString(i).split("__");
            for (String itr : splited) {
                if (!distincts.contains(itr))
                    distincts.add(itr);
            }
        }

        return distincts;
    }


    public static String getMy(ObjectId userId) {
        JSONArray data = new JSONArray();
        Long twoYearsAgo = System.currentTimeMillis() - ONE_YEAR_MIL_SEC * 2;

        ArrayList<Document> docs = contentRepository.find(
                elemMatch("users", and(
                        eq("_id", userId),
                        gte("register_at", twoYearsAgo)
                )),
                CONTENT_DIGEST,
                Sorts.descending("created_at")
        );

        for (Document doc : docs) {
            data.put(irysc.gachesefid.Controllers.Content.Utility.convertDigest(doc, false));
        }

        return generateSuccessMsg("data", data);
    }


    public static String rate(ObjectId contentId, ObjectId userId, int rate) {

        if (rate <= 0 || rate > 5)
            return JSON_NOT_VALID_PARAMS;

        Document content = contentRepository.findById(contentId);

        if (content == null)
            return JSON_NOT_VALID_ID;

        Document stdDoc = searchInDocumentsKeyVal(
                content.getList("users", Document.class),
                "_id", userId
        );

        if (stdDoc == null)
            return JSON_NOT_ACCESS;

        int oldRate = (int) stdDoc.getOrDefault("rate", 0);
        stdDoc.put("rate", rate);
        stdDoc.put("rate_at", System.currentTimeMillis());

        double oldTotalRate = (double) content.getOrDefault("rate", (double) 0);
        int rateCount = (int) content.getOrDefault("rate_count", 0);

        oldTotalRate *= rateCount;

        if (oldRate == 0)
            rateCount++;

        oldTotalRate -= oldRate;
        oldTotalRate += rate;

        content.put("rate", Math.round(oldTotalRate / rateCount * 100.0) / 100.0);
        content.put("rate_count", rateCount);

        contentRepository.replaceOneWithoutClearCache(contentId, content);

        return generateSuccessMsg("data", content.get("rate"));
    }


    public static String get(boolean isAdmin, Document user, String slug) {
        Document content = contentRepository.findBySecKey(slug);
        if (content == null)
            return JSON_NOT_VALID_ID;

        Document stdDoc = null;
        ObjectId userId = user == null ? null : user.getObjectId("_id");

        if (!isAdmin && userId != null) {
            stdDoc = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                    content.getList("users", Document.class), "_id", userId
            );
            if(stdDoc != null && stdDoc.getLong("register_at") < System.currentTimeMillis() - ONE_YEAR_MIL_SEC * 2)
                stdDoc = null;
        }

        try {
            return generateSuccessMsg("data", Utility.convert(
                    content, isAdmin, isAdmin || stdDoc != null, true, stdDoc, true, user
            ));

        } catch (InvalidFieldsException e) {
            return generateErr(e.getMessage());
        }
    }

    public static String getSessions(
            boolean isAdmin, ObjectId userId,
            String slug, ObjectId sessionId
    ) {

        Document content = contentRepository.findBySecKey(slug);
        if (content == null)
            return JSON_NOT_VALID_ID;

        List<Document> sessions = content.getList("sessions", Document.class);

        Document wantedSession = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                sessions, "_id", sessionId
        );

        if (wantedSession == null)
            return JSON_NOT_VALID_ID;

        JSONArray jsonArray = new JSONArray();
        List<Document> users = content.getList("users", Document.class);

        boolean afterBuy = userId != null && irysc.gachesefid.Utility.Utility.searchInDocumentsKeyValIdx(
                users, "_id", userId
        ) != -1;

        boolean isFree = content.getInteger("price") == 0;
        if (!afterBuy && !isFree && wantedSession.getInteger("price") > 0)
            return JSON_NOT_ACCESS;

        Map<ObjectId, Utility.SessionExamProgress> progressBySession =
                Utility.getSessionExamProgress(content, afterBuy ? userId : null);

        for (Document session : sessions) {

            if (!wantedSession.getString("chapter").equalsIgnoreCase(session.getString("chapter")))
                continue;

            JSONObject jsonObject = Utility.sessionDigest(
                    session, isAdmin, afterBuy, isFree, false, userId,
                    isAdmin ? null : progressBySession.get(session.getObjectId("_id"))
            );

            jsonObject.put("selected", session.getObjectId("_id").equals(sessionId));
            jsonArray.put(jsonObject);
        }

        if (!afterBuy && userId != null && isFree) {

            users.add(new Document("_id", userId)
                    .append("paid", 0).append("register_at", System.currentTimeMillis()));

            contentRepository.replaceOneWithoutClearCache(content.getObjectId("_id"), content);
        }

        JSONObject data = new JSONObject().put("sessions", jsonArray);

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
                data.put("adv", STATICS_SERVER + ContentRepository.FOLDER + "/" + visible_advs.get(idx).getString("file"));
            }
        }

        data.put("contentId", content.getObjectId("_id").toString());

        return generateSuccessMsg("data", data);
    }

    public static Document registry(ObjectId contentId, ObjectId userId,
                                    double paid, String phone, String mail) {
        Document content = contentRepository.findById(contentId);
        if (content == null)
            return null;

        List<Document> users;
        if (content.size() == 0)
            users = new ArrayList<>();
        else
            users = content.getList("users", Document.class);

        Document tmp = new Document("_id", userId)
                .append("paid", paid)
                .append("register_at", System.currentTimeMillis());

        users.add(tmp);
        content.put("users", users);

        contentRepository.replaceOneWithoutClearCache(contentId, content);

//        if(mail != null) {
////            new Thread(() -> sendMail(
////                    mail,
////                    SERVER + "recp/" + transaction.getObjectId("_id").toString(),
////                    "successQuiz",
////                    user.getString("first_name") + " " + user.getString("last_name")
////            )).start();
//        }

        return tmp;
    }

    public static String buy(
            ObjectId contentId, JSONObject data, ObjectId userId,
            double money, String phone, String mail
    ) {

        Document content = contentRepository.findById(contentId);
        if (content == null)
            return JSON_NOT_VALID_ID;

        if (!content.getBoolean("visibility"))
            return JSON_NOT_ACCESS;

        if (irysc.gachesefid.Utility.Utility.searchInDocumentsKeyValIdx(
                content.getList("users", Document.class), "_id", userId) != -1
        )
            return generateErr("شما قبلا این دوره را خریداری را کرده اید.");

        Document off = null;
        long curr = System.currentTimeMillis();

        if (data != null && data.has("off")) {
            off = validateOffCode(
                    data.getString("off"), userId, curr,
                    OffCodeSections.CONTENT.getName()
            );
            if (off == null)
                return generateErr("کد تخفیف وارد شده معتبر نمی باشد.");
        }

        if (data == null || !data.has("off")) {
            off = findAccountOff(
                    userId, curr, OffCodeSections.CONTENT.getName()
            );
        }

        double shouldPayDouble = content.getInteger("price") * 1.0;
        if (content.containsKey("off")) {
            if (content.getLong("off_start") <= curr && content.getLong("off_expiration") >= curr) {
                int val = content.getInteger("off");
                String type = content.getString("off_type");

                int offAmount = type.equalsIgnoreCase(OffCodeTypes.PERCENT.getName()) ?
                        (content.getInteger("price") * val) / 100 : val;

                shouldPayDouble -= offAmount;
            }
        }

        double offAmount = 0;
        if (off != null) {
            offAmount +=
                    off.getString("type").equals(OffCodeTypes.PERCENT.getName()) ?
                            shouldPayDouble * off.getInteger("amount") / 100.0 :
                            off.getInteger("amount")
            ;
            shouldPayDouble -= offAmount;
        }

        int shouldPay = (int) shouldPayDouble;
        if (shouldPay - money <= 100) {
            double newUserMoney = money;
            if (shouldPay > 100) {
                newUserMoney -= Math.min(shouldPay, money);
                Document user = userRepository.findById(userId);
                user.put("money", newUserMoney);
                userRepository.replaceOneWithoutClearCache(userId, user);
            }

            Document doc = new Document("user_id", userId)
                    .append("amount", 0)
                    .append("account_money", shouldPay)
                    .append("created_at", curr)
                    .append("status", "success")
                    .append("section", OffCodeSections.CONTENT.getName())
                    .append("products", contentId);

            if (off != null) {
                doc.append("off_code", off.getObjectId("_id"));
                doc.append("off_amount", (int) offAmount);
            }

            transactionRepository.insertOne(doc);
            registry(contentId, userId, shouldPay, phone, mail);
            new Thread(() -> {
                BadgeController.checkForUpgrade(userId, Action.BUY_CONTENT);
                PointController.addPointForAction(userId, Action.BUY_CONTENT, contentId, null);
            }).start();

            if (off != null) {
                BasicDBObject update;

                if (off.containsKey("is_public") &&
                        off.getBoolean("is_public")
                ) {
                    List<ObjectId> students = off.getList("students", ObjectId.class);
                    students.add(userId);
                    update = new BasicDBObject("students", students);
                } else {
                    update = new BasicDBObject("used", true)
                            .append("used_at", curr)
                            .append("used_section", OffCodeSections.CONTENT.getName())
                            .append("used_for", userId);
                }

                offcodeRepository.updateOne(
                        off.getObjectId("_id"),
                        new BasicDBObject("$set", update)
                );
            }

            return irysc.gachesefid.Utility.Utility.generateSuccessMsg(
                    "action", "success",
                    new PairValue("refId", newUserMoney)
            );
        }


        long orderId = Math.abs(new Random().nextLong());
        while (transactionRepository.exist(
                eq("order_id", orderId)
        )) {
            orderId = Math.abs(new Random().nextLong());
        }

        Document doc =
                new Document("user_id", userId)
                        .append("account_money", money)
                        .append("amount", (int) (shouldPay - money))
                        .append("created_at", curr)
                        .append("status", "init")
                        .append("order_id", orderId)
                        .append("products", contentId)
                        .append("section", OffCodeSections.CONTENT.getName());

        if (off != null) {
            doc.append("off_code", off.getObjectId("_id"));
            doc.append("off_amount", (int) offAmount);
        }

        return goToPayment((int) (shouldPay - money), doc);

    }

    public static String startSessionQuiz(ObjectId contentId, ObjectId sessionId, ObjectId userId) {

        Document content = contentRepository.findById(contentId);

        if (content == null)
            return JSON_NOT_VALID_ID;

        Document session = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                content.getList("sessions", Document.class), "_id", sessionId
        );

        if (session == null || !session.containsKey("exam_id"))
            return JSON_NOT_VALID_ID;

        Document std = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                content.getList("users", Document.class),
                "_id", userId
        );

        if (std == null)
            return JSON_NOT_ACCESS;

        Utility.SessionExamProgress sessionProgress = Utility.getSessionExamProgress(
                content, sessionId, userId
        );
        if (sessionProgress == null || sessionProgress.locked)
            return generateErr("برای شرکت در این آزمون ابتدا باید آزمون جلسه قبل را با موفقیت پشت سر بگذارید.");

        if (sessionProgress.isPassed())
            return generateErr("شما قبلا در این آزمون قبول شده‌اید.");

        Document quiz = contentQuizRepository.findById(
                session.getObjectId("exam_id")
        );

        if (quiz == null)
            return JSON_NOT_UNKNOWN;

        List<Document> studentsList = quiz.getList("students", Document.class);

        Document stdInQuiz = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                studentsList, "_id", userId
        );

        int neededTime = ContentQuizController.calcLenStatic(quiz);
        long curr = System.currentTimeMillis();
        boolean isNewPerson = stdInQuiz == null;
        boolean resumeAttempt = stdInQuiz != null && stdInQuiz.get("finish_at") == null &&
                stdInQuiz.get("expire_at") instanceof Number &&
                ((Number) stdInQuiz.get("expire_at")).longValue() >= curr;

        if (!resumeAttempt) {
            Document newAttempt = new Document("start_at", curr)
                    .append("finish_at", null)
                    .append("_id", userId)
                    .append("expire_at", curr + neededTime * 1000L)
                    .append("answers", new Binary(new byte[0]));

            if (stdInQuiz == null) {
                studentsList.add(newAttempt);
                quiz.put("registered", quiz.getInteger("registered") + 1);
            } else {
                int studentIdx = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyValIdx(
                        studentsList, "_id", userId
                );
                studentsList.set(studentIdx, newAttempt);
            }
            stdInQuiz = newAttempt;
            contentQuizRepository.replaceOne(quiz.getObjectId("_id"), quiz);
        }

        int reminder = Math.max(0, (int) ((((Number) stdInQuiz.get("expire_at")).longValue() - curr) / 1000));

        JSONObject quizJSON = new JSONObject()
                .put("title", quiz.getString("title"))
                .put("id", quiz.getObjectId("_id").toString())
                .put("generalMode", "content")
                .put("returnPath", "/packages/" + content.getString("slug") + "/" + sessionId)
                .put("questionsNo", quiz.get("questions", Document.class).getList("_ids", ObjectId.class).size())
                .put("description", quiz.getOrDefault("description", ""))
                .put("mode", quiz.getOrDefault("mode", "regular").toString())
                .put("refresh", 2)
                .put("duration", neededTime)
                .put("reminder", reminder)
                .put("isNewPerson", isNewPerson || !resumeAttempt);

        List<String> attaches = (List<String>) quiz.getOrDefault("attaches", new ArrayList<>());
        JSONArray jsonArray = new JSONArray();

        for (String attach : attaches)
            jsonArray.put(STATICS_SERVER + ContentQuizRepository.FOLDER + "/" + attach);

        quizJSON.put("attaches", jsonArray);

        return StudentQuizController.returnQuiz(quiz, stdInQuiz, false, quizJSON);
    }

    public static String startFinalQuiz(ObjectId contentId, ObjectId userId) {

        Document content = contentRepository.findById(contentId);

        if (content == null)
            return JSON_NOT_VALID_ID;

        if (!content.containsKey("final_exam_id"))
            return JSON_NOT_ACCESS;

        Document std = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                content.getList("users", Document.class),
                "_id", userId
        );

        if (std == null)
            return JSON_NOT_ACCESS;

        Utility.SessionExamProgress finalExamProgress = Utility.getFinalExamProgress(content, userId);
        if (finalExamProgress.locked)
            return generateErr("برای شرکت در آزمون پایان دوره ابتدا باید آزمون جلسه «" +
                    finalExamProgress.blockingSessionTitle + "» را با موفقیت پشت سر بگذارید.");

        if (std.containsKey("start_at"))
            return generateErr("شما یکبار در آزمون پایان دوره شرکت کرده اید.");

        Document quiz = contentQuizRepository.findById(
                content.getObjectId("final_exam_id")
        );

        if (quiz == null)
            return JSON_NOT_UNKNOWN;

        int neededTime = ContentQuizController.calcLenStatic(quiz);
        long curr = System.currentTimeMillis();

        if (!std.containsKey("start_at")) {

            Document stdDoc = new Document("start_at", curr)
                    .append("finish_at", null)
                    .append("_id", userId)
                    .append("expire_at", curr + neededTime * 1000L)
                    .append("answers", new Binary(new byte[0]));

            if ((boolean) quiz.getOrDefault("permute", false))
                stdDoc.append("question_indices", new ArrayList<>());

            quiz.getList("students", Document.class).add(stdDoc);
            quiz.put("registered", quiz.getInteger("registered") + 1);
            contentQuizRepository.replaceOne(quiz.getObjectId("_id"), quiz);

            std.put("start_at", curr);
            contentRepository.replaceOne(contentId, content);
        }

        JSONObject quizJSON = new JSONObject()
                .put("title", quiz.getString("title"))
                .put("id", quiz.getObjectId("_id").toString())
                .put("generalMode", "content")
                .put("returnPath", "/packages/" + content.getString("slug"))
                .put("questionsNo", quiz.get("questions", Document.class).getList("_ids", ObjectId.class).size())
                .put("description", quiz.getOrDefault("description", ""))
                .put("mode", quiz.getOrDefault("mode", "regular").toString())
                .put("refresh", 2)
                .put("duration", neededTime)
                .put("reminder", neededTime)
                .put("isNewPerson", true);

        List<String> attaches = (List<String>) quiz.getOrDefault("attaches", new ArrayList<>());
        JSONArray jsonArray = new JSONArray();

        for (String attach : attaches)
            jsonArray.put(STATICS_SERVER + ContentQuizRepository.FOLDER + "/" + attach);

        quizJSON.put("attaches", jsonArray);

        return StudentQuizController.returnQuiz(quiz, std, false, quizJSON);
    }

    public static String storeAnswers(ObjectId quizId, ObjectId studentId, JSONArray answers) {

        long allowedDelay = 1800000; // 0.5hour

        try {
            Document quiz = contentQuizRepository.findById(quizId);
            if (quiz == null)
                return JSON_NOT_VALID_ID;

            Document stdDoc = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                    quiz.getList("students", Document.class), "_id", studentId
            );

            if (stdDoc == null)
                return JSON_NOT_ACCESS;

            long curr = System.currentTimeMillis();
            if (curr > stdDoc.getLong("expire_at") + allowedDelay)
                return generateErr("فرصت شرکت در آزمون به اتمام رسیده است.");

            int neededTime = QuizAbstract.calcLenStatic(quiz);
            long startAt = stdDoc.getLong("start_at");

            int reminder = neededTime - (int) ((curr - startAt) / 1000);

            stdDoc.put("finish_at", curr);
            quiz.put("last_finished_at", curr);

            String result = saveStudentAnswers(quiz, answers, stdDoc, contentQuizRepository);
            if (result.contains("nok"))
                return result;

            Utility.calculateContentQuizScore(quizId, studentId);

            return generateSuccessMsg("reminder", reminder,
                    new PairValue("refresh", Math.abs(new Random().nextInt(3)) + 3)
            );

        } catch (Exception x) {
            return null;
        }
    }

    public static String reviewFinalQuiz(ObjectId contentId, ObjectId userId) {

        Document content = contentRepository.findById(contentId);

        if (content == null)
            return JSON_NOT_VALID_ID;

        if (!content.containsKey("final_exam_id"))
            return JSON_NOT_ACCESS;

        Document std = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                content.getList("users", Document.class),
                "_id", userId
        );

        if (std == null)
            return JSON_NOT_ACCESS;

        if (!std.containsKey("start_at"))
            return generateErr("شما در این آزمون شرکت نکرده اید.");

        Document quiz = contentQuizRepository.findById(
                content.getObjectId("final_exam_id")
        );

        if (quiz == null)
            return JSON_NOT_UNKNOWN;

        int neededTime = ContentQuizController.calcLenStatic(quiz);

        JSONObject quizJSON = new JSONObject()
                .put("title", quiz.getString("title"))
                .put("id", quiz.getObjectId("_id").toString())
                .put("generalMode", "content")
                .put("questionsNo", quiz.get("questions", Document.class).getList("_ids", ObjectId.class).size())
                .put("description", quiz.getOrDefault("description", ""))
                .put("descriptionAfter", quiz.getOrDefault("desc_after", ""))
                .put("mode", quiz.getOrDefault("mode", "regular").toString())
                .put("duration", neededTime);

        List<String> attaches = (List<String>) quiz.getOrDefault("attaches", new ArrayList<>());
        JSONArray jsonArray = new JSONArray();

        for (String attach : attaches)
            jsonArray.put(STATICS_SERVER + ContentQuizRepository.FOLDER + "/" + attach);

        quizJSON.put("attaches", jsonArray);
        Document stdDoc = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                quiz.getList("students", Document.class), "_id", userId
        );

        return StudentQuizController.returnQuiz(quiz, stdDoc, true, quizJSON);
    }

    public static String reviewSessionQuiz(ObjectId contentId, ObjectId sessionId, ObjectId userId) {

        Document content = contentRepository.findById(contentId);

        if (content == null)
            return JSON_NOT_VALID_ID;

        Document session = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                content.getList("sessions", Document.class), "_id", sessionId
        );

        if (session == null || !session.containsKey("exam_id"))
            return JSON_NOT_VALID_ID;

        Document std = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                content.getList("users", Document.class),
                "_id", userId
        );

        if (std == null)
            return JSON_NOT_ACCESS;

        Document quiz = contentQuizRepository.findById(
                session.getObjectId("exam_id")
        );

        if (quiz == null)
            return JSON_NOT_UNKNOWN;

        Document stdInQuiz = irysc.gachesefid.Utility.Utility.searchInDocumentsKeyVal(
                quiz.getList("students", Document.class), "_id", userId
        );

        if (stdInQuiz == null)
            return generateErr("شما در این آزمون شرکت نکرده اید.");

        int neededTime = ContentQuizController.calcLenStatic(quiz);

        JSONObject quizJSON = new JSONObject()
                .put("title", quiz.getString("title"))
                .put("id", quiz.getObjectId("_id").toString())
                .put("generalMode", "content")
                .put("questionsNo", quiz.get("questions", Document.class).getList("_ids", ObjectId.class).size())
                .put("description", quiz.getOrDefault("description", ""))
                .put("descriptionAfter", quiz.getOrDefault("desc_after", ""))
                .put("mode", quiz.getOrDefault("mode", "regular").toString())
                .put("duration", neededTime);

        List<String> attaches = (List<String>) quiz.getOrDefault("attaches", new ArrayList<>());
        JSONArray jsonArray = new JSONArray();

        for (String attach : attaches)
            jsonArray.put(STATICS_SERVER + ContentQuizRepository.FOLDER + "/" + attach);

        quizJSON.put("attaches", jsonArray);

        return StudentQuizController.returnQuiz(quiz, stdInQuiz, true, quizJSON);
    }

    public static String rates(ObjectId contentId) {

        Document content = contentRepository.findById(contentId);

        if (content == null)
            return JSON_NOT_VALID_ID;

        List<Document> users = content.getList("users", Document.class);
        JSONArray data = new JSONArray();
        long curr = System.currentTimeMillis();

        for (Document user : users) {

            if (!user.containsKey("rate"))
                continue;

            Document std = userRepository.findById(user.getObjectId("_id"));
            if (std == null)
                continue;

            JSONObject jsonObject = new JSONObject()
                    .put("rate", user.get("rate"))
                    .put("rateAt", getSolarDate((Long) user.getOrDefault("rate_at", curr)));

            irysc.gachesefid.Utility.Utility.fillJSONWithUser(jsonObject, user);
            data.put(jsonObject);
        }

        return generateSuccessMsg("data", data);
    }

    public static String getTeacherContents(ObjectId teacherId) {

        JSONArray data = new JSONArray();
        contentRepository.find(
                and(
                        eq("teacher_ids", teacherId),
                        eq("visibility", true)
                ),
                CONTENT_DIGEST,
                Sorts.ascending("priority")
        ).forEach(doc ->
                data.put(irysc.gachesefid.Controllers.Content.Utility.convertDigest(doc, false))
        );

        return generateSuccessMsg("data", data);
    }
}
