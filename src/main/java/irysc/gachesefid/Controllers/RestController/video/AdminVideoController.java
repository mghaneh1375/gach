package irysc.gachesefid.Controllers.RestController.video;

import com.fasterxml.jackson.core.JsonProcessingException;
import irysc.gachesefid.Dto.ResponseDto;
import irysc.gachesefid.Dto.video.*;
import irysc.gachesefid.Exception.UnAuthException;
import irysc.gachesefid.Routes.Router;
import irysc.gachesefid.Service.admin.AdminVideoService;
import irysc.gachesefid.Validator.ObjectIdConstraint;
import irysc.gachesefid.Validator.StrongJSONConstraint;
import irysc.gachesefid.entity.video.VideoEntity;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import java.io.IOException;
import java.util.List;

import static irysc.gachesefid.Main.GachesefidApplication.objectMapper;

@RestController
@Validated
@RequestMapping("/admin/video")
@RequiredArgsConstructor
public class AdminVideoController extends Router {

    private final AdminVideoService adminVideoService;

    @PostMapping(value = "save", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseBody
    public ResponseEntity<ResponseDto<VideoEntity>> save(
            HttpServletRequest request,
            @RequestPart(name = "form") @StrongJSONConstraint(
                    params = {
                            "title", "slug",
                            "author", "caption",
                            "tags", "priority",
                            "visibility", "special"
                    },
                    paramsType = {
                            String.class, String.class,
                            JSONArray.class, String.class,
                            JSONArray.class, Number.class,
                            Boolean.class, Boolean.class
                    },
                    optionals = {
                            "link",
                    },
                    optionalsType = {
                            String.class,
                    }
            ) @NotBlank String jsonStr,
            @RequestPart(name = "image", required = false) MultipartFile image
    ) throws UnAuthException, JsonProcessingException {
        return adminVideoService.save(
                getUserId(request), objectMapper.readValue(jsonStr, SaveVideoDto.class),
                image
        );
    }

    @PostMapping(value = "setVideo/{videoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setVideo(
            @PathVariable @ObjectIdConstraint ObjectId videoId,
            @RequestBody @NotNull @Valid UploadCompleteRequest request
    ) {
        adminVideoService.setVideo(videoId, request);
    }

    @PostMapping(value = "upload/chunk/{videoId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setVideo(
            @PathVariable @ObjectIdConstraint ObjectId videoId,
            @RequestParam("file") MultipartFile file,
            @RequestParam("chunkIndex") int chunkIndex
    ) throws IOException {
        adminVideoService.upload(videoId, file, chunkIndex);
    }

    @PutMapping(value = "update/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseBody
    public ResponseEntity<ResponseDto<VideoEntity>> update(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId id,
            @RequestPart(name = "form") @StrongJSONConstraint(
                    params = {
                            "title", "slug",
                            "author", "caption",
                            "tags", "priority",
                            "visibility", "special"
                    },
                    paramsType = {
                            String.class, String.class,
                            JSONArray.class, String.class,
                            JSONArray.class, Number.class,
                            Boolean.class, Boolean.class
                    },
                    optionals = {
                            "link",
                    },
                    optionalsType = {
                            String.class,
                    }
            ) @NotBlank String jsonStr,
            @RequestPart(name = "image", required = false) MultipartFile image
    ) throws UnAuthException, JsonProcessingException {
        return adminVideoService.update(id, getUserId(request),
                objectMapper.readValue(jsonStr, SaveVideoDto.class),
                image
        );
    }

    @DeleteMapping(value = "remove/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(
            @PathVariable @ObjectIdConstraint ObjectId id
    ) {
        adminVideoService.remove(id);
    }

    @PostMapping(value = "list")
    @ResponseBody
    public ResponseEntity<ResponseDto<List<VideoEntity>>> list(
            @RequestBody @NotNull @Valid VideoFilterDto filterDto
    ) {
        return adminVideoService.list(filterDto);
    }

    @GetMapping(value = "/stats/{videoId}")
    @ResponseBody
    public ResponseEntity<ResponseDto<List<VideoStat>>> stats(
            @PathVariable @ObjectIdConstraint ObjectId videoId,
            @RequestParam(value = "from", required = false) Long from,
            @RequestParam(value = "to", required = false) Long to
    ) {
        return adminVideoService.stats(videoId, from, to);
    }

    @GetMapping(value = "/total-stats")
    @ResponseBody
    public ResponseEntity<ResponseDto<List<VideoStat>>> stats(
            @RequestParam(value = "from", required = false) Long from,
            @RequestParam(value = "to", required = false) Long to
    ) {
        return adminVideoService.stats(null, from, to);
    }

    @GetMapping(value = "/report")
    @ResponseBody
    public ResponseEntity<ResponseDto<VideoReportDto>> report() {
        return adminVideoService.report();
    }
}
