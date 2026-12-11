// Run from the project root: mongosh --nodb --quiet --file db/tools/indexes.js
// Without IRYSC_MONGO_URI this prints an offline catalog. With a URI it also
// checks current indexes, read-only. IRYSC_MONGO_DB defaults to gachesefid.
// Applying requires IRYSC_APPLY_INDEXES=yes AND an explicit selection using
// IRYSC_INDEX_TIERS=essential or IRYSC_INDEX_NAMES=collection.name,... .
// All proposals are non-unique. See docs/mongodb-index-plan.md before applying.
const candidates = [];
function suggest(collection, tier, name, key, source, reason) {
  candidates.push({ collection, tier, name, key, source, reason });
}

// Source paths below are relative to src/main/java/irysc/gachesefid/.
// "essential" identifies high-confidence access paths, not measured production load.
suggest('user', 'essential', 'login_phone', { phone: 1 },
  'DB/UserRepository.java:187', 'Login and identity $or queries need indexes on each branch.');
suggest('user', 'essential', 'login_mail', { mail: 1 },
  'DB/UserRepository.java:187', 'Mail is the stored field; username/email are not the login query fields.');
suggest('user', 'essential', 'identity_nid', { NID: 1 },
  'DB/UserRepository.java:148', 'National-ID lookup and Common.findBySecKey cache misses; preserve uppercase NID.');
suggest('user', 'optional', 'invitation_code', { invitation_code: 1 },
  'Controllers/UserController.java:204', 'Exact invitation-code lookup; audit duplicates before considering uniqueness.');
suggest('user', 'optional', 'invitor', { invitor: 1 },
  'Controllers/UserController.java:212', 'Count referrals by inviter.');
suggest('user', 'optional', 'admin_created', { created_at: 1 },
  'Controllers/ManageUserController.java:135', 'Admin lists without an exact role/identity filter; removal predicates remain residual.');
suggest('user', 'optional', 'role_created', { accesses: 1, created_at: 1 },
  'Controllers/ManageUserController.java:89', 'Role-filtered admin lists; accesses is multikey. Does not sort a list without a role filter.');
suggest('user', 'optional', 'school_students', { 'school._id': 1, level: 1 },
  'Controllers/ManageUserController.java:341', 'Find school students; no need to append _id for the separate ID-bounded purchase query.');
suggest('user', 'optional', 'agent_accounts', { agent_id: 1 },
  'Controllers/Quiz/GroupQuizPurchaseController.java:73', 'Find accounts belonging to an agent.');

suggest('transaction', 'essential', 'payment_reference', { ref_id: 1 },
  'Controllers/Finance/PayPing.java:513', 'Payment callback finds the transaction by gateway reference.');
suggest('transaction', 'essential', 'payment_order', { order_id: 1 },
  'Controllers/Finance/PayPing.java:615', 'Order-ID collision checks in every checkout path; uniqueness needs a separate data audit.');
suggest('transaction', 'essential', 'user_success_history', { user_id: 1, status: 1, created_at: -1, _id: -1 },
  'Controllers/Finance/PayPing.java:647', 'Exact successful-user history filter and both pagination sort keys.');
suggest('transaction', 'recommended', 'success_created', { status: 1, created_at: -1 },
  'Controllers/Finance/TransactionController.java:40', 'Admin successful transactions when user_id is omitted; user history index cannot serve this sort.');
suggest('transaction', 'optional', 'user_product_purchase', { user_id: 1, status: 1, section: 1, products: 1 },
  'Controllers/Quiz/StudentQuizController.java:56', 'Receipt lookup by buyer, success, section and product; products may be scalar or multikey.');
suggest('offcode', 'recommended', 'redeem_code', { code: 1 },
  'Controllers/Finance/Off/OffCodeController.java:517', 'Code equality first, then user/public eligibility checks.');
suggest('offcode', 'recommended', 'user_available_credit', { user_id: 1, used: 1, expire_at: 1 },
  'Controllers/Finance/Utilities.java:42', 'Available unexpired user discounts; section/amount remain residual. Does not cover amount sorting.');
