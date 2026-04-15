package irysc.gachesefid.Service.admin.utility;

import irysc.gachesefid.DB.VideoRepository;
import irysc.gachesefid.Dto.video.SaveVideoDto;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Utility.FileUtils;
import irysc.gachesefid.entity.video.VideoEntity;
import org.bson.Document;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;

import static irysc.gachesefid.Service.Scheduler.readProcessOutput;
import static irysc.gachesefid.Utility.FileUtils.*;
import static irysc.gachesefid.Utility.FileUtils.uploadDir;
import static irysc.gachesefid.Utility.StaticValues.*;

public class VideoUtil {
    public final static int PER_PAGE = 10;
    public final static int PUBLIC_PER_PAGE = 9;
    public static VideoEntity convertDocToEntity(Document doc, String dir) {
        return VideoUtil.publicConvertDocToEntity(doc, dir)
                .visibility(doc.getBoolean("visibility"))
                .priority(doc.getInteger("priority"))
                .distinctSeen(doc.getInteger("distinct_seen"))
                .distinctSeen(doc.getInteger("distinct_seen"))
                .link(doc.getString("link"))
                .createdAt(doc.getLong("created_at"))
                .build()
        ;
    }

    public static VideoEntity.VideoEntityBuilder publicConvertDocToEntity(Document doc, String dir) {
        return VideoEntity.builder()
                .title(doc.getString("title"))
                .slug(doc.getString("slug"))
                .author(doc.getString("author"))
                .caption(doc.getString("caption"))
                .likes(doc.getInteger("likes"))
                .disLikes(doc.getInteger("dis_likes"))
                .id(doc.getObjectId("_id"))
                .duration(doc.getInteger("duration"))
                .pic(doc.getString("pic").startsWith("http")
                        ? doc.getString("pic")
                        : dir + doc.getString("pic")
                )
                .seen(doc.getInteger("seen"))
                .createdAgo(calcCreatedAgo(doc.getLong("created_at")))
                .special(doc.getBoolean("special"))
                .tags(doc.getList("tags", String.class));
    }

    public static VideoEntity fullConvertDocToJson(Document doc, String dir) {
        return VideoUtil.publicConvertDocToEntity(doc, dir)
                .link(doc.getString("link"))
                .build();
    }

    private static String calcCreatedAgo(long data) {
        long diff = System.currentTimeMillis() - data;
        if(diff < ONE_MIN_MSEC) {
            return "لحظاتی پیش";
        }
        if(diff < ONE_HOUR_MIL_SEC) {
            return "1 ساعت پیش";
        }
        if(diff < ONE_DAY_MIL_SEC) {
            return String.format("%d ساعت پیش", diff / ONE_HOUR_MIL_SEC);
        }
        if(diff < ONE_WEEK_MIL_SEC) {
            return String.format("%d روز پیش", diff / ONE_DAY_MIL_SEC);
        }
        if(diff < ONE_MONTH_MIL_SEC) {
            return String.format("%d هفته پیش", diff / ONE_WEEK_MIL_SEC);
        }
        if(diff < ONE_YEAR_MIL_SEC) {
            return String.format("%d ماه پیش", diff / ONE_MONTH_MIL_SEC);
        }
        return String.format("%d سال پیش", diff / ONE_YEAR_MIL_SEC);
    }

    public static void checkDto(SaveVideoDto dto, MultipartFile video, MultipartFile image) {

        if(dto.getLink() == null && video == null)
            throw new InvalidFieldsException("لطفا لینک یا ویدیو را مشخص کنید");

        if(image != null) {
            if (image.getSize() > ONE_MB) {
                throw new InvalidFieldsException(
                        String.format(
                                "حداکثر حجم مجاز برای تصویر ویدیو %d می باشد",
                                ONE_MB
                        )
                );
            }

            if (FileUtils.checkImageFile(image) == null)
                throw new InvalidFieldsException(
                        "فرمت فایل تصویر قفل معتبر نمی باشد"
                );
        }

        if(video != null) {
            if (video.getSize() > MAX_VIDEO_FILE_SIZE)
                throw new InvalidFieldsException("حداکثر حجم مجاز، " + MAX_VIDEO_FILE_SIZE + " مگ است.");

            if (checkMultimediaFile(video) == null)
                throw new InvalidFieldsException("فرمت فایل ویدیو معتبر نمی باشد.");
        }
    }

    public static void uploadVideo(
            Document doc, MultipartFile video,
            String FFPROBE_COMMAND
    ) {
        String videoFilename = FileUtils.uploadFile(
                video, VideoRepository.FOLDER
        );
        if (videoFilename == null) {
            throw new InvalidFieldsException("unknown error");
        }
        doc.put("link", STATICS_SERVER + VideoRepository.FOLDER + "/" + videoFilename);
        Double duration = null;
        ProcessBuilder processBuilder = new ProcessBuilder(
                FFPROBE_COMMAND,
                "-i",
                doc.getString("link"),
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
            duration = result == null
                    ? null
                    : Double.parseDouble(result);
        } catch (Exception x) {
            System.out.println(x.getMessage());
            x.printStackTrace();
        }

        doc.put("duration", duration == null ? 0 : duration.intValue());
    }

    public static void extractImgFromVideoWithFFMPEG(
            Document doc, String FFMPEG_COMMAND
    ) {
        String imageFilename = System.currentTimeMillis() + ".jpg";
        ProcessBuilder processBuilder = new ProcessBuilder(
                FFMPEG_COMMAND,
                "-ss",
                "10",
                "-i",
                doc.getString("link"),
                "-vframes",
                "1",
                "-q:v",
                "2",
                DEV_MODE
                        ? uploadDir_dev + VideoRepository.FOLDER + "/" + imageFilename
                        : uploadDir + VideoRepository.FOLDER + "/" + imageFilename
        );

        processBuilder.redirectErrorStream(true);
        try {
            Process p = processBuilder.start();
            readProcessOutput(p.getInputStream());
        } catch (Exception x) {
            System.out.println(x.getMessage());
            x.printStackTrace();
        }

        doc.put("pic", STATICS_SERVER + VideoRepository.FOLDER + "/" + imageFilename);
    }
}
