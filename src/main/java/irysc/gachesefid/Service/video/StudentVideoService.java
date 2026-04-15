package irysc.gachesefid.Service.video;

import com.mongodb.client.model.Sorts;
import irysc.gachesefid.DB.*;
import irysc.gachesefid.Dto.ResponseDto;
import irysc.gachesefid.Dto.video.VideoFilterDto;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Exception.NotAccessException;
import irysc.gachesefid.Service.admin.model.VideoOrderBy;
import irysc.gachesefid.Service.admin.utility.VideoUtil;
import irysc.gachesefid.entity.video.VideoEntity;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;

import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Main.GachesefidApplication.contentConfigRepository;
import static irysc.gachesefid.Utility.StaticValues.*;

@Service
@RequiredArgsConstructor
public class StudentVideoService {

    @Value(value = "${static.server.url}")
    private String STATIC_SERVER_URL;

    private final VideoRepository videoRepository;
    private final VideoLikesRepository videoLikesRepository;
    private final VideoSeenRepository videoSeenRepository;
    private final VideoBookmarkRepository videoBookmarkRepository;

    public ResponseEntity<ResponseDto<HashMap>> likeOrDislike(
            ObjectId userId, ObjectId videoId, boolean likeOrDislike
    ) throws NotAccessException {
        Document video = videoRepository.findById(videoId);
        checkAccess(userId, video);

        Document doc = videoLikesRepository.findOne(
                and(
                        eq("user_id", userId),
                        eq("video_id", videoId)
                ), null
        );

        int totalRate = (Integer) video.getOrDefault("rate", 0);

        if (doc == null) {
            doc = new Document("user_id", userId)
                    .append("video_id", videoId);
        } else {
            totalRate -= doc.getBoolean("like_or_dis") ? 1 : -1;
            if(doc.getBoolean("like_or_dis"))
                video.put("likes", (Integer)video.getOrDefault("likes", 0) - 1);
            else
                video.put("dis_likes", (Integer)video.getOrDefault("dis_likes", 0) - 1);
        }

        totalRate += likeOrDislike ? 1 : -1;
        doc.put("act_at", System.currentTimeMillis());
        doc.put("like_or_dis", likeOrDislike);
        video.put("rate", totalRate);
        if(likeOrDislike)
            video.put("likes", (Integer)video.getOrDefault("likes", 0) + 1);
        else
            video.put("dis_likes", (Integer)video.getOrDefault("dis_likes", 0) + 1);

        if (doc.containsKey("_id")) {
            videoLikesRepository.replaceOneWithoutClearCache(
                    doc.getObjectId("_id"),
                    doc
            );
        } else {
            videoLikesRepository.insertOne(doc);
        }

        videoRepository.replaceOneWithoutClearCache(
                videoId,
                video
        );

        HashMap<String, Integer> hashMap = new HashMap();
        hashMap.put("likes", video.getInteger("likes"));
        hashMap.put("disLikes", video.getInteger("dis_likes"));

        return ResponseEntity.ok()
                .body(
                        ResponseDto
                                .builder(HashMap.class)
                                .status("ok")
                                .data(hashMap)
                                .build()
                );
    }

    public ResponseEntity<ResponseDto<List<VideoEntity>>> list(ObjectId userId, VideoFilterDto filterDto) {
        List<Bson> filter = new ArrayList<>();
        filter.add(
                eq("visibility", true)
        );
        if (filterDto.getAuthor() != null) {
            filter.add(
                    eq("author", filterDto.getAuthor())
            );
        }
        if (filterDto.getTag() != null) {
            filter.add(
                    eq("tags", filterDto.getTag())
            );
        }

        if (userId != null && filterDto.getJustBookmarked() != null
                && filterDto.getJustBookmarked()
        ) {
            filter.add(
                    in("_id",
                            videoBookmarkRepository
                                    .find(
                                            eq("user_id", userId),
                                            null
                                    )
                                    .stream()
                                    .map(document -> document.getObjectId("video_id"))
                                    .collect(Collectors.toList())
                    )
            );
        }

        ArrayList<Document> videos = videoRepository.findLimited(
                and(filter), null,
                filterDto.getOrderBy() == null || filterDto.getOrderBy().equals(VideoOrderBy.DATE)
                        ? Sorts.orderBy(Sorts.ascending("priority"), Sorts.descending("created_at"), Sorts.descending("_id"))
                        : filterDto.getOrderBy().equals(VideoOrderBy.SEEN)
                        ? Sorts.orderBy(Sorts.descending("seen"), Sorts.ascending("priority"))
                        : Sorts.orderBy(Sorts.descending("rate"), Sorts.ascending("priority")),
                filterDto.getPageIndex() * VideoUtil.PUBLIC_PER_PAGE, VideoUtil.PUBLIC_PER_PAGE
        );

        String dir = STATIC_SERVER_URL + VideoRepository.FOLDER + "/";
        List<VideoEntity> videoEntities = videos
                .stream()
                .map(document -> VideoUtil.publicConvertDocToEntity(document, dir).build())
                .collect(Collectors.toList());

        if (userId != null) {
            List<ObjectId> bookmarkedVideos = videoBookmarkRepository.find(
                    and(
                            eq("user_id", userId),
                            in("video_id", videos.stream().map(document -> document.getObjectId("_id")).collect(Collectors.toList()))
                    ),
                    null
            ).stream().map(document -> document.getObjectId("video_id")).collect(Collectors.toList());

            videoEntities.forEach(videoEntity -> {
                videoEntity.setIsBookmark(bookmarkedVideos.contains(videoEntity.getId()));
            });
        }

        return ResponseEntity.ok()
                .body(
                        ResponseDto
                                .builderList(VideoEntity.class)
                                .perPage(VideoUtil.PUBLIC_PER_PAGE)
                                .data(videoEntities)
                                .totalCount(
                                        filterDto.isNeedTotalSize()
                                                ? videoRepository.count(and(filter))
                                                : null
                                )
                                .build()
                );
    }

