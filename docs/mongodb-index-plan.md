# MongoDB index review

The original script covered only `transaction` and `comments`. The current catalog is [db/tools/indexes.js](../db/tools/indexes.js): **146 non-unique candidates across 59 collections**, divided into **19 essential**, **50 recommended**, and **77 optional** access paths. These are candidates to evaluate against real traffic, not a recommendation to install all 146 indexes.

This review follows production queries through controllers, services, routes, utilities, jobs, repository methods, and aggregation pipelines, and checks the psychology migration scripts. All **88 collection names declared by repositories** were considered, including collections without a new proposal. Each catalog entry includes its ordered key, source location, purpose, and limitations. Source locations are relative to `src/main/java/irysc/gachesefid/`.

This is a source-code audit. No live database was connected to or modified during this review. [mongodb-index-inventory.json](mongodb-index-inventory.json) is a **historical inventory**, not a fresh measurement: it contains 73 collections, older psychology `exam_id` indexes, and a `psychology_attempt` `{user_id:1,created_at:-1}` index. Current psychology relation queries use `exam_code`. Check the deployment's migration state and current indexes before applying anything.

## First priority

“Essential” means an important access path with high confidence from the code. Actual benefit depends on collection size, frequency, and existing indexes. Existing `_id` indexes already serve ID-bound reads, writes, and joins.

| Collection | Suggested key | Query served |
| --- | --- | --- |
| `user` | `{phone:1}` | Login and phone identity branch |
| `user` | `{mail:1}` | Login and mail identity branch |
| `user` | `{NID:1}` | National-ID lookup and secondary-key cache misses |
| `transaction` | `{ref_id:1}` | Payment callback reference lookup |
| `transaction` | `{order_id:1}` | Checkout order collision checks |
| `transaction` | `{user_id:1,status:1,created_at:-1,_id:-1}` | Successful user history with exact pagination order |
| `comments` | `{section:1,ref_id:1,status:1,created_at:-1}` | Accepted comments for one section/reference |
| `ticket` | `{user_id:1,send_date:-1}` | User history and dashboard tickets |
| `mail_queue` | `{status:1,created_at:-1}` | Pending-mail polling |
| `sms_queue` | `{status:1,created_at:-1}` | Pending-SMS polling |
| `question` | `{organization_id:1}` | Question-code lookup and import checks |
| `question` | `{subject_id:1,created_at:-1}` | Subject browsing/counts and custom-quiz selection |
| `content` | `{slug:1}` | Public detail lookup |
| `content` | `{"users._id":1,created_at:-1}` | Purchased-content history |
| `video` | `{slug:1}` | Public video detail lookup |
| `schedule` | `{user_id:1,week_start_at_int:-1}` | Student schedule history and week ranges |
| `teach_schedule` | `{"students._id":1,start_at:1}` | Student classes and attendance time ranges |
| `psychology_exam` | `{code:1}` | String exam-code lookup; retain a full unique version if present |
| `psychology_attempt` | `{user_id:1,created_at:-1}` | All-status enrollment history; already in the saved inventory |

The login query uses `$or` across `phone` and `mail`; one compound `{phone,mail}` index does not replace an index for each independent branch. Use the actual fields, not `username`, `email`, or lowercase `nid`.

## Additional coverage

All recommended and optional keys have individual source evidence in the executable catalog.

| Area | Collections and access paths |
| --- | --- |
| Finance | `transaction` status/date admin lists; optional buyer/product receipt lookup. `offcode` redemption and user/used/expiry checks. `settlement_request` user/status, with optional paid-date, reference, and user/section totals. `credit` phone/mail lookups are optional. |
| Comments/support | `comments` status/date moderation and user/date history; optional global date and reference/status history. `ticket` advisor/date and status/date queues; optional global/reference queues. |
| Auth/queues | `activation` username/date resend checks; optional token verification and numeric-date cleanup. Mail/SMS polling, with optional reminder checks and notification removal. `notif` history is optional. |
| Question bank | `question` tags and optional author/date indexes. `escape_quiz_questions` organization code. `subject` code and lesson/grade/name. `author` code. `question_tag` has separate code and tag-name access paths. |
| Content/video | `content` visibility/priority/date and teacher catalogs; optional tag catalog. `video` has three public orders: priority/date/ID, seen/priority, rate/priority. `video_bookmark`, `video_likes`, and `video_seen` need participant/video pairs. Video statistics use `_id` time ranges. |
| Quizzes/rankings | `irysc_quiz`, `open_quiz`, `school_quiz` student/date; `school_quiz` creator/date; `hw` membership; `custom_quiz` user/status; `taraz_ranking` user. Public catalogs, exact titles, corrector queues, online team membership, grade/global ranks, and package lookups are optional. |
| Advice | `advisor_requests` student/date, advisor/date, user/advisor/answer/active-date. Optional paid-date variant serves the latest-paid-request job. `advisor_meeting` advisor/date and student/date. `advisor_finance_offer` advisor/date is optional. |
| Schedules/reports | `schedule` advisor/week and exact user/week-string. `teach_schedule` teacher/start and requester/start. `teach_rate`, `std_rate_in_teach` participant pairs. `teach_report` schedule/sender and unseen/date. `advice_report` unseen/date, with optional advisor/student date filters. |
| Psychology | `psychology_attempt` exam-code/date and user/status/completed-date/ID. Exam-code/status/date is optional for frequent status-filtered reports. `psychology_settings.aliases` supplements the existing unique slug index for the `$or`. |
| Profiles/rewards | `user_point` user/action/ref/additional; `user_gift.unique_key`. Optional user-key indexes on `profile_config`, `config_dashboard`, `user_badge`, `user_level`, `life_schedule`; optional gift expiry history and `point.action`. |
| Smaller collections | Optional `certificate.users.NID`/visibility, `school.user_id`, `city.state_id`, `teacher_bio.name`, `course_introduction.title`, `seo.package_id`, `rss.today`, `daily_adv.expire_at`, `missed_chunks.created_at`. |

