package irysc.gachesefid.Routes.API;


import static com.mongodb.client.model.Filters.exists;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.JSON_OK;
import static irysc.gachesefid.Utility.Utility.generateSuccessMsg;
import static irysc.gachesefid.Utility.Utility.getToday;

import com.mongodb.client.model.Sorts;
import irysc.gachesefid.Controllers.AlertController;
import irysc.gachesefid.Controllers.Certification.AdminCertification;
import irysc.gachesefid.Controllers.Config.CityController;
import irysc.gachesefid.Controllers.Config.GiftController;
import irysc.gachesefid.Controllers.Content.AdminContentController;
import irysc.gachesefid.Controllers.ContentController;
import irysc.gachesefid.Controllers.Finance.Off.OffCodeController;
import irysc.gachesefid.Controllers.Finance.PayPing;
import irysc.gachesefid.Controllers.Finance.TransactionController;
import irysc.gachesefid.Controllers.Question.QuestionController;
import irysc.gachesefid.Controllers.Quiz.QuizController;
import irysc.gachesefid.Controllers.UserController;
import irysc.gachesefid.DB.VideoRepository;
import irysc.gachesefid.Dto.ResponseDto;
import irysc.gachesefid.Dto.dashboard.Student.DashboardStatsDto;
import irysc.gachesefid.Exception.InvalidFieldsException;
import irysc.gachesefid.Exception.NotAccessException;
import irysc.gachesefid.Exception.NotActivateAccountException;
import irysc.gachesefid.Exception.UnAuthException;
import irysc.gachesefid.Models.GeneralKindQuiz;
import irysc.gachesefid.Models.OffCodeSections;
import irysc.gachesefid.Routes.Router;
import irysc.gachesefid.Service.admin.AdminCourseIntroductionService;
import irysc.gachesefid.Service.dashboard.DashboardService;
import irysc.gachesefid.Utility.Authorization;
import irysc.gachesefid.Utility.Positive;
import irysc.gachesefid.Utility.Utility;
import irysc.gachesefid.Validator.EnumValidator;
import irysc.gachesefid.Validator.ObjectIdConstraint;
import irysc.gachesefid.Validator.StrongJSONConstraint;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.apache.commons.io.IOUtils;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;


@RestController
@RequestMapping(path = "/general")
@Validated
@RequiredArgsConstructor
public class GeneralAPIRoutes extends Router {

    private final DashboardService dashboardService;
    private final AdminCourseIntroductionService adminCourseIntroductionService;
    private final VideoRepository videoRepository;


    @PostMapping(value = "clearVideoCache/{contentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearVideoCache(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId contentId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        contentRepository.clearFromCache(contentId);

        Document content = contentRepository.findById(contentId);
        if (content != null) {
            if (content.get("slug") != null)
                contentRepository.clearFromCache(content.get("slug"));
            teacherBioRepository.syncFromContent(content);
        }
    }

    @PostMapping(value = "clearIndividualVideoCache/{videoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearIndividualVideoCache(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId videoId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);
        videoRepository.clearFromCache(videoId);
    }

    @PostMapping(value = "clearQuizCache/{mode}/{quizId}")
    @ResponseBody
    public String clearQuizCache(HttpServletRequest request,
                                  @PathVariable @EnumValidator(enumClazz = GeneralKindQuiz.class) String mode,
                                  @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUserVoid(request);

        if(mode.equals(GeneralKindQuiz.IRYSC.getName()))
            iryscQuizRepository.clearFromCache(quizId);
        else
            schoolQuizRepository.clearFromCache(quizId);

        return JSON_OK;
    }


