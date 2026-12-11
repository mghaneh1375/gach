# Open and IRYSC exam separation

This release requires one offline migration and matching backend/student-panel/admin-panel deployment. It does not migrate school, custom, content, psychology, or other exam types. Run the script against the database named in your MongoDB URI; it never reads application credentials.

## Storage

`open_quiz` and `irysc_quiz` contain metadata and rebuildable card summaries. Shared collections use `exam_type` (`open` or `irysc`), `exam_id`, and `user_id`, preserving BSON identifier types:

- `exam_registrations`: payment/enrollment information and remaining registration fields at the root, alongside `exam_type`, `exam_id`, and `user_id`. For example, `paid` and `register_at` are root fields; there is no `data` wrapper.
- `exam_attempts`: answer bytes or essay/file references, timing, answer revision, and latest request metadata at the root, without a `data` wrapper. No payload hashes.
- `exam_student_results`: versioned student results, including historical results converted into the same structure. There is no `kind` discriminator. Converted rows retain their historical source IDs in `source_ids`.
- `exam_reports`: versioned rankings, question/general statistics, report status, and activity timestamps at the root, without a `data` wrapper. Each `ranking_list` entry stores the student's identity as `user_id`, not `_id`.
- `exam_feedback`: non-empty individual feedback (`kind: rating`), with root-level `rate` and `rate_at` fields and no `data` wrapper. Unrated students do not get empty placeholder rows. Any existing non-empty rating metadata, including a timestamp without a score, is preserved. Existing APIs have no quiz comment section; this migration does not introduce a new commenting feature or move unrelated comments.

Metadata `report_version` identifies the published report and student results. The backend selects this version; clients do not supply it. A rebuild writes the new results and report before publishing the metadata pointer. Unpublished grading versions are invisible to readers. After successful publication, obsolete result/report versions are deleted. Cleanup failures are logged without failing publication; an hourly sweep retries cleanup and removes abandoned unpublished generations. The sweep starts one minute after startup and acquires the exam lock before checking the current published version.

No `exam_read_*` MongoDB views are created or queried. Exam repositories query metadata directly and add joins for student/report fields only when required by the filter, projection, or ordering. Registration counts and purchase reports query registrations directly. Launch/save uses indexed single-student reads and cached metadata. Attempts never enter the application cache. Existing controller document shapes are assembled at the repository boundary; full-roster admin/report operations can still be expensive and remain subject to MongoDB document-size limits.

Metadata-by-ID reads use Spring `@Cacheable`, keyed by exam type and the original BSON/string ID. The cache holds at most 512 immutable snapshots. Pure metadata readers use `immutableMetadata(id)` and share the same cached instance without an exam lock or a full metadata copy on each fetch. Nested question/corrector collections are immutable; mutable binary/log values are defensively copied only when those fields are requested. Editing paths use `metadata(id)` or `mutableCopy()` to obtain an isolated mutable snapshot before the existing conditional write. Cached snapshots cannot be modified through either API. Tags are cached as immutable lists. Metadata creation, edits, enrollment/rating summary changes, report publication, and deletion evict the affected metadata and tags; writes with uncertain acknowledgements also evict. Student attempts and answers are never cached. `immutableMetadataByIds(ids)` shares those same entries: it checks each ID in the cache and retrieves all misses with one full-metadata `$in` query. It returns matching exams once in requested ID order, omitting missing exams; cached misses are evicted on creation. Concurrent edits invalidate pending cache fills, preventing stale batch results from repopulating the cache. Batch fills and evictions coordinate in a fixed pool of key groups; cache hits and database reads do not acquire those monitors. Other filtered catalog lists still run their projected MongoDB queries, so list membership and ordering remain current.

The fixed pool of 256 exam locks coordinates multi-step operations within this single application instance. Different exams can hash to the same lock and wait unnecessarily. The legacy adapter's shared `writeLock` serializes only the blocks that explicitly acquire it, including operations on unrelated exams. A separate read/write lock allows repository joins to read concurrently while preventing publication/cleanup from deleting a generation that a query is still reading. Single-student reads hold their exam lock through metadata/result selection. This coordination does not cover external writers or additional application instances.

