package irysc.gachesefid.DB;

import com.mongodb.client.model.*;
import irysc.gachesefid.Main.GachesefidApplication;
import irysc.gachesefid.Utility.FileUtils;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static com.mongodb.client.model.Filters.eq;

@Component
@RequiredArgsConstructor
public class VideoRepository extends Common {

    public final static String FOLDER = "video_section";
    public final static String CHUNK_FOLDER = "video_chunk/";

    @Value(value = "${static.server.url}")
    private String STATIC_SERVER_URL;

    private final VideoLikesRepository videoLikesRepository;
    private final VideoSeenRepository videoSeenRepository;
    private final VideoBookmarkRepository videoBookmarkRepository;

    @Override
    @PostConstruct
    void init() {
        table = "video";
        secKey = "slug";
        documentMongoCollection = GachesefidApplication.mongoDatabase.getCollection(table);
    }

    @Override
    public void cleanRemove(Document doc) {
        if(doc.getString("link").startsWith(STATIC_SERVER_URL)) {
            String[] split = doc.getString("link").split(String.format("/%s/", FOLDER));
            FileUtils.removeFile(split[split.length - 1], FOLDER);
        }
        if(doc.getString("pic").startsWith(STATIC_SERVER_URL)) {
            String[] split = doc.getString("pic").split(String.format("/%s/", FOLDER));
            FileUtils.removeFile(split[split.length - 1], FOLDER);
        }
        else
            FileUtils.removeFile(doc.getString("pic"), FOLDER);

        videoSeenRepository.deleteMany(eq("video_id", doc.getObjectId("_id")));
        videoLikesRepository.deleteMany(eq("video_id", doc.getObjectId("_id")));
        videoBookmarkRepository.deleteMany(eq("video_id", doc.getObjectId("_id")));
        // todo: remove comments
    }
}
