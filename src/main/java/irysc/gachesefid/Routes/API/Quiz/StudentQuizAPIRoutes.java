package irysc.gachesefid.Routes.API.Quiz;


import static irysc.gachesefid.Utility.Utility.generateSuccessMsg;
import irysc.gachesefid.DB.SeparatedQuizRepository;
import static irysc.gachesefid.DB.ExamRepositories.examRepository;
import static irysc.gachesefid.DB.ExamRepositories.separatedExam;
import irysc.gachesefid.Controllers.Quiz.ExamAnswerSheetController;
import irysc.gachesefid.Controllers.Quiz.ExamAttemptController;
import irysc.gachesefid.Controllers.Content.StudentContentController;
import irysc.gachesefid.Controllers.Quiz.*;
import irysc.gachesefid.DB.Common;
import irysc.gachesefid.Exception.NotActivateAccountException;
import irysc.gachesefid.Exception.UnAuthException;
import irysc.gachesefid.Kavenegar.utils.PairValue;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.GeneralKindQuiz;
import irysc.gachesefid.Routes.Router;
import irysc.gachesefid.Utility.Authorization;
import irysc.gachesefid.Utility.Positive;
import irysc.gachesefid.Validator.EnumValidator;
import irysc.gachesefid.Validator.EnumValidatorImp;
import irysc.gachesefid.Validator.ObjectIdConstraint;
import irysc.gachesefid.Validator.StrongJSONConstraint;
import org.apache.commons.io.FileUtils;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import java.io.ByteArrayInputStream;
import java.io.File;

import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.JSON_NOT_ACCESS;
import static irysc.gachesefid.Utility.StaticValues.JSON_NOT_VALID_PARAMS;
import static irysc.gachesefid.Utility.Utility.convertPersian;
import static irysc.gachesefid.Utility.Utility.generateErr;

@RestController
@RequestMapping(path = "/quiz/public/")
@Validated
public class StudentQuizAPIRoutes extends Router {

