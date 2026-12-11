package irysc.gachesefid.Service.dashboard;

import com.mongodb.client.model.Sorts;
import irysc.gachesefid.DB.Repository;
import irysc.gachesefid.DB.VideoRepository;
import irysc.gachesefid.DB.VideoSeenRepository;
import irysc.gachesefid.Dto.dashboard.admin.AdminDashboardConfig;
import irysc.gachesefid.Dto.dashboard.admin.AdminDashboardStatsDto;
import irysc.gachesefid.Dto.dashboard.Advisor.ReportProblemDigestDto;
import irysc.gachesefid.Dto.dashboard.Student.DashboardStatsDto;
import irysc.gachesefid.Dto.ResponseDto;
import irysc.gachesefid.Service.admin.utility.VideoUtil;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import static com.mongodb.client.model.Filters.*;
import static irysc.gachesefid.Main.GachesefidApplication.*;
import static irysc.gachesefid.Utility.StaticValues.ONE_MONTH_MIL_SEC;
import static irysc.gachesefid.Utility.Utility.getPast;

@Service
public class DashboardService {

    @Autowired
    private ConfigDashboardService configDashboardService;

    @Autowired
    private VideoRepository videoRepository;

    @Autowired
    private VideoSeenRepository videoSeenRepository;

    @Value(value = "${static.server.url}")
    private String STATIC_SERVER_URL;

    @Cacheable("site-stats")
    public ResponseEntity<ResponseDto<DashboardStatsDto>> siteStats() {
        Document generalCache = Repository.isInCache("general", "first");

        return new ResponseEntity<>(
                ResponseDto
                        .builder(DashboardStatsDto.class)
                        .status("ok")
                        .data(DashboardStatsDto
                                .builder()
                                .activeTeachers(generalCache == null ? 0 : generalCache.getInteger("activeTeachersCount"))
                                .activeAdvisors(generalCache == null ? 0 : generalCache.getInteger("activeAdvisorsCount"))
                                .tutorialsCount(generalCache == null ? 0 : generalCache.getInteger("tutorialsCount"))
                                .schools(generalCache == null ? 0 : generalCache.getInteger("schools"))
                                .students(generalCache == null ? 0 : generalCache.getInteger("students"))
                                .questions(generalCache == null ? 0 : generalCache.getInteger("questions"))
                                .registrableQuizzes(
                                        generalCache == null
                                                ? 0
                                                : (Integer) generalCache.getOrDefault("activeIRYSCQuizzes", 0) +
                                                (Integer) generalCache.getOrDefault("openQuizzesCount", 0)
                                )
                                .build()
                        )
                        .build(),
                HttpStatus.OK
        );
    }

