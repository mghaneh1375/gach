package irysc.gachesefid.Routes.API.Quiz;

import static irysc.gachesefid.DB.ExamRepositories.examRepository;
import static irysc.gachesefid.DB.ExamRepositories.separatedExam;

import irysc.gachesefid.Controllers.Quiz.ExamPdfController;
import irysc.gachesefid.Controllers.Quiz.ExamController;
import irysc.gachesefid.Controllers.Quiz.ExamAnswerSheetController;
import irysc.gachesefid.Controllers.CommonController;
import irysc.gachesefid.Controllers.Quiz.*;
import irysc.gachesefid.DB.Common;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Exception.NotAccessException;
import irysc.gachesefid.Exception.NotActivateAccountException;
import irysc.gachesefid.Exception.UnAuthException;
import irysc.gachesefid.Models.*;
import irysc.gachesefid.Routes.Router;
import irysc.gachesefid.Utility.Authorization;
import irysc.gachesefid.Utility.Positive;
import irysc.gachesefid.Utility.Utility;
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
import javax.validation.constraints.*;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.List;

import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.JSON_NOT_ACCESS;
import static irysc.gachesefid.Utility.StaticValues.JSON_NOT_VALID_PARAMS;
import static irysc.gachesefid.Utility.Utility.convertPersian;
import static irysc.gachesefid.Utility.Utility.generateErr;


@RestController
@RequestMapping(path = "/quiz/manage")
@Validated
public class QuizAPIRoutes extends Router {

