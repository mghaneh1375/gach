package irysc.gachesefid.Service.admin;

import irysc.gachesefid.DB.SeparatedQuizRepository;
import irysc.gachesefid.entity.quiz.separated.ExamMetadata;
import com.mongodb.BasicDBObject;
import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.WriteModel;
import irysc.gachesefid.DB.Common;
import irysc.gachesefid.DB.UserRepository;
import irysc.gachesefid.DB.VideoRepository;
import irysc.gachesefid.Dto.ResponseDto;
import irysc.gachesefid.Service.video.StudentVideoService;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Updates.set;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.JUST_TITLE;

@Service
@RequiredArgsConstructor
public class AdminCommandService {

    @Value(value = "${static.server.url}")
    private String STATIC_SERVER_URL;

    private final VideoRepository videoRepository;
    private final StudentVideoService studentVideoService;


    public void syncStudentsInAdvisors() {
        ArrayList<Document> advisors = userRepository.find(
                and(
                        exists("students.0"),
                        eq("accesses", "advisor")
                )
                , new BasicDBObject("students", 1));
        List<ObjectId> allStudentsId = advisors
                .stream()
                .map(advisor -> advisor.getList("students", Document.class))
                .flatMap(Collection::stream)
                .map(std -> std.getObjectId("_id"))
                .distinct()
                .collect(Collectors.toList());

        List<Document> students = userRepository.findByIdsWithNull(
                allStudentsId, new BasicDBObject("advisor_id", 1)
        );

        List<WriteModel<Document>> writes = new ArrayList<>();
        advisors.forEach(advisor -> {
            List<Document> validStdList = advisor.getList("students", Document.class)
                    .stream()
                    .filter(stdDoc -> {
                        Optional<Document> wantedStd = students
                                .stream()
                                .filter(std -> std.getObjectId("_id").equals(stdDoc.getObjectId("_id")))
                                .findFirst();
                        return wantedStd.isPresent() && Objects.equals(wantedStd.get().getOrDefault("advisor_id", null), advisor.getObjectId("_id"));
                    })
                    .distinct()
                    .collect(Collectors.toList());

            if (validStdList.size() != advisor.getList("students", Object.class).size()) {
                writes.add(new UpdateOneModel<Document>(
                        eq("_id", advisor.getObjectId("_id")),
                        set("students", validStdList)
                ));
            }
        });

        if (writes.size() > 0)
            userRepository.bulkWrite(writes);
    }

    public void convertAttachesToDoc() {
        List<Document> contents = contentRepository.find(null, null);
        String[] faNums = new String[]{
                "اول", "دوم", "سوم", "چهارم", "پنجم",
                "ششم", "هفتم", "هشتم", "نهم", "دهم"
        };
        for (Document content : contents) {
            if (!content.containsKey("sessions"))
                continue;

            List<Document> sessions = content.getList("sessions", Document.class);
            boolean needUpdate = false;
            for (Document session : sessions) {
                if (!session.containsKey("attaches") ||
                        session.getList("attaches", Object.class).size() == 0
                )
                    continue;

                List<Object> attaches = session.getList("attaches", Object.class);
                boolean needChange = false;
                for (int i = 0; i < attaches.size(); i++) {
                    if (attaches.get(i) instanceof String) {
                        needChange = true;
                        attaches.set(i,
                                new Document("filename", attaches.get(i))
                                        .append("title", "فایل ضمیمه " + faNums[i])
                        );
                    }
                }
                if (needChange) {
                    session.put("attaches", attaches);
                    needUpdate = true;
                }
            }
            if (needUpdate) {
                content.put("sessions", sessions);
                contentRepository.replaceOne(
                        content.getObjectId("_id"),
                        content
                );
            }
        }
    }

    private void doNormalizeTags(List<Document> docs, Common repository) {

        for (Document doc : docs) {
            List<String> tags = doc.getList("tags", String.class).stream().map(s -> {
                if (s.equals("المپیاد زیست"))
                    return "المپیاد زیست\u200Cشناسی";
                if (s.equals("المپیاد نجوم"))
                    return "المپیاد نجوم و اخترفیزیک";
                if (s.equals("المپیاد اقتصاد"))
                    return "المپیاد مدیریت، اقتصاد و حکمرانی";
                return s;
            }).collect(Collectors.toList());

            repository.updateOne(doc.getObjectId("_id"), set("tags", tags));
        }
    }