    @Cacheable("admin-dashboard-info")
    public ResponseEntity<ResponseDto<AdminDashboardStatsDto>> adminDashboardInfo(
            ObjectId userId
    ) {
        ResponseEntity<ResponseDto<AdminDashboardConfig>> configResponse =
                configDashboardService.getConfig(userId, AdminDashboardConfig.class);
        AdminDashboardConfig adminDashboardConfig = Objects.requireNonNull(configResponse.getBody()).getData();
        AdminDashboardStatsDto statsDto;

        long curr = System.currentTimeMillis();
        long tilLastMonth = curr - ONE_MONTH_MIL_SEC;
        if(adminDashboardConfig.getShowDashboard()) {
            statsDto = AdminDashboardStatsDto
                    .builder()
                    .pendingRequestForAdvisorAnswer(
                            advisorRequestsRepository.count(eq("answer", "pending"))
                    )
                    .pendingChunks(
                            contentRepository.notChunkedCount()
                    )
                    .lastMonthContentBuyCount(
                            contentRepository.countIndividualRegistrationsLastMonth()
                    )
                    .lastMonthCustomQuizRegistry(
                            customQuizRepository.count(
                                    and(
                                            or(
                                                    eq("status", "paid"),
                                                    eq("status", "finished")
                                            ),
                                            gte("created_at", tilLastMonth)
                                    )
                            )
                    )
                    .lastMonthKarbargs(
                            scheduleRepository.count(
                                    gte("week_start_at_int", Integer.parseInt(getPast("", 30)))
                            )
                    )
                    .lastMonthMeetings(
                            advisorMeetingRepository.count(
                                    gte("created_at", tilLastMonth)
                            )
                    )
                    .pendingComments(commentRepository.count(and(
                            eq("status", "pending")
                    )))
                    .activeTeachers(
                            userRepository.count(and(
                                    eq("accesses", "advisor"),
                                    exists("teach"),
                                    eq("teach", true)
                            ))
                    )
                    .activeAdvisors(
                            userRepository.count(and(
                                    eq("accesses", "advisor"),
                                    exists("advice"),
                                    eq("advice", true)
                            ))
                    )
                    .questionsCount(questionRepository.count(exists("_id")))
                    .openQuizzesCount(openQuizRepository.countMetadata(exists("_id")))
                    .videosCount(videoRepository.count(exists("_id")))
                    .contentsCount(contentRepository.count(exists("_id")))
//                    .regularQuizzesCount()
                    .lastMonthOpenQuizRegistry(
                            openQuizRepository.countIndividualRegistrationsLastMonth()
                    )
                    .lastMonthSettled(
                            settlementRequestRepository.count(
                                    and(
                                            eq("status", "paid"),
                                            exists("paid_at"),
                                            gte("paid_at", tilLastMonth)
                                    )
                            )
                    )
                    .lastMonthTeachReportsCount(
                            teachReportRepository.count(gte("created_at", tilLastMonth))
                    )
                    .lastMonthAdviceReportsCount(
                            adviceReportRepository.count(gte("created_at", tilLastMonth))
                    )
                    .lastMonthTutorialCount(
                            teachScheduleRepository.countIndividualRegistrationsLastMonth()
                    )
                    .pendingSettleRequests(
                            settlementRequestRepository.count(eq("status", "pending"))
                    )
                    .pendingUpgradeLevelRequests(
                            ticketRepository.count(
                                    and(
                                            eq("section", "upgradelevel"),
                                            eq("status", "pending")
                                    )
                            )
                    )
                    .pendingTickets(
                            ticketRepository.count(
                                    and(
                                            eq("is_for_teacher", false),
                                            eq("status", "pending")
                                    )
                            )
                    )
                    .pendingRequestForStudentPay(
                            advisorRequestsRepository.count(and(
                                    eq("answer", "accept"),
                                    exists("paid_at", false)
                            ))
                    )
                    .build();
        }
        else
            statsDto = AdminDashboardStatsDto.builder().build();

        if(adminDashboardConfig.getShowIncomingRequestsForAdvice()) {
            statsDto.setAdviceRequests(
                    advisorRequestsRepository.pendingRequest()
            );
        }

        if(adminDashboardConfig.getShowMeetings()) {
            statsDto.setCurrMeetings(
                    advisorMeetingRepository.fetchCurrentMeetings()
            );
        }

        if(adminDashboardConfig.getShowLastUserReports()) {
            List<ReportProblemDigestDto> reports = new ArrayList<>();
            reports.addAll(teachReportRepository.getLastReports());
            reports.addAll(adviceReportRepository.getLastReports());
            statsDto.setProblemReports(reports);
            statsDto.setQuestionReports(questionReportRepository.getList());
        }

        if(adminDashboardConfig.getShowTopTeachers()) {

        }

        if(adminDashboardConfig.getShowTopAdvisors()) {
            statsDto.setTopAdvisors(userRepository.topAdvisors());
        }

        if(adminDashboardConfig.getShowLastSettleRequest()) {

        }

        if(adminDashboardConfig.getShowIncomingRequestsForTeach()) {

        }

        if(adminDashboardConfig.getShowTopLastWeekBestSellerContents()) {
            statsDto.setTopLastWeekBestSeller(contentRepository.topLastWeekBestSeller());
        }

        String videoBaseDir = STATIC_SERVER_URL + VideoRepository.FOLDER + "/";

        if(adminDashboardConfig.getShowMostSeenVideos()) {
            ArrayList<Document> mostSeenVideos = videoRepository.findLimited(
                    eq("visibility", true),
                    null,
                    Sorts.descending("seen"),
                    0, 3
            );

            statsDto.setMostSeenVideos(mostSeenVideos
                    .stream()
                    .map(document -> VideoUtil.publicConvertDocToEntity(document, videoBaseDir).build())
                    .collect(Collectors.toList())
            );
        }

        if(adminDashboardConfig.getShowTopVideos()) {
            ArrayList<Document> topVideos = videoRepository.findLimited(
                    and(
                            eq("visibility", true),
                            exists("rate"),
                            gte("rate", 1)
                    ),
                    null,
                    Sorts.descending("rate"),
                    0, 3
            );

            statsDto.setTopVideos(topVideos
                    .stream()
                    .map(document -> VideoUtil.publicConvertDocToEntity(document, videoBaseDir).build())
                    .collect(Collectors.toList())
            );
        }

        if(adminDashboardConfig.getShowMostSeenVideosInLastWeek()) {
            statsDto.setMostSeenVideosInLastWeek(
                    videoSeenRepository.getTopVideos()
            );
        }

        ResponseEntity<ResponseDto<AdminDashboardStatsDto>> response = new ResponseEntity<>(
                ResponseDto
                        .builder(AdminDashboardStatsDto.class)
                        .data(statsDto)
                        .build(),
                HttpStatus.OK
        );

        return response;
    }

}
