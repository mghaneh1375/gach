package irysc.gachesefid.Service.admin;

import com.mongodb.client.model.Sorts;
import irysc.gachesefid.DB.VideoRepository;
import irysc.gachesefid.DB.VideoSeenRepository;
import irysc.gachesefid.Dto.ResponseDto;
import irysc.gachesefid.Dto.video.*;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Service.admin.model.VideoOrderBy;
import irysc.gachesefid.Service.admin.utility.VideoUtil;
import irysc.gachesefid.Utility.FileUtils;
import irysc.gachesefid.entity.video.VideoEntity;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Utility.StaticValues.*;

@Service
@RequiredArgsConstructor
public class AdminVideoService {

    @Value(value = "${static.server.url}")
    private String STATIC_SERVER_URL;

    @Value(value = "${ffmpeg.command}")
    private String FFMPEG_COMMAND;

    @Value(value = "${ffprobe.command}")
    private String FFPROBE_COMMAND;

    private final VideoRepository videoRepository;
    private final VideoSeenRepository videoSeenRepository;

    public ResponseEntity<ResponseDto<VideoEntity>> save(
            ObjectId userId, SaveVideoDto dto,
            MultipartFile image
    ) {
        VideoUtil.checkImg(image);
        Document newDoc = new Document("title", dto.getTitle())
                .append("slug", dto.getSlug())
                .append("caption", dto.getCaption())
                .append("priority", dto.getPriority())
                .append("tags", dto.getTags())
                .append("likes", 0)
                .append("dis_likes", 0)
                .append("rate", 0)
                .append("seen", 0)
                .append("distinct_seen", 0)
                .append("author", dto.getAuthor())
                .append("visibility", false)
                .append("special", dto.isSpecial())
                .append("link", dto.getLink())
                .append("created_by", userId)
                .append("created_at", System.currentTimeMillis());

        String imageFilename;
        if (image != null) {
            imageFilename = FileUtils.uploadFile(
                    image, VideoRepository.FOLDER
            );
            if (imageFilename != null) {
                newDoc.append("pic", imageFilename);
            }
        }

        videoRepository.insertOne(newDoc);
        return ResponseEntity.ok()
                .body(ResponseDto
                        .builder(VideoEntity.class)
                        .data(VideoUtil.convertDocToEntity(newDoc, STATIC_SERVER_URL + VideoRepository.FOLDER + "/"))
                        .status("ok")
                        .build()
                );
    }