suggest('offcode', 'optional', 'admin_created', { created_at: -1 },
  'DB/OffcodeRepository.java:26', 'Unfiltered admin newest-first list.');
suggest('credit', 'optional', 'credit_phone', { phone: 1 },
  'Controllers/Finance/Off/OffCodeController.java:176', 'Exact phone credit lookup.');
suggest('credit', 'optional', 'credit_mail', { mail: 1 },
  'Controllers/UserController.java:478', 'Mail branch of signup credit lookup.');
suggest('settlement_request', 'recommended', 'user_status_created', { user_id: 1, status: 1, created_at: -1 },
  'Controllers/Teaching/TeachController.java:1300', 'Pending-request existence and status-filtered user history; without status only the user prefix is bounded.');
suggest('settlement_request', 'optional', 'status_paid', { status: 1, paid_at: -1 },
  'Service/dashboard/DashboardService.java:146', 'Paid settlements in a date range, and status-only pending counts.');
suggest('settlement_request', 'optional', 'settlement_reference', { ref_id: 1 },
  'Controllers/Advisor/AdvisorController.java:1215', 'Fetch settlement receipts by their reference IDs.');
suggest('settlement_request', 'optional', 'user_section', { user_id: 1, section: 1 },
  'DB/UserRepository.java:512', 'Advisor settlement totals in a correlated lookup.');

suggest('comments', 'essential', 'reference_public_comments', { section: 1, ref_id: 1, status: 1, created_at: -1 },
  'Controllers/CommentController.java:209', 'Public reference comments when section, ref_id and accepted status are all specified.');
suggest('comments', 'recommended', 'moderation_comments', { status: 1, created_at: -1 },
  'Controllers/CommentController.java:234', 'Status-filtered moderation; also bounds pending-count queries.');
suggest('comments', 'recommended', 'user_comments', { user_id: 1, created_at: -1 },
  'Controllers/CommentController.java:487', 'Own-comment history with optional status/section; optional filters stay residual.');
suggest('comments', 'optional', 'admin_created', { created_at: -1 },
  'Controllers/CommentController.java:239', 'Admin list with no status/reference/user equality.');
suggest('comments', 'optional', 'reference_accepted', { ref_id: 1, status: 1, created_at: -1 },
  'Controllers/CommentController.java:670', 'Teacher comments spanning references without a section filter; marked stays residual.');
suggest('ticket', 'essential', 'user_send_date', { user_id: 1, send_date: -1 },
  'Service/dashboard/DashboardUtil.java:40', 'User ticket history/dashboard. The created_at range is residual to retain send_date ordering.');
suggest('ticket', 'recommended', 'advisor_send_date', { advisor_id: 1, send_date: -1 },
  'Controllers/Ticket/Utilities.java:158', 'Advisor branch of user/advisor $or; status and section remain residual.');
suggest('ticket', 'recommended', 'status_send_date', { status: 1, send_date: -1 },
  'Controllers/Ticket/TicketController.java:120', 'Status-filtered admin queue; chats existence checks remain residual.');
suggest('ticket', 'optional', 'all_send_date', { send_date: -1 },
  'Controllers/Ticket/TicketController.java:120', 'Unfiltered/archive queue; $ne status does not supply an equality prefix.');
suggest('ticket', 'optional', 'reference_send_date', { ref_id: 1, send_date: -1 },
  'Controllers/Ticket/TicketController.java:111', 'Reference-filtered support history.');

suggest('activation', 'recommended', 'username_created', { username: 1, created_at: -1 },
  'DB/UserRepository.java:45', 'SMS resend checks and per-username cleanup.');
suggest('activation', 'optional', 'validation_token', { token: 1 },
  'Routes/API/UserAPIRoutes.java:473', 'Verification by token plus username/mail/code; residual checks are cheap if token is selective.');
suggest('activation', 'optional', 'cleanup_created', { created_at: 1 },
  'Controllers/Jobs.java:510', 'Global numeric-timestamp cleanup; this is deliberately not a TTL index.');
suggest('mail_queue', 'essential', 'pending_created', { status: 1, created_at: -1 },
  'Controllers/Jobs.java:716', 'Background pending-mail polling in its existing newest-first order.');
