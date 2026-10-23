package irysc.gachesefid.DB;

import com.mongodb.client.model.*;
import irysc.gachesefid.Dto.video.TopVideoDto;
import irysc.gachesefid.Main.GachesefidApplication;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

import static irysc.gachesefid.Main.GachesefidApplication.objectMapper;

@Component
public class VideoSeenRepository extends Common {

    @Override
    @PostConstruct
    void init() {
        documentMongoCollection = GachesefidApplication.mongoDatabase.getCollection("video_seen");
    }

    public List<TopVideoDto> getTopVideos() {

        Date oneWeekAgo = Date.from(
                LocalDateTime.now()
                        .minusDays(7)
                        .atZone(ZoneId.systemDefault())
                        .toInstant()
        );
        ObjectId weekAgoObjectId = new ObjectId(oneWeekAgo);

        List<TopVideoDto> result = new ArrayList<>();
        List<Bson> pipeline = Arrays.asList(
                Aggregates.match(
                        Filters.gte("_id", weekAgoObjectId)
                ),
                Aggregates.group(
                        "$video_id",
                        Accumulators.sum("seenCount", 1)
                ),
                Aggregates.sort(Sorts.descending("seenCount")),
                Aggregates.limit(3),
                Aggregates.lookup(
                        "video",
                        "_id",
                        "_id",
                        "video"
                ),

                Aggregates.unwind("$video"),

                Aggregates.project(
                        Projections.fields(
                                Projections.computed("id", "$_id"),
                                Projections.computed("seen", "$seenCount"),
                                Projections.computed("title", "$video.title"),
                                Projections.computed("slug", "$video.slug"),
                                Projections.computed("author", "$video.author"),
                                Projections.computed("tags", "$video.tags"),
                                Projections.computed("pic", "$video.pic"),
                                Projections.computed("rate", "$video.rate"),
                                Projections.computed("likes", "$video.likes"),
                                Projections.computed("disLikes", "$video.dis_likes")
                        )
                )
        );

        documentMongoCollection.aggregate(pipeline)
                .forEach((Consumer<? super Document>) document ->  {
                    try {
                        result.add(
                                objectMapper.readValue(document.toJson(), TopVideoDto.class)
                        );
                    } catch (Exception ignore) {}
                });

        return result;
    }
}