    public void setVideo(ObjectId videoId, UploadCompleteRequest request) {
        Document video = videoRepository.findById(videoId);
        if (video == null) throw new InvalidFieldsException("id is incorrect");

        String filename = videoId.toString();
        String uploadDir = FileUtils.uploadDir + VideoRepository.CHUNK_FOLDER + videoId + "/";

        if (MAX_VIDEO_FILE_SIZE < request.getTotalChunks()) {
            for (int i = 0; i < request.getTotalChunks(); i++) {
                new File(uploadDir + i + ".part" + i).delete();
            }
            throw new InvalidFieldsException("Invalid totalChunks");
        }

        FileOutputStream fos;
        try {
            fos = new FileOutputStream(FileUtils.uploadDir + VideoRepository.FOLDER + "/" + filename + ".mp4");

            for (int i = 0; i < request.getTotalChunks(); i++) {
                File chunkFile = new File(uploadDir + i + ".part");
                Files.copy(chunkFile.toPath(), fos);
                chunkFile.delete();
            }

            new File(uploadDir).delete();
            fos.close();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        VideoUtil.uploadVideo(video, FFPROBE_COMMAND);

        if (!video.containsKey("pic")) {
            VideoUtil.extractImgFromVideoWithFFMPEG(video, FFMPEG_COMMAND);
        }

        video.put("visibility", request.isVisibility());
        videoRepository.replaceOneWithoutClearCache(videoId, video);
    }

    public void upload(
            ObjectId videoId, MultipartFile videoFile,
            int chunkIndex
    ) throws IOException {
        Document video = videoRepository.findById(videoId);
        if (video == null) throw new InvalidFieldsException("id is incorrect");

        String uploadDir = FileUtils.uploadDir + VideoRepository.CHUNK_FOLDER + videoId;
        Path dir = Paths.get(uploadDir);
        Files.createDirectories(dir);

        Path chunkPath = dir.resolve(chunkIndex + ".part");
        Files.deleteIfExists(chunkPath);
        videoFile.transferTo(chunkPath.toFile());
    }

    public ResponseEntity<ResponseDto<VideoEntity>> update(
            ObjectId videoId, ObjectId userId, SaveVideoDto dto,
            MultipartFile imageFile
    ) {
        Document video = videoRepository.findById(videoId);
        if (video == null)
            throw new InvalidFieldsException("incorrect id");

        if (imageFile != null) {
            if (imageFile.getSize() > ONE_MB) {
                throw new InvalidFieldsException(
                        String.format(
                                "حداکثر حجم مجاز برای تصویر ویدیو %d می باشد",
                                ONE_MB
                        )
                );
            }

            if (FileUtils.checkImageFile(imageFile) == null) {
                throw new InvalidFieldsException(
                        "فرمت فایل تصویر قفل معتبر نمی باشد"
                );
            }

            String imageFilename = FileUtils.uploadFile(
                    imageFile, VideoRepository.FOLDER
            );
            if (imageFilename == null)
                throw new InvalidFieldsException("unknown error");

            video.put("pic", imageFilename);
        }

        video.put("title", dto.getTitle());
        video.put("slug", dto.getSlug());
        video.put("caption", dto.getCaption());
        video.put("priority", dto.getPriority());
        video.put("tags", dto.getTags());
        video.put("author", dto.getAuthor());
        if (dto.getLink() != null)
            video.put("link", dto.getLink());
        video.put("visibility", dto.isVisibility());
        video.put("special", dto.isSpecial());
        List<Document> updates = (List<Document>) video.getOrDefault("updates", new ArrayList<>());
        updates.add(
                new Document("updated_by", userId)
                        .append("updated_at", System.currentTimeMillis())
        );

        video.put("updates", updates);
        videoRepository.replaceOneWithoutClearCache(videoId, video);

        return ResponseEntity.ok()
                .body(ResponseDto
                        .builder(VideoEntity.class)
                        .data(VideoUtil.convertDocToEntity(video, STATIC_SERVER_URL + VideoRepository.FOLDER + "/"))
                        .status("ok")
                        .build()
                );
    }

    public ResponseEntity<ResponseDto<List<VideoEntity>>> list(VideoFilterDto filterDto) {
        List<Bson> filter = new ArrayList<>();
        if (filterDto.getVisibility() != null) {
            filter.add(
                    eq("visibility", filterDto.getVisibility())
            );
        }

        if (filterDto.getSpecial() != null) {
            filter.add(
                    eq("special", filterDto.getSpecial())
            );
        }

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
        if (filterDto.getTitle() != null) {
            filter.add(
                    regex("title", Pattern.compile(Pattern.quote(filterDto.getTitle()), Pattern.CASE_INSENSITIVE))
            );
        }
        ArrayList<Document> videos = videoRepository.findLimited(
                filter.size() == 0 ? exists("_id") : and(filter),
                null,
                filterDto.getOrderBy() == null || filterDto.getOrderBy().equals(VideoOrderBy.DATE)
                        ? Sorts.orderBy(Sorts.ascending("priority"), Sorts.descending("created_at"))
                        : filterDto.getOrderBy().equals(VideoOrderBy.SEEN)
                        ? Sorts.orderBy(Sorts.descending("seen"), Sorts.ascending("priority"))
                        : Sorts.orderBy(Sorts.descending("rate"), Sorts.ascending("priority")),
                filterDto.getPageIndex() * VideoUtil.PER_PAGE, VideoUtil.PER_PAGE
        );

        String dir = STATIC_SERVER_URL + VideoRepository.FOLDER + "/";
        return ResponseEntity.ok()
                .body(
                        ResponseDto
                                .listBuilder(VideoEntity.class)
                                .data(
                                        videos
                                                .stream()
                                                .map(document -> VideoUtil.convertDocToEntity(document, dir))
                                                .collect(Collectors.toList())
                                )
                                .totalCount(
                                        filterDto.isNeedTotalSize()
                                                ? videoRepository.count(filter.size() == 0 ? null : and(filter))
                                                : null
                                )
                                .perPage(VideoUtil.PER_PAGE)
                                .status("ok")
                                .build()
                );
    }

    public void remove(ObjectId videoId) {
        videoRepository.deleteOneWithCleanRemove(videoId);
    }

    private ObjectId createObjectIdFromTimestamp(long timestampMillis, boolean isEndOfDay) {
        LocalDate date = Instant.ofEpochMilli(timestampMillis).atZone(ZoneOffset.UTC).toLocalDate();

        Instant instant;
        if (isEndOfDay) {
            instant = date.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).minusMillis(1);
        } else {
            instant = date.atStartOfDay().toInstant(ZoneOffset.UTC);
        }

        int seconds = (int) (instant.getEpochSecond());
        return new ObjectId(seconds, 0);
    }

