package irysc.gachesefid.Routes.API.Admin;

import static irysc.gachesefid.Utility.Utility.generateSuccessMsg;

import irysc.gachesefid.Dto.psychology.PsychologyPreviewRequest;
import irysc.gachesefid.Dto.psychology.PsychologySettingsRequest;
import irysc.gachesefid.Routes.Router;
import irysc.gachesefid.Service.psychology.PsychologyService;
import irysc.gachesefid.Validator.ObjectIdConstraint;
import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/admin/psychology")
@Validated
@RequiredArgsConstructor
public class AdminPsychologyAPIRoutes extends Router {

    private final PsychologyService psychologyService;

    @GetMapping
    public String list() {
        return generateSuccessMsg(psychologyService.list(true));
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable String id) {
        return generateSuccessMsg(psychologyService.detail(id));
    }

    @PostMapping("/{id}/preview")
    public String preview(@PathVariable String id, @RequestBody @Valid PsychologyPreviewRequest body) {
        return generateSuccessMsg(psychologyService.preview(id, body.toJson()));
    }

    @GetMapping("/{id}/settings")
    public String settings(@PathVariable String id) {
        return generateSuccessMsg(psychologyService.metadata(id, true));
    }

    @PutMapping("/{id}/settings")
    public String save(@PathVariable String id, @RequestBody @Valid PsychologySettingsRequest body) {
        return generateSuccessMsg(psychologyService.save(id, body));
    }

    @GetMapping("/{id}/participants")
    public String participants(
        @PathVariable @NotBlank String id,
        @RequestParam(defaultValue = "") String status,
        @RequestParam(defaultValue = "") String user,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(required = false) Long from,
        @RequestParam(required = false) Long to
    ) {
        return generateSuccessMsg(psychologyService.reports(id, status, user, page, from, to));
    }

    @GetMapping("/attempts/{id}")
    public String report(@PathVariable @ObjectIdConstraint ObjectId id) {
        return generateSuccessMsg(psychologyService.report(id));
    }

    @DeleteMapping("/{id}/media/{kind}")
    public String removeMedia(@PathVariable String id, @PathVariable String kind) {
        return generateSuccessMsg(psychologyService.removeMedia(id, kind));
    }

    @PostMapping("/{id}/media/{kind}")
    public String upload(@PathVariable String id, @PathVariable String kind, @RequestParam("file") MultipartFile file) {
        return generateSuccessMsg(psychologyService.uploadMedia(id, kind, file));
    }

    @GetMapping("/{id}/questions/{questionId}/image")
    public ResponseEntity<byte[]> adminQuestionImage(@PathVariable String id, @PathVariable String questionId) {
        return psychologyService.adminQuestionImage(id, questionId);
    }
}
