package irysc.gachesefid.Dto.Quiz;

import irysc.gachesefid.entity.quiz.separated.ExamReportStatus;
import irysc.gachesefid.DB.IRYSCQuizRepository;
import irysc.gachesefid.Models.AllKindQuiz;
import irysc.gachesefid.Models.KindQuiz;
import irysc.gachesefid.entity.quiz.separated.ExamMetadataView;
import irysc.gachesefid.entity.quiz.separated.ExamAnswerFile;
import irysc.gachesefid.entity.quiz.separated.ExamRegistrationData;
import irysc.gachesefid.entity.quiz.separated.ExamFeedbackData;
import org.bson.Document;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

import static irysc.gachesefid.Main.GachesefidApplication.questionRepository;
import static irysc.gachesefid.Utility.StaticValues.STATICS_SERVER;
import static irysc.gachesefid.Utility.Utility.fillJSONWithUser;
import static irysc.gachesefid.Utility.Utility.getSolarDate;

/**
 * Serializes current exam metadata to the panel's response contract.
 */
public final class ExamResponses {
    private ExamResponses() {
    }

    public static JSONObject quiz(
            ExamMetadataView metadata, AllKindQuiz type, ExamReportStatus reportStatus,
            boolean digest, boolean admin, boolean afterBuy, boolean description
    ) {
        if (type == AllKindQuiz.OPEN) return open(metadata, reportStatus, digest, admin, afterBuy, description);
        if (metadata.getMode() == KindQuiz.TASHRIHI)
            return essay(metadata, reportStatus, digest, admin, afterBuy, description);
        return regular(metadata, reportStatus, digest, admin, afterBuy, description);
    }

    public static int duration(ExamMetadataView metadata) {
        if (metadata.getDuration() != null) return metadata.getDuration() * 60;
        if (metadata.getDurationSum() != null) return metadata.getDurationSum();
        if (metadata.getQuestions() == null || metadata.getQuestions().getIds() == null || metadata.getQuestions().getIds().isEmpty())
            return 0;
        List<Document> questions = questionRepository.findByIds(metadata.getQuestions().getIds(), false, new Document("needed_time", 1));
        if (questions == null) return 0;
        int total = 0;
        for (Document question : questions) total += question.getInteger("needed_time", 0);
        return total;
    }

    private static <T> T or(T value, T fallback) {
        return value == null ? fallback : value;
    }

    public static JSONObject participant(ExamParticipant participant, boolean tashrihi) {
        ExamRegistrationData registration = participant.getRegistration();
        ExamFeedbackData rating = participant.getFeedback();
        JSONObject row = new JSONObject().put("id", participant.getUserId().toString()).put("paid", registration.getPaid());
        if (!tashrihi && registration.getPaid() == null) {
            row.put("name", participant.getUser().getString("first_name") + " " + participant.getUser().getString("last_name"))
                    .put("NID", participant.getUser().getString("NID"));
        }
        fillJSONWithUser(row, participant.getUser());
        if (registration.getRegisterAt() != null) row.put("registerAt", getSolarDate(registration.getRegisterAt()));
        if (rating.getRate() != null) row.put("rate", rating.getRate())
                .put("rateAt", getSolarDate(rating.getRateAt() == null ? System.currentTimeMillis() : rating.getRateAt()));
        if (tashrihi) {
            row.put("totalMark", or(registration.getTotalMark(), ""));
            if (registration.getAllMarked() != null) row.put("allMarked", registration.getAllMarked());
            boolean accepted = participant.isHasAnswers();
            if (registration.getAnswerFiles() != null) for (ExamAnswerFile file : registration.getAnswerFiles())
                if ("accepted".equals(file.getStatus())) {
                    accepted = true;
                    break;
                }
            row.put("hasAcceptedAnswerSheet", accepted);
        }
        return row;
    }