suggest('sms_queue', 'essential', 'pending_created', { status: 1, created_at: -1 },
  'Controllers/Jobs.java:780', 'Background pending-SMS polling in its existing newest-first order.');
suggest('mail_queue', 'optional', 'quiz_reminder', { mode: 1, quiz_id: 1, user_id: 1 },
  'Controllers/Jobs.java:477', 'Prevent repeated reminder enqueueing via the existing existence check; non-unique is only a performance aid.');
suggest('mail_queue', 'optional', 'notification_cleanup', { mode: 1, notif_id: 1 },
  'Controllers/Notif/NotifController.java:617', 'Remove queued messages when a notification is deleted.');
suggest('sms_queue', 'optional', 'notification_cleanup', { mode: 1, notif_id: 1 },
  'Controllers/Notif/NotifController.java:623', 'Remove queued SMS messages when a notification is deleted.');
suggest('notif', 'optional', 'created_history', { created_at: -1 },
  'Controllers/Notif/NotifController.java:72', 'Notification admin history; optional send_via/count predicates remain residual.');

suggest('question', 'essential', 'organization_lookup', { organization_id: 1 },
  'Controllers/Question/QuestionController.java:958', 'Exact question-code lookup and batch import duplicate checks.');
suggest('question', 'essential', 'subject_created', { subject_id: 1, created_at: -1 },
  'Controllers/Question/QuestionController.java:888', 'Subject browsing in either date direction, subject counts and custom-quiz selection.');
suggest('question', 'recommended', 'question_tags', { tags: 1 },
  'Controllers/Jobs.java:608', 'Tag counts/recalculation and tag-constrained custom quizzes; multikey.');
suggest('question', 'optional', 'question_author', { author: 1 },
  'Controllers/Jobs.java:669', 'Author recalculation and author-constrained custom quizzes use author, not authorId.');
suggest('question', 'optional', 'all_created', { created_at: -1 },
  'Controllers/Question/QuestionController.java:908', 'Date-ordered question browse without a subject filter.');
suggest('escape_quiz_questions', 'recommended', 'organization_lookup', { organization_id: 1 },
  'Controllers/Quiz/QuizController.java:2438', 'Escape question secondary-key lookup.');
suggest('subject', 'recommended', 'subject_code', { code: 1 },
  'Service/Question/QuestionService.java:518', 'Subject-code lookup during question import and quiz construction.');
suggest('subject', 'recommended', 'lesson_grade_name', { 'lesson._id': 1, 'grade._id': 1, name: 1 },
  'Controllers/ContentController.java:137', 'Lesson lookup and exact lesson/grade/subject-name checks.');
suggest('subject', 'optional', 'subject_grade', { 'grade._id': 1 },
  'Controllers/ContentController.java:313', 'Grade-only dependency checks cannot efficiently use a lesson-leading index.');
suggest('author', 'recommended', 'author_code', { code: 1 },
  'Service/Question/QuestionService.java:526', 'Code-based import and secondary-key lookups.');
suggest('author', 'optional', 'author_name', { name: 1 },
  'Controllers/Jobs.java:662', 'Author-name recalculation.');
suggest('question_tag', 'recommended', 'tag_code', { code: 1 },
  'Service/Question/QuestionService.java:535', 'Tag-code lookup and generated-code collision checks.');
suggest('question_tag', 'recommended', 'tag_label', { tag: 1 },
  'Service/Question/QuestionService.java:545', 'Tag-name lookup during import and recalculation; distinct from code.');

suggest('content', 'essential', 'content_slug', { slug: 1 },
  'Controllers/Content/StudentContentController.java:429', 'Public detail-page secondary key.');
suggest('content', 'essential', 'buyer_created', { 'users._id': 1, created_at: -1 },
  'Controllers/Content/StudentContentController.java:369', 'Purchased-content history; register_at within $elemMatch stays residual.');
suggest('content', 'recommended', 'visible_catalog', { visibility: 1, priority: 1, created_at: -1 },
  'Controllers/Content/StudentContentController.java:294', 'Public catalog default order; optional price/duration/teacher filters remain residual.');
