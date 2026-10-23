package irysc.gachesefid.Service;

import com.mongodb.BasicDBObject;
import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.WriteModel;
import com.rometools.rome.feed.synd.SyndCategory;
import com.rometools.rome.feed.synd.SyndContent;
import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import irysc.gachesefid.DB.Repository;
import irysc.gachesefid.DB.VideoRepository;
import irysc.gachesefid.Utility.Utility;
import lombok.RequiredArgsConstructor;
import org.apache.commons.io.IOUtils;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.jsoup.Jsoup;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.FileUtils.uploadDir;
import static irysc.gachesefid.Utility.StaticValues.*;

@Component
@RequiredArgsConstructor
public class Scheduler {

    @Value(value = "${static.server.url}")
    private String STATIC_SERVER_URL;

    @Value(value = "${video.server.url}")
    private String VIDEO_SERVER_URL;

    @Value(value = "${ffmpeg.command}")
    private String FFMPEG_COMMAND;

    @Value(value = "${ffprobe.command}")
    private String FFPROBE_COMMAND;

    @Value(value = "${front_address}")
    private String FRONT_ADDRESS;

    @Value(value = "${transfer.free-content-session-to-videos.job.enable}")
    private Boolean transferFreeContentSessionToVideosJobEnable;

    private final GeneralCacheService generalCacheService;
    private final VideoRepository videoRepository;

    private final static String RSS_URL = "https://www.irysc.com/category/irysc-news/gachesefid/feed";