    private boolean isIRYSCQuiz(String mode) {
        return separatedExam(mode) ||
                mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName()) ||
                mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()) ||
                mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName());
    }

    private Common selectDB(String mode) {
        return mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName()) ?
                onlineStandQuizRepository :
                mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()) ?
                        escapeQuizRepository :
                        mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName()) ?
                                contentQuizRepository : schoolQuizRepository;
    }

    @PostMapping(value = "calQuestionsAgain/{quizId}")
    @ResponseBody
    public void calQuestionsAgain(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        QuizController.calcQuestionsAgain(quizId);
    }

    @PostMapping(value = "/createFromIRYSCQuiz/{quizId}")
    @ResponseBody
    public String createFromIRYSCQuiz(HttpServletRequest request,
                                      @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return OpenQuizController.createFromIRYSCQuiz(quizId);
    }

    @PostMapping(value = "/copy/{mode}/{quizId}")
    @ResponseBody
    public String copy(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestBody @StrongJSONConstraint(
                    params = {"title"},
                    paramsType = {String.class},
                    optionals = {
                            "start", "end", "startRegistry", "endRegistry",
                            "description"
                    },
                    optionalsType = {
                            Long.class, Long.class, Long.class, Long.class,
                            String.class
                    }
            ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        if (!separatedExam(mode))
            return JSON_NOT_ACCESS;

        Document user = getAdminPrivilegeUser(request);
        if (mode.equalsIgnoreCase(AllKindQuiz.OPEN.getName()))
            return OpenQuizController.copy(user.getObjectId("_id"), quizId, new JSONObject(jsonStr));

        return RegularQuizController.copy(
                user.getObjectId("_id"), quizId, new JSONObject(jsonStr)
        );
    }

    @PostMapping(value = "/store/{mode}")
    @ResponseBody
    public String store(HttpServletRequest request,
                        @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) @NotBlank String mode,
                        @RequestBody @StrongJSONConstraint(
                                params = {
                                        "title"
                                },
                                paramsType = {
                                        String.class
                                },
                                optionals = {
                                        "price", "permute",
                                        "description", "startRegistry",
                                        "endRegistry", "start",
                                        "end", "tags", "launchMode",
                                        "capacity", "minusMark",
                                        "backEn", "showResultsAfterCorrection",
                                        "topStudentsGiftCoin",
                                        "topStudentsGiftMoney",
                                        "topStudentsCount",
                                        "paperTheme", "database",
                                        "descAfter", "desc",
                                        "duration", // duration is in min format
                                        "showResultsAfterCorrectionNotLoginUsers",
                                        "isRegistrable", "isUploadable",
                                        "kind", "isQRNeeded", "priority",
                                        "payByStudent", "perTeam", "maxTeams",
                                        "maxTry", "shouldComplete"
                                },
                                optionalsType = {
                                        Positive.class, Boolean.class,
                                        String.class, Long.class,
                                        Long.class, Long.class,
                                        Long.class, JSONArray.class,
                                        LaunchMode.class, Positive.class,
                                        Boolean.class, Boolean.class,
                                        Boolean.class, Number.class,
                                        Positive.class, Positive.class,
                                        String.class, Boolean.class,
                                        String.class, String.class,
                                        Positive.class, Boolean.class,
                                        Boolean.class, Boolean.class,
                                        String.class, Boolean.class,
                                        Positive.class, Boolean.class,
                                        Positive.class, Positive.class,
                                        Positive.class, Boolean.class
                                }
                        ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {

        JSONObject jsonObject = Utility.convertPersian(new JSONObject(jsonStr));
        if (jsonObject.has("kind") &&
                !EnumValidatorImp.isValid(jsonObject.getString("kind"), KindQuiz.class) &&
                !jsonObject.getString("kind").equalsIgnoreCase("regularWithPDF")
        )
            return JSON_NOT_VALID_PARAMS;

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin) {
            if (mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName()))
                return OnlineStandingController.create(userTokenInfo.getId(), jsonObject);

            if (mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()))
                return EscapeQuizController.create(userTokenInfo.getId(), jsonObject);

            if (mode.equalsIgnoreCase(AllKindQuiz.IRYSC.getName())) {

                if (jsonObject.has("kind") &&
                        jsonObject.getString("kind").equalsIgnoreCase(KindQuiz.TASHRIHI.getName())
                )
                    return TashrihiQuizController.create(
                            userTokenInfo.getId(),
                            jsonObject, mode
                    );

                return RegularQuizController.create(
                        userTokenInfo.getId(),
                        jsonObject, mode, false,
                        jsonObject.has("kind") && jsonObject.getString("kind").equalsIgnoreCase("regularWithPDF")
                );
            }

            if (mode.equals(AllKindQuiz.OPEN.getName()))
                return OpenQuizController.create(userTokenInfo.getId(),
                        jsonObject
                );

            if (mode.equals(AllKindQuiz.CONTENT.getName()))
                return ContentQuizController.create(userTokenInfo.getId(),
                        jsonObject
                );
        }

        if (mode.equalsIgnoreCase(AllKindQuiz.SCHOOL.getName())) {
            return RegularQuizController.create(
                    userTokenInfo.getId(),
                    jsonObject, mode,
                    !isAdmin && Authorization.isAdvisor(userTokenInfo.getAccesses()),
                    jsonObject.has("kind") && jsonObject.getString("kind").equalsIgnoreCase("regularWithPDF")
            );
        }

        return JSON_NOT_VALID_PARAMS;
    }

    @PutMapping(value = "setPDFQuizQuestions/{quizId}/{qNo}")
    @ResponseBody
    public String setPDFQuizQuestions(HttpServletRequest request,
                                      @PathVariable @ObjectIdConstraint ObjectId quizId,
                                      @PathVariable @Min(1) @Max(100) int qNo,
                                      @RequestBody MultipartFile file
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin) {
            return ExamPdfController.setPDFQuizQuestions(
                    iryscQuizRepository,
                    quizId, qNo, file,
                    null
            );
        }
        return QuizController.setPDFQuizQuestions(
                schoolQuizRepository,
                quizId, qNo, file,
                userTokenInfo.getId()
        );
    }

    @PutMapping(value = "setPDFQuizInfo/{quizId}")
    @ResponseBody
    public String setPDFQuizInfo(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestBody @StrongJSONConstraint(
                    params = {"info"},
                    paramsType = {JSONArray.class}
            ) @NotBlank String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin) {
            return ExamPdfController.setPDFQuizInfo(
                    iryscQuizRepository,
                    quizId, null, new JSONObject(jsonStr).getJSONArray("info")
            );
        }
        return QuizController.setPDFQuizInfo(
                schoolQuizRepository,
                quizId, userTokenInfo.getId(), new JSONObject(jsonStr).getJSONArray("info")
        );
    }

    @GetMapping(value = "getGradesAndBranches/{quizId}")
    @ResponseBody
    public String getGradesAndBranches(HttpServletRequest request,
                                       @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin) {
            return ExamPdfController.getGradesAndBranches(
                    iryscQuizRepository,
                    quizId, null
            );
        }
        return QuizController.getGradesAndBranches(
                schoolQuizRepository,
                quizId, userTokenInfo.getId()
        );
    }

    @GetMapping(value = "getPDFQuizInfo/{quizId}")
    @ResponseBody
    public String getPDFQuizInfo(HttpServletRequest request,
                                 @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin) {
            return ExamPdfController.getPDFQuizInfo(
                    iryscQuizRepository,
                    quizId, null
            );
        }
        return QuizController.getPDFQuizInfo(
                schoolQuizRepository,
                quizId, userTokenInfo.getId()
        );
    }

    @PutMapping(value = "setPDFQuizSubjectsAndChoicesCount/{quizId}")
    @ResponseBody
    public String setPDFQuizSubjectsAndChoicesCount(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestBody MultipartFile file
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin) {
            return ExamPdfController.setPDFQuizSubjectsAndChoicesCount(
                    iryscQuizRepository,
                    quizId, file, null
            );
        }
        return QuizController.setPDFQuizSubjectsAndChoicesCount(
                schoolQuizRepository,
                quizId, file, userTokenInfo.getId()
        );
    }

    @GetMapping(value = "getPDFQuizAnswerSheet/{quizId}")
    @ResponseBody
    public String getPDFQuizAnswerSheet(HttpServletRequest request,
                                        @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin) {
            return ExamPdfController.getPDFQuizAnswerSheet(
                    iryscQuizRepository,
                    quizId
            );
        }
        return QuizController.getPDFQuizAnswerSheet(
                schoolQuizRepository,
                quizId, userTokenInfo.getId()
        );
    }

    @PutMapping(value = "setPDFQuizAnswerSheet/{quizId}")
    @ResponseBody
    public String setPDFQuizAnswerSheet(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestBody @StrongJSONConstraint(
                    params = {
                            "answers"
                    },
                    paramsType = {
                            JSONArray.class
                    }
            ) @NotBlank String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin) {
            return ExamPdfController.setPDFQuizAnswerSheet(
                    iryscQuizRepository,
                    quizId, null,
                    new JSONObject(jsonStr).getJSONArray("answers")
            );
        }
        return QuizController.setPDFQuizAnswerSheet(
                schoolQuizRepository,
                quizId, userTokenInfo.getId(),
                new JSONObject(jsonStr).getJSONArray("answers")
        );
    }

    @GetMapping(value = "getPDFQuizQuestions/{quizId}")
    @ResponseBody
    public String getQuizQuestions(HttpServletRequest request,
                                   @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin) {
            return ExamPdfController.getPDFQuizQuestions(
                    iryscQuizRepository,
                    quizId, null
            );
        }
        return QuizController.getPDFQuizQuestions(
                schoolQuizRepository,
                quizId, userTokenInfo.getId()
        );
    }

    @GetMapping(value = "getPDFQuizSubjects/{quizId}")
    @ResponseBody
    public String getPDFQuizSubjects(HttpServletRequest request,
                                     @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin) {
            return ExamPdfController.getPDFQuizSubjects(
                    iryscQuizRepository,
                    quizId, null
            );
        }
        return QuizController.getPDFQuizSubjects(
                schoolQuizRepository,
                quizId, userTokenInfo.getId()
        );
    }

    @PostMapping(value = "/edit/{mode}/{quizId}")
    @ResponseBody
    public String edit(HttpServletRequest request,
                       @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) @NotBlank String mode,
                       @PathVariable @ObjectIdConstraint ObjectId quizId,
                       @RequestBody @StrongJSONConstraint(
                               params = {},
                               paramsType = {},
                               optionals = {
                                       "title", "price", "permute",
                                       "description", "startRegistry",
                                       "endRegistry", "start",
                                       "end", "tags", "launchMode",
                                       "capacity", "minusMark",
                                       "backEn", "showResultsAfterCorrection",
                                       "topStudentsGiftCoin",
                                       "topStudentsGiftMoney",
                                       "topStudentsCount",
                                       "paperTheme", "database",
                                       "descAfter", "desc",
                                       "duration", // duration is in min format
                                       "visibility",
                                       "showResultsAfterCorrectionNotLoginUsers",
                                       "isRegistrable", "isUploadable",
                                       "kind", "isQRNeeded",
                                       "priority", "payByStudent",
                                       "perTeam", "maxTeams",
                                       "maxTry", "shouldComplete"
                               },
                               optionalsType = {
                                       String.class, Positive.class, Boolean.class,
                                       String.class, Long.class,
                                       Long.class, Long.class,
                                       Long.class, JSONArray.class,
                                       LaunchMode.class, Positive.class,
                                       Boolean.class, Boolean.class,
                                       Boolean.class, Number.class,
                                       Positive.class, Positive.class,
                                       String.class, Boolean.class,
                                       String.class, String.class,
                                       Positive.class, Boolean.class,
                                       Boolean.class, Boolean.class,
                                       Boolean.class, String.class,
                                       Boolean.class, Positive.class,
                                       Boolean.class, Positive.class,
                                       Positive.class, Positive.class, Boolean.class
                               }
                       ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {

        JSONObject jsonObject = Utility.convertPersian(new JSONObject(jsonStr));
        if (jsonObject.has("kind") && !EnumValidatorImp.isValid(jsonObject.getString("kind"), KindQuiz.class) &&
                !jsonObject.getString("kind").equalsIgnoreCase("regularWithPDF")
        )
            return JSON_NOT_VALID_PARAMS;

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && separatedExam(mode))
            return ExamController.update(examRepository(mode), null, quizId, jsonObject);

        if (isAdmin && isIRYSCQuiz(mode))
            return QuizController.update(
                    selectDB(mode), null, quizId,
                    jsonObject, false
            );


        return QuizController.update(
                schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(),
                quizId,
                Utility.convertPersian(new JSONObject(jsonStr)),
                !isAdmin && Authorization.isAdvisor(userTokenInfo.getAccesses())
        );
    }

    @GetMapping(value = "getAll/{mode}")
    @ResponseBody
    public String getAll(HttpServletRequest request,
                         @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) @NotBlank String mode,
                         @RequestParam(required = false, value = "name") String name,
                         @RequestParam(required = false, value = "kind") String kind,
                         @RequestParam(required = false, value = "startDateSolar") Long startDateSolar,
                         @RequestParam(required = false, value = "startDateSolarEndLimit") Long startDateSolarEndLimit,
                         @RequestParam(required = false, value = "startRegistryDateSolar") Long startRegistryDateSolar,
                         @RequestParam(required = false, value = "startRegistrySolarEndLimit") Long startRegistrySolarEndLimit
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isWeakAdmin(userTokenInfo.getAccesses());

        if (isAdmin) {
            if (separatedExam(mode)) {
                boolean open = mode.equalsIgnoreCase(AllKindQuiz.OPEN.getName());
                return ExamController.getAll(examRepository(mode), null,
                        name, open ? null : startDateSolar, open ? null : startDateSolarEndLimit,
                        open ? null : startRegistryDateSolar, open ? null : startRegistrySolarEndLimit,
                        kind
                );
            }

            if (mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName()))
                return QuizController.getAll(onlineStandQuizRepository, null,
                        name, startDateSolar, startDateSolarEndLimit,
                        startRegistryDateSolar, startRegistrySolarEndLimit,
                        kind
                );

            if (mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()))
                return QuizController.getAll(escapeQuizRepository, null,
                        name, startDateSolar, startDateSolarEndLimit,
                        startRegistryDateSolar, startRegistrySolarEndLimit,
                        kind
                );

            if (mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName()))
                return QuizController.getAll(contentQuizRepository, null,
                        name, null, null, null, null, null
                );

        }

        if (!mode.equalsIgnoreCase(AllKindQuiz.SCHOOL.getName()) &&
                !mode.equalsIgnoreCase(AllKindQuiz.HW.getName())
        )
            return JSON_NOT_VALID_PARAMS;

        return QuizController.getAll(
                mode.equalsIgnoreCase(AllKindQuiz.SCHOOL.getName()) ? schoolQuizRepository : hwRepository,
                userTokenInfo.getId(),
                name, startDateSolar, startDateSolarEndLimit,
                startRegistryDateSolar, startRegistrySolarEndLimit, kind
        );
    }

    @GetMapping(value = "/get/{mode}/{quizId}")
    @ResponseBody
    public String get(HttpServletRequest request,
                      @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                      @PathVariable @ObjectIdConstraint ObjectId quizId
    ) {
        boolean isAdmin = false;
        ObjectId userId = null;
        try {
            UserTokenInfo userTokenInfo = getUserTokenInfo(request);
            isAdmin = Authorization.isAdmin(userTokenInfo.getAccesses());
            userId = userTokenInfo.getId();
        } catch (Exception ignore) {
        }

        if (separatedExam(mode)) return ExamController.get(examRepository(mode), isAdmin ? null : "", quizId);

        if (isIRYSCQuiz(mode))
            return QuizController.get(selectDB(mode), isAdmin ? null : "", quizId);

        if (userId == null)
            return JSON_NOT_ACCESS;

        return QuizController.get(
                mode.equals(AllKindQuiz.HW.getName()) ? hwRepository : schoolQuizRepository,
                isAdmin ? null : userId, quizId
        );
    }


    @GetMapping(value = "/getLog/{mode}/{quizId}")
    @ResponseBody
    public String getLog(HttpServletRequest request,
                         @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                         @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {

        getAdminPrivilegeUserVoid(request);

        if (!mode.equalsIgnoreCase(AllKindQuiz.IRYSC.getName()) &&
                !mode.equalsIgnoreCase(AllKindQuiz.SCHOOL.getName())
        )
            return JSON_NOT_VALID_PARAMS;

        if (mode.equalsIgnoreCase(AllKindQuiz.IRYSC.getName()))
            return ExamController.getLog(iryscQuizRepository, quizId);
        return QuizController.getLog(
                schoolQuizRepository,
                quizId
        );
    }


    @PostMapping(value = "/toggleVisibility/{mode}/{quizId}")
    @ResponseBody
    public String toggleVisibility(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && separatedExam(mode)) return ExamController.toggleVisibility(examRepository(mode), null, quizId);

        if (isAdmin && isIRYSCQuiz(mode))
            return QuizController.toggleVisibility(selectDB(mode), null, quizId);

        return QuizController.toggleVisibility(
                mode.equalsIgnoreCase(AllKindQuiz.HW.getName()) ?
                        hwRepository : schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(), quizId
        );
    }

    @DeleteMapping(value = "/removeMember/{quizId}/{currMainMember}")
    @ResponseBody
    public String removeMember(HttpServletRequest request,
                               @PathVariable @ObjectIdConstraint ObjectId quizId,
                               @PathVariable @ObjectIdConstraint ObjectId currMainMember,
                               @RequestBody @StrongJSONConstraint(
                                       params = {
                                               "items"
                                       },
                                       paramsType = {
                                               JSONArray.class
                                       }
                               ) @NotBlank String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isEditor(userTokenInfo.getAccesses());

        return OnlineStandingController.removeMember(isAdmin ? null : userTokenInfo.getId(),
                quizId, currMainMember, new JSONObject(jsonStr).getJSONArray("items")
        );
    }

    @PutMapping(value = "/onlineStandingAddMember/{quizId}/{currMainMember}")
    @ResponseBody
    public String onlineStandingAddMember(HttpServletRequest request,
                                          @PathVariable @ObjectIdConstraint ObjectId quizId,
                                          @PathVariable @ObjectIdConstraint ObjectId currMainMember,
                                          @RequestBody @StrongJSONConstraint(
                                                  params = {
                                                          "items"
                                                  },
                                                  paramsType = {
                                                          JSONArray.class
                                                  }
                                          ) @NotBlank String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isEditor(userTokenInfo.getAccesses());

        return OnlineStandingController.addMember(isAdmin ? null : userTokenInfo.getId(),
                quizId, currMainMember, new JSONObject(jsonStr).getJSONArray("items")
        );
    }

    @PutMapping(value = "/changeMainMember/{quizId}/{currMainMember}")
    @ResponseBody
    public String changeMainMember(HttpServletRequest request,
                                   @PathVariable @ObjectIdConstraint ObjectId quizId,
                                   @PathVariable @ObjectIdConstraint ObjectId currMainMember,
                                   @RequestBody @StrongJSONConstraint(
                                           params = {
                                                   "items"
                                           },
                                           paramsType = {
                                                   JSONArray.class
                                           }
                                   ) @NotBlank String jsonStr
    ) {
        JSONObject jsonObject = new JSONObject(jsonStr);
        if (jsonObject.getJSONArray("items").length() != 1)
            return generateErr("لطفا تنها یک دانش آموز را انتخاب کنید");

        String id = jsonObject.getJSONArray("items").getString(0);
        if (!ObjectId.isValid(id))
            return JSON_NOT_VALID_PARAMS;

        return OnlineStandingController.changeMainMember(quizId, currMainMember, new ObjectId(id));
    }

    @PutMapping(value = "/onlineStandingForceRegistry/{quizId}")
    @ResponseBody
    public String onlineStandingForceRegistry(
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestBody @StrongJSONConstraint(
                    params = {"items", "paid", "teamName"},
                    paramsType = {JSONArray.class, Positive.class, String.class}
            ) @NotBlank String jsonStr
    ) {
        JSONObject jsonObject = Utility.convertPersian(new JSONObject(jsonStr));
        return OnlineStandingController.forceRegistry(quizId, jsonObject.getJSONArray("items"),
                jsonObject.getInt("paid"), jsonObject.getString("teamName")
        );
    }

    @PutMapping(value = "/forceRegistry/{mode}/{quizId}")
    @ResponseBody
    public String forceRegistry(HttpServletRequest request,
                                @PathVariable @ObjectIdConstraint ObjectId quizId,
                                @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                                @RequestBody @StrongJSONConstraint(
                                        params = {"items", "paid"},
                                        paramsType = {JSONArray.class, Positive.class}
                                ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        Document user;

        try {
            user = getQuizUser(request);
        } catch (Exception x) {
            user = getEditorPrivilegeUser(request);
        }

        boolean isAdmin = Authorization.isEditor(user.getList("accesses", String.class));

        JSONObject jsonObject = Utility.convertPersian(new JSONObject(jsonStr));
        JSONArray jsonArray = jsonObject.getJSONArray("items");
        int paid = jsonObject.getInt("paid");

        if (isAdmin && separatedExam(mode))
            return ExamController.forceRegistry(examRepository(mode), null, quizId, jsonArray, paid);

        if (isAdmin && isIRYSCQuiz(mode))
            return QuizController.forceRegistry(
                    selectDB(mode), null, quizId,
                    jsonArray, paid, false
            );

        return QuizController.forceRegistry(
                mode.equalsIgnoreCase(AllKindQuiz.HW.getName()) ? hwRepository : schoolQuizRepository,
                isAdmin ? null : user.getObjectId("_id"), quizId,
                jsonArray, paid, !isAdmin && Authorization.isAdvisor(user.getList("accesses", String.class))
        );
    }

    @DeleteMapping(value = "/forceDeportation/{mode}/{quizId}")
    @ResponseBody
    public String forceDeportation(HttpServletRequest request,
                                   @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                                   @PathVariable @ObjectIdConstraint ObjectId quizId,
                                   @RequestBody @StrongJSONConstraint(
                                           params = {"items"},
                                           paramsType = JSONArray.class
                                   ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {

        Document user;

        try {
            user = getQuizUser(request);
        } catch (Exception x) {
            user = getEditorPrivilegeUser(request);
        }

        boolean isAdmin = Authorization.isEditor(user.getList("accesses", String.class));
        JSONArray jsonArray = new JSONObject(jsonStr).getJSONArray("items");

        if (isAdmin && separatedExam(mode))
            return ExamController.forceDeportation(examRepository(mode), null, quizId, jsonArray);

        if (isAdmin && isIRYSCQuiz(mode))
            return QuizController.forceDeportation(selectDB(mode), null, quizId,
                    jsonArray);

        return QuizController.forceDeportation(
                mode.equalsIgnoreCase(AllKindQuiz.HW.getName()) ? hwRepository : schoolQuizRepository,
                isAdmin ? null : user.getObjectId("_id"), quizId,
                jsonArray
        );
    }

    @DeleteMapping(value = "/remove/{mode}")
    @ResponseBody
    public String remove(HttpServletRequest request,
                         @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                         @RequestBody @StrongJSONConstraint(
                                 params = {"items"},
                                 paramsType = {JSONArray.class}
                         ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isAdmin(userTokenInfo.getAccesses());

        JSONArray jsonArray = new JSONObject(jsonStr).getJSONArray("items");

        if (isAdmin && separatedExam(mode)) return ExamController.remove(examRepository(mode), null, jsonArray);

        if (isAdmin && isIRYSCQuiz(mode))
            return QuizController.remove(selectDB(mode), null, jsonArray);

        if (mode.equals(AllKindQuiz.SCHOOL.getName()))
            return QuizController.remove(schoolQuizRepository,
                    isAdmin ? null : userTokenInfo.getId(), jsonArray
            );

        return JSON_NOT_VALID_PARAMS;
    }


    @PostMapping(path = "finalizeQuizResult/{mode}/{quizId}")
    @ResponseBody
    public String finalizeQuizResult(HttpServletRequest request,
                                     @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                                     @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        if (separatedExam(mode)) return QuizController.finalizeQuizResult(quizId, examRepository(mode));
        return QuizController.finalizeQuizResult(quizId, selectDB(mode));
    }


    @PutMapping(path = "setCorrectorByStudentMode/{mode}/{quizId}/{correctorId}")
    @ResponseBody
    public String setCorrectorByStudentMode(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = GeneralKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @PathVariable @ObjectIdConstraint ObjectId correctorId,
            @RequestBody @StrongJSONConstraint(
                    params = {},
                    paramsType = {},
                    optionals = {"students"},
                    optionalsType = {JSONArray.class}
            ) String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());
        JSONArray jsonArray;

        if (jsonStr == null || jsonStr.isEmpty())
            jsonArray = new JSONArray();
        else {
            JSONObject jsonObject = new JSONObject(jsonStr);
            if (jsonObject.has("students"))
                jsonArray = jsonObject.getJSONArray("students");
            else
                jsonArray = new JSONArray();
        }

        if (isAdmin && mode.equalsIgnoreCase(GeneralKindQuiz.IRYSC.getName()))
            return ExamCorrectorController.setCorrectorByStudentMode(
                    iryscQuizRepository, null, quizId,
                    correctorId, jsonArray
            );

        return TashrihiQuizController.setCorrectorByStudentMode(schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(),
                quizId, correctorId, jsonArray
        );

    }


    @PutMapping(path = "setCorrectorByQuestionMode/{mode}/{quizId}/{correctorId}")
    @ResponseBody
    public String setCorrectorByQuestionMode(HttpServletRequest request,
                                             @PathVariable @EnumValidator(enumClazz = GeneralKindQuiz.class) String mode,
                                             @PathVariable @ObjectIdConstraint ObjectId quizId,
                                             @PathVariable @ObjectIdConstraint ObjectId correctorId,
                                             @RequestBody @StrongJSONConstraint(
                                                     params = {},
                                                     paramsType = {},
                                                     optionals = {"questions"},
                                                     optionalsType = {JSONArray.class}
                                             ) String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        JSONArray jsonArray;

        if (jsonStr == null || jsonStr.isEmpty())
            jsonArray = new JSONArray();
        else {
            JSONObject jsonObject = new JSONObject(jsonStr);
            if (jsonObject.has("questions"))
                jsonArray = jsonObject.getJSONArray("questions");
            else
                jsonArray = new JSONArray();
        }

        if (isAdmin && mode.equalsIgnoreCase(GeneralKindQuiz.IRYSC.getName()))
            return ExamCorrectorController.setCorrectorByQuestionMode(
                    iryscQuizRepository, null, quizId, correctorId, jsonArray
            );

        return TashrihiQuizController.setCorrectorByQuestionMode(schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(),
                quizId, correctorId, jsonArray
        );

    }

    @PutMapping(value = "resetEscapeQuiz/{quizId}/{stdId}")
    @ResponseBody
    public String resetEscapeQuiz(HttpServletRequest request,
                                  @PathVariable @ObjectIdConstraint ObjectId quizId,
                                  @PathVariable @ObjectIdConstraint ObjectId stdId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return EscapeQuizController.reset(quizId, stdId);
    }


    @GetMapping(value = "/participantPurchases/{mode}/{quizId}")
    @ResponseBody
    public String participantPurchases(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode
    ) throws UnAuthException {
        UserTokenInfo user = getUserTokenInfo(request);
        if (!separatedExam(mode)) return JSON_NOT_VALID_PARAMS;
        return QuizController.getParticipantPurchases(examRepository(mode),
                Authorization.isWeakAdmin(user.getAccesses()) ? null : user.getId(), quizId);
    }

    @GetMapping(value = "/getParticipants/{mode}/{quizId}")
    @ResponseBody
    public String getParticipants(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @RequestParam(value = "studentId", required = false) ObjectId studentId,
            @RequestParam(value = "justAbsents", required = false) Boolean justAbsents,
            @RequestParam(value = "justPresence", required = false) Boolean justPresence,
            @RequestParam(value = "justMarked", required = false) Boolean justMarked,
            @RequestParam(value = "justNotMarked", required = false) Boolean justNotMarked,
            @RequestParam(value = "justRated", required = false) Boolean justRated,
            @RequestParam(value = "pageIndex", required = false) Integer pageIndex,
            @RequestParam(value = "pageSize", required = false) Integer pageSize
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isWeakAdmin(userTokenInfo.getAccesses());

        if (isAdmin && (pageIndex != null || pageSize != null) &&
                separatedExam(mode))
            return QuizController.getParticipantPage(examRepository(mode), quizId, studentId, justMarked,
                    justNotMarked, justAbsents, justPresence, justRated, pageIndex, pageSize);

        if (isAdmin &&
                mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName())
        ) {
            return OnlineStandingController.getParticipants(
                    onlineStandQuizRepository, null,
                    quizId, studentId, justAbsents, justPresence
            );
        }

        if (isAdmin &&
                mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName())
        )
            return EscapeQuizController.getParticipants(quizId);

        if (isAdmin && separatedExam(mode))
            return QuizController.getParticipants(
                    examRepository(mode),
                    quizId, studentId, justMarked, justNotMarked, justAbsents, justPresence
            );

        if (isAdmin && (
                separatedExam(mode) ||
                        mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName())
        ))
            return QuizController.getParticipants(
                    selectDB(mode), null,
                    quizId, studentId, justMarked,
                    justNotMarked, justAbsents, justPresence
            );


        if (mode.equalsIgnoreCase(AllKindQuiz.HW.getName()))
            return SchoolQuizController.getParticipants(
                    isAdmin ? null : userTokenInfo.getId(),
                    quizId, justMarked,
                    justNotMarked, justAbsents, justPresence
            );

        return QuizController.getParticipants(
                schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(),
                quizId, studentId, justMarked,
                justNotMarked, justAbsents, justPresence
        );
    }

    @GetMapping(value = "getEscapeQuizGift/{quizId}")
    @ResponseBody
    public String getEscapeQuizGift(HttpServletRequest request,
                                    @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return EscapeQuizController.gifts(quizId);
    }

    @DeleteMapping(value = "removeEscapeQuizGift/{quizId}/{rank}")
    @ResponseBody
    public String removeEscapeQuizGift(HttpServletRequest request,
                                       @PathVariable @ObjectIdConstraint ObjectId quizId,
                                       @PathVariable @Min(1) int rank
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return EscapeQuizController.removeGift(quizId, rank);
    }


    @PostMapping(value = "addEscapeQuizGift/{quizId}")
    @ResponseBody
    public String addEscapeQuizGift(HttpServletRequest request,
                                    @PathVariable @ObjectIdConstraint ObjectId quizId,
                                    @RequestBody @StrongJSONConstraint(
                                            params = {"type", "rank"},
                                            paramsType = {GiftType.class, Positive.class},
                                            optionals = {
                                                    "useFor", "offCodeType",
                                                    "expireAt", "description",
                                                    "amount",
                                            },
                                            optionalsType = {
                                                    OffCodeSections.class, OffCodeTypes.class,
                                                    Long.class, String.class, Number.class,
                                            }
                                    ) @NotBlank String str
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return EscapeQuizController.addGift(quizId, convertPersian(new JSONObject(str)));
    }

    @PutMapping(path = "addAttach/{mode}/{quizId}")
    @ResponseBody
    public String addAttach(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @RequestBody(required = false) MultipartFile file
    ) throws UnAuthException {

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && separatedExam(mode)) return ExamController.addAttach(examRepository(mode), null, quizId, file);

        if (isAdmin && isIRYSCQuiz(mode))
            return QuizController.addAttach(selectDB(mode), null, quizId, file);

        return QuizController.addAttach(
                mode.equalsIgnoreCase(AllKindQuiz.HW.getName()) ? hwRepository : schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(), quizId, file
        );
    }

    @DeleteMapping(path = "removeAttach/{mode}/{quizId}")
    @ResponseBody
    public String removeAttach(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestParam(name = "attach") @NotBlank String attach
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (separatedExam(mode))
            return ExamController.removeAttach(examRepository(mode), isAdmin ? null : userTokenInfo.getId(), quizId, attach);
        return QuizController.removeAttach(
                mode.equalsIgnoreCase(AllKindQuiz.HW.getName()) ? hwRepository : schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(), quizId, attach
        );
    }

    @PutMapping(value = "/arrangeQuestions/{mode}/{quizId}")
    @ResponseBody
    public String arrangeQuestions(
            HttpServletRequest request,
            @PathVariable @NotBlank @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestBody @StrongJSONConstraint(
                    params = {"questionIds"},
                    paramsType = JSONArray.class
            ) @NotBlank String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()))
            return QuizController.arrangeEscapeQuizQuestions(quizId, new JSONObject(jsonStr));

        if (isAdmin && separatedExam(mode))
            return ExamController.arrangeQuestions(examRepository(mode), null, quizId, new JSONObject(jsonStr));

        if (isAdmin && isIRYSCQuiz(mode))
            return QuizController.arrangeQuestions(
                    selectDB(mode), null, quizId, new JSONObject(jsonStr)
            );

        return QuizController.arrangeQuestions(
                schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(), quizId, new JSONObject(jsonStr)
        );
    }

    @DeleteMapping(value = "/removeQuestionFromQuiz/{mode}/{quizId}")
    @ResponseBody
    public String removeQuestionFromQuiz(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestBody @StrongJSONConstraint(
                    params = {"items"}, paramsType = {JSONArray.class}
            ) @NotBlank String jsonStr
    ) throws UnAuthException {

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());
        JSONArray jsonArray = new JSONObject(jsonStr).getJSONArray("items");

        if (isAdmin && separatedExam(mode))
            return ExamController.removeQuestions(examRepository(mode), quizId, jsonArray);

        if (isAdmin && isIRYSCQuiz(mode)) {
            if (mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()))
                return EscapeQuizController.removeQuestions(quizId, jsonArray);

            return QuizController.removeQuestions(selectDB(mode), quizId, jsonArray);
        }

        // todo: consideration: userId ???
        return QuizController.removeQuestions(
                schoolQuizRepository, quizId, jsonArray
        );
    }

    @PostMapping(value = "/addBatchQuestionsToQuiz/{mode}/{quizId}")
    @ResponseBody
    public String addBatchQuestionsToQuiz(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestBody MultipartFile file
    ) throws UnAuthException {
        // todo: test authorization because same name
        if (file == null)
            return JSON_NOT_VALID_PARAMS;

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && separatedExam(mode))
            return ExamController.addBatchQuestionsToQuiz(examRepository(mode), null, quizId, file);

        if (isAdmin && isIRYSCQuiz(mode))
            return QuizController.addBatchQuestionsToQuiz(selectDB(mode), null, quizId, file);

        if (mode.equalsIgnoreCase(AllKindQuiz.SCHOOL.getName()))
            return QuizController.addBatchQuestionsToQuiz(
                    schoolQuizRepository,
                    isAdmin ? null : userTokenInfo.getId(),
                    quizId, file
            );

        return JSON_NOT_VALID_PARAMS;
    }

    @PutMapping(value = "/addBatchQuestionsToQuiz/{mode}/{quizId}")
    @ResponseBody
    public String addBatchQuestionsToQuiz(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestBody @StrongJSONConstraint(
                    params = {"items"}, paramsType = {JSONArray.class},
                    optionals = {"mark"}, optionalsType = {Positive.class}
            ) @NotBlank String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        JSONObject jsonObject = new JSONObject(jsonStr);
        JSONArray jsonArray = jsonObject.getJSONArray("items");
        double mark = jsonObject.has("mark") ? jsonObject.getNumber("mark").doubleValue() : 3;

        if (isAdmin && separatedExam(mode))
            return ExamController.addBatchQuestionsToQuiz(examRepository(mode), null, quizId, jsonArray, mark);

        if (isAdmin && isIRYSCQuiz(mode))
            return QuizController.addBatchQuestionsToQuiz(selectDB(mode), null, quizId, jsonArray, mark);

        if (mode.equalsIgnoreCase(GeneralKindQuiz.SCHOOL.getName()))
            return QuizController.addBatchQuestionsToQuiz(
                    schoolQuizRepository,
                    isAdmin ? null : userTokenInfo.getId(),
                    quizId, jsonArray, mark
            );

        return JSON_NOT_VALID_PARAMS;
    }


    @GetMapping(path = "generateQuestionPDF/{mode}/{quizId}")
    @ResponseBody
    public ResponseEntity<InputStreamResource> generateQuestionPDF(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = GeneralKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isWeakAdmin(userTokenInfo.getAccesses());

        File f;
        if (isAdmin && mode.equalsIgnoreCase(GeneralKindQuiz.IRYSC.getName()))
            f = QuizController.generateQuestionPDF(iryscQuizRepository, null, quizId);
        else
            f = QuizController.generateQuestionPDF(schoolQuizRepository, isAdmin ? null : userTokenInfo.getId(), quizId);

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

    @PutMapping(value = "/addQuestionToQuizzes/{mode}/{organizationCode}/{mark}")
    @ResponseBody
    public String addQuestionToQuizzes(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @NotBlank String organizationCode,
            @PathVariable Number mark,
            @RequestBody @StrongJSONConstraint(
                    params = {"items"}, paramsType = {JSONArray.class}
            ) @NotBlank String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        JSONObject jsonObject = new JSONObject(jsonStr);
        JSONArray jsonArray = jsonObject.getJSONArray("items");

        if (isAdmin && mode.equalsIgnoreCase(AllKindQuiz.IRYSC.getName()))
            return ExamController.addQuestionToQuizzes(organizationCode, iryscQuizRepository, null, jsonArray, mark.doubleValue());

        if (isAdmin && (
                mode.equalsIgnoreCase(GeneralKindQuiz.IRYSC.getName()) ||
                        mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName())
        ))
            return QuizController.addQuestionToQuizzes(organizationCode,
                    escapeQuizRepository,
                    null, jsonArray, mark.doubleValue()
            );

        if (mode.equalsIgnoreCase(GeneralKindQuiz.SCHOOL.getName()))
            return QuizController.addQuestionToQuizzes(
                    organizationCode, schoolQuizRepository, userTokenInfo.getId(),
                    jsonArray, mark.doubleValue()
            );

        return JSON_NOT_VALID_PARAMS;
    }

    @PutMapping(value = "/updateQuestionMark/{mode}/{quizId}/{questionId}/{mark}")
    @ResponseBody
    public String updateQuestionMark(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @PathVariable @ObjectIdConstraint ObjectId questionId,
            @PathVariable Number mark,
            @RequestParam(required = false, value = "canUpload") String canUpload
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && separatedExam(mode))
            return ExamController.updateQuestionMark(examRepository(mode), null, quizId, questionId, mark, canUpload);

        if (isAdmin && isIRYSCQuiz(mode))
            return QuizController.updateQuestionMark(selectDB(mode), null, quizId, questionId, mark, canUpload);

        return QuizController.updateQuestionMark(
                schoolQuizRepository, userTokenInfo.getId(),
                quizId, questionId, mark, canUpload
        );
    }


    @GetMapping(value = "/getCorrectors/{mode}/{quizId}")
    @ResponseBody
    public String getCorrectors(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isWeakAdmin(userTokenInfo.getAccesses());

        if (isAdmin && (
                separatedExam(mode) ||
                        mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName())
        ))
            return TashrihiQuizController.correctors(
                    selectDB(mode), null,
                    quizId
            );

        return TashrihiQuizController.correctors(
                schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(), quizId
        );
    }


    @GetMapping(value = "/getCorrector/{mode}/{quizId}/{correctorId}")
    @ResponseBody
    public String getCorrector(HttpServletRequest request,
                               @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                               @PathVariable @ObjectIdConstraint ObjectId quizId,
                               @PathVariable @ObjectIdConstraint ObjectId correctorId
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isWeakAdmin(userTokenInfo.getAccesses());

        if (isAdmin && (
                separatedExam(mode) ||
                        mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName())
        ))
            return TashrihiQuizController.corrector(
                    selectDB(mode), null,
                    quizId, correctorId
            );

        return TashrihiQuizController.corrector(
                schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(), quizId, correctorId
        );
    }


    @PostMapping(value = "/addCorrector/{mode}/{quizId}/{NID}")
    @ResponseBody
    public String addCorrector(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @PathVariable @NotBlank String NID
    ) throws UnAuthException {

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && (
                separatedExam(mode) ||
                        mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName())
        ))
            return TashrihiQuizController.addCorrector(
                    selectDB(mode), null,
                    quizId, NID
            );

        return TashrihiQuizController.addCorrector(
                schoolQuizRepository, isAdmin ? null : userTokenInfo.getId(),
                quizId, NID
        );
    }

    @DeleteMapping(value = "/removeCorrectors/{mode}/{quizId}")
    @ResponseBody
    public String removeCorrectors(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestBody @StrongJSONConstraint(
                    params = {"items"},
                    paramsType = {JSONArray.class}
            ) @NotBlank String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && (
                separatedExam(mode) ||
                        mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName())
        ))
            return TashrihiQuizController.removeCorrectors(
                    selectDB(mode), null,
                    quizId, new JSONObject(jsonStr).getJSONArray("items")
            );

        return TashrihiQuizController.removeCorrectors(
                schoolQuizRepository, isAdmin ? null : userTokenInfo.getId(), quizId,
                new JSONObject(jsonStr).getJSONArray("items")
        );
    }


    @GetMapping(value = "/fetchQuestions/{mode}/{quizId}")
    @ResponseBody
    public String fetchQuestions(HttpServletRequest request,
                                 @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                                 @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isWeakAdmin(userTokenInfo.getAccesses());

        if (isAdmin && separatedExam(mode)) return ExamController.fetchQuestions(examRepository(mode), null, quizId);

        if (isAdmin && isIRYSCQuiz(mode)) {
            if (mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()))
                return EscapeQuizController.fetchQuestions(quizId);

            return QuizController.fetchQuestions(
                    selectDB(mode), null, quizId
            );
        }

        return QuizController.fetchQuestions(
                schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(), quizId
        );
    }

    @PostMapping(value = "/createPackage")
    @ResponseBody
    public String createPackage(HttpServletRequest request,
                                @RequestBody @StrongJSONConstraint(
                                        params = {
                                                "minSelect", "offPercent",
                                                "title", "gradeId", "priority"
                                        },
                                        paramsType = {
                                                Positive.class, Positive.class,
                                                String.class, ObjectId.class, Positive.class
                                        },
                                        optionals = {"description", "lessonId"},
                                        optionalsType = {String.class, ObjectId.class}
                                ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return PackageController.createPackage(Utility.convertPersian(new JSONObject(jsonStr)));
    }

    @PutMapping(value = "/updatePackage/{packageId}")
    @ResponseBody
    public String updatePackage(HttpServletRequest request,
                                @PathVariable @ObjectIdConstraint ObjectId packageId,
                                @RequestBody @StrongJSONConstraint(
                                        params = {},
                                        paramsType = {},
                                        optionals = {
                                                "description", "minSelect",
                                                "offPercent", "title",
                                                "gradeId", "lessonId",
                                                "priority"
                                        },
                                        optionalsType = {
                                                String.class, Positive.class,
                                                Positive.class, String.class,
                                                ObjectId.class, ObjectId.class,
                                                Positive.class
                                        }
                                ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return PackageController.editPackage(packageId, Utility.convertPersian(new JSONObject(jsonStr)));
    }

    @PutMapping(value = "/addQuizzesToPackage/{packageId}")
    @ResponseBody
    public String addQuizzesToPackage(HttpServletRequest request,
                                      @PathVariable @ObjectIdConstraint ObjectId packageId,
                                      @RequestBody @StrongJSONConstraint(
                                              params = {"ids"},
                                              paramsType = {JSONArray.class}
                                      ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return PackageController.addQuizzesToPackage(
                packageId,
                new JSONObject(jsonStr).getJSONArray("ids")
        );
    }

    @DeleteMapping(value = "/removeQuizzesFromPackage/{packageId}")
    @ResponseBody
    public String removeQuizzesFromPackage(HttpServletRequest request,
                                           @PathVariable @ObjectIdConstraint ObjectId packageId,
                                           @RequestBody @StrongJSONConstraint(
                                                   params = {"ids"},
                                                   paramsType = {JSONArray.class}
                                           ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return PackageController.removeQuizzesFromPackage(
                packageId,
                new JSONObject(jsonStr).getJSONArray("ids")
        );
    }

    @DeleteMapping(value = "/removePackages")
    @ResponseBody
    public String removePackages(HttpServletRequest request,
                                 @RequestBody @StrongJSONConstraint(
                                         params = {"items"},
                                         paramsType = {JSONArray.class}
                                 ) @NotBlank String jsonStr
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return CommonController.removeAll(packageRepository,
                new JSONObject(jsonStr).getJSONArray("items"),
                null
        );
    }

    @GetMapping(value = "/getPackages")
    @ResponseBody
    public String getPackages(HttpServletRequest request,
                              @RequestParam(required = false, value = "quizId") ObjectId quizId,
                              @RequestParam(required = false, value = "gradeId") ObjectId gradeId,
                              @RequestParam(required = false, value = "lessonId") ObjectId lessonId,
                              @RequestParam(required = false, value = "quizSlug") String quizSlug
    ) {
        List<String> accesses = null;
        ObjectId userId = null;
        try {
            UserTokenInfo userTokenInfo = getUserTokenInfo(request);
            accesses = userTokenInfo.getAccesses();
            userId = userTokenInfo.getId();
        } catch (Exception ignore) {
        }

        return PackageController.getPackages(
                accesses, userId,
                gradeId, lessonId, null,
                quizId, quizSlug, null
        );
    }

    @GetMapping(value = "/getPackagesByTag/{mode}")
    @ResponseBody
    public String getPackagesByTag(
            HttpServletRequest request,
            @PathVariable @NotBlank String mode,
            @RequestParam(required = false, value = "tag") String tag
    ) {

        if (!mode.equals("OPEN") && !mode.equals("IRYSC"))
            throw new InvalidFieldsException("mode is not valid");

        ObjectId userId = null;
        try {
            UserTokenInfo userTokenInfo = getUserTokenInfo(request);
            userId = userTokenInfo.getId();
        } catch (Exception ignore) {
        }

        return mode.equals("OPEN") ?
                PackageController.getPackagesForOpenQuizByTag(
                        userId, tag
                ) :
                PackageController.getPackagesForIryscQuizByTag(
                        userId, tag
                );
    }

    @GetMapping(value = "/getPackage/{id}")
    @ResponseBody
    public String getPackage(HttpServletRequest request,
                             @PathVariable @ObjectIdConstraint ObjectId id
    ) {
        List<String> accesses = null;
        ObjectId userId = null;
        try {
            UserTokenInfo userTokenInfo = getUserTokenInfo(request);
            accesses = userTokenInfo.getAccesses();
            userId = userTokenInfo.getId();
        } catch (Exception ignore) {
        }

        return PackageController.getPackages(
                accesses, userId,
                null, null, id,
                null, null, null
        );
    }

    @GetMapping(value = "/getPackageBySlug/{packageSlug}")
    @ResponseBody
    public String getPackage(
            HttpServletRequest request,
            @PathVariable @NotNull @NotBlank @Size(min = 3, max = 100) String packageSlug
    ) {
        List<String> accesses = null;
        ObjectId userId = null;
        try {
            UserTokenInfo userTokenInfo = getUserTokenInfo(request);
            accesses = userTokenInfo.getAccesses();
            userId = userTokenInfo.getId();
        } catch (Exception ignore) {
        }

        return PackageController.getPackages(
                accesses, userId,
                null, null, null,
                null, null, packageSlug
        );
    }

    @GetMapping(value = "/getPackagesDigest")
    @ResponseBody
    public String getPackagesDigest(HttpServletRequest request,
                                    @RequestParam(required = false) ObjectId gradeId,
                                    @RequestParam(required = false) ObjectId lessonId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return PackageController.getPackagesDigest(
                gradeId, lessonId
        );
    }

    @GetMapping(value = "/getPackageQuizzes/{packageId}")
    @ResponseBody
    public String getPackageQuizzes(HttpServletRequest request,
                                    @PathVariable @ObjectIdConstraint ObjectId packageId
    ) {
        boolean isWeakAdmin = false;
        try {
            isWeakAdmin = Authorization.isWeakAdmin(getUserTokenInfo(request).getAccesses());
        } catch (Exception ignore) {
        }

        return PackageController.getPackageQuizzes(
                packageId, isWeakAdmin
        );
    }


    @GetMapping(value = "/getDistinctTags")
    @ResponseBody
    public String getDistinctTags() {
        return QuizController.getDistinctTags();
    }

    @GetMapping(value = "/getStudentAnswerSheet/{mode}/{quizId}/{studentId}")
    @ResponseBody
    public String getStudentAnswerSheet(HttpServletRequest request,
                                        @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                                        @PathVariable @ObjectIdConstraint ObjectId quizId,
                                        @PathVariable @ObjectIdConstraint ObjectId studentId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {

        Document user = getPrivilegeUser(request);

        if (mode.equalsIgnoreCase(AllKindQuiz.CUSTOM.getName()))
            return AdminReportController.getStudentAnswerSheetCustomQuiz(
                    quizId, studentId
            );

        Authorization.hasAccessToThisStudent(studentId, user.getObjectId("_id"));

        if (separatedExam(mode))
            return ExamAnswerSheetController.getStudentAnswerSheet(
                    examRepository(mode), null, quizId, studentId
            );

        return AdminReportController.getStudentAnswerSheet(
                schoolQuizRepository,
                null, quizId, studentId
        );
    }

    @GetMapping(value = "/getQuizAnswerSheets/{mode}/{quizId}")
    @ResponseBody
    public String getQuizAnswerSheets(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @RequestParam(required = false, value = "studentId") ObjectId studentId
    ) throws UnAuthException {

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isWeakAdmin(userTokenInfo.getAccesses());

        if (isAdmin && separatedExam(mode))
            return ExamAnswerSheetController.getQuizAnswerSheets(examRepository(mode),
                    null, quizId, studentId);

        if (isAdmin && isIRYSCQuiz(mode))
            return AdminReportController.getQuizAnswerSheets(
                    selectDB(mode), null, quizId, studentId
            );

        return AdminReportController.getQuizAnswerSheets(
                schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(),
                quizId, studentId
        );
    }

    @GetMapping(value = "/getQuizAnswerSheet/{mode}/{quizId}")
    @ResponseBody
    public String getQuizAnswerSheet(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isWeakAdmin(userTokenInfo.getAccesses());

        if (separatedExam(mode)) return ExamAnswerSheetController.getQuizAnswerSheet(examRepository(mode), isAdmin ? null : userTokenInfo.getId(), quizId);
        return QuizController.getQuizAnswerSheet(
                selectDB(mode),
                isAdmin ? null : userTokenInfo.getId(), quizId
        );
    }

    @PostMapping(value = "/setQuizAnswerSheet/{mode}/{quizId}/{userId}")
    @ResponseBody
    public String setQuizAnswerSheet(HttpServletRequest request,
                                     @PathVariable @EnumValidator(enumClazz = GeneralKindQuiz.class) String mode,
                                     @PathVariable @ObjectIdConstraint ObjectId quizId,
                                     @PathVariable @ObjectIdConstraint ObjectId userId,
                                     @RequestBody MultipartFile file
    ) throws UnAuthException {

        if (file == null)
            return JSON_NOT_VALID_PARAMS;

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && mode.equalsIgnoreCase(GeneralKindQuiz.IRYSC.getName()))
            return ExamAnswerSheetController.setQuizAnswerSheet(
                    iryscQuizRepository, null, quizId, userId, file
            );

        return QuizController.setQuizAnswerSheet(
                schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(),
                quizId, userId, file
        );
    }

    @PutMapping(value = "/storeAnswers/{mode}/{quizId}/{userId}")
    @ResponseBody
    public String storeAnswers(HttpServletRequest request,
                               @PathVariable @EnumValidator(enumClazz = GeneralKindQuiz.class) String mode,
                               @PathVariable @ObjectIdConstraint ObjectId quizId,
                               @PathVariable @ObjectIdConstraint ObjectId userId,
                               @RequestBody @StrongJSONConstraint(
                                       params = {"answers"},
                                       paramsType = {JSONArray.class}
                               ) @NotBlank String jsonStr
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && mode.equalsIgnoreCase(GeneralKindQuiz.IRYSC.getName()))
            return ExamAttemptController.replaceAnswers(
                    iryscQuizRepository, null, quizId,
                    userId, new JSONObject(jsonStr).getJSONArray("answers")
            );

        return QuizController.storeAnswers(
                schoolQuizRepository,
                isAdmin ? null : userTokenInfo.getId(),
                quizId, userId, new JSONObject(jsonStr).getJSONArray("answers")
        );
    }

    @PutMapping(value = "/createTaraz/{mode}/{quizId}")
    @ResponseBody
    public String createTaraz(HttpServletRequest request,
                              @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                              @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws UnAuthException {
        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isAdmin(userTokenInfo.getAccesses());

        if (separatedExam(mode)) {
            return QuizController.createTaraz(examRepository(mode),
                    isAdmin ? null : userTokenInfo.getId(), quizId);
        }

        return QuizController.createTaraz(isAdmin ? null : userTokenInfo.getId(), quizId);
    }


    @PutMapping(value = "/resetStudentQuizEntryTime/{mode}/{quizId}/{userId}")
    @ResponseBody
    public String resetStudentQuizEntryTime(HttpServletRequest request,
                                            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                                            @PathVariable @ObjectIdConstraint ObjectId quizId,
                                            @PathVariable @ObjectIdConstraint ObjectId userId
    ) throws UnAuthException {

        UserTokenInfo userTokenInfo = getUserTokenInfo(request);
        boolean isAdmin = Authorization.isContent(userTokenInfo.getAccesses());

        if (isAdmin && separatedExam(mode))
            return ExamController.resetStudentQuizEntryTime(
                    examRepository(mode), null, quizId,
                    userId
            );

        if (mode.equalsIgnoreCase(AllKindQuiz.SCHOOL.getName()))
            return QuizController.resetStudentQuizEntryTime(
                    schoolQuizRepository,
                    isAdmin ? null : userTokenInfo.getId(),
                    quizId, userId
            );

        return JSON_NOT_VALID_PARAMS;
    }


    @GetMapping(value = "rates/{mode}/{id}")
    @ResponseBody
    public String rates(HttpServletRequest request,
                        @PathVariable @EnumValidator(enumClazz = GeneralKindQuiz.class) String mode,
                        @PathVariable @ObjectIdConstraint ObjectId id
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        return ExamController.rates(mode.equalsIgnoreCase(
                GeneralKindQuiz.IRYSC.getName()) ? iryscQuizRepository :
                openQuizRepository, id
        );
    }
}

