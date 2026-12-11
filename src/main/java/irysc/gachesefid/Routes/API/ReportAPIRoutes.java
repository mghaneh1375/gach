package irysc.gachesefid.Routes.API;

import static irysc.gachesefid.DB.ExamRepositories.examRepository;
import static irysc.gachesefid.DB.ExamRepositories.separatedExam;

import irysc.gachesefid.Controllers.Quiz.AdminReportController;
import irysc.gachesefid.Controllers.Quiz.EscapeQuizController;
import irysc.gachesefid.Controllers.Quiz.OnlineStandingController;
import irysc.gachesefid.Controllers.Quiz.StudentReportController;
import irysc.gachesefid.Exception.NotAccessException;
import irysc.gachesefid.Exception.NotActivateAccountException;
import irysc.gachesefid.Exception.UnAuthException;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.GeneralKindQuiz;
import irysc.gachesefid.Routes.Router;
import irysc.gachesefid.Utility.Authorization;
import irysc.gachesefid.Validator.EnumValidator;
import irysc.gachesefid.Validator.ObjectIdConstraint;
import org.apache.commons.io.IOUtils;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;

import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.JSON_NOT_ACCESS;

@RestController
@RequestMapping(path = "/quiz/report")
@Validated
public class ReportAPIRoutes extends Router {

    @GetMapping(value = "/stateReport/{quizMode}/{quizId}")
    @ResponseBody
    public String getStateReport(
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String quizMode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) {
        if (separatedExam(quizMode))
            return AdminReportController.getStateReport(examRepository(quizMode), quizId);
        return AdminReportController.getStateReport(schoolQuizRepository, quizId);
    }

    @GetMapping(value = "/cityReport/{quizMode}/{quizId}")
    @ResponseBody
    public String cityReport(
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String quizMode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) {
        if (separatedExam(quizMode))
            return AdminReportController.getCityReport(examRepository(quizMode), quizId);
        return AdminReportController.getCityReport(schoolQuizRepository, quizId);
    }

    @GetMapping(value = "/schoolReport/{quizMode}/{quizId}")
    @ResponseBody
    public String getSchoolReport(
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String quizMode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) {
        if (separatedExam(quizMode))
            return AdminReportController.getSchoolReport(examRepository(quizMode), quizId);
        return AdminReportController.getSchoolReport(schoolQuizRepository, quizId);
    }

    @GetMapping(value = "/genderReport/{quizMode}/{quizId}")
    @ResponseBody
    public String genderReport(
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String quizMode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) {
        if (separatedExam(quizMode))
            return AdminReportController.getGenderReport(examRepository(quizMode), quizId);
        return AdminReportController.getGenderReport(schoolQuizRepository, quizId);
    }

    @GetMapping(value = "/authorReport/{quizMode}/{quizId}")
    @ResponseBody
    public String authorReport(
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String quizMode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) {
        return separatedExam(quizMode)
                ? AdminReportController.getAuthorReport(examRepository(quizMode), quizId)
                : AdminReportController.getAuthorReport(schoolQuizRepository, quizId);
    }

    @GetMapping(value = "/participantReport/{quizMode}/{quizId}")
    @ResponseBody
    public String participantReport(HttpServletRequest request,
                                    @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String quizMode,
                                    @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        Document user = getPrivilegeUser(request);
        return separatedExam(quizMode)
                ? AdminReportController.getParticipantReport(examRepository(quizMode), quizId, user)
                : AdminReportController.getParticipantReport(schoolQuizRepository, quizId, user
        );
    }

    @GetMapping(value = "/A1/{mode}/{quizId}")
    @ResponseBody
    public String A1(HttpServletRequest request,
                     @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
                     @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        Document user = getPrivilegeUser(request);
        boolean isAdmin = Authorization.isAdmin(user.getList("accesses", String.class));

        return separatedExam(mode)
                ? AdminReportController.A1(examRepository(mode), isAdmin ? null : user.getObjectId("_id"), quizId)
                : AdminReportController.A1(schoolQuizRepository,
                isAdmin ? null : user.getObjectId("_id"), quizId
        );
    }