    @PostMapping(value = {"/chargeAccount", "/chargeAccount/{userId}"})
    @ResponseBody
    public String chargeAccount(HttpServletRequest request,
                                @PathVariable(required = false) String userId,
                                @RequestBody @StrongJSONConstraint(
                                        params = {"amount"},
                                        paramsType = {Positive.class},
                                        optionals = {"coin"},
                                        optionalsType = {Number.class}
                                ) @NotBlank String jsonStr
    ) throws UnAuthException, NotActivateAccountException, InvalidFieldsException {
        Document user = getUserWithAdminAccess(request, false, false, userId);
        JSONObject jsonObject = Utility.convertPersian(new JSONObject(jsonStr));

        if (userId != null) {
            Document doc = user.get("user", Document.class);

            if(Authorization.isPureStudent(doc.getList("accesses", String.class))) {
                doc.put("money", (double) jsonObject.getInt("amount"));

                if (jsonObject.has("coin"))
                    doc.put("coin", Math.round((jsonObject.getNumber("coin").doubleValue() * 100.0)) / 100.0);
            }
            else {
                doc.put("money", (double) jsonObject.getInt("amount"));
                if (jsonObject.has("coin"))
                    doc.put("coin", Math.round((jsonObject.getNumber("coin").doubleValue() * 100.0)) / 100.0);
            }

            userRepository.replaceOne(doc.getObjectId("_id"), doc);
            userRepository.clearFromCache(doc.getObjectId("_id"));
            return JSON_OK;
        }

        return PayPing.chargeAccount(
                getUserId(request),
                jsonObject.getInt("amount")
        );
    }


//    @PostMapping(value = "/exchange")
//    @ResponseBody
//    public String exchange(HttpServletRequest request,
//                           @RequestBody @StrongJSONConstraint(
//                                   params = {"amount", "mode"},
//                                   paramsType = {Number.class, ExchangeMode.class}
//                           ) @NotBlank String jsonStr
//    ) throws UnAuthException, NotActivateAccountException {
//
//        Document user = getUser(request);
//        JSONObject jsonObject = Utility.convertPersian(new JSONObject(jsonStr));
//
//        return PayPing.exchange(
//                user.getObjectId("_id"),
//                ((Number) user.get("money")).doubleValue(),
//                ((Number)user.get("coin")).doubleValue(),
//                jsonObject.getNumber("amount").doubleValue(),
//                jsonObject.getString("mode")
//        );
//    }