suggest('content', 'recommended', 'teacher_catalog', { teacher_ids: 1, visibility: 1, priority: 1 },
  'Controllers/Content/StudentContentController.java:1073', 'Visible teacher catalog; teacher_ids is the only array in this key.');
suggest('content', 'optional', 'tag_catalog', { tags: 1, visibility: 1, priority: 1, created_at: -1 },
  'Controllers/Content/StudentContentController.java:265', 'Tag-equality public catalog. Keep separate from teacher_ids and users arrays.');
suggest('video', 'essential', 'video_slug', { slug: 1 },
  'Service/video/StudentVideoService.java:202', 'Public video detail lookup.');
suggest('video', 'recommended', 'visible_catalog', { visibility: 1, priority: 1, created_at: -1, _id: -1 },
  'Service/video/StudentVideoService.java:140', 'Default student video pagination including _id tie-breaker; author/tag filters stay residual.');
suggest('video', 'recommended', 'visible_seen', { visibility: 1, seen: -1, priority: 1 },
  'Service/video/StudentVideoService.java:145', 'Most-seen student list and dashboard top videos.');
suggest('video', 'recommended', 'visible_rate', { visibility: 1, rate: -1, priority: 1 },
  'Service/video/StudentVideoService.java:146', 'Top-rated student list and dashboard top videos.');
suggest('video', 'optional', 'tag_catalog', { tags: 1, visibility: 1, priority: 1, created_at: -1, _id: -1 },
  'Service/video/StudentVideoService.java:117', 'Tag-equality default ordering and tag counts; measure before adding beside the general catalog index.');
suggest('video', 'optional', 'admin_catalog', { priority: 1, created_at: -1 },
  'Service/admin/AdminVideoService.java:244', 'Default admin list without visibility equality; visible_catalog cannot supply this sort.');
suggest('video_bookmark', 'recommended', 'user_video', { user_id: 1, video_id: 1 },
  'Service/video/StudentVideoService.java:125', 'User bookmark list and exact toggle/existence checks.');
suggest('video_bookmark', 'optional', 'video_cleanup', { video_id: 1 },
  'DB/VideoRepository.java:61', 'Delete bookmarks by video alone; user_video does not have the right prefix.');
suggest('video_likes', 'recommended', 'video_user', { video_id: 1, user_id: 1 },
  'Service/video/StudentVideoService.java:50', 'Exact reaction lookup and video-only cleanup.');
suggest('video_seen', 'recommended', 'video_user', { video_id: 1, user_id: 1 },
  'Service/video/StudentVideoService.java:244', 'Distinct-view existence check and video-only cleanup; user_id can be ObjectId or string.');
suggest('video_seen', 'optional', 'video_time', { video_id: 1, _id: 1 },
  'Service/admin/AdminVideoService.java:295', 'Video-specific statistics use ObjectId time ranges, not created_at. Global weekly report already uses _id.');

suggest('irysc_quiz', 'recommended', 'student_created', { 'students._id': 1, created_at: -1 },
  'Controllers/ProfileConfigController.java:261', 'Student membership/history and badge counts; report_status is optional across these callers.');
suggest('open_quiz', 'recommended', 'student_created', { 'students._id': 1, created_at: -1 },
  'Controllers/ProfileConfigController.java:270', 'Student open-quiz history and membership checks.');
suggest('school_quiz', 'recommended', 'student_created', { 'students._id': 1, created_at: -1 },
  'Controllers/Quiz/StudentQuizController.java:582', 'Student school-quiz history; visibility/status/time filters remain residual.');
suggest('school_quiz', 'recommended', 'creator_created', { created_by: 1, created_at: -1 },
  'Controllers/Quiz/QuizController.java:1227', 'Creator-owned quiz lists and advisor dashboard counts.');
suggest('online_standing', 'optional', 'student_membership', { 'students._id': 1 },
  'Controllers/Quiz/StudentQuizController.java:404', 'First branch of online-standing membership $or.');
suggest('online_standing', 'optional', 'team_membership', { 'students.team': 1 },
  'Controllers/Quiz/StudentQuizController.java:405', 'Second branch of membership $or; use a separate index rather than two array paths in one key.');
