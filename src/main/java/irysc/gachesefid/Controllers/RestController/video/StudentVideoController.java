package irysc.gachesefid.Controllers.RestController.video;

import irysc.gachesefid.Dto.ResponseDto;
import irysc.gachesefid.Dto.video.UserInfoDto;
import irysc.gachesefid.Dto.video.VideoFilterDto;
import irysc.gachesefid.Dto.video.VideoLikeOrDisDto;
import irysc.gachesefid.Exception.NotAccessException;
import irysc.gachesefid.Exception.UnAuthException;
import irysc.gachesefid.Routes.Router;
import irysc.gachesefid.Service.admin.model.VideoOrderBy;
import irysc.gachesefid.Service.admin.utility.VideoUtil;
import irysc.gachesefid.Service.video.StudentVideoService;
import irysc.gachesefid.Validator.ObjectIdConstraint;
import irysc.gachesefid.entity.video.VideoEntity;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.*;
import java.util.HashMap;
import java.util.List;

import static irysc.gachesefid.Utility.HttpReqRespUtils.getClientIpAddressIfServletRequestExist;

@RestController
@Validated
@RequestMapping("/public/video")
@RequiredArgsConstructor
public class StudentVideoController extends Router {

    private final StudentVideoService studentVideoService;

    @GetMapping(value = "distinctAuthors")
    @ResponseBody
    public ResponseEntity<ResponseDto<List<String>>> distinctAuthors() {
        return studentVideoService.distinctAuthors();
    }

    @GetMapping(value = "distinctTags")
    @ResponseBody
    public ResponseEntity<ResponseDto<List<String>>> distinctTags() {
        return studentVideoService.distinctTags();
    }

    @PostMapping(value = "list")
    @ResponseBody
    public ResponseEntity<ResponseDto<List<VideoEntity>>> list(
            HttpServletRequest request,
            @RequestBody @NotNull @Valid VideoFilterDto filterDto
    ) throws UnAuthException {
        return studentVideoService.list(getUserIdIfLogin(request), filterDto);
    }

    @PutMapping(value = "likeOrDislike/{videoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public ResponseEntity<ResponseDto<HashMap>> likeOrDislike(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId videoId,
            @RequestBody @NotNull VideoLikeOrDisDto dto
    ) throws UnAuthException, NotAccessException {
        return studentVideoService.likeOrDislike(
                getUserId(request), videoId, dto.isLikeOrDislike()
        );
    }

    @GetMapping(value = "get/{slug}")
    @ResponseBody
    public ResponseEntity<ResponseDto<VideoEntity>> get(
            HttpServletRequest request,
            @PathVariable @NotNull @Size(min = 2, max = 300) String slug
    ) throws UnAuthException, NotAccessException {
        return studentVideoService.get(
                getUserIdIfLogin(request), slug
        );
    }

    @GetMapping(value = "getAdv")
    @ResponseBody
    public ResponseEntity<ResponseDto<String>> getAdv() {
        return studentVideoService.getAdv();
    }

    @PutMapping(value = "setSeen/{videoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setSeen(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId videoId
    ) throws UnAuthException, NotAccessException {
        ObjectId idIfLogin = getUserIdIfLogin(request);
        studentVideoService.setSeen(
                idIfLogin == null
                        ? getClientIpAddressIfServletRequestExist(request)
                        : idIfLogin,
                videoId
        );
    }

    @PutMapping(value = "toggleBookmark/{videoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void bookmark(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId videoId
    ) throws UnAuthException, NotAccessException {
        studentVideoService.toggleBookmark(
                getUserId(request), videoId
        );
    }

    @GetMapping(value = "userVideos/{author}")
    @ResponseBody
    public ResponseEntity<ResponseDto<List<VideoEntity>>> userVideos(
            @PathVariable @NotBlank @Size(min = 3, max = 100) String author,
            @RequestParam(name = "pageIndex") @Min(0) @Max(10000) int pageIndex,
            @RequestParam(name = "needTotalSize") boolean needTotalSize
    ) {
        return studentVideoService.list(null,
                VideoFilterDto
                        .builder()
                        .author(author.replace("-", " "))
                        .pageIndex(pageIndex)
                        .perPage(VideoUtil.PUBLIC_PER_PAGE)
                        .needTotalSize(needTotalSize)
                        .orderBy(VideoOrderBy.DATE)
                        .build()
        );
    }

    @GetMapping(value = "userInfo/{author}")
    @ResponseBody
    public ResponseEntity<ResponseDto<UserInfoDto>> userInfo(
            @PathVariable @NotBlank @Size(min = 3, max = 100) String author
    ) {
        return studentVideoService.userInfo(author);
    }

}