    private static JSONObject regular(ExamMetadataView quiz, ExamReportStatus reportStatus, boolean isDigest, boolean isAdmin, boolean afterBuy, boolean isDescNeeded) {
        JSONObject jsonObject = new JSONObject()
                .put("title", quiz.getTitle())
                .put("start", quiz.getStart())
                .put("end", quiz.getEnd())
                .put("generalMode", AllKindQuiz.IRYSC.getName())
                .put("mode", or(quiz.getMode(), KindQuiz.REGULAR).getName())
                .put("pdfQuiz", or(quiz.getPdfQuiz(), false))
                .put("qNo", or(quiz.getQuestionCount(), 0))
                .put("pdfQuestionFile", or(quiz.getPdfQuiz(), false) &&
                        !or(quiz.getQuestionFile(), "").isEmpty() ?
                        STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + quiz.getQuestionFile() : "")
                .put("launchMode", quiz.getLaunchMode() == null ? null : quiz.getLaunchMode().getName())
                .put("tags", quiz.getTags())
                .put("isRegistrable", true)
                .put("rate", or(quiz.getRate(), 5))
                .put("reportStatus", or(reportStatus, ExamReportStatus.NOT_READY).toString())
                .put("id", quiz.getId().toString());

        int questionsCount = jsonObject.getInt("qNo");

        if (questionsCount == 0) {
            try {
                questionsCount = quiz.getQuestions()
                        .getIds().size();
            } catch (Exception ignore) {
            }
        }

        if (afterBuy) {
            long curr = System.currentTimeMillis();

            if (quiz.getEnd() < curr) {
                boolean canSeeResult = quiz.getShowResultsAfterCorrection() &&
                        (reportStatus != null) &&
                        reportStatus == ExamReportStatus.READY;

                if (canSeeResult)
                    jsonObject.put("status", "finished")
                            .put("questionsCount", questionsCount);
                else
                    jsonObject.put("status", "waitForResult")
                            .put("questionsCount", questionsCount);
            } else if (quiz.getStart() <= curr &&
                    quiz.getEnd() > curr
            ) {
                jsonObject
                        .put("status", "inProgress")
                        .put("duration", duration(quiz))
                        .put("questionsCount", questionsCount);
            } else
                jsonObject.put("status", "notStart");

        } else {
            jsonObject.put("startRegistry", quiz.getStartRegistry())
                    .put("endRegistry", or(quiz.getEndRegistry(), ""))
                    .put("price", quiz.getPrice());

            if ((quiz.getCapacity() != null))
                jsonObject.put("reminder", Math.max(quiz.getCapacity() - quiz.getRegistered(), 0));
        }

        if (isAdmin) {
            jsonObject
                    .put("studentsCount", quiz.getRegistered())
                    .put("visibility", quiz.getVisibility())
                    .put("priority", quiz.getPriority())
                    .put("questionsCount", questionsCount)
                    .put("capacity", quiz.getCapacity());
        }

        if (!isDigest || isDescNeeded)
            jsonObject
                    .put("description", or(quiz.getDescription(), ""));

        if (!isDigest) {
            jsonObject
                    .put("topStudentsCount", quiz.getTopStudentsCount())
                    .put("showResultsAfterCorrection", quiz.getShowResultsAfterCorrection());

            if (isAdmin) {
                JSONArray attaches = new JSONArray();
                if ((quiz.getAttaches() != null)) {
                    for (String attach : quiz.getAttaches())
                        attaches.put(STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + attach);
                }

                jsonObject.put("lenMode", (quiz.getDuration() != null) ? "custom" : "question");
                if ((quiz.getDuration() != null))
                    jsonObject.put("len", quiz.getDuration());

                jsonObject.put("minusMark", or(quiz.getMinusMark(), false));
                jsonObject.put("backEn", or(quiz.getBackEnabled(), false));
                jsonObject.put("permute", or(quiz.getPermute(), false));

                jsonObject.put("descBefore", or(quiz.getDescriptionBefore(), ""));
                jsonObject.put("descAfter", or(quiz.getDescriptionAfter(), ""));
                jsonObject.put("attaches", attaches);

                jsonObject.put("showResultsAfterCorrectionNotLoginUsers",
                        or(quiz.getShowResultsAfterCorrectionNotLoginUsers(), false)
                );
            }
        }

        return jsonObject;
    }

    private static JSONObject open(ExamMetadataView quiz, ExamReportStatus reportStatus, boolean isDigest, boolean isAdmin, boolean afterBuy, boolean isDescNeeded) {

        JSONObject jsonObject = new JSONObject()
                .put("title", quiz.getTitle())
                .put("mode", or(quiz.getMode(), KindQuiz.REGULAR).getName())
                .put("generalMode", AllKindQuiz.OPEN.getName())
                .put("tags", quiz.getTags())
                .put("rate", or(quiz.getRate(), 5))
                .put("visibility", quiz.getVisibility())
                .put("reportStatus", or(reportStatus, ExamReportStatus.NOT_READY).toString())
                .put("id", quiz.getId().toString());

        int questionsCount = 0;
        try {
            questionsCount = quiz.getQuestions()
                    .getIds().size();
        } catch (Exception ignore) {
        }

        jsonObject.put("duration", duration(quiz))
                .put("questionsCount", questionsCount);

        if (afterBuy)
            jsonObject
                    .put("status", "inProgress");
        else
            jsonObject.put("price", quiz.getPrice());

        if (isAdmin) {
            jsonObject
                    .put("studentsCount", quiz.getRegistered())
                    .put("priority", quiz.getPriority());
        }

        if (!isDigest || isDescNeeded)
            jsonObject
                    .put("description", or(quiz.getDescription(), ""));

        if (!isDigest && isAdmin) {

            JSONArray attaches = new JSONArray();
            if ((quiz.getAttaches() != null)) {
                for (String attach : quiz.getAttaches())
                    attaches.put(STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + attach);
            }

            jsonObject.put("lenMode", (quiz.getDuration() != null) ? "custom" : "question");
            if ((quiz.getDuration() != null))
                jsonObject.put("len", quiz.getDuration());

            jsonObject.put("minusMark", or(quiz.getMinusMark(), false));

            jsonObject.put("descBefore", or(quiz.getDescriptionBefore(), ""));
            jsonObject.put("descAfter", or(quiz.getDescriptionAfter(), ""));
            jsonObject.put("attaches", attaches);
        }

        return jsonObject;

    }