    @GetMapping(value = "/showRanking/{mode}/{quizId}")
    @ResponseBody
    public String showRanking(HttpServletRequest request,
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

        if (mode.equalsIgnoreCase(AllKindQuiz.ONLINESTANDING.getName()))
            return OnlineStandingController.getOnlineQuizRankingTableDetail(quizId, isAdmin);

        if (mode.equalsIgnoreCase(AllKindQuiz.ESCAPE.getName()))
            return EscapeQuizController.getRanking(quizId, isAdmin);

        if (mode.equalsIgnoreCase(GeneralKindQuiz.IRYSC.getName()))
            return StudentReportController.getRanking(examRepository(mode), isAdmin, null, quizId);

        if (userId == null)
            return JSON_NOT_ACCESS;

        if (separatedExam(mode))
            return StudentReportController.getRanking(examRepository(mode), isAdmin, userId, quizId);

        return StudentReportController.getRanking(
                schoolQuizRepository,
                isAdmin,
                isAdmin ? null : userId,
                quizId
        );
    }

    @GetMapping(value = "/getStudentStat/{mode}/{quizId}/{userId}")
    @ResponseBody
    public String getStudentStat(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId,
            @PathVariable @ObjectIdConstraint ObjectId userId
    ) {
        ObjectId studentId = null;
        boolean isAdmin = false;
        try {
            UserTokenInfo userTokenInfo = getUserTokenInfo(request);
            isAdmin = Authorization.isAdmin(userTokenInfo.getAccesses());
            studentId = userTokenInfo.getId();
        } catch (Exception ignore) {
        }

        if (mode.equalsIgnoreCase(GeneralKindQuiz.IRYSC.getName()))
            return AdminReportController.getStudentStat(
                    examRepository(mode), isAdmin, quizId, userId, studentId == null
            );

        if (studentId == null)
            return JSON_NOT_ACCESS;

        if (mode.equalsIgnoreCase(AllKindQuiz.CUSTOM.getName()))
            return AdminReportController.getStudentStatCustomQuiz(quizId, studentId);

        if (mode.equalsIgnoreCase(AllKindQuiz.CONTENT.getName()))
            return AdminReportController.getStudentStatContentQuiz(quizId, studentId);

        if (!isAdmin && !Authorization.hasAccessToThisStudent(userId, studentId))
            return JSON_NOT_ACCESS;

        if (separatedExam(mode))
            return AdminReportController.getStudentStat(examRepository(mode), isAdmin, quizId, userId, false);
        return AdminReportController.getStudentStat(quizId, userId);
    }


    @GetMapping(value = "/getKarnameReportExcel/{mode}/{quizId}")
    @ResponseBody
    public void getKarnameReportExcel(
            HttpServletRequest request,
            HttpServletResponse response,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) {
        try {
            //todo: consideration needed
//            Document user = getPrivilegeUser(request);
//            boolean isAdmin = Authorization.isAdmin(user.getList("accesses", String.class));
            boolean isAdmin = true;

            ByteArrayInputStream byteArrayInputStream = separatedExam(mode)
                    ? AdminReportController.getKarnameReportExcel(examRepository(mode), isAdmin, null, quizId)
                    : AdminReportController.getKarnameReportExcel(schoolQuizRepository, isAdmin, null, quizId);

            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition", "attachment; filename=karname_report.xlsx");
            IOUtils.copy(byteArrayInputStream, response.getOutputStream());
        } catch (Exception x) {
            System.out.println(x.getMessage());
        }
    }

    @GetMapping(value = "/karnameReport/{mode}/{quizId}")
    @ResponseBody
    public String karnameReport(
            HttpServletRequest request,
            @PathVariable @EnumValidator(enumClazz = AllKindQuiz.class) String mode,
            @PathVariable @ObjectIdConstraint ObjectId quizId
    ) throws NotAccessException, UnAuthException, NotActivateAccountException {
        Document user = getPrivilegeUser(request);
        boolean isAdmin = Authorization.isAdmin(user.getList("accesses", String.class));

        return separatedExam(mode)
                ? AdminReportController.getKarnameReport(examRepository(mode), isAdmin, user.getObjectId("_id"), quizId)
                : AdminReportController.getKarnameReport(schoolQuizRepository, isAdmin, user.getObjectId("_id"), quizId);
    }
}