    @PostMapping(value = "/callBackBank",
            consumes = {MediaType.APPLICATION_FORM_URLENCODED_VALUE}
    )
    @ResponseBody
    public ModelAndView callBackBank(
            @RequestParam Map<String, Object> name
    ) {
        String refId = null, resCode = null;
        Long saleOrderId = null, saleReferenceId = null;

        for (String key : name.keySet()) {
            if (key.equalsIgnoreCase("RefId"))
                refId = name.get(key).toString();
            else if (key.equalsIgnoreCase("ResCode"))
                resCode = name.get(key).toString();
            else if (key.equalsIgnoreCase("saleOrderId"))
                saleOrderId = Long.parseLong(name.get(key).toString());
            else if (key.equalsIgnoreCase("saleReferenceId"))
                saleReferenceId = Long.parseLong(name.get(key).toString());
        }

        ModelAndView modelAndView = new ModelAndView();
        String frontEndUrl = "https://e.irysc.com/";

        if (refId == null || resCode == null) {
            modelAndView.addObject("status", "fail");
        } else {

            String[] p = PayPing.checkPay(refId, resCode, saleOrderId, saleReferenceId);
            if (p == null)
                modelAndView.addObject("status", "fail");
            else {

                String referenceId = p[0];

                if (referenceId == null)
                    modelAndView.addObject("status", "fail");
                else {

                    String section = p[1];

                    modelAndView.addObject("status", "success");
                    modelAndView.addObject("refId", referenceId);

                    String transactionId = p[2];

                    modelAndView.addObject("financeUrl", frontEndUrl + "financeHistory");
                    modelAndView.addObject("getRecpUrl", frontEndUrl + "invoice/" + transactionId);

                    if (section.equalsIgnoreCase(OffCodeSections.RAVAN_EXAM.getName())) {
                        modelAndView.addObject("forWhat", "آزمون روان‌شناسی");
                        modelAndView.addObject("section", "quiz");
                        modelAndView.addObject("myQuizzesUrl", frontEndUrl + "psychology");
                    }
                    if (
                        section.equalsIgnoreCase(OffCodeSections.GACH_EXAM.getName()) ||
                            section.equalsIgnoreCase(OffCodeSections.BANK_EXAM.getName())
                    ) {
                        // todo: onlinestanding quiz and escape quiz

                        String forWhat = "آزمون آیریسک";
                        modelAndView.addObject("section", "quiz");

                        if (section.equalsIgnoreCase(OffCodeSections.GACH_EXAM.getName())) {
                            Document transaction = transactionRepository.findById(
                                    new ObjectId(transactionId)
                            );
                            if (transaction != null && transaction.containsKey("products")) {

                                List<ObjectId> products = transaction.getList("products", ObjectId.class);
                                boolean hasAnyGachExam = false;

                                for (ObjectId id : products) {
                                    if (iryscQuizRepository.immutableMetadata(id) != null) {
                                        hasAnyGachExam = true;
                                        break;
                                    }
                                }

                                if (!hasAnyGachExam)
                                    forWhat = "آزمون باز";

                            }
                        } else
                            forWhat = "آزمون شخصی ساز";

                        modelAndView.addObject("forWhat", forWhat);
                        modelAndView.addObject("myQuizzesUrl",
                                section.equalsIgnoreCase(OffCodeSections.GACH_EXAM.getName()) ?
                                        frontEndUrl + "myIRYSCQuizzes" :
                                        section.equalsIgnoreCase(OffCodeSections.BANK_EXAM.getName()) ?
                                                frontEndUrl + "myCustomQuizzes" : frontEndUrl
                        );

                    }

                    else if (
                            section.equalsIgnoreCase(OffCodeSections.SCHOOL_QUIZ.getName()) ||
                                    section.equalsIgnoreCase(OffCodeSections.COUNSELING_QUIZ.getName())
                    ) {

                        modelAndView.addObject("section", "quiz");
                        modelAndView.addObject("forWhat", "آزمون");
                        modelAndView.addObject("myQuizzesUrl",
                                section.equalsIgnoreCase(OffCodeSections.COUNSELING_QUIZ.getName()) ?
                                        frontEndUrl + "myAdvisor/quiz" : frontEndUrl + "mySchoolQuizzes"
                        );
                    }

                    else if (
                            section.equalsIgnoreCase(OffCodeSections.SCHOOL_HW.getName())
                    ) {

                        modelAndView.addObject("section", "hw");
                        modelAndView.addObject("forWhat", "تمرین");
                        modelAndView.addObject("myHwsUrl", frontEndUrl + "mySchoolHWs");
                    }

                    else if (section.equalsIgnoreCase("charge"))
                        modelAndView.addObject("section", section);
                    else if (section.equalsIgnoreCase(OffCodeSections.CONTENT.toString())) {
                        modelAndView.addObject("section", section);
                        modelAndView.addObject("forWhat", "بسته آموزشی");
                        modelAndView.addObject("myQuizzesUrl",
                                frontEndUrl + "myPackages"
                        );
                    }
                }
            }
        }

        modelAndView.addObject("homeUrl", frontEndUrl);

        modelAndView.setViewName("transaction");
        return modelAndView;
    }

    @GetMapping(value = "/fetchInvoice/{refId}")
    @ResponseBody
    public String fetchInvoice(HttpServletRequest request,
                               @PathVariable @ObjectIdConstraint ObjectId refId
    ) throws UnAuthException {
        return TransactionController.fetchInvoice(
                getUserId(request), refId
        );
    }


    @GetMapping(value = "/getAllCertsDigest")
    @ResponseBody
    public String getAllCertsDigest(HttpServletRequest request
    ) throws UnAuthException, NotActivateAccountException, NotAccessException {
        getWeakAdminPrivilegeUserVoid(request);
        return AdminCertification.getAllCertsDigest();
    }

    @GetMapping(value = "/getAllQuizzesDigest")
    @ResponseBody
    public String getAllQuizzesDigest(HttpServletRequest request,
                                      @RequestParam(required = false, value = "isOpenQuizzesNeeded") Boolean isOpenQuizzesNeeded
    ) throws UnAuthException, NotActivateAccountException, NotAccessException {
        getWeakAdminPrivilegeUserVoid(request);
        return QuizController.getAllQuizzesDigest(isOpenQuizzesNeeded);
    }

    @GetMapping(value = "/getAllContentQuizzesDigest")
    @ResponseBody
    public String getAllContentQuizzesDigest(HttpServletRequest request
    ) throws UnAuthException, NotActivateAccountException, NotAccessException {
        getWeakAdminPrivilegeUserVoid(request);
        return QuizController.getAllContentQuizzesDigest();
    }

