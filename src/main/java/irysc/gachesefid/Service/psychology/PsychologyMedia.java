package irysc.gachesefid.Service.psychology;

import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Main.GachesefidApplication.psychologyMediaRepository;

import java.io.IOException;
import java.io.InputStream;
import org.bson.Document;
import org.bson.types.Binary;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PsychologyMedia {

    @Cacheable(cacheNames = PsychologyCache.MEDIA, key = "#id + ':' + #kind", sync = true)
    public ResponseEntity<byte[]> media(String id, String kind) {
        if (!"cover".equals(kind) && !"banner".equals(kind)) throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST,
            "نوع تصویر نامعتبر است"
        );

        Document document = psychologyMediaRepository.find(and(
                eq("exam_code", id),
                eq("kind", kind))
        ).first();
        if (document != null) {
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_PNG)
                    .body(document.get("bytes", Binary.class).getData());
        }

        String resource = "psychology/covers/" + id + ".jpg";
        if (!new ClassPathResource(resource).exists()) resource = "psychology/promotional.png";

        return ResponseEntity.ok()
            .contentType(resource.endsWith(".jpg") ? MediaType.IMAGE_JPEG : MediaType.IMAGE_PNG)
            .body(readResource(resource));
    }

    @Cacheable(cacheNames = PsychologyCache.QUESTIONS, key = "#path", sync = true)
    public byte[] questionImage(String path) {
        if (
            path == null || !path.matches("raven/(standard|child|pro(/pre)?)/[1-9][0-9]*\\.png")
        ) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "تصویر سؤال پیدا نشد");
        return readResource("psychology/questions/" + path);
    }

    private byte[] readResource(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "تصویر پیدا نشد");
        }
    }
}