suggest('escape_quiz', 'optional', 'student_membership', { 'students._id': 1 },
  'Controllers/Quiz/StudentQuizController.java:394', 'Escape student-list query reuses students._id; confirm stored shape against the inconsistent students_id badge query.');
suggest('custom_quiz', 'recommended', 'user_status', { user_id: 1, status: 1 },
  'Controllers/Quiz/StudentQuizController.java:663', 'User-owned custom quizzes; status is $ne wait, and no sort is requested.');
suggest('custom_quiz', 'optional', 'status_created', { status: 1, created_at: -1 },
  'DB/CustomQuizRepository.java:35', 'Paid/finished registrations and waiting-quiz cleanup.');
for (const collection of ['irysc_quiz', 'open_quiz', 'online_standing', 'escape_quiz']) {
  suggest(collection, 'optional', 'visible_priority', { visibility: 1, priority: 1 },
    'Controllers/Quiz/PackageController.java:505', 'Public quiz listing order; registration-window ranges remain residual.');
  suggest(collection, 'optional', 'quiz_title', { title: 1 },
    'Controllers/Quiz/PackageController.java:227', 'Exact title-based detail lookup, not a substring search.');
}
for (const collection of ['irysc_quiz', 'school_quiz']) {
  suggest(collection, 'optional', 'corrector_start', { 'correctors.user_id': 1, mode: 1, start: -1 },
    'Controllers/Quiz/TashrihiQuizController.java:921', 'Assigned tashrihi corrector queue with mode equality and start ordering.');
}
suggest('irysc_quiz', 'optional', 'quiz_start', { start: 1 },
  'Controllers/Jobs.java:455', 'Reminder job selects a start-time window; students existence stays residual.');
suggest('quiz_package', 'optional', 'grade_priority', { grade_id: 1, priority: 1 },
  'Controllers/Quiz/PackageController.java:673', 'Grade-specific package listing; optional expiry/lesson filters stay residual.');
suggest('quiz_package', 'optional', 'package_title', { title: 1 },
  'Controllers/Quiz/PackageController.java:298', 'Exact title-based package detail lookup.');
suggest('taraz_ranking', 'recommended', 'user_rank', { user_id: 1 },
  'Controllers/Quiz/RegularQuizController.java:1669', 'Per-user rankings, batch ranking lookup and ranking writes.');
suggest('taraz_ranking', 'optional', 'grade_rank', { grade_id: 1, grade_rank: 1 },
  'Controllers/UserController.java:1477', 'Top ranks within a grade, ordered by grade_rank.');
suggest('taraz_ranking', 'optional', 'global_rank', { rank: 1 },
  'Controllers/UserController.java:1483', 'Global top-rank range and ascending rank order.');

suggest('advisor_requests', 'recommended', 'user_created', { user_id: 1, created_at: -1 },
  'Controllers/Advisor/StudentAdviceController.java:477', 'Student request history, also bounds recent unpaid requests.');
suggest('advisor_requests', 'recommended', 'advisor_created', { advisor_id: 1, created_at: -1 },
  'Controllers/Advisor/AdvisorController.java:603', 'Advisor request history and advisor settlement lookup prefix.');
suggest('advisor_requests', 'recommended', 'pair_answer_active', { user_id: 1, advisor_id: 1, answer: 1, active_at: -1 },
  'Controllers/Advisor/AdvisorController.java:622', 'Active/duplicate relationship checks and renewal time windows. Does not cover sorting by created_at.');
suggest('advisor_requests', 'optional', 'pair_answer_paid', { user_id: 1, advisor_id: 1, answer: 1, paid_at: -1 },
  'Controllers/Jobs.java:84', 'Latest accepted paid request per pair; useful when many historical requests exist.');
suggest('advisor_requests', 'optional', 'answer_created', { answer: 1, created_at: -1 },
  'DB/AdvisorRequestsRepository.java:41', 'Global pending/accepted dashboard counts and registration date ranges.');
suggest('advisor_finance_offer', 'optional', 'advisor_created', { advisor_id: 1, created_at: -1 },
  'Controllers/Advisor/AdvisorController.java:281', 'Plans by advisor; optional visibility remains residual.');