    @GetMapping(value = "/getRankingList")
    @ResponseBody
    public String getRankingList(
            @RequestParam(required = false, value = "gradeId") ObjectId gradeId
    ) {
        return UserController.getRankingList(gradeId);
    }

    @GetMapping(value = "/checkCert/{certId}")
    @ResponseBody
    public String checkCert(
            @PathVariable @ObjectIdConstraint ObjectId certId
    ) {
        return AdminCertification.checkCert(certId);
    }


    @GetMapping(value = "/getSiteStats")
    @ResponseBody
    public ResponseEntity<ResponseDto<DashboardStatsDto>> getSiteStats() {
        return dashboardService.siteStats();
    }

    @GetMapping(value = "/getQuestionTagsExcel")
    @ResponseBody
    public void getQuestionTagsExcel(
            HttpServletResponse response
    ) {
        try {
            ByteArrayInputStream byteArrayInputStream = QuestionController.getQuestionTagsExcel();
            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition", "attachment; filename=tags.xlsx");
            IOUtils.copy(byteArrayInputStream, response.getOutputStream());
        } catch (Exception x) {
            System.out.println(x.getMessage());
        }
    }


    @GetMapping(value = "/getAllFlags")
    @ResponseBody
    public String getAllFlags() {
        return QuestionController.getAllFlags();
    }

    @PostMapping(value = "/checkAvailableQuestions")
    @ResponseBody
    public String checkAvailableQuestions(HttpServletRequest request,
                                          @RequestParam(value = "qNo") int qNo,
                                          @RequestParam(required = false, value = "level") String level,
                                          @RequestParam(required = false, value = "gradeId") ObjectId gradeId,
                                          @RequestParam(required = false, value = "lessonId") ObjectId lessonId,
                                          @RequestParam(required = false, value = "subjectId") ObjectId subjectId,
                                          @RequestParam(required = false, value = "author") String author,
                                          @RequestParam(required = false, value = "tag") String tag
    ) throws UnAuthException {
        return QuestionController.checkAvailableQuestions(
                getUserId(request),
                tag, gradeId, lessonId, subjectId, qNo, level, author
        );
    }


    @GetMapping(value = "/getTagsKeyVals")
    @ResponseBody
    public String getTagsKeyVals() {
        return QuestionController.getTagsKeyVals();
    }

    @GetMapping(value = "/getSubjectCodesExcel")
    @ResponseBody
    public void getSubjectCodesExcel(
            HttpServletResponse response
    ) {
        try {
            ByteArrayInputStream byteArrayInputStream = ContentController.getSubjectCodesExcel();
            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition", "attachment; filename=codes.xlsx");
            IOUtils.copy(byteArrayInputStream, response.getOutputStream());
        } catch (Exception x) {
            System.out.println(x.getMessage());
        }
    }

    @GetMapping(value = "/getAuthorCodesExcel")
    @ResponseBody
    public void getAuthorCodesExcel(
            HttpServletResponse response
    ) {
        try {
            ByteArrayInputStream byteArrayInputStream = UserController.getAuthorCodesExcel();
            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition", "attachment; filename=author_codes.xlsx");
            IOUtils.copy(byteArrayInputStream, response.getOutputStream());
        } catch (Exception x) {
            System.out.println(x.getMessage());
        }
    }


    @GetMapping(value = "/buildSpinner/{id}")
    @ResponseBody
    public String buildSpinner(HttpServletRequest request,
                               @PathVariable @ObjectIdConstraint ObjectId id,
                               @RequestParam(value = "mode") String mode
    ) throws UnAuthException, NotActivateAccountException {
        Document user = getUser(request);
        return GiftController.buildSpinner(mode, user.getObjectId("_id"), ((Number)user.get("coin")).doubleValue(), id);
    }


