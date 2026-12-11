# Database query audit

Static audit; report-only except for the separately requested comment batching. Cache hits may reduce actual round trips; cold-cache and multi-instance requests still expose these patterns. No live indexes were modified.

## Confirmed high-priority paths

| Path | Growth and consequence | Proposed follow-up |
|---|---|---|
| PayPing.myTransactions → TransactionController.getTransactionTitle/fetchQuizInvoice | One history query, then reference lookups for every row/product; quiz fallback can probe five collections. Pagination bounds this to 20 rows, but does not remove N+1. | Collect IDs by section, fetch each collection once, then render from maps. |
| PsychologyService.list → metadata | Per exam: reread definition, settings, and rating documents. | Batch definitions/settings and aggregate ratings by exam ID. |
| PsychologyService.reports | Up to 25 user reads per page. | Fetch distinct user IDs once with a name projection. |
| PsychologyService.recentParticipants | One attempt query and user lookups until four existing users are found; missing users can make the scan much larger. | Join users in aggregation and limit valid participants after joining. |
| TransactionController.get | User join exists, but distinct advisor IDs are fetched individually. | Batch advisor IDs before rendering. |
| AdminReportController exports/ranking | Student lookups in exports and city/state/school enrichment loops; hidden helper calls also need batching. | Preload distinct users and geographic references for each report. |
| StudentQuizController.returnCustomQuiz and exam question assembly | Individual question reads; cold cache makes these linear in question count. | Use ordered batch retrieval while preserving missing-question behavior. |
| CommentController psychology list enrichment | Previously scanned all exam definitions per psychology comment. | Fixed in this change: findRefs loads definitions once and builds a reference map. Single-reference validation remains a single scan. |

## Repository-wide direct loop candidates

The table below enumerates direct repository reads inside explicit for-loop bodies. Nested loops may share a query; the list is deduplicated by source location. These are static candidates, not measured database round-trip counts. Streams/lambdas and indirect calls require the manual call-path review above; this is not a claim of exhaustive dynamic coverage.