Historical `regular_quiz_result` rows for migrated exams are converted during preflight: identifiers become the normalized result key, `student_answers` becomes attempt `answers`, timing and rating fields go to their respective collections, and remaining result fields join the versioned result data. Matching historical and embedded fields must agree; conflicting values or ambiguous exam identities stop the migration before extraction. Multiple compatible historical rows for one student merge into one result with all source IDs. Historical results without enrollment are retained as result records without inventing registrations. Original historical records are also backed up in `exam_backup_results_v1`. Runtime code has no fallback to the old collection.

All writes must go through the application repositories. Single-instance per-exam coordination protects configuration/answer interleavings; running multiple application instances or external writers requires additional coordination. Do not resume an external CV or other writer that still updates embedded `students` arrays: that external integration must use the new backend/storage contract first. Its implementation is outside this repository. Shared persistence requests majority acknowledgment and journaling. A standalone server still has no replica redundancy.

## On-demand reads

Open/IRYSC student exam lists join only the requested student's enrollment, timing, rating, and published report status. Answer saves read that student's attempt without loading reports, grading results, or ratings. Individual report reads select only the student's published result/rank and general statistics; answer-sheet reads select answers and question statistics separately. Regular question-list reads use metadata; essay question lists still require student answers to calculate marking counts. Full exam assembly remains available for operations such as report generation.

Both panels keep exam-list entries as summaries and fetch questions, reports, and answer sheets in their sections. A report opens without fetching its answer sheet; viewing answers or exporting the report PDF triggers that request. Participant answer editing requests only the selected student's sheet. Reads use section loading/error states, and late responses from a previous exam/student are ignored. Successful report recalculation clears cached report/answer data through a local refresh counter; it does not send a report version to the backend.

Admin participant lists for these two exam types use `GET /quiz/manage/getParticipants/{mode}/{quizId}?pageIndex=1&pageSize=20`, returning the standard success `data` envelope with `rows`, filtered `total`, overall `registered`, `pageIndex`, `pageSize`, and `hasNextPage`. Page sizes are restricted to 1–100. Existing attendance/marking/student filters and `justRated=true` run before pagination. Requests without page parameters retain the existing `students` envelope and are used for explicit full CSV export. Opening the purchase chart requests `GET /quiz/manage/participantPurchases/{mode}/{quizId}`; its rows contain only `paid` and `registerAt`.

## Server cutover

1. Test this release and migration on a restored copy of the server database. Ensure the server has `mongosh` and supports pipeline lookups and partial indexes. Resolve historical-result conflicts reported by the dry-run before cutover.
2. When no exam is running, stop the application and any external exam-writing jobs, including any CV integration. Prevent traffic reaching an old application instance.
3. Back up the database and student answer files. Retain the previous backend and student-panel artifacts.
4. Set `MONGO_URI` to the server connection URI **including the intended database name**. Run a dry-run from the repository root:

   ```sh
   mongosh "$MONGO_URI" --file migrations/exams/001-separate-exams.js
   ```

5. Apply while the application remains stopped:

   ```sh
   EXAM_WRITES_STOPPED=1 EXAM_MIGRATION_APPLY=1 mongosh "$MONGO_URI" --file migrations/exams/001-separate-exams.js
   ```

6. Require `status: complete`, then explicitly verify before reopening traffic:

   ```sh
   EXAM_MIGRATION_VERIFY=1 mongosh "$MONGO_URI" --file migrations/exams/001-separate-exams.js
   ```

7. Deploy the backend and both panels together, start the application, and smoke-test existing quiz cards, enrollment, resume/save/reload, ratings, results, and admin reports. Older open-quiz clients without revision/request IDs cannot save; refresh the panel after deployment.

Do not point these commands at the local sample database when intending to migrate the server. The code is delivered here; no server database or running service is changed automatically.

## Verification and interruption

Dry-run performs no writes. Application startup refuses to proceed without the completed `separation_v1` marker with `schema: 4` in `exam_migration`. This script is for a cutover from the original storage; it refuses a completed older migration schema. Do not rerun it over an older deployment with new submissions: reconcile those writes before preparing a new migration or restoring a pre-cutover backup. The script backs up each original document in `exam_backup_open_v1` or `exam_backup_irysc_v1`, checks exact extracted BSON contents, identifiers and registration counts, and creates unique indexes before marking completion. Unknown student fields remain in registration data. Original answer hashes are retained only in backups.

