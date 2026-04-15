package irysc.gachesefid.DB;

import irysc.gachesefid.Main.GachesefidApplication;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

@Component
public class VideoLikesRepository extends Common {

    @Override
    @PostConstruct
    void init() {
        documentMongoCollection = GachesefidApplication.mongoDatabase.getCollection("video_likes");
    }
}