## Corrections and limits

- **Optional equality fields change sort eligibility.** The transaction user-history index cannot replace `{status:1,created_at:-1}` for all-user admin history. The comment reference index cannot sort all moderation or unfiltered lists. `{exam_code:1,status:1,created_at:-1}` cannot replace `{exam_code:1,created_at:-1}` when status is omitted. Completed results sort by `completed_at` and `_id`, not `created_at`. See MongoDB's [equality/sort/range guidance](https://www.mongodb.com/docs/manual/tutorial/equality-sort-range-guideline/).
- **Residual filters are intentional.** The ticket dashboard filters a `created_at` range but sorts `send_date`; user/send-date keeps that order and filters creation time afterward. Advice renewals filter `active_at` but sometimes sort `created_at`; the active-date candidate helps filtering without promising sort removal. Multi-session teaching uses `start_date`/`end_date`, so `start_at` alone does not fully serve that branch.
- **Keep independent arrays separate.** `tags`, `users`, `teacher_ids`, `students`, `requests`, `advisors`, `accesses`, and `correctors` can be multikey. Do not combine unrelated arrays in one compound index. Check bounds/sorts using the actual `$elemMatch` query. See [multikey restrictions](https://www.mongodb.com/docs/manual/core/indexes/index-types/index-multikey/).
- **Late aggregation stages need separate analysis.** `Common.findWithJoinUser` places lookup/unwind/project before sort. Its initial match and foreign lookups may benefit, but final sort is not necessarily index-backed. Registration counters that unwind `students`/`users` before matching timestamps do not gain an initial range scan just by indexing that timestamp. A direct `schedule.advisors` index is not a promise of indexed execution for the advisor lookup's `$expr/$in`.
- **Computed scores stay computed.** Content recommendation scores, buyer counts, grouped totals, and advisor student counts are computed during aggregation. Indexing temporary output names does not accelerate those pipelines. The global weekly video-seen report already starts with an `_id` time range, then groups and sorts a computed count.
- **Do not index likely mistakes blindly.** The question admin filter uses `authorId`, while current selection/writes use `author`/`author_id`. The advisor report lookup uses `send_form`, while writers/filtering use `send_from`. Escape membership callers disagree on `students._id` versus `students_id`. The expired-advice scheduler targets `contentRepository` with advice fields. These need separate code/data checks; this task neither changes production behavior nor proposes typo-field indexes.
- **Substring regex differs from exact lookup.** Ordinary indexes do not make unanchored, case-insensitive name/title/teacher/section/priority searches selective. Exact title/code/slug queries are separate cases. Search redesign is outside this change.
- **No TTL changes.** Most creation/expiry values are numeric milliseconds. TTL requires appropriate BSON dates and changes deletion behavior. Suggested date indexes serve existing explicit cleanup jobs without changing retention.
- **No extra indexes for ID-bound guards.** `_id` plus status, balance, order, version, or array conditions already locates at most one document. Appending every guard field adds write cost. Foreign `_id` joins also already have an index.
- **Non-unique indexes do not make check-then-insert atomic.** Order IDs, reminders, points, ratings, bookmarks, and generated codes need separate integrity/atomic-write review if enforcing uniqueness.

## Existing integrity indexes

Verify these current psychology invariants before rollout. They are **not newly introduced by the suggestion script**:

| Collection | Unique key | Current owner |
| --- | --- | --- |
| `psychology_settings` | `{exam_code:1}` | Repository constructor and migration 002 |
| `psychology_settings` | `{slug:1}` | Service settings update and migration 002 |
| `psychology_attempt` | `{exam_code:1,user_id:1}` | Repository constructor and migration 002 |
| `psychology_rating` | `{exam_code:1,user_id:1}` | Repository constructor and migration 002 |
| `psychology_media` | `{exam_code:1,kind:1}` | Repository constructor and migration 002 |
| `psychology_exam` | `{code:1}` | Migration 001 |

Do not add standalone non-unique `exam_code` indexes on attempts, ratings, or media if the full compound unique indexes already provide that prefix. The unique attempt pair already bounds exact user/exam eligibility to at most one attempt; appending status to that exact lookup is unnecessary. Exam-wide enrollment counts are a different access path.

Consider other uniqueness constraints only after checking the intended invariant, duplicates, missing/null/empty values, and types. This applies to login identifiers, order/reference IDs, slugs, question organization IDs, subject/author/tag codes, and participant pairs. `findOne` and `findBySecKey` alone do not establish uniqueness. Preserve string codes and mixed legacy user-ID types in validation.

## Collections considered without new proposals

`psychology_rating` and `psychology_media` use the integrity indexes above. For the remaining collections, current evidence is ID-bound access, inserts, small configuration/full-list reads, low-selectivity filters, or methods without production callers:

`access_request`, `admin_notif`, `advice_tag_report`, `advise_exam_tag`, `advise_tag`, `avatar`, `badge`, `branch`, `coin_history`, `config`, `content_config`, `content_quiz`, `exchange`, `gift`, `grade`, `level`, `life_style_tag`, `mail`, `package_level`, `pay_link`, `question_report`, `queue_job`, `regular_quiz_result`, `request`, `school_question`, `state`, `teach_tag_report`.

For example, `regular_quiz_result.getRegularQuizResults` filters `quiz_id`, but no production caller was found. `QuestionRepository.getAnswers` likewise has an unused `id` query. Neither justifies an index today. Small grade/branch lesson lookups, badge/tag labels and priority lists, and singleton configuration secondary keys were considered but need size/frequency evidence. `UserQuestionRepository` maps to `question`, so it does not need a duplicate collection/index set.

## Preview and apply

Run from the repository root. The old `tools/database/indexes.js` entry point forwards to the canonical script.

```sh
# Offline catalog: no credentials, connection, or database changes.
mongosh --nodb --quiet --file db/tools/indexes.js

# Read-only live comparison; set IRYSC_MONGO_URI privately beforehand.
IRYSC_INDEX_TIERS=essential mongosh --nodb --quiet --file db/tools/indexes.js

# Preview selected names (collection.name).
IRYSC_INDEX_NAMES=transaction.payment_reference,transaction.payment_order \
  mongosh --nodb --quiet --file db/tools/indexes.js

# Only after reviewing the preview and representative execution plans:
IRYSC_APPLY_INDEXES=yes \
  IRYSC_INDEX_NAMES=transaction.payment_reference,transaction.payment_order \
  mongosh --nodb --quiet --file db/tools/indexes.js
```

`IRYSC_MONGO_URI` enables connection and is required for apply. `IRYSC_MONGO_DB` defaults to `gachesefid`. Select comma-separated names or tiers (`essential`, `recommended`, `optional`), not both selector types. Apply without an explicit selector fails before connecting. Dry-run without a selector prints the full catalog.

The script preflights all selected indexes before writes. It skips full indexes with matching ordered keys or compatible longer prefixes, including existing unique indexes. Same-key partial, sparse, hidden, TTL, and non-simple-collation indexes conservatively require review rather than being counted as equivalent. [Partial-index coverage depends on the filter](https://www.mongodb.com/docs/manual/core/index-partial/). Missing collections and conflicting names also block the selected batch. It never creates missing collections, drops indexes, changes options, or introduces uniqueness. A later server/build failure can leave earlier successful builds in place; creation is not a transactional batch.

## Validate against real traffic

Inspect current indexes and collection sizes. Use real sampled values and BSON types to measure the exact query shape with `explain("queryPlanner")`, then bounded `explain("executionStats")` where safe to execute. Compare returned documents, keys/documents examined, collection scans, blocking sorts, and foreign lookup plans. An index scan alone does not prove a good plan.

```js
const userId = ObjectId('000000000000000000000001'); // replace with a real user
db.transaction.find({user_id: userId, status: 'success'})
  .sort({created_at: -1, _id: -1}).limit(20).explain('executionStats');
db.transaction.find({status: 'success'})
  .sort({created_at: -1}).limit(20).explain('executionStats');
db.psychology_attempt.find({exam_code: 'MBTI'})
  .sort({created_at: -1}).limit(25).explain('executionStats');
db.psychology_attempt.find({user_id: userId, status: 'complete'})
  .sort({completed_at: -1, _id: -1}).limit(25).explain('executionStats');
db.video.find({visibility: true})
  .sort({priority: 1, created_at: -1, _id: -1}).limit(20).explain('executionStats');
```

Test filtered/unfiltered variants separately, especially optional status, role, tag, author, visibility, and participant filters. Use actual aggregation pipelines when lookup/unwind affects sort eligibility. After rollout, inspect usage over a representative period alongside write latency/storage. Do not automatically drop old or prefix indexes. For rollback, record and remove only newly created indexes after checking other consumers.