If applying is interrupted, keep the application stopped, fix the reported issue, and rerun the apply command. Matching target rows are reused; conflicting rows stop the migration rather than being overwritten. Applying again after completion leaves data and the completion marker unchanged and ensures the query indexes exist, without replaying source backups. Verification compares against the original cutover data and is intended **before** new application writes; later legitimate saves will differ from those backups.

Backups and the historical result source are retained for recovery. Do not delete them during this release. Before reopening traffic, rollback can restore the full database/file backup and previous application artifacts. After new writes begin, restoring the old backup alone would discard new submissions; recovery must reconcile those writes first.

## Indexes

Identity/uniqueness indexes are created before copying to protect writes. The additional query indexes are built **after successful data verification**, before the completion marker is written. If an index build fails during the initial migration, status stays `running`; fix the reported index conflict and rerun apply. Dry-run and verification do not create indexes.

| Collection | Index keys |
| --- | --- |
| `exam_registrations` | Unique `(exam_type, exam_id, user_id)`; `(user_id, exam_type, exam_id)`; `(exam_type, exam_id, _id)` for ordered rosters; `(exam_type, register_at)` for date counts and purchase reports |
| `exam_attempts` | Unique `(exam_type, exam_id, user_id)`; `(user_id, exam_type, exam_id)` |
| `exam_student_results` | Unique `(exam_type, exam_id, user_id, version)`; `(exam_type, exam_id, version)` for generation cleanup |
| `exam_reports` | Unique `(exam_type, exam_id, version)` also supports published-report lookup and generation cleanup |
| `exam_feedback` | Unique `(exam_type, exam_id, user_id, kind)` restricted to `kind: rating`; non-unique `(exam_type, exam_id, user_id)` for lookups/deletion across all feedback kinds |

Answers, ranking arrays, and statistics are not indexed: their current access paths select records by exam/student/version instead. Existing metadata indexes remain in place. The normal apply command also ensures the additional query indexes on a database already marked complete; no separate migration or data rewrite is required.

## Flat exam storage schema

The original `001-separate-exams.js` performs the full cutover directly into flat registration, feedback, attempt, and report records. No follow-up migration is required. Backend reads, writes, student-list joins, rating summaries, and purchase reports use those root-level fields.

`general_stat.lessons[*]._id` references a lesson, and `general_stat.subjects[*]._id` references a subject. Their `avg`, `min`, and `max` values summarize exam-wide performance for that lesson/subject. Report generation uses these IDs to match aggregates with per-student results; their existing names and values are retained. The migration keeps these numeric statistics as BSON doubles for compatibility with existing report readers.

The original migration also renames each source ranking entry's `_id` to `user_id`, preserving its value and ID type. Conflicting `_id`/`user_id` values stop preflight before extraction. Typed ranking models and newly published reports use `user_id`; the legacy-controller boundary retains the existing `_id` shape for report, ranking, badge, and reward readers.

Schema 4 distinguishes this layout from earlier nested schemas. Existing schema-2/3 databases are intentionally rejected by the new backend and the original migration; changing the completion marker alone does not convert their data. For local retesting, use an isolated copy of the original pre-migration backup and run the original migration there. This code change does not convert an already migrated database.

Empty feedback is excluded during migration planning. The main apply step also removes leftover empty rating placeholders while preserving non-empty feedback, real root-level ratings, comments, and other exam types. Dry-run and verification remain read-only; there is no separate cleanup script or step.

## Validation

```sh
JAVA_HOME=/usr/lib/jvm/java-11-openjdk-amd64 mvn -o -Dtest=IRYSCAnswerPersistenceTest,GroupRegistrationPersistenceTest,AnswerSubmissionTest,ExamModelMappingTest test
node src/test/js/exam-on-demand.cjs
```

Tests launch disposable MongoDB instances and run the actual mongosh migration against temporary databases. They do not use the configured application database. Student-panel validation uses `node tools/test-irysc-save.cjs`; production validation builds must set `BUILD_PATH` to a new directory under `/tmp`.

The on-demand React checks cover both panels: deferred answers/charts/export, participant paging and overall counts, section loading/retries, and stale exam/student responses. Browser-level PDF/download rendering still needs a staging smoke test.