    public ResponseEntity<ResponseDto<List<VideoStat>>> stats(ObjectId videoId, Long from, Long to) {
        List<Bson> filters = new ArrayList<>();
        if (videoId != null) {
            filters.add(eq("video_id", videoId));
        }
        if (from != null) {
            filters.add(gte("_id", createObjectIdFromTimestamp(from, false)));
        }
        if (to != null) {
            filters.add(lte("_id", createObjectIdFromTimestamp(to, true)));
        }

        return ResponseEntity.ok()
                .body(
                        ResponseDto
                                .listBuilder(VideoStat.class)
                                .data(
                                        videoSeenRepository
                                                .find(filters.size() == 0 ? null : and(filters), JUST_ID)
                                                .stream().map(document -> document.getObjectId("_id"))
                                                .map(objectId -> objectId.getDate().getTime())
                                                .map(aLong -> VideoStat.builder().createdAt(aLong).build())
                                                .collect(Collectors.toList())
                                )
                                .build()
                );
    }

    public ResponseEntity<ResponseDto<VideoReportDto>> report() {
        VideoReportDto statsDto = new VideoReportDto();
        String videoBaseDir = STATIC_SERVER_URL + VideoRepository.FOLDER + "/";

        ArrayList<Document> mostSeenVideos = videoRepository.findLimited(
                eq("visibility", true),
                null,
                Sorts.descending("seen"),
                0, 3
        );

        statsDto.setMostSeenVideos(mostSeenVideos
                .stream()
                .map(document -> VideoUtil.publicConvertDocToEntity(document, videoBaseDir).build())
                .collect(Collectors.toList())
        );

        ArrayList<Document> topVideos = videoRepository.findLimited(
                and(
                        eq("visibility", true),
                        exists("rate"),
                        gte("rate", 1)
                ),
                null,
                Sorts.descending("rate"),
                0, 3
        );

        statsDto.setTopVideos(topVideos
                .stream()
                .map(document -> VideoUtil.publicConvertDocToEntity(document, videoBaseDir).build())
                .collect(Collectors.toList())
        );

        statsDto.setMostSeenVideosInLastWeek(
                videoSeenRepository.getTopVideos()
        );

        return new ResponseEntity<>(
                ResponseDto
                        .builder(VideoReportDto.class)
                        .data(statsDto)
                        .build(),
                HttpStatus.OK
        );
    }
}