    @GetMapping(value = "/buildSpinnerAgain/{id}")
    @ResponseBody
    public String buildSpinnerAgain(HttpServletRequest request,
                                    @PathVariable @ObjectIdConstraint ObjectId id,
                                    @RequestParam(value = "repeat") String repeat,
                                    @RequestParam(value = "mode") String mode
    ) throws UnAuthException, NotActivateAccountException {
        Document user = getUser(request);
        return GiftController.buildSpinnerAgain(
                mode, user.getObjectId("_id"),
                ((Number)user.get("coin")).doubleValue(),
                id, repeat
        );
    }


    @PostMapping(value = "/giveMyGift")
    @ResponseBody
    public String giveMyGift(HttpServletRequest request,
                             @RequestParam(value = "id") @ObjectIdConstraint ObjectId id,
                             @RequestParam(value = "repeat", required = false) String repeat
    ) throws UnAuthException, NotActivateAccountException {
        return GiftController.giveMyGift(id, repeat, getUser(request));
    }

    @GetMapping(value = "/giveMyGifts")
    @ResponseBody
    public String giveMyGifts(HttpServletRequest request
    ) throws UnAuthException {
        return GiftController.giveMyGifts(getUserId(request));
    }

    @GetMapping(value = "/fetchStates")
    @ResponseBody
    public String fetchStates() {
        return CityController.getAll();
    }

    @GetMapping(value = "/fetchSchoolsDigest")
    @ResponseBody
    public String fetchSchoolsDigest(
            @RequestParam(required = false) Boolean justUnsets
    ) {
        return UserController.fetchSchoolsDigest(justUnsets);
    }

    @GetMapping(value = "/fetchContentDigests")
    @ResponseBody
    public String fetchContentDigests() {
        return AdminContentController.fetchContentDigests();
    }

    @GetMapping(value = "/getMyAlerts")
    @ResponseBody
    public String getMyAlerts(HttpServletRequest request
    ) throws UnAuthException, NotActivateAccountException {
        return AlertController.getMyAlerts(getUser(request));
    }

    @GetMapping(value = "/getNewAlerts")
    @ResponseBody
    public String getNewAlerts(HttpServletRequest request
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        getAdminPrivilegeUser(request);
        return AlertController.newAlerts();
    }

    @PostMapping(value = "/checkOffCode")
    @ResponseBody
    public String checkOffCode(HttpServletRequest request,
                               @RequestBody @StrongJSONConstraint(
                                       params = {"code", "for"},
                                       paramsType = {String.class, OffCodeSections.class}
                               ) @NotBlank String jsonStr
    ) throws UnAuthException {
        JSONObject jsonObject = new JSONObject(jsonStr);
        return OffCodeController.check(
                getUserId(request),
                jsonObject.getString("code"),
                jsonObject.getString("for")
        );
    }

    @GetMapping(value = "/rss")
    @ResponseBody
    public String rss() {

        JSONArray jsonArray = new JSONArray();

        Document rss = rssRepository.findBySecKey(getToday());
        if(rss == null) {
            rss = rssRepository.findOne(exists("news.0"), null, Sorts.descending("today"));
        }

        if(rss == null)
            return generateSuccessMsg(jsonArray);

        for(Document news : rss.getList("news", Document.class)) {
            jsonArray.put(new JSONObject()
                    .put("link", news.getString("link"))
                    .put("description", news.getString("description"))
                    .put("title", news.getString("title"))
                    .put("date", Utility.getSolarDate(news.getLong("date_ts")))
                    .put("mainImage", news.getString("main_image"))
                    .put("categories", news.getList("categories", String.class))
                    .put("contents", news.getString("content"))
            );
        }

        return generateSuccessMsg(jsonArray);
    }

    @GetMapping(value = "/myOffs")
    @ResponseBody
    public String myOffs(HttpServletRequest request
    ) throws UnAuthException {
        return OffCodeController.offs(
                getUserId(request),
                null, false, false,
                null, null,
                null, null,
                null, null,
                null, null, null, null,
                null, null
        );
    }

    @GetMapping("/getCourseIntroduction/{title}")
    @ResponseBody
    public String getCourseIntroduction(
            @PathVariable @NotBlank @Size(min = 2) String title
    ) {
        return adminCourseIntroductionService.get(title);
    }

    @GetMapping("/getCourses")
    @ResponseBody
    public String getCourses() {
        return adminCourseIntroductionService.getAllCourses();
    }
}