    private Common selectDB(String mode) {

        return mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName()) ?
                        onlineStandQuizRepository :
                        mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()) ?
                                escapeQuizRepository :
                                mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName()) ?
                                        contentQuizRepository : schoolQuizRepository;
    }

    @GetMapping(value = "get/{mode}")
    @ResponseBody
    public String get(HttpServletRequest request,
                      @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                      @RequestParam(required = false) String tag,
                      @RequestParam(required = false) Boolean finishedIsNeeded,
                      @RequestParam(required = false) Boolean justRegistrable,
                      @RequestParam(required = false) Integer pageIndex,
                      @RequestParam(required = false) Integer pageSize,
                      @RequestParam(required = false) @Size(min = 2, max = 100) String key
    ) {
        boolean isAdmin = false;
        try {
            isAdmin = Authorization.isAdmin(getUserTokenInfo(request).getAccesses());
        } catch (Exception ignore) {
        }

        if (mode.equalsIgnoreCase(AllKindQuiz.IRYSC.getName()))
            return ExamController.getRegistrable(examRepository(mode), isAdmin, tag, finishedIsNeeded, key);

        if (mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()) ||
                mode.equalsIgnoreCase(AllKindQuiz.SCHOOL.getName())
        )
            return QuizController.getRegistrable(
                    mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName())
                            ? escapeQuizRepository
                            : schoolQuizRepository,
                    isAdmin, tag, finishedIsNeeded, key
            );

        if (isAdmin && mode.equalsIgnoreCase(AllKindQuiz.OPEN.getName())) {
//            if(pageIndex == null || pageSize == null)
//                return JSON_NOT_VALID_PARAMS;
            return OpenQuizController.getAllForAdmin(tag, pageIndex, pageSize, key);
        }

        return JSON_NOT_VALID_PARAMS;
    }

    @GetMapping(value = "getFinishedQuizzes")
    @ResponseBody
    public String getFinishedQuizzes() {
        return QuizController.getFinishedQuizzes();
    }

    @GetMapping(value = "getRecpForQuiz/{mode}/{quizId}")
    @ResponseBody
    public String getRecpForQuiz(HttpServletRequest request,
                                 @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                                 @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException, NotActivateAccountException {

        if (mode.equalsIgnoreCase(AllKindQuiz.CUSTOM.getName()))
            return StudentQuizController.getMyRecpForCustomQuiz(
                    quizId, getUserId(request)
            );

        return separatedExam(mode)
                ? StudentQuizController.getMyRecp(examRepository(mode), quizId, getUserId(request))
                : StudentQuizController.getMyRecp(mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName())
                        ? onlineStandQuizRepository
                        : schoolQuizRepository,
                quizId, getUserId(request)
        );
    }


    @GetMapping(value = "reviewQuiz/{mode}/{quizId}")
    @ResponseBody
    public String reviewQuiz(HttpServletRequest request,
                             @PathVariable String mode,
                             @PathVariable @ObjectIdConstraint ObjectId quizId,
                             @RequestParam(required = false, value = "sessionId") ObjectId sessionId
    ) throws UnAuthException {

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isWeakAdmin(userTokenInfo.getAccesses());

        if (!EnumValidatorImp.isValid(mode, AllKindQuiz.class) &&
                !mode.equalsIgnoreCase("pdf") &&
                !mode.equalsIgnoreCase("school_pdf")
        )
            return JSON_NOT_VALID_PARAMS;

        if (mode.equalsIgnoreCase("pdf"))
            mode = AllKindQuiz.IRYSC.getName();

        else if (mode.equalsIgnoreCase("school_pdf"))
            mode = AllKindQuiz.SCHOOL.getName();

        if (mode.equalsIgnoreCase(AllKindQuiz.CUSTOM.getName()))
            return StudentQuizController.reviewCustomQuiz(
                    quizId, userTokenInfo.getId()
            );

        if (mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName()))
            return isAdmin ? QuizController.reviewContentQuiz(quizId) :
                    sessionId != null ?
                            StudentContentController.reviewSessionQuiz(
                                    quizId, sessionId, userTokenInfo.getId()
                            ) :
                            StudentContentController.reviewFinalQuiz(
                                    quizId, userTokenInfo.getId()
                            );

        boolean isStudent = Authorization.isPureStudent(userTokenInfo.getAccesses());

        if (mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName()))
            return OnlineStandingController.reviewQuiz(
                    quizId, userTokenInfo.getId(), !isAdmin
            );

        if (mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()))
            return EscapeQuizController.reviewQuiz(
                    quizId, userTokenInfo.getId(), !isAdmin
            );

        return separatedExam(mode)
                ? StudentQuizController.reviewQuiz(examRepository(mode), quizId, isAdmin ? null : userTokenInfo.getId(), isStudent)
                : StudentQuizController.reviewQuiz(mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName())
                        ? onlineStandQuizRepository
                        : schoolQuizRepository,
                quizId, isAdmin ? null : userTokenInfo.getId(), isStudent
        );
    }


    @PutMapping(value = "rate/{mode}/{quizId}")
    @ResponseBody
    public String rate(HttpServletRequest request,
                       @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                       @PathVariable @ObjectIdConstraint ObjectId quizId,
                       @RequestBody @StrongJSONConstraint(params = {"rate"}, paramsType = {Positive.class}) String jsonStr
    ) throws UnAuthException, NotActivateAccountException {
        if (!separatedExam(mode) &&
                !mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName()) &&
                !mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName())
        )
            return JSON_NOT_VALID_PARAMS;

        JSONObject jsonObject = convertPersian(new JSONObject(jsonStr));
        if (jsonObject.getInt("rate") <= 0 || jsonObject.getInt("rate") > 5)
            return JSON_NOT_VALID_PARAMS;

        if (separatedExam(mode)) {
            SeparatedQuizRepository repository = examRepository(mode);
            ObjectId user = getUserId(request);
            if (repository.immutableMetadata(quizId) == null || !Boolean.TRUE.equals(repository.immutableMetadata(quizId).getVisibility())) return JSON_NOT_ACCESS;
            if (!repository.rate(quizId, user, jsonObject.getInt("rate"))) return JSON_NOT_ACCESS;
            return generateSuccessMsg(repository.immutableMetadata(quizId).getRate());
        }
        return StudentQuizController.rate(selectDB(mode),
                quizId, getUserId(request), jsonObject.getInt("rate")
        );

    }

    @GetMapping(value = "launch/{mode}/{quizId}")
    @ResponseBody
    public String launch(HttpServletRequest request,
                         @PathVariable @NotBlank String mode,
                         @PathVariable @ObjectIdConstraint ObjectId quizId,
                         @RequestParam(required = false, value = "sessionId") ObjectId sessionId
    ) throws UnAuthException, NotActivateAccountException {

        if (!EnumValidatorImp.isValid(mode, AllKindQuiz.class) &&
                !mode.equalsIgnoreCase("pdf") &&
                !mode.equalsIgnoreCase("school_pdf")
        )
            return JSON_NOT_VALID_PARAMS;

        if (mode.equalsIgnoreCase(AllKindQuiz.CUSTOM.getName()))
            return StudentQuizController.launchCustom(
                    quizId, getUserId(request)
            );

        if (mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName())) {

            if (sessionId == null)
                return StudentContentController.startFinalQuiz(
                        quizId, getUserId(request)
                );

            return StudentContentController.startSessionQuiz(
                    quizId, sessionId, getUserId(request)
            );
        }

        if (mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName()))
            return OnlineStandingController.launch(
                    quizId, getUserId(request)
            );

        if (mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()))
            return EscapeQuizController.launch(
                    quizId, getUserId(request)
            );

        if (mode.contains("pdf")) {
            UserTokenInfo userTokenInfo = getUserTokenInfo(request);
            if (Authorization.isAdmin(userTokenInfo.getAccesses()))
                return ExamAttemptController.launch(iryscQuizRepository, quizId, userTokenInfo.getId(), true);
            return StudentQuizController.launchPDFQuiz(schoolQuizRepository, quizId, userTokenInfo.getId());
        }
        if (separatedExam(mode))
            return ExamAttemptController.launch(examRepository(mode),
                    quizId, getUserId(request), false);
        return StudentQuizController.launch(schoolQuizRepository, quizId, getUserId(request));
    }

    @GetMapping(value = "getOnlineQuizRankingTable/{quizId}")
    @ResponseBody
    public String getOnlineQuizRankingTable(@PathVariable @ObjectIdConstraint ObjectId quizId) {
        return OnlineStandingController.getOnlineQuizRankingTable(quizId);
    }


    @GetMapping(value = "getMySubmits/{mode}/{quizId}")
    @ResponseBody
    public String getMySubmits(HttpServletRequest request,
                               @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                               @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        if (separatedExam(mode)) {
            return ExamAttemptController.getMySubmits(examRepository(mode), quizId, getUserId(request));
        }
        return StudentQuizController.getMySubmits(mode.equalsIgnoreCase(AllKindQuiz.SCHOOL.getName()) ? schoolQuizRepository : null,
                quizId, getUserId(request));
    }

    @GetMapping(path = "getMyQuestionPDF/{mode}/{quizId}")
    @ResponseBody
    public ResponseEntity<InputStreamResource> getMyQuestionPDF(HttpServletRequest request,
                                                                @PathVariable @EnumValidator(enumClazz = GeneralKindQuiz.class) String mode,
                                                                @PathVariable @ObjectIdConstraint ObjectId quizId)
            throws UnAuthException {
        File f;

        if (mode.equalsIgnoreCase(GeneralKindQuiz.IRYSC.getName()))
            f = StudentQuizController.getMyQuestionPDF(iryscQuizRepository, getUserId(request), quizId);
        else
            f = StudentQuizController.getMyQuestionPDF(schoolQuizRepository, getUserId(request), quizId);

        if (f == null)
            return null;

        try {
            InputStreamResource file = new InputStreamResource(
                    new ByteArrayInputStream(FileUtils.readFileToByteArray(f))
            );

            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=certificate_2.pdf")
                    .contentType(MediaType.parseMediaType("application/pdf"))
                    .body(file);
        } catch (Exception x) {
            System.out.println(x.getMessage());
        }

        return null;
    }


    @GetMapping(value = "myQuizzes")
    @ResponseBody
    public String myQuizzes(HttpServletRequest request,
                            @RequestParam(required = false) String mode,
                            @RequestParam(required = false) String status
    ) throws UnAuthException, NotActivateAccountException {
        Document user = getUserWithOutCheckCompleteness(request);
        return StudentQuizController.myQuizzes(
                user, mode, status
        );
    }

    @GetMapping(value = "mySchoolQuizzes")
    @ResponseBody
    public String mySchoolQuizzes(HttpServletRequest request,
                                  @RequestParam(value = "forAdvisor") boolean forAdvisor,
                                  @RequestParam(required = false) String status
    ) throws UnAuthException, NotActivateAccountException {
        Document user = getUserWithOutCheckCompleteness(request);
        return StudentQuizController.mySchoolQuizzes(
                user, status, forAdvisor
        );
    }

    @GetMapping(value = "myHWs")
    @ResponseBody
    public String myHWs(HttpServletRequest request,
                        @RequestParam(value = "forAdvisor") boolean forAdvisor,
                        @RequestParam(required = false) String status
    ) throws UnAuthException, NotActivateAccountException {
        Document user = getUserWithOutCheckCompleteness(request);
        return StudentQuizController.myHWs(
                user.getObjectId("_id"), status, forAdvisor
        );
    }

    @GetMapping(value = "myHW/{id}")
    @ResponseBody
    public String myHW(HttpServletRequest request,
                       @PathVariable @ObjectIdConstraint ObjectId id
    ) throws UnAuthException, NotActivateAccountException {
        Document user = getUserWithOutCheckCompleteness(request);
        return StudentQuizController.myHW(
                user.getObjectId("_id"), id
        );
    }

    @PostMapping(value = "/uploadHW/{hwId}")
    @ResponseBody
    public String uploadHW(HttpServletRequest request,
                           @PathVariable @ObjectIdConstraint ObjectId hwId,
                           @RequestBody MultipartFile file
    ) throws UnAuthException, NotActivateAccountException {

        if (file == null)
            return JSON_NOT_ACCESS;

        Document user = getUserWithOutCheckCompleteness(request);

        return SchoolQuizController.setAnswer(
                hwId, user.getObjectId("_id"),
                file
        );
    }

    @GetMapping(value = "/downloadHW/{hwId}")
    @ResponseBody
    public ResponseEntity<InputStreamResource> downloadHw(HttpServletRequest request,
                                                          @PathVariable @ObjectIdConstraint ObjectId hwId
    ) throws UnAuthException, NotActivateAccountException {

        Document user = getUserWithOutCheckCompleteness(request);

        PairValue p = SchoolQuizController.downloadHw(
                hwId, user.getObjectId("_id")
        );

        if (p == null)
            return null;

        File f = (File) p.getKey();

        try {
            InputStreamResource file = new InputStreamResource(
                    new ByteArrayInputStream(FileUtils.readFileToByteArray(f))
            );

            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + p.getValue().toString())
                    .contentType(MediaType.parseMediaType("application/octet-stream"))
                    .body(file);

        } catch (Exception x) {
            System.out.println(x.getMessage());
        }

        return null;

    }


    @PostMapping(value = "buyAdvisorQuiz/{quizId}")
    @ResponseBody
    public String buyAdvisorQuiz(HttpServletRequest request,
                                 @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException, NotActivateAccountException {
        Document user = getUserWithOutCheckCompleteness(request);
        return StudentQuizController.buyAdvisorQuiz(
                user.getObjectId("_id"), quizId, ((Number) user.get("money")).doubleValue()
        );
    }


    @GetMapping(value = "myCustomQuizzes")
    @ResponseBody
    public String myCustomQuizzes(HttpServletRequest request
    ) throws UnAuthException, NotActivateAccountException {
        return StudentQuizController.myCustomQuizzes(
                getUserId(request)
        );
    }

    @GetMapping(value = "/getMyAnswerSheet/{mode}/{quizId}")
    @ResponseBody
    public String getMyAnswerSheet(HttpServletRequest request,
                                   @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                                   @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        if (mode.equalsIgnoreCase(AllKindQuiz.CUSTOM.toString()))
            return AdminReportController.getStudentAnswerSheetCustomQuiz(
                    quizId, getUserId(request)
            );

        if (separatedExam(mode))
            return ExamAnswerSheetController.getStudentAnswerSheet(examRepository(mode),
                    null, quizId, getUserId(request));
        return mode.equalsIgnoreCase("school")
                ? AdminReportController.getStudentAnswerSheet(schoolQuizRepository, null, quizId, getUserId(request))
                : AdminReportController.getStudentAnswerSheet(selectDB(mode), null, quizId, getUserId(request));
    }

    @PostMapping(path = "buy")
    @ResponseBody
    public String buy(HttpServletRequest request,
                      @RequestBody @StrongJSONConstraint(
                              params = {"ids"},
                              paramsType = {JSONArray.class},
                              optionals = {"packageId", "code"},
                              optionalsType = {ObjectId.class, String.class}
                      )
                      @NotBlank String jsonStr
    ) throws UnAuthException, NotActivateAccountException {

        Document user = getUser(request);
        JSONObject jsonObject = convertPersian(new JSONObject(jsonStr));

        return StudentQuizController.buy(
                user.getObjectId("_id"),
                jsonObject.has("packageId") ?
                        new ObjectId(jsonObject.getString("packageId")) : null,
                jsonObject.getJSONArray("ids"),
                ((Number) user.get("money")).doubleValue(),
                user.getString("phone"),
                user.getString("mail"),
                user.getString("first_name") + " " + user.getString("last_name"),
                jsonObject.has("code") ?
                        jsonObject.getString("code") : null
        );
    }


    @DeleteMapping(value = "/leftTeam/{quizId}")
    @ResponseBody
    public String leftTeam(HttpServletRequest request,
                           @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        return OnlineStandingController.leftTeam(
                getUserId(request), quizId
        );
    }

    @PostMapping(path = "/updateOnlineQuizProfile/{id}")
    @ResponseBody
    public String updateOnlineQuizProfile(HttpServletRequest request,
                                          @PathVariable @ObjectIdConstraint ObjectId id,
                                          @RequestBody @StrongJSONConstraint(
                                                  params = {"teamName"},
                                                  paramsType = {String.class},
                                                  optionals = {"members"},
                                                  optionalsType = {JSONArray.class}
                                          ) @NotBlank String jsonStr
    ) throws UnAuthException {

        JSONObject jsonObject = convertPersian(new JSONObject(jsonStr));

        return StudentQuizController.updateOnlineQuizProfile(
                getUserId(request),
                id, jsonObject.getString("teamName"),
                jsonObject.has("members") ? jsonObject.getJSONArray("members") :
                        new JSONArray()
        );
    }

    @PostMapping(path = "buyOnlineQuiz/{id}")
    @ResponseBody
    public String buyOnlineQuiz(HttpServletRequest request,
                                @PathVariable @ObjectIdConstraint ObjectId id,
                                @RequestBody @StrongJSONConstraint(
                                        params = {"teamName"},
                                        paramsType = {String.class},
                                        optionals = {"code", "members"},
                                        optionalsType = {String.class, JSONArray.class}
                                )
                                @NotBlank String jsonStr
    ) throws UnAuthException, NotActivateAccountException {

        Document user = getUser(request);
        JSONObject jsonObject = convertPersian(new JSONObject(jsonStr));

        return StudentQuizController.buyOnlineQuiz(
                user.getObjectId("_id"),
                id,
                jsonObject.getString("teamName"),
                jsonObject.has("members") ? jsonObject.getJSONArray("members") : new JSONArray(),
                ((Number) user.get("money")).doubleValue(),
                user.getString("phone"),
                user.getString("mail"),
                user.getString("first_name") + " " + user.getString("last_name"),
                jsonObject.has("code") ?
                        jsonObject.getString("code") : null
        );
    }


    @PostMapping(path = "groupBuy")
    @ResponseBody
    public String groupBuy(
            HttpServletRequest request,
            @RequestBody @StrongJSONConstraint(
                    params = {"ids", "studentIds"},
                    paramsType = {JSONArray.class, JSONArray.class},
                    optionals = {"packageId", "code", "expectedPreview"},
                    optionalsType = {ObjectId.class, String.class, JSONObject.class}
            ) @NotBlank String jsonStr
    ) throws UnAuthException, NotActivateAccountException {
        return GroupQuizPurchaseController.buy(getUser(request), convertPersian(new JSONObject(jsonStr)));
    }

    @PostMapping(path = "groupBuy/preview")
    public String previewGroupPurchase(
            HttpServletRequest request,
            @RequestBody @StrongJSONConstraint(
                    params = {"ids", "studentIds"},
                    paramsType = {JSONArray.class, JSONArray.class},
                    optionals = {"packageId", "code"},
                    optionalsType = {ObjectId.class, String.class}
            ) @NotBlank String jsonStr
    ) throws UnAuthException, NotActivateAccountException {
        return GroupQuizPurchaseController.previewGroupPurchase(
                getUser(request),
                convertPersian(new JSONObject(jsonStr))
        );
    }

    @PutMapping(value = "/storeEscapeQuizAnswer/{quizId}/{questionId}")
    @ResponseBody
    public String storeAnswers(HttpServletRequest request,
                               @PathVariable @ObjectIdConstraint ObjectId quizId,
                               @PathVariable @ObjectIdConstraint ObjectId questionId,
                               @RequestBody @StrongJSONConstraint(
                                       params = {"answer"},
                                       paramsType = {Object.class}
                               ) @NotBlank String jsonStr
    ) throws UnAuthException {
        return EscapeQuizController.storeAnswer(
                quizId, questionId,
                getUserId(request), convertPersian(new JSONObject(jsonStr)).get("answer")
        );
    }


    @PutMapping(value = "/storeAnswers/{mode}/{quizId}")
    @ResponseBody
    public String storeAnswers(HttpServletRequest request,
                               @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                               @PathVariable @ObjectIdConstraint ObjectId quizId,
                               @RequestBody @StrongJSONConstraint(
                                       params = {}, paramsType = {},
                                       optionals = {"answers", "baseRevision", "requestId"}, optionalsType = {JSONArray.class, Number.class, String.class}
                               ) @NotBlank String jsonStr
    ) throws UnAuthException {

        JSONObject jsonObject = jsonStr == null || jsonStr.isEmpty() ?
                new JSONObject() : new JSONObject(jsonStr);

        if (!jsonObject.has("answers") || jsonObject.getJSONArray("answers").isEmpty()) {
            getUserId(request);
            return generateErr("هیچ پاسخی ارسال نشده است.", new PairValue("code", "EMPTY_ANSWERS"));
        }

        if (mode.equalsIgnoreCase(AllKindQuiz.CUSTOM.getName()))
            return StudentQuizController.storeCustomAnswers(
                    quizId, getUserId(request),
                    jsonObject.getJSONArray("answers")
            );

        if (mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName()))
            return StudentContentController.storeAnswers(
                    quizId, getUserId(request),
                    jsonObject.getJSONArray("answers")
            );

        if (separatedExam(mode))
            return ExamAttemptController.storeAnswers(examRepository(mode),
                    quizId, getUserId(request), jsonObject.getJSONArray("answers"), jsonObject);
        return StudentQuizController.storeAnswers(schoolQuizRepository, quizId, getUserId(request), jsonObject.getJSONArray("answers"), jsonObject);
    }


    @PutMapping(value = "/storeOnlineQuizAnswer/{quizId}/{questionId}")
    @ResponseBody
    public String storeOnlineQuizAnswer(HttpServletRequest request,
                                        @PathVariable @ObjectIdConstraint ObjectId quizId,
                                        @PathVariable @ObjectIdConstraint ObjectId questionId,
                                        @RequestBody @StrongJSONConstraint(
                                                params = {"answer"},
                                                paramsType = {Object.class}
                                        ) @NotBlank String jsonStr
    ) throws UnAuthException {
        return OnlineStandingController.storeAnswer(
                quizId, questionId,
                getUserId(request),
                new JSONObject(jsonStr).get("answer")
        );
    }


    @PutMapping(value = "/uploadAnswers/{mode}/{quizId}/{questionId}")
    @ResponseBody
    public String uploadAnswers(HttpServletRequest request,
                                @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                                @PathVariable @ObjectIdConstraint ObjectId quizId,
                                @PathVariable @ObjectIdConstraint ObjectId questionId,
                                @RequestParam("file") MultipartFile file,
                                @RequestParam(required = false) Long baseRevision,
                                @RequestParam(required = false) String requestId
    ) throws UnAuthException {
        if (!separatedExam(mode) &&
                !mode.equalsIgnoreCase(AllKindQuiz.SCHOOL.getName())
        )
            return JSON_NOT_VALID_PARAMS;

        JSONObject submission = new JSONObject().put("baseRevision", baseRevision).put("requestId", requestId);
        if (separatedExam(mode))
            return ExamAttemptController.uploadAnswers(examRepository(mode),
                    quizId, questionId, getUserId(request), file, submission);
        return StudentQuizController.uploadAnswers(schoolQuizRepository, quizId, questionId, getUserId(request), file, submission);
    }


    @PostMapping(path = "prepareCustomQuiz")
    @ResponseBody
    public String prepareCustomQuiz(HttpServletRequest request,
                                    @RequestBody @StrongJSONConstraint(
                                            params = {"filters", "name"},
                                            paramsType = {JSONArray.class, String.class}
                                    )
                                    @NotBlank String jsonStr
    ) throws UnAuthException {

        JSONObject jsonObject = new JSONObject(jsonStr);

        return StudentQuizController.prepareCustomQuiz(
                getUserId(request),
                jsonObject.getJSONArray("filters"),
                jsonObject.getString("name")
        );
    }

    @PostMapping(path = "payCustomQuiz/{id}")
    @ResponseBody
    public String payCustomQuiz(HttpServletRequest request,
                                @PathVariable @ObjectIdConstraint ObjectId id,
                                @RequestBody(required = false) @StrongJSONConstraint(
                                        params = {}, paramsType = {},
                                        optionals = {"offcode"},
                                        optionalsType = {String.class}
                                ) String jsonStr
    ) throws UnAuthException, NotActivateAccountException {
        return StudentQuizController.payCustomQuiz(
                getUser(request),
                id,
                (jsonStr == null || jsonStr.isEmpty()) ?
                        new JSONObject() :
                        new JSONObject(jsonStr)
        );
    }

}