| Source | Query |
|---|---|
| `src/main/java/irysc/gachesefid/Controllers/Advisor/AdvisorController.java:114` | `Document studentDoc = userRepository.findById(student.getObjectId("_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/AdvisorController.java:355` | `Document student = userRepository.findById(doc.getObjectId("student_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/AdvisorController.java:404` | `Document student = userRepository.findById(oId);` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/AdvisorController.java:483` | `Document advisorOrStudent = userRepository.findById(request.getObjectId(key));` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/AdvisorController.java:752` | `List<Document> plans = advisorFinanceOfferRepository.find(` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/StudentAdviceController.java:81` | `Document advisor = userRepository.findById(advisorId);` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/StudentAdviceController.java:86` | `Document request = advisorRequestsRepository.findOne(` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/StudentAdviceController.java:379` | `Document examTag = adviseExamTagRepository.findById(new ObjectId(exams.getString(i)));` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/StudentAdviceController.java:523` | `Document advisor = userRepository.findById(advisorDesc.getObjectId("advisor_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/StudentAdviceController.java:558` | `Document advisor = userRepository.findById(doc.getObjectId("advisor_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/StudentAdviceController.java:590` | `Document advisor = userRepository.findById(advisorId);` |
| `src/main/java/irysc/gachesefid/Controllers/Advisor/Utility.java:175` | `Document advisor = userRepository.findById(aId);` |
| `src/main/java/irysc/gachesefid/Controllers/AlertController.java:72` | `!contentRepository.exist(and(eq("_id", itr.getObjectId("ref_id")), in("users._id", userId)))` |
| `src/main/java/irysc/gachesefid/Controllers/AlertController.java:76` | `!iryscQuizRepository.exist(` |
| `src/main/java/irysc/gachesefid/Controllers/AlertController.java:83` | `if (!contentRepository.exist(in("users._id", userId))) continue;` |
| `src/main/java/irysc/gachesefid/Controllers/AlertController.java:85` | `if (!iryscQuizRepository.exist(in("students._id", userId))) continue;` |
| `src/main/java/irysc/gachesefid/Controllers/AlertController.java:119` | `Document notif = notifRepository.findById(event.getObjectId("notif_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Config/CityController.java:26` | `ArrayList<Document> cities = cityRepository.find(eq("state_id", doc.getObjectId("_id")), null);` |
| `src/main/java/irysc/gachesefid/Controllers/Config/ConfigController.java:94` | `if (!certificateRepository.exist(eq("_id", new ObjectId(o.toString())))) return JSON_NOT_VALID_PARAMS;` |
| `src/main/java/irysc/gachesefid/Controllers/Config/GiftController.java:229` | `Document ref = iryscQuizRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Config/GiftController.java:234` | `Document ref = contentRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Config/GiftController.java:734` | `contentRepository.findById(new ObjectId(id)) == null` |
| `src/main/java/irysc/gachesefid/Controllers/Config/GiftController.java:739` | `iryscQuizRepository.findById(new ObjectId(id)) == null` |
| `src/main/java/irysc/gachesefid/Controllers/Config/GiftController.java:842` | `Document gift = giftRepository.findById(doc.getObjectId("gift"));` |
| `src/main/java/irysc/gachesefid/Controllers/Config/GiftController.java:872` | `Document gift = giftRepository.findById(doc.getObjectId("gift_" + r));` |
| `src/main/java/irysc/gachesefid/Controllers/Config/PackageLevelController.java:55` | `if (packageRepository.count(and(exists("level", true), eq("level._id", oId))) > 0) excepts.put(i + 1);` |
| `src/main/java/irysc/gachesefid/Controllers/Content/AdminContentController.java:58` | `Document user = userRepository.findById(student.getObjectId("_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Content/StudentContentController.java:84` | `List<ObjectId> teacherIds = userRepository` |
| `src/main/java/irysc/gachesefid/Controllers/Content/StudentContentController.java:980` | `Document std = userRepository.findById(user.getObjectId("_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/ContentController.java:255` | `if (gradeRepository.findById(gradeId) != null) {` |
| `src/main/java/irysc/gachesefid/Controllers/ContentController.java:256` | `if (subjectRepository.exist(eq("grade._id", gradeId))) {` |
| `src/main/java/irysc/gachesefid/Controllers/ContentController.java:264` | `} else if (branchRepository.findById(gradeId) != null) {` |
| `src/main/java/irysc/gachesefid/Controllers/ContentController.java:265` | `if (userRepository.exist(eq("branches._id", gradeId))) {` |
| `src/main/java/irysc/gachesefid/Controllers/ContentController.java:389` | `if (subjectRepository.exist(eq("lesson._id", lessonId))) {` |
| `src/main/java/irysc/gachesefid/Controllers/ContentController.java:556` | `if (questionRepository.exist(eq("subject_id", subjectId))) {` |
| `src/main/java/irysc/gachesefid/Controllers/ContentController.java:996` | `subject.put("q_no", questionRepository.count(eq("subject_id", subject.getObjectId("_id"))));` |
| `src/main/java/irysc/gachesefid/Controllers/Finance/Off/OffCodeController.java:70` | `Document user = userRepository.findById(new ObjectId(splited[1]));` |
| `src/main/java/irysc/gachesefid/Controllers/Finance/PayPing.java:401` | `Document tmpQuiz = iryscQuizRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Finance/PayPing.java:409` | `tmpQuiz = openQuizRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Finance/PayPing.java:414` | `tmpQuiz = escapeQuizRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Finance/TransactionController.java:92` | `Document advisor = userRepository.findById(advisorId);` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:84` | `Document adviceRequest = advisorRequestsRepository.findOne(and(` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:193` | `Document adviceRequest = advisorRequestsRepository.findOne(and(` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:203` | `Document advisor = userRepository.findById(adviceRequest.getObjectId("advisor_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:472` | `Document user = userRepository.findById(userId);` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:477` | `if (mailQueueRepository.exist(and(` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:601` | `Document questionTag = questionTagRepository.findOne(` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:608` | `ArrayList<Document> docs = questionRepository.find(` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:662` | `Document authorDoc = authorRepository.findOne(` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:669` | `ArrayList<Document> docs = questionRepository.find(` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:913` | `Document content = contentRepository.findById(contentId);` |
| `src/main/java/irysc/gachesefid/Controllers/Jobs.java:920` | `Document user = userRepository.findById(userId);` |
| `src/main/java/irysc/gachesefid/Controllers/ManageUserController.java:779` | `Document user = userRepository.findById(new ObjectId(id));` |
| `src/main/java/irysc/gachesefid/Controllers/ManageUserController.java:818` | `Document schoolAccount = userRepository.findOne(` |
| `src/main/java/irysc/gachesefid/Controllers/ManageUserController.java:829` | `List<ObjectId> tmp = userRepository` |
| `src/main/java/irysc/gachesefid/Controllers/ManageUserController.java:866` | `Document user = userRepository.findById(new ObjectId(id));` |
| `src/main/java/irysc/gachesefid/Controllers/ManageUserController.java:1206` | `Document user = userRepository.findById(new ObjectId(id));` |
| `src/main/java/irysc/gachesefid/Controllers/Notif/NotifController.java:93` | `Document n = notifRepository.findById(notif.getObjectId("notif_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Question/QuestionController.java:125` | `if (!questionTagRepository.exist(eq("tag", tag))) {` |
| `src/main/java/irysc/gachesefid/Controllers/Question/QuestionController.java:128` | `while (questionTagRepository.exist(eq("code", tagCode))) tagCode = getRandIntForTag();` |
| `src/main/java/irysc/gachesefid/Controllers/Question/QuestionController.java:411` | `Document question = questionRepository.findById(questionId);` |
| `src/main/java/irysc/gachesefid/Controllers/Question/QuestionController.java:587` | `if (!questionTagRepository.exist(eq("tag", t))) {` |
| `src/main/java/irysc/gachesefid/Controllers/Question/QuestionController.java:589` | `while (questionTagRepository.exist(eq("code", tagCode))) tagCode = getRandIntForTag();` |
| `src/main/java/irysc/gachesefid/Controllers/Question/QuestionController.java:724` | `if (escapeQuizRepository.exist(eq("organization_id", jsonObject.getString("organizationId")))) {` |
| `src/main/java/irysc/gachesefid/Controllers/Question/QuestionController.java:926` | `if (isAdmin) questions = questionRepository.find(` |
| `src/main/java/irysc/gachesefid/Controllers/Question/QuestionController.java:932` | `else questions = questionRepository.find(` |
| `src/main/java/irysc/gachesefid/Controllers/Question/Utilities.java:232` | `Document subject = subjectRepository.findById(subjectId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/AdminReportController.java:511` | `Document user = userRepository.findById(student.getObjectId("_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/AdminReportController.java:722` | `Document city = cityRepository.findById(cityId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/AdminReportController.java:739` | `Document state = stateRepository.findById(stateId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/AdminReportController.java:1154` | `? questionRepository.findById(itr)` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/AdminReportController.java:1155` | `: schoolQuestionRepository.findById(itr);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/AdminReportController.java:1326` | `Document city = cityRepository.findById(cityId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/AdminReportController.java:1327` | `Document state = stateRepository.findById(city.getObjectId("state_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/AdminReportController.java:1429` | `Document city = cityRepository.findById(cityId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/AdminReportController.java:1430` | `Document state = stateRepository.findById(city.getObjectId("state_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/ContentQuizController.java:336` | `Document question = questionRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/ContentQuizController.java:361` | `Document subject = subjectRepository.findById(subjectId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/ContentQuizController.java:417` | `Document subject = subjectRepository.findById(subjectId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/ContentQuizController.java:666` | `stateId = cityRepository.findById(cityId).getObjectId("state_id");` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/ContentQuizController.java:895` | `Document city = cityRepository.findById(cityId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/ContentQuizController.java:1169` | `allTaraz = tarazRepository.find(eq("grade_id", gradeId), null);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/EscapeQuizController.java:89` | `Document question = escapeQuizQuestionRepository.findById(itr);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/EscapeQuizController.java:305` | `Document question = escapeQuizQuestionRepository.findById(itr);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/EscapeQuizController.java:703` | `Document user = userRepository.findById(student.getObjectId("_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/EscapeQuizController.java:773` | `Document user = userRepository.findById(rank.userId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/EscapeQuizController.java:882` | `Document quiz = escapeQuizRepository.findById(quizId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/OnlineStandingController.java:98` | `Document u = userRepository.findById(stdId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/OnlineStandingController.java:132` | `Document user = userRepository.findById(student.getObjectId("_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/OnlineStandingController.java:883` | `Document user = userRepository.findById(std.getObjectId("_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/OpenQuiz.java:30` | `Document quiz = openQuizRepository.findById(quizId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/PackageController.java:113` | `Document quiz = iryscQuizRepository.findById(quizId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/PackageController.java:115` | `quiz = openQuizRepository.findById(quizId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/PackageController.java:296` | `Document grade = gradeRepository.findById(packageDoc.getObjectId("grade_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/PackageController.java:606` | `Document tmpGrade = gradeRepository.findById(packageDoc.getObjectId("grade_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/PackageController.java:779` | `Document gradeTmp = gradeRepository.findById(packageDoc.getObjectId("grade_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/PackageController.java:975` | `Document grade = gradeRepository.findById(packageDoc.getObjectId("grade_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:323` | `ArrayList<Document> subjects = subjectRepository.find(eq("lesson._id", lId), null);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:833` | `subject = subjectRepository.findById(subjectId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:1265` | `Document student = userRepository.findById(studentId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:1344` | `Document user = userRepository.findById(doc.getObjectId("user_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:1360` | `? questionRepository.findById(itr)` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:1361` | `: schoolQuestionRepository.findById(itr);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:1495` | `Document user = userRepository.findById(doc.getObjectId("user_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:1525` | `Document user = userRepository.findById(student.getObjectId("_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:1828` | `Document q = escapeQuizQuestionRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:1855` | `? questionRepository.findById(qId)` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:1856` | `: schoolQuestionRepository.findById(qId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:2793` | `Document question = questionRepository.findById(qId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/QuizController.java:2859` | `Document std = userRepository.findById(user.getObjectId("_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/RegularQuizController.java:555` | `Document quiz = iryscQuizRepository.findById(quizId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/RegularQuizController.java:671` | `Document quiz = iryscQuizRepository.findById(quizId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/RegularQuizController.java:961` | `Document subject = subjectRepository.findById(subjectId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/RegularQuizController.java:1001` | `questionRepository.findById(id) :` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/RegularQuizController.java:1002` | `schoolQuestionRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/RegularQuizController.java:1027` | `Document subject = subjectRepository.findById(subjectId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/RegularQuizController.java:1083` | `Document subject = subjectRepository.findById(subjectId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/RegularQuizController.java:1351` | `stateId = cityRepository.findById(cityId).getObjectId("state_id");` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/RegularQuizController.java:1585` | `Document city = cityRepository.findById(cityId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/RegularQuizController.java:1866` | `allTaraz = tarazRepository.find(eq("grade_id", gradeId), null);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/SchoolQuizController.java:747` | `Document user = userRepository.findById(student.getObjectId("_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/StudentQuizController.java:509` | `Document creatorDoc = userRepository.findById(quiz.getObjectId("created_by"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/StudentQuizController.java:1788` | `Document question = questionRepository.findById(itr);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/StudentQuizController.java:1983` | `Document question = questionRepository.findById(itr);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/StudentReportController.java:123` | `Document city = cityRepository.findById(cityId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/StudentReportController.java:124` | `Document state = stateRepository.findById(city.getObjectId("state_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/TashrihiQuizController.java:198` | `Document user = userRepository.findById(corrector.getObjectId("user_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/TashrihiQuizController.java:274` | `Document teacher = userRepository.findById(teacherId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/TashrihiQuizController.java:404` | `Document user = userRepository.findById(stdId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/TashrihiQuizController.java:771` | `Document user = userRepository.findById(std);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/TashrihiQuizController.java:1002` | `Document quiz = iryscQuizRepository.findById(quizId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/TashrihiQuizController.java:1260` | `Document question = questionRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/TashrihiQuizController.java:1283` | `Document subject = subjectRepository.findById(subjectId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/TashrihiQuizController.java:1446` | `stateId = cityRepository.findById(cityId).getObjectId("state_id");` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/TashrihiQuizController.java:1632` | `Document city = cityRepository.findById(cityId);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/Utility.java:403` | `Document question = questionRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Quiz/Utility.java:421` | `Document question = schoolQuestionRepository.findById(id);` |
| `src/main/java/irysc/gachesefid/Controllers/Teaching/TeachTagReportController.java:117` | `teachReportRepository.count(and(eq("tag_ids", tag.getObjectId("_id")), eq("seen", false)))` |
| `src/main/java/irysc/gachesefid/Controllers/Teaching/Utility.java:119` | `Document branch = gradeRepository.findById(itr);` |
| `src/main/java/irysc/gachesefid/Controllers/Teaching/Utility.java:145` | `grade = branchRepository.findById(itr);` |
| `src/main/java/irysc/gachesefid/Controllers/Ticket/TicketController.java:185` | `items = iryscQuizRepository.findByIds(list, false, new BasicDBObject("title", 1));` |
| `src/main/java/irysc/gachesefid/Controllers/Ticket/TicketController.java:188` | `items = openQuizRepository.findByIds(list, false, new BasicDBObject("title", 1));` |
| `src/main/java/irysc/gachesefid/Controllers/Ticket/TicketController.java:190` | `} else if (key.equalsIgnoreCase("custom")) items = customQuizRepository.findByIds(` |
| `src/main/java/irysc/gachesefid/Controllers/Ticket/TicketController.java:218` | `if (key.equalsIgnoreCase(TicketSection.CLASS.getName())) items = contentRepository.findByIds(` |
| `src/main/java/irysc/gachesefid/Controllers/Ticket/Utilities.java:48` | `responder = userRepository.findById(chat.getObjectId("user_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/UserController.java:1044` | `Document cityDoc = cityRepository.findById(doc.getObjectId("city_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/UserController.java:1047` | `Document state = stateRepository.findById(cityDoc.getObjectId("state_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/UserController.java:1075` | `Document user = userRepository.findById(doc.getObjectId("user_id"));` |
| `src/main/java/irysc/gachesefid/Controllers/UserController.java:1220` | `Document branch = gradeRepository.findById(new ObjectId(branches.getString(i)));` |
| `src/main/java/irysc/gachesefid/Controllers/UserController.java:1550` | `Document advisor = userRepository.findById(advisorId);` |
| `src/main/java/irysc/gachesefid/Routes/API/Admin/QuestionAPIRoutes.java:94` | `Document subject = subjectRepository.findById(doc.getObjectId("subject_id"));` |
| `src/main/java/irysc/gachesefid/Routes/API/Admin/QuestionAPIRoutes.java:107` | `Document subject = subjectRepository.findById(subjectId);` |
| `src/main/java/irysc/gachesefid/Routes/API/GeneralAPIRoutes.java:230` | `if (iryscQuizRepository.findById(id) != null) {` |
| `src/main/java/irysc/gachesefid/Service/GeneralCacheService.java:80` | `ArrayList<Document> contentsInCourse = contentRepository.find(` |
| `src/main/java/irysc/gachesefid/Service/GeneralCacheService.java:89` | `videosPerCourse.put(courseTitle, videoRepository.count(eq("tags", courseTitle)));` |
| `src/main/java/irysc/gachesefid/Service/GeneralCacheService.java:130` | `ArrayList<Document> openQuizzessInCourse = openQuizRepository.find(` |
| `src/main/java/irysc/gachesefid/Service/GeneralCacheService.java:157` | `ArrayList<Document> iryscQuizzessInCourse = iryscQuizRepository.find(` |
| `src/main/java/irysc/gachesefid/Service/GeneralCacheService.java:184` | `questionsPerCourse.put(courseTitle, questionRepository.count(` |
| `src/main/java/irysc/gachesefid/Service/GeneralCacheService.java:186` | `subjectRepository.find(` |
| `src/main/java/irysc/gachesefid/Service/GeneralCacheService.java:204` | `advisorsPerCourse.put(courseTitle, userRepository.count(` |
| `src/main/java/irysc/gachesefid/Service/Question/QuestionService.java:247` | `while (questionTagRepository.exist(` |
| `src/main/java/irysc/gachesefid/Service/admin/AdminCommandService.java:272` | `Document avatar = avatarRepository.findById(user.getObjectId("avatar_id"));` |
| `src/main/java/irysc/gachesefid/Service/admin/AdminCourseIntroductionService.java:180` | `if (courseIntroductionRepository.findById(oId) != null) {` |
| `src/main/java/irysc/gachesefid/Service/advice/ScheduleService.java:167` | `Document sc = scheduleRepository.findOne(` |
| `src/main/java/irysc/gachesefid/Service/advice/ScheduleUtils.java:114` | `Document advisor = userRepository.findById(item.getObjectId("advisor_id"));` |
| `src/main/java/irysc/gachesefid/Service/psychology/PsychologyService.java:318` | `Document user = userRepository.findById(d.getObjectId("user_id"));` |
| `src/main/java/irysc/gachesefid/Service/psychology/PsychologyService.java:446` | `Document user = userRepository.findById(attempt.getObjectId("user_id"));` |
| `src/main/java/irysc/gachesefid/Test/Utility.java:314` | `jsonObject.put(key, userRepository.findOne(` |
| `src/main/java/irysc/gachesefid/Test/Utility.java:319` | `jsonObject.put(key, userRepository.find(` |
| `src/main/java/irysc/gachesefid/Test/Utility.java:324` | `jsonObject.put(key, userRepository.find(` |
| `src/main/java/irysc/gachesefid/Utility/PDF/PDFUtils.java:65` | `Document advisor = userRepository.findById(advisorId);` |
| `src/main/java/irysc/gachesefid/Utility/PDF/PDFUtils.java:226` | `Document advisorDoc = userRepository.findById(item.getObjectId("advisor_id"));` |