    private static JSONObject essay(ExamMetadataView quiz, ExamReportStatus reportStatus, boolean isDigest, boolean isAdmin, boolean afterBuy, boolean isDescNeeded) {
        JSONObject jsonObject = new JSONObject()
                .put("title", quiz.getTitle())
                .put("generalMode", AllKindQuiz.IRYSC.getName())
                .put("mode", or(quiz.getMode(), KindQuiz.REGULAR).getName())
                .put("tags", quiz.getTags())
                .put("reportStatus", or(reportStatus, ExamReportStatus.NOT_READY).toString())
                .put("isQRNeeded", quiz.getQrNeeded())
                .put("isRegistrable", quiz.getRegistrable())
                .put("rate", or(quiz.getRate(), 5))
                .put("id", quiz.getId().toString());

        if ((quiz.getStart() != null))
            jsonObject.put("start", quiz.getStart());

        if ((quiz.getEnd() != null))
            jsonObject.put("end", quiz.getEnd());

        if ((quiz.getLaunchMode() != null))
            jsonObject.put("launchMode", quiz.getLaunchMode().getName());

        boolean isUploadable = quiz.getUploadable();

        int questionsCount = 0;
        try {
            questionsCount = quiz.getQuestions()
                    .getIds().size();
        } catch (Exception ignore) {
        }

        if (afterBuy) {

            long curr = System.currentTimeMillis();

            if (
                    ((quiz.getEnd() != null) && quiz.getEnd() < curr) ||
                            (!(quiz.getEnd() != null) && (reportStatus != null))
            ) {
                boolean canSeeResult = quiz.getShowResultsAfterCorrection() &&
                        (reportStatus != null) &&
                        reportStatus == ExamReportStatus.READY;

                if (canSeeResult)
                    jsonObject.put("status", "finished")
                            .put("questionsCount", questionsCount);
                else
                    jsonObject.put("status", "waitForResult")
                            .put("questionsCount", questionsCount);
            } else if (quiz.getUploadable() &&
                    (quiz.getStart() != null) &&
                    (quiz.getEnd() != null) &&
                    quiz.getStart() <= curr &&
                    quiz.getEnd() > curr
            ) {
                jsonObject
                        .put("status", "inProgress")
                        .put("duration", duration(quiz))
                        .put("questionsCount", questionsCount);
            } else if (quiz.getUploadable() &&
                    (quiz.getStart() != null) &&
                    quiz.getStart() > curr
            )
                jsonObject.put("status", "notStart");
            else
                jsonObject.put("status", "wait");

        } else if ((quiz.getStartRegistry() != null) &&
                (quiz.getPrice() != null)
        ) {
            jsonObject.put("startRegistry", quiz.getStartRegistry())
                    .put("endRegistry", or(quiz.getEndRegistry(), ""))
                    .put("price", quiz.getPrice());
        }

        if (isAdmin) {
            jsonObject
                    .put("studentsCount", quiz.getRegistered())
                    .put("visibility", quiz.getVisibility())
                    .put("questionsCount", questionsCount)
                    .put("priority", quiz.getPriority())
                    .put("capacity", or(quiz.getCapacity(), 10000));
        }

        if ((quiz.getCapacity() != null) && !(quiz.getDuration() != null))
            jsonObject.put("reminder", Math.max(quiz.getCapacity() - quiz.getRegistered(), 0));

        if (!isDigest || isDescNeeded)
            jsonObject
                    .put("description", or(quiz.getDescription(), ""));

        if (!isDigest) {
            jsonObject
                    .put("topStudentsCount", quiz.getTopStudentsCount())
                    .put("showResultsAfterCorrection", quiz.getShowResultsAfterCorrection());

            if (isAdmin) {
                JSONArray attaches = new JSONArray();
                if ((quiz.getAttaches() != null)) {
                    for (String attach : quiz.getAttaches())
                        attaches.put(STATICS_SERVER + IRYSCQuizRepository.FOLDER + "/" + attach);
                }

                if (isUploadable) {
                    jsonObject.put("lenMode", (quiz.getDuration() != null) ? "custom" : "question");
                    if ((quiz.getDuration() != null))
                        jsonObject.put("len", quiz.getDuration());

                    jsonObject.put("backEn", or(quiz.getBackEnabled(), false));
                    jsonObject.put("permute", or(quiz.getPermute(), false));
                }


                jsonObject.put("descBefore", or(quiz.getDescriptionBefore(), ""));
                jsonObject.put("descAfter", or(quiz.getDescriptionAfter(), ""));
                jsonObject.put("attaches", attaches);

                jsonObject.put("showResultsAfterCorrectionNotLoginUsers",
                        or(quiz.getShowResultsAfterCorrectionNotLoginUsers(), false)
                );
            }
        }

        return jsonObject;
    }
}