suggest('advisor_meeting', 'recommended', 'advisor_created', { advisor_id: 1, created_at: -1 },
  'DB/AdvisorMeetingRepository.java:42', 'Advisor current-meeting time window and monthly counts.');
suggest('advisor_meeting', 'recommended', 'student_created', { student_id: 1, created_at: -1 },
  'DB/AdvisorMeetingRepository.java:83', 'Student current-meeting time window.');
suggest('advisor_meeting', 'optional', 'all_created', { created_at: -1 },
  'DB/AdvisorMeetingRepository.java:124', 'Global current-meeting query, monthly counts and cleanup.');
suggest('schedule', 'essential', 'user_week', { user_id: 1, week_start_at_int: -1 },
  'Service/advice/ScheduleService.java:441', 'Student schedule history and week ranges.');
suggest('schedule', 'recommended', 'advisor_week', { advisors: 1, week_start_at_int: -1 },
  'DB/ScheduleRepository.java:39', 'Advisor schedule queue and monthly counts; advisors is multikey.');
suggest('schedule', 'recommended', 'user_week_string', { user_id: 1, week_start_at: 1 },
  'Service/advice/ScheduleService.java:191', 'Exact week_start_at string lookup uses a different field from week_start_at_int.');
suggest('schedule', 'optional', 'schedule_item', { 'days.items._id': 1 },
  'Service/advice/ScheduleService.java:400', 'Locate a schedule by nested item ID when schedule ID is not supplied.');
suggest('teach_schedule', 'essential', 'student_start', { 'students._id': 1, start_at: 1 },
  'Controllers/ProfileConfigController.java:90', 'Student attendance/history and start-time ranges; multi-session date fields remain residual.');
suggest('teach_schedule', 'recommended', 'teacher_start', { user_id: 1, start_at: -1 },
  'Controllers/Advisor/AdvisorController.java:1194', 'Teacher schedules/settlements and start_at order; existence predicates remain residual.');
suggest('teach_schedule', 'recommended', 'requester_start', { 'requests._id': 1, start_at: 1 },
  'Controllers/Teaching/Utility.java:522', 'Student teaching requests via $elemMatch, with optional single-session start-time range.');
suggest('teach_schedule', 'optional', 'teacher_multi_date', { user_id: 1, start_date: 1 },
  'Controllers/Teaching/TeachController.java:943', 'Multi-session branch uses start_date rather than start_at.');
suggest('teach_schedule', 'optional', 'request_expiry', { 'requests.expire_at': 1 },
  'Controllers/Jobs.java:387', 'Expired pending/accepted request cleanup; request status stays residual within $elemMatch.');
//suggest('teach_rate', 'recommended', 'student_teacher', { student_id: 1, teacher_id: 1 },
//  'Controllers/Teaching/StudentTeachController.java:528', 'Exact student/teacher rating lookup.');
//suggest('std_rate_in_teach', 'recommended', 'student_teacher', { student_id: 1, teacher_id: 1 },
//  'Controllers/Teaching/TeachController.java:1428', 'Exact teacher rating of a student; also bounds student badge checks.');
//suggest('teach_report', 'recommended', 'schedule_sender', { schedule_id: 1, send_from: 1 },
//  'Controllers/Teaching/StudentTeachController.java:767', 'Find report for schedule and sender; participant checks remain residual.');
//suggest('teach_report', 'recommended', 'unseen_created', { seen: 1, created_at: -1 },
//  'DB/TeachReportRepository.java:33', 'Recent unseen dashboard reports.');
suggest('advice_report', 'recommended', 'unseen_created', { seen: 1, created_at: -1 },
  'DB/AdviceReportRepository.java:34', 'Recent unseen advice dashboard reports.');
suggest('advice_report', 'optional', 'advisor_created', { advisor_id: 1, created_at: -1 },
  'Service/advice/AdviceTagReportService.java:143', 'Advisor/date report filtering and advisor lookup prefix; send_from remains residual.');
suggest('advice_report', 'optional', 'student_created', { student_id: 1, created_at: -1 },
  'Service/advice/AdviceTagReportService.java:146', 'Student/date report filtering.');