    public ResponseEntity<Set<String>> normalizeTags() {

        Bson filter = or(
                eq("tags", "المپیاد زیست"),
                eq("tags", "المپیاد نجوم"),
                eq("tags", "المپیاد اقتصاد")
        );

        ArrayList<Document> documents = contentRepository.find(
                filter, null
        );
        doNormalizeTags(documents, contentRepository);

        for (SeparatedQuizRepository repository : Arrays.asList(openQuizRepository, iryscQuizRepository)) {
            for (ExamMetadata before : repository.metadata(filter, new BasicDBObject("tags", 1), null, 0, 0)) {
                List<String> tags = before.getTags().stream().map(tag -> {
                    if (tag.equals("المپیاد زیست")) return "المپیاد زیست‌شناسی";
                    if (tag.equals("المپیاد نجوم")) return "المپیاد نجوم و اخترفیزیک";
                    if (tag.equals("المپیاد اقتصاد")) return "المپیاد مدیریت، اقتصاد و حکمرانی";
                    return tag;
                }).collect(Collectors.toList());
                repository.updateSettings(before.getId(), new Document("tags", tags));
            }
        }

        Set<String> tags = new HashSet<>();
        contentRepository.find(null, new BasicDBObject("tags", 1)).forEach(document -> {
            document.getList("tags", String.class).stream().filter(s -> s.startsWith("المپیاد")).forEach(tags::add);
        });
        openQuizRepository.tags().stream().filter(s -> s.startsWith("المپیاد")).forEach(tags::add);
        iryscQuizRepository.tags().stream().filter(s -> s.startsWith("المپیاد")).forEach(tags::add);

        return ResponseEntity.ok().body(tags);
    }

    @Builder
    private static class TeacherBio {
        private String nid;
        private String bio;
        private String pic;
        private Long birthDay;
    }

    public void fixVideosBug() {
        ArrayList<Document> videos = videoRepository.find(or(
                exists("is_for_packages", false),
                eq("is_for_packages", false)
        ), null);

        for (Document video : videos) {
            if(video.get("author") instanceof String) {
                video.put("author", Collections.singletonList(video.getString("author")));
                videoRepository.replaceOneWithoutClearCache(video.getObjectId("_id"), video);
            }
        }
    }

    public String fillTeacherBio() {

        ArrayList<Document> contents = contentRepository.find(null, null);
        HashMap<String, TeacherBio> teacherBioHashMap = new HashMap<>();
        contents.forEach(content -> {

            String[] teacherSplit = content
                    .getOrDefault("teacher", "")
                    .toString().split("__");

            String[] nidSplit = content
                    .getOrDefault("nids", "")
                    .toString().split("__");

            boolean first = true;
            int index = -1;
            for (String s : teacherSplit) {

                index++;
                if (s.isEmpty()) {
                    first = false;
                    continue;
                }

                TeacherBio teacherBio = TeacherBio
                        .builder()
                        .bio(first ? content.getString("teacher_bio") : null)
                        .nid(
                                nidSplit[index].isEmpty() || nidSplit[index].equals("*")
                                ? null
                                : nidSplit[index]
                        )
                        .build();

                teacherBioHashMap.put(s, teacherBio);
                if (first) first = false;
            }
        });

        ArrayList<Document> users = userRepository
                .find(
                        eq("level", true),
                        new BasicDBObject("first_name", 1)
                                .append("last_name", 1)
                                .append("NID", 1)
                                .append("birth_day", 1)
                                .append("avatar_id", 1)
                                .append("pic", 1)
                                .append("bio", 1)
                );

        HashMap<String, String> usersNID = new HashMap<>();
        HashMap<String, String> usersPic = new HashMap<>();
        HashMap<String, Long> usersBirthDay = new HashMap<>();
        HashMap<String, String> usersBio = new HashMap<>();

        for (Document user : users) {
            usersNID.put(
                    user.getString("first_name").concat(" ").concat(user.getString("last_name")),
                    user.getString("NID")
            );

            String pic = null;
            if (user.containsKey("avatar_id")) {
                Document avatar = avatarRepository.findById(user.getObjectId("avatar_id"));
                if (avatar != null)
                    pic = STATIC_SERVER_URL + UserRepository.FOLDER + "/" + avatar.getString("file");
            }
            else {
                pic = STATIC_SERVER_URL + UserRepository.FOLDER + "/" + user.getString("pic");
            }

            if(pic != null) {
                usersPic.put(
                        user.getString("first_name").concat(" ").concat(user.getString("last_name")),
                        pic
                );
            }

            if(user.containsKey("birth_day") && user.get("birth_day") != null) {
                usersBirthDay.put(
                        user.getString("first_name").concat(" ").concat(user.getString("last_name")),
                        user.getLong("birth_day")
                );
            }

            if(user.containsKey("bio")) {
                usersBio.put(
                        user.getString("first_name").concat(" ").concat(user.getString("last_name")),
                        user.getString("bio")
                );
            }
        }

        String output = "";
        for (String key : teacherBioHashMap.keySet()) {
            if (teacherBioHashMap.get(key).nid == null && usersNID.containsKey(key)) {
                teacherBioHashMap.get(key).nid = usersNID.get(key);
            }
            if(usersBirthDay.containsKey(key))
                teacherBioHashMap.get(key).birthDay = usersBirthDay.get(key);

            if(usersPic.containsKey(key))
                teacherBioHashMap.get(key).pic = usersPic.get(key);

            if(usersBio.containsKey(key) && teacherBioHashMap.get(key).bio == null)
                teacherBioHashMap.get(key).bio = usersBio.get(key);
        }

        ArrayList<Document> teachers = teacherBioRepository.find(null, null);
        for (String key : teacherBioHashMap.keySet()) {
            Optional<Document> teacherDocOptional =
                    teachers.stream().filter(document -> document.get("name").equals(key)).findFirst();

            Document teacherDoc;
            if(teacherDocOptional.isPresent()) {
                teacherDoc = teacherDocOptional.get();
            }
            else
                teacherDoc = new Document("name", key);

            if(!teacherDoc.containsKey("bio") &&
                    teacherBioHashMap.get(key).bio != null
            )
                teacherDoc.put("bio", teacherBioHashMap.get(key).bio);

            if(teacherBioHashMap.get(key).nid != null)
                teacherDoc.put("nid", teacherBioHashMap.get(key).nid);

            if(teacherBioHashMap.get(key).pic != null)
                teacherDoc.put("pic", teacherBioHashMap.get(key).pic);

            if(teacherBioHashMap.get(key).birthDay != null)
                teacherDoc.put("birth_day", teacherBioHashMap.get(key).birthDay);

            if(teacherDoc.containsKey("_id"))
                teacherBioRepository.replaceOne(teacherDoc.getObjectId("_id"), teacherDoc);
            else
                teacherBioRepository.insertOne(teacherDoc);
        }

        return output;
    }

