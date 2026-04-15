package irysc.gachesefid.Service.admin;

import com.mongodb.client.model.Sorts;
import irysc.gachesefid.DB.VideoRepository;
import irysc.gachesefid.Dto.ResponseDto;
import irysc.gachesefid.Dto.video.SaveVideoDto;
import irysc.gachesefid.Dto.video.VideoFilterDto;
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
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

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

    public ResponseEntity<ResponseDto<VideoEntity>> save(
            ObjectId userId, SaveVideoDto dto,
            MultipartFile video, MultipartFile image
    ) {
        VideoUtil.checkDto(dto, video, image);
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
                .append("visibility", dto.isVisibility())
                .append("special", dto.isSpecial())
                .append("link", dto.getLink())
                .append("created_by", userId)
                .append("created_at", System.currentTimeMillis());

        if (video != null)
            VideoUtil.uploadVideo(newDoc, video, FFPROBE_COMMAND);

        String imageFilename;
        if (image != null) {
            imageFilename = FileUtils.uploadFile(
                    image, VideoRepository.FOLDER
            );
            if (imageFilename != null) {
                newDoc.append("pic", imageFilename);
            }
        }

        if(!newDoc.containsKey("pic")) {
            VideoUtil.extractImgFromVideoWithFFMPEG(newDoc, FFMPEG_COMMAND);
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

    public ResponseEntity<ResponseDto<VideoEntity>> update(
            ObjectId videoId, ObjectId userId, SaveVideoDto dto,
            MultipartFile videoFile, MultipartFile imageFile
    ) {
        Document video = videoRepository.findById(videoId);
        if (video == null)
            throw new InvalidFieldsException("incorrect id");

        if(imageFile != null) {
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

        if(videoFile != null) {
            VideoUtil.uploadVideo(video, videoFile, FFPROBE_COMMAND);
            if(imageFile == null)
                VideoUtil.extractImgFromVideoWithFFMPEG(video, FFMPEG_COMMAND);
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
                                .builderList(VideoEntity.class)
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
}