suggest('psychology_exam', 'essential', 'exam_code', { code: 1 },
  'DB/PsychologyExamRepository.java:14', 'Current exam identity is string code; do not substitute exam_id.');
suggest('psychology_settings', 'recommended', 'settings_alias', { aliases: 1 },
  'Service/psychology/PsychologyService.java:387', 'Alias branch of slug/aliases $or. Slug already has an application-managed unique index.');
suggest('psychology_attempt', 'essential', 'user_created', { user_id: 1, created_at: -1 },
  'Service/psychology/PsychologyService.java:531', 'All-status enrollment history; saved inventory already contains this exact key.');
suggest('psychology_attempt', 'recommended', 'exam_created', { exam_code: 1, created_at: -1 },
  'Service/psychology/PsychologyService.java:613', 'Exam report with optional status; old exam_id/date index does not serve current exam_code queries.');
suggest('psychology_attempt', 'recommended', 'user_completed', { user_id: 1, status: 1, completed_at: -1, _id: -1 },
  'Service/psychology/PsychologyService.java:547', 'Completed exams history with the actual completed_at/_id ordering; also bounds badge status counts.');
suggest('psychology_attempt', 'optional', 'exam_status_created', { exam_code: 1, status: 1, created_at: -1 },
  'Service/psychology/PsychologyService.java:616', 'Status-filtered exam reports and enrollment counts; cannot sort no-status reports like exam_created.');

// Lower-volume secondary-key/configuration lookups: add only where collection
// size and cache misses justify them. These are suggestions, not blanket DDL.
for (const collection of ['profile_config', 'config_dashboard', 'user_badge', 'user_level', 'life_schedule']) {
  const sources = {
    profile_config: 'Controllers/ProfileConfigController.java:24',
    config_dashboard: 'Service/dashboard/ConfigDashboardService.java:24',
    user_badge: 'Controllers/Badge/BadgeController.java:192',
    user_level: 'Controllers/Level/LevelController.java:60',
    life_schedule: 'Controllers/Advisor/StudentAdviceController.java:347',
  };
  suggest(collection, 'optional', 'user_lookup', { user_id: 1 },
    sources[collection], 'Common.findBySecKey queries user_id on a cache miss.');
}
suggest('user_point', 'recommended', 'user_action_ref', { user_id: 1, action: 1, ref: 1, additional: 1 },
  'Controllers/Point/PointController.java:99', 'Point-award existence checks; prefix also serves daily advice and profile-completion checks.');
suggest('point', 'optional', 'action_lookup', { action: 1 },
  'Controllers/Point/PointController.java:94', 'Action configuration secondary-key lookup.');
suggest('user_gift', 'recommended', 'unique_key_lookup', { unique_key: 1 },
  'Controllers/AlertController.java:58', 'Generated gift/user secondary key; index is non-unique despite its field name.');
suggest('user_gift', 'optional', 'user_finished_expiry', { user_id: 1, status: 1, expire_at: -1 },
  'Controllers/Config/GiftController.java:713', 'Finished gift history by expiry.');
suggest('certificate', 'optional', 'visible_user_nid', { 'users.NID': 1, visibility: 1 },
  'Controllers/Certification/StudentCertification.java:24', 'Certificates for the authenticated national ID.');
suggest('school', 'optional', 'school_account', { user_id: 1 },
  'Controllers/Quiz/GroupQuizPurchaseController.java:71', 'Schools owned by an account.');
suggest('city', 'optional', 'state_cities', { state_id: 1 },
  'Controllers/Config/CityController.java:29', 'Cities grouped by state.');
suggest('teacher_bio', 'optional', 'teacher_name', { name: 1 },
  'Service/video/StudentVideoService.java:350', 'Teacher biography secondary-key lookup.');
suggest('course_introduction', 'optional', 'course_title', { title: 1 },
  'Service/admin/AdminCourseIntroductionService.java:46', 'Course secondary-key lookup is title, as configured in the repository.');
suggest('seo', 'optional', 'package_lookup', { package_id: 1 },
  'Controllers/Content/ContentConfigController.java:137', 'Package-specific SEO secondary-key lookup.');