    public ResponseEntity<String> generateSitemap() {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        packagesForSitemap(xml);
        quizPackagesForSitemap(xml);
        iryscQuizForSitemap(xml);
        openQuizForSitemap(xml);
        videoForSitemap(xml);
        userVideosForSitemap(xml);
        courseIntroductionForSitemap(xml);
        xml.append("</urlset>");
        return ResponseEntity.ok(xml.toString());
    }

    private void packagesForSitemap(StringBuilder xml) {
        ArrayList<Document> contents = contentRepository.find(eq("visibility", true),
                new BasicDBObject("created_at", 1)
                        .append("slug", 1)
        );

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        for (Document doc : contents) {
            String date = LocalDate.ofInstant(
                            Instant.ofEpochMilli(doc.getLong("created_at")),
                            ZoneId.systemDefault()
                    ).format(formatter);

            xml.append("  <url>\n");
            xml.append("    <loc>https://e.irysc.com/packages/")
                    .append(doc.getString("slug"))
                    .append("</loc>\n");
            xml.append("    <lastmod>")
                    .append(date)
                    .append("</lastmod>\n");
            xml.append("    <changefreq>monthly</changefreq>\n");
            xml.append("    <priority>0.9</priority>\n");
            xml.append("  </url>\n");
        }
    }

    private void quizPackagesForSitemap(StringBuilder xml) {
        ArrayList<Document> packages = packageRepository.find(
                or(
                        exists("expire_at", false),
                        gte("expire_at", System.currentTimeMillis())
                ),
                new BasicDBObject("title", 1)
                        .append("_id", 1)
        );

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        for (Document doc : packages) {
            String date = LocalDate.ofInstant(
                    Instant.ofEpochMilli(doc.getObjectId("_id").getDate().getTime()),
                    ZoneId.systemDefault()
            ).format(formatter);

            xml.append("  <url>\n");
            xml.append("    <loc>https://e.irysc.com/buy/quiz-package/")
                    .append(doc.getString("title").replace(" ", "_").replaceAll("_+", "_"))
                    .append("</loc>\n");
            xml.append("    <lastmod>")
                    .append(date)
                    .append("</lastmod>\n");
            xml.append("    <changefreq>weekly</changefreq>\n");
            xml.append("    <priority>0.9</priority>\n");
            xml.append("  </url>\n");
        }
    }