    private void checkAccess(ObjectId userId, Document video) throws NotAccessException {
        if (video == null)
            throw new InvalidFieldsException("incorrect id");

        if (!video.getBoolean("visibility")) {
            throw new NotAccessException();
        }

        if (video.getBoolean("special")) {
            // todo: check for special access
            throw new NotAccessException();
        }
    }

    public ResponseEntity<ResponseDto<VideoEntity>> get(
            ObjectId userId, String slug
    ) throws NotAccessException {
        Document video = videoRepository.findBySecKey(slug);
        checkAccess(userId, video);
        VideoEntity videoEntity =
                VideoUtil.fullConvertDocToJson(video, STATIC_SERVER_URL + VideoRepository.FOLDER + "/");

        if(userId != null) {
            videoEntity.setIsBookmark(videoBookmarkRepository.exist(
                    and(
                            eq("user_id", userId),
                            eq("video_id", videoEntity.getId())
                    )
            ));

            Document likeOrDisLike = videoLikesRepository.findOne(
                    and(
                            eq("user_id", userId),
                            eq("video_id", videoEntity.getId())
                    ),
                    null
            );
            videoEntity.setLikeOrDislike(likeOrDisLike == null
                    ? null
                    : likeOrDisLike.getBoolean("like_or_dis")
            );
        } else {
            videoEntity.setIsBookmark(false);
        }

        return ResponseEntity.ok()
                .body(
                        ResponseDto
                                .builder(VideoEntity.class)
                                .data(videoEntity)
                                .build()
                );
    }

    public void setSeen(ObjectId userId, ObjectId videoId) throws NotAccessException {
        Document video = videoRepository.findById(videoId);
        checkAccess(userId, video);

        if(userId != null) {
            if (!videoSeenRepository.exist(
                    and(
                            eq("video_id", videoId),
                            eq("user_id", userId)
                    )
            )) {
                videoSeenRepository.insertOne(
                        new Document("video_id", videoId)
                                .append("user_id", userId)
                );

                video.put("distinct_seen", video.getInteger("distinct_seen") + 1);
            }
        }

        video.put("seen", video.getInteger("seen") + 1);
        videoRepository.replaceOneWithoutClearCache(videoId, video);
    }

    public void toggleBookmark(ObjectId userId, ObjectId videoId) throws NotAccessException {
        Document video = videoRepository.findById(videoId);
        checkAccess(userId, video);

        Document document = videoBookmarkRepository.findOneAndDelete(
                and(
                        eq("video_id", videoId),
                        eq("user_id", userId)
                )
        );
        if (document == null) {
            videoBookmarkRepository.insertOne(
                    new Document("video_id", videoId)
                            .append("user_id", userId)
            );
        }
    }

    public ResponseEntity<ResponseDto<String>> getAdv() {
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
                return ResponseEntity.ok()
                        .body(
                                ResponseDto.builder(String.class)
                                        .data(
                                                STATICS_SERVER + ContentRepository.FOLDER + "/" + visible_advs.get(idx).getString("file")
                                        )
                                        .build()
                        );
            }
        }

        return ResponseEntity.ok()
                .body(
                        ResponseDto.builder(String.class)
                                .data("")
                                .build()
                );
    }

    public ResponseEntity<ResponseDto<List<String>>> distinctAuthors() {
        JSONArray jsonArray = videoRepository.distinctTags("author");
        return ResponseEntity.ok()
                .body(
                        ResponseDto
                                .builderList(String.class)
                                .status("ok")
                                .data(
                                        jsonArray
                                                .toList()
                                                .stream()
                                                .map(Object::toString)
                                                .collect(Collectors.toList())
                                )
                                .build()
                );
    }

    public ResponseEntity<ResponseDto<List<String>>> distinctTags() {
        JSONArray jsonArray = videoRepository.distinctTags("tags");
        return ResponseEntity.ok()
                .body(
                        ResponseDto
                                .builderList(String.class)
                                .status("ok")
                                .data(
                                        jsonArray
                                                .toList()
                                                .stream()
                                                .map(Object::toString)
                                                .collect(Collectors.toList())
                                )
                                .build()
                );
    }
}