suggest('rss', 'optional', 'rss_today', { today: -1 },
  'Routes/API/GeneralAPIRoutes.java:551', 'Daily RSS secondary key and fallback latest date.');
suggest('daily_adv', 'optional', 'unexpired_advice', { expire_at: 1 },
  'Controllers/DailyAdv/DailyAdvController.java:97', 'Unexpired daily-advice items using numeric timestamps.');
suggest('missed_chunks', 'optional', 'chunk_created', { created_at: 1 },
  'schedule/MissedChunksScheduler.java:112', 'Recent missing chunks and explicit one-day cleanup; not a TTL index.');

const apply = process.env.IRYSC_APPLY_INDEXES === 'yes';
const names = (process.env.IRYSC_INDEX_NAMES || '').split(',').map(s => s.trim()).filter(Boolean);
const tiers = (process.env.IRYSC_INDEX_TIERS || '').split(',').map(s => s.trim()).filter(Boolean);
if (names.length && tiers.length)
  throw Error('Select IRYSC_INDEX_NAMES or IRYSC_INDEX_TIERS, not both.');
for (const name of names) {
  if (!candidates.some(c => c.collection + '.' + c.name === name))
    throw Error('Unknown index selection: ' + name);
}
for (const tier of tiers) {
  if (!['essential', 'recommended', 'optional'].includes(tier))
    throw Error('Unknown index tier: ' + tier);
}
if (apply && !names.length && !tiers.length)
  throw Error('Applying requires an explicit IRYSC_INDEX_NAMES or IRYSC_INDEX_TIERS selection.');
if (apply && !process.env.IRYSC_MONGO_URI)
  throw Error('Applying requires IRYSC_MONGO_URI.');

const selected = candidates.filter(c => names.length
  ? names.includes(c.collection + '.' + c.name)
  : !tiers.length || tiers.includes(c.tier));
const database = process.env.IRYSC_MONGO_URI
  ? new Mongo(process.env.IRYSC_MONGO_URI).getDB(process.env.IRYSC_MONGO_DB || 'gachesefid')
  : null;
const collectionNames = database ? database.getCollectionNames() : [];
const indexCache = new Map();
function sameKeys(a, b) {
  return JSON.stringify(Object.entries(a)) === JSON.stringify(Object.entries(b));
}
function covers(index, key) {
  // Be conservative: partial/sparse/hidden/non-simple-collation/TTL indexes
  // are not treated as general-purpose replacements just because keys match.
  if (index.partialFilterExpression || index.sparse || index.hidden ||
      (index.collation && index.collation.locale !== 'simple') ||
      index.expireAfterSeconds !== undefined) return false;
  const entries = Object.entries(index.key);
  const wanted = Object.entries(key);
  return entries.length >= wanted.length && wanted.every(
    ([field, direction], i) => entries[i][0] === field && entries[i][1] === direction,
  );
}

// Complete the read-only preflight before creating any selected indexes.
const plan = selected.map(candidate => {
  if (!database) return { ...candidate, action: 'proposed-offline' };
  if (!collectionNames.includes(candidate.collection))
    return { ...candidate, action: 'review-missing-collection' };
  if (!indexCache.has(candidate.collection))
    indexCache.set(candidate.collection, database.getCollection(candidate.collection).getIndexes());
  const current = indexCache.get(candidate.collection);
  const covering = current.find(index => covers(index, candidate.key));
  if (covering) return { ...candidate, action: 'already-covered', coveredBy: covering.name };
  if (current.some(index => index.name === candidate.name))
    return { ...candidate, action: 'review-name-conflict' };
  if (current.some(index => sameKeys(index.key, candidate.key)))
    return { ...candidate, action: 'review-index-options' };
  return { ...candidate, action: 'proposed' };
});
for (const item of plan) print(JSON.stringify(item));
if (apply && plan.some(item => item.action.startsWith('review-')))
  throw Error('Preflight needs review; no indexes were created. Resolve the reported conflicts or narrow the selection.');
if (apply) {
  for (const item of plan.filter(item => item.action === 'proposed')) {
    database.getCollection(item.collection).createIndex(item.key, { name: item.name });
    print(JSON.stringify({ collection: item.collection, name: item.name, action: 'created' }));
  }
}