    private void iryscQuizForSitemap(StringBuilder xml) {
        List<ExamMetadata> quizzes = iryscQuizRepository.metadata(
                and(
                        eq("visibility", true),
                        or(
                                exists("end_registry", false),
                                gt("end_registry", System.currentTimeMillis())
                        ),
                        gt("start", System.currentTimeMillis())
                ),
                new BasicDBObject("title", 1)
                        .append("created_at", 1)
        , null, 0, 0);

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        for (ExamMetadata doc : quizzes) {
            String date = LocalDate.ofInstant(
                    Instant.ofEpochMilli(doc.getCreatedAt()),
                    ZoneId.systemDefault()
            ).format(formatter);

            xml.append("  <url>\n");
            xml.append("    <loc>https://e.irysc.com/buy/quiz/")
                    .append(doc.getTitle().replace(" ", "_").replaceAll("_+", "_"))
                    .append("</loc>\n");
            xml.append("    <lastmod>")
                    .append(date)
                    .append("</lastmod>\n");
            xml.append("    <changefreq>weekly</changefreq>\n");
            xml.append("    <priority>0.8</priority>\n");
            xml.append("  </url>\n");
        }
    }

    private void openQuizForSitemap(StringBuilder xml) {
        List<ExamMetadata> packages = openQuizRepository.metadata(
                eq("visibility", true),
                new BasicDBObject("title", 1)
                        .append("created_at", 1)
        , null, 0, 0);

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        for (ExamMetadata doc : packages) {
            String date = LocalDate.ofInstant(
                    Instant.ofEpochMilli(doc.getCreatedAt()),
                    ZoneId.systemDefault()
            ).format(formatter);

            xml.append("  <url>\n");
            xml.append("    <loc>https://e.irysc.com/buy/quiz/")
                    .append(doc.getTitle().replace(" ", "_").replaceAll("_+", "_"))
                    .append("</loc>\n");
            xml.append("    <lastmod>")
                    .append(date)
                    .append("</lastmod>\n");
            xml.append("    <changefreq>weekly</changefreq>\n");
            xml.append("    <priority>0.7</priority>\n");
            xml.append("  </url>\n");
        }
    }

    private void videoForSitemap(StringBuilder xml) {
        ArrayList<Document> videos = videoRepository.find(
                eq("visibility", true),
                new BasicDBObject("slug", 1).append("created_at", 1)
        );
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        for (Document doc : videos) {
            String date = LocalDate.ofInstant(
                    Instant.ofEpochMilli(doc.getLong("created_at")),
                    ZoneId.systemDefault()
            ).format(formatter);

            xml.append("  <url>\n");
            xml.append("    <loc>https://e.irysc.com/videos/")
                    .append(doc.getString("slug"))
                    .append("</loc>\n");
            xml.append("    <lastmod>")
                    .append(date)
                    .append("</lastmod>\n");
            xml.append("    <changefreq>monthly</changefreq>\n");
            xml.append("    <priority>0.6</priority>\n");
            xml.append("  </url>\n");
        }
    }

    private void userVideosForSitemap(StringBuilder xml) {
        ResponseEntity<ResponseDto<List<String>>> responseEntity = studentVideoService.distinctAuthors();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        String date = LocalDate.ofInstant(
                Instant.ofEpochMilli(1745168400000L),
                ZoneId.systemDefault()
        ).format(formatter);

        if(responseEntity == null || responseEntity.getBody() == null || responseEntity.getBody().getData() == null) return;

        for (String author : responseEntity.getBody().getData()) {
            xml.append("  <url>\n");
            xml.append("    <loc>https://e.irysc.com/user-videos/")
                    .append(author.replace(" ", "-").replaceAll("-+", "-"))
                    .append("</loc>\n");
            xml.append("    <lastmod>")
                    .append(date)
                    .append("</lastmod>\n");
            xml.append("    <changefreq>weekly</changefreq>\n");
            xml.append("    <priority>0.5</priority>\n");
            xml.append("  </url>\n");
        }
    }

    private void courseIntroductionForSitemap(StringBuilder xml) {
        ArrayList<Document> courses = courseIntroductionRepository.find(
                null, JUST_TITLE
        );
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        String date = LocalDate.ofInstant(
                Instant.ofEpochMilli(1745168400000L),
                ZoneId.systemDefault()
        ).format(formatter);

        String[] keys = {
                "introduction",
                "openQuiz",
                "package",
                "iryscQuiz",
                "advisor"
        };

        for (Document doc : courses) {
            for(String key : keys) {
                xml.append("  <url>\n");
                xml.append("    <loc>https://e.irysc.com/courseIntroduction/")
                        .append(key)
                        .append("/")
                        .append(doc.getString("title"))
                        .append("</loc>\n");
                xml.append("    <lastmod>")
                        .append(date)
                        .append("</lastmod>\n");
                xml.append("    <changefreq>weekly</changefreq>\n");
                xml.append("    <priority>0.8</priority>\n");
                xml.append("  </url>\n");
            }
        }
    }
}