    @Scheduled(cron = "0 40 20 * * *")
    public void rss() {

        List<Document> news = new ArrayList<>();

        try {

            try (XmlReader reader = new XmlReader(new URL(RSS_URL))) {
                SyndFeed feed = new SyndFeedInput().build(reader);

                for (SyndEntry entry : feed.getEntries()) {

                    List<String> contents = entry.getContents().stream().map(SyndContent::getValue).collect(Collectors.toList());
                    String img = null;
                    int idx = 0;

                    while (img == null && idx < contents.size()) {
                        org.jsoup.nodes.Document html = Jsoup.parse(contents.get(idx));
                        Elements elements = html.getElementsByTag("img");

                        if (elements.size() > 0)
                            img = elements.get(0).attr("src");
                        idx++;
                    }

                    news.add(new Document()
                            .append("link", entry.getLink())
                            .append("description", entry.getDescription().getValue())
                            .append("title", entry.getTitle())
                            .append("date_ts", entry.getPublishedDate().getTime())
                            .append("date", Utility.getSolarDate(entry.getPublishedDate().getTime()))
                            .append("main_image", img)
                            .append("categories", entry.getCategories().stream().map(SyndCategory::getName).collect(Collectors.toList()))
                            .append("contents", contents)
                    );
                }
            }

            news.sort(Comparator.comparing(o -> o.getLong("date_ts"), Comparator.reverseOrder()));

            int today = Utility.getToday();

            rssRepository.deleteMany(eq("date", today));
            rssRepository.insertOne(new Document("news", news).append("today", today));

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Scheduled(cron = "0 0 */2 * * ?")
    public void refreshGeneralCache() {
        generalCacheService.getInfo();
    }

    @Scheduled(cron = "0 0 4 * * ?")
    public void removeExpiredAdviceRequests() {
        long curr = System.currentTimeMillis();
        contentRepository.deleteMany(and(
                and(
                        eq("answer", "accept"),
                        exists("paid_at", false),
                        lt("answer_at", curr - PAY_ADVICE_REQUEST_EXPIRATION_MSEC)
                )
        ));
        contentRepository.deleteMany(and(
                and(
                        eq("answer", "pending"),
                        lt("created_at", curr - ANSWER_ADVICE_REQUEST_EXPIRATION_MSEC)
                )
        ));
    }

    @Scheduled(cron = "0 30 4 * * ?")
    public void removeExpiredTeachSchedules() {
        teachScheduleRepository.deleteMany(and(
                exists("students", false),
                or(
                        and(
                                exists("start_at"),
                                lte("start_at", System.currentTimeMillis() - ONE_MONTH_MIL_SEC)
                        ),
                        and(
                                exists("end_date"),
                                lte("end_date", System.currentTimeMillis() - ONE_MONTH_MIL_SEC)
                        )
                )
        ));
    }

    @Scheduled(cron = "0 0 */1 * * ?")
    public void transferFreeVideos() {
        if (!transferFreeContentSessionToVideosJobEnable) return;

        ArrayList<Document> docs = contentRepository.find(
                eq("sessions.price", 0),
                new BasicDBObject("tags", 1)
                        .append("sessions", 1)
                        .append("teacher", 1)
                        .append("title", 1)
                        .append("description", 1)
                        .append("img", 1)
                        .append("slug", 1)
                        .append("users", 1)
        );

        ArrayList<Document> existVideos = videoRepository.find(null, null);
        List<String> existVideosName =
                existVideos.stream()
                        .map(document -> document.getString("title"))
                        .collect(Collectors.toList());

        ObjectId adminId =
                userRepository.findOne(eq("accesses", "admin"), JUST_ID)
                        .getObjectId("_id");

        for (Document content : docs) {
            content.getList("sessions", Document.class)
                    .stream()
                    .filter(session ->
                            session.get("price", Number.class).intValue() == 0 &&
                                    session.getBoolean("visibility") &&
                                    session.containsKey("chunk_at") &&
                                    session.get("chunk_at") != null
                    )
                    .forEach(session -> {
                        String videoTitle = content.get("title").toString().concat(" - ").concat(session.get("title").toString());
                        boolean skipProcessVideo = existVideosName.contains(videoTitle);

                        Double duration = null;
                        String filename = session.getString("video").split("\\.mp4")[0];

                        Document newDoc;
                        if (skipProcessVideo) {
                            newDoc = existVideos
                                    .stream()
                                    .filter(document -> document.getString("title").equals(videoTitle))
                                    .findFirst()
                                    .get();
                            duration = newDoc.containsKey("duration")
                                    ? newDoc.get("duration", Number.class).doubleValue()
                                    : 0
                            ;
                        } else {
                            newDoc = new Document();
                        }

                        ProcessBuilder processBuilder;
                        System.out.println("skipProcessVideo is " + skipProcessVideo);
                        if (!skipProcessVideo ||
                                !newDoc.containsKey("pic") ||
                                newDoc.get("pic") == null ||
                                newDoc.get("pic").toString().isEmpty()
                        ) {
                            System.out.println("start FFMpeg for pic");
                            processBuilder = new ProcessBuilder(
                                    FFMPEG_COMMAND,
                                    "-ss",
                                    "10",
                                    "-i",
                                    VIDEO_SERVER_URL + "videos/" + filename + "/playlist.m3u8",
                                    "-vframes",
                                    "1",
                                    "-q:v",
                                    "2",
                                    uploadDir + VideoRepository.FOLDER + "/" + filename + ".jpg"
                            );

                            processBuilder.redirectErrorStream(true);
                            try {
                                Process p = processBuilder.start();
                                readProcessOutput(p.getInputStream());
                                System.out.println("Success extract pic");
                            } catch (Exception x) {
                                System.out.println(x.getMessage());
                                x.printStackTrace();
                            }
                        }

                        if (!skipProcessVideo ||
                                !newDoc.containsKey("duration") ||
                                newDoc.get("duration") == null ||
                                newDoc.get("duration", Number.class).intValue() == 0
                        ) {
                            System.out.println("start FFProbe for duration");
                            processBuilder = new ProcessBuilder(
                                    FFPROBE_COMMAND,
                                    "-i",
                                    VIDEO_SERVER_URL + "videos/" + filename + "/playlist.m3u8",
                                    "-v",
                                    "quiet",
                                    "-show_entries",
                                    "format=duration",
                                    "-of",
                                    "csv=p=0"
                            );

                            processBuilder.redirectErrorStream(true);
                            try {
                                Process p = processBuilder.start();
                                BufferedReader reader =
                                        new BufferedReader(new InputStreamReader(p.getInputStream()));

                                String line = reader.readLine();
                                p.waitFor();

                                String result = line != null ? line.trim() : null;
                                System.out.println("result of process is " + result);
                                duration = result == null
                                        ? null
                                        : Double.parseDouble(result);
                            } catch (Exception x) {
                                System.out.println(x.getMessage());
                                x.printStackTrace();
                            }
                        }

                        System.out.println("Insert/updating");
                        if (!skipProcessVideo) {
                            newDoc.put("title", videoTitle);
                            newDoc.put("tags", content.getList("tags", String.class));
                            newDoc.put("pic", STATIC_SERVER_URL + VideoRepository.FOLDER + "/" + filename + ".jpg");
                            newDoc.put("link", VIDEO_SERVER_URL + "videos/" + session.getString("video").split("\\.mp4")[0] + "/playlist.m3u8");
                            newDoc.put("priority", 20);
                            newDoc.put("visibility", true);
                            newDoc.put("special", false);
                            newDoc.put("likes", 0);
                            newDoc.put("dis_likes", 0);
                            newDoc.put("seen", content.getList("users", Document.class).size());
                            newDoc.put("distinct_seen", 0);
                            newDoc.put("created_at", session.getLong("chunk_at"));
                            newDoc.put("created_by", adminId);
                        }

                        if (duration != null)
                            System.out.println("int value of duration is " + duration.intValue());

                        newDoc.put("author", Arrays.stream(content.getString("teacher").split("__")).collect(Collectors.toList()));
                        newDoc.put("duration", duration == null ? 0 : duration.intValue());
                        newDoc.put("slug", content.get("title").toString()
                                .concat("-")
                                .concat(session.get("title").toString())
                                .replaceAll("\\s+", "-")
                                .replaceAll("-+", "-"));

                        newDoc.put("is_for_packages", true);
                        newDoc.put("caption", session.getString("description")
                                .concat(String.format(
                                        "<a data-type='button' target='_blank' href='%s'>",
                                        FRONT_ADDRESS + "packages/" + content.getString("slug")
                                ))
                                .concat("تمام دوره رو ببین!")
                                .concat("</a>")
                                .concat("<p style='font-size: 16px; font-weight: bold; text-decoration: underline; color: goldenrod;'>اطلاعات دوره ")
                                .concat(content.getString("title"))
                                .concat("</p>")
                                .concat("<br />")
                                .concat(content.getString("description"))
                                .concat("<br />")
                        );

                        if (skipProcessVideo) {
                            System.out.println("replacing " + newDoc.getObjectId("_id"));
                            System.out.println("duration is " + newDoc.get("duration"));
                            videoRepository.replaceOneWithoutClearCache(newDoc.getObjectId("_id"), newDoc);
                        } else {
                            System.out.println("inserting new video record");
                            videoRepository.insertOne(newDoc);
                        }
                    });
        }
    }

    @Scheduled(cron = "0 57 23 * * *")
    public void removeExpiredUsersFromContent() {
        ArrayList<Document> contents = contentRepository.find(
                exists("users.0", true),
                new BasicDBObject("users", 1).append("_id", 1)
        );
        Long twoYearsAgo = System.currentTimeMillis() - 2 * ONE_YEAR_MIL_SEC;

        List<WriteModel<Document>> writes = new ArrayList<>();
        contents.forEach(content -> {
            List<Document> users = content.getList("users", Document.class);
            int oldSize = users.size();
            users.removeIf(document -> document.getLong("register_at") < twoYearsAgo);
            if(oldSize != users.size()) {
                writes.add(new UpdateOneModel<>(
                        eq("_id", content.getObjectId("_id")),
                        new BasicDBObject("$set", new BasicDBObject("users", users))
                ));
            }
        });

        if (writes.size() > 0) {
            contentRepository.bulkWrite(writes);
            Repository.clearCache(contentRepository.getTable());
        }
    }

    public static String readProcessOutput(InputStream inputStream) {
        try {
            return IOUtils.toString(inputStream, String.valueOf(StandardCharsets.UTF_8));
        } catch (IOException e) {
            e.printStackTrace();
        }

        return "err";
    }

    @Scheduled(cron = "0 */30 * * * *")
    @CacheEvict(value = "admin-dashboard-info", allEntries = true)
    public void evictAdminDashboardInfoCache() {
        System.out.println("admin-dashboard-info cache evicted");
    }
}
