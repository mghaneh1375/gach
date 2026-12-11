# IRYSC answer saving

Implemented in the backend and in `/var/www/gachesefid/student_panel`.

## Persistence

IRYSC reads return independent snapshots without the shared mutable exam cache. Existing repository replacement calls now calculate field-level changes and issue one conditional MongoDB update. Unchanged students and metadata are never included in the update. Changed fields are guarded by their original values; stale writes fail rather than overwrite a concurrent write. Student array positions are guarded by student IDs. Registration appends students atomically and increments registration counts. Structural operations that cannot be expressed as an append retain a compare-and-set guard on the original array.

Grading checks that its student snapshot is unchanged before publishing results, including on grading reruns. Saving answers also guards the question schema, visibility, and timing configuration used for validation. Changes to another student's answers do not conflict with a save.

## Save protocol

Launch returns `quizInfo.answersRevision` and the existing `reminder` value in seconds. The existing `PUT /quiz/public/storeAnswers/irysc/{quizId}` accepts:

```json
{"baseRevision":0,"requestId":"unique-id","answers":[1,2,""]}
```

The success envelope contains `status: "ok"`, `saved: true`, `revision`, `requestId`, `savedAt`, and timing information. Retrying the last accepted request returns its acknowledgment without another write, including after expiry. Payload hashing is not used: a request ID identifies one immutable submission, and clients must assign a new ID when its contents change. Reusing the latest accepted ID acknowledges the original save and does not save changed contents. Retrying an older ID after a newer save returns a revision conflict. Revisions missing from existing student records are treated as zero. Regular/PDF answers remain binary; essay answers retain their existing question-ID format. Empty essay strings explicitly clear answers.

Errors include `CONFLICT`, `INVALID_SUBMISSION`, `EMPTY_ANSWERS`, `INVALID_ANSWER`, `EXAM_UNAVAILABLE`, and `SAVE_FAILED`. `INVALID_ANSWER` includes a zero-based `questionIndex` (`-1` for a count mismatch). Error envelopes keep the existing `status: "nok"` convention; clients must inspect it, not just the HTTP status. Empty requests no longer report successful saves. Deadlines and the existing five-minute grace period are unchanged.

Every IRYSC answer save requires `baseRevision` and `requestId`; submissions without them are rejected before writing. There is no protocol negotiation or legacy save path. Other quiz modes retain their existing behavior. Multipart question uploads accept `baseRevision` and `requestId` as query parameters, plus the `file` form field. Uploaded-file references are committed before old files are deleted; new files are removed if their database commit fails. The separate CV service for QR answer sheets is outside this repository and has not been modified.

## Student panel

Regular and PDF exam providers share a save queue. Immutable edits carry their explicit question index. The queue allows one outstanding request, retains newer edits while an older snapshot is saving, debounces for one second, and checks pending changes every five seconds. Network retries reuse the same request ID and body, with backoff capped at fifteen seconds. Uploads share the queue lock and revision. An unacknowledged upload requires reconciliation/reselection rather than assuming it succeeded.

Pending text/choice edits and unresolved requests are backed up in browser storage under the authenticated subject and exam ID. Storage availability is best effort. Refresh recovery and conflict reconciliation require confirmation; local answers are never silently chosen over server answers. Answer files cannot be restored from browser storage. Exit attempts flush the queue and remain on the page if saving is unacknowledged. Closing a dirty page triggers the browser's unload warning.

Save status is shown in the exam providers. Countdowns use component-owned intervals and a local end time derived from `reminder`; no global intervals are cleared. Legacy quiz periodic saves remain active.

## Validation

Backend (Java 11 and local `mongod` required):

```
JAVA_HOME=/usr/lib/jvm/java-11-openjdk-amd64 mvn -o -Dtest=IRYSCAnswerPersistenceTest,AnswerSubmissionTest test
```

Tests start and stop their own MongoDB on a dynamically selected localhost port, with a temporary database directory. They do not use the configured application database. Coverage includes independent student saves, stale same-student saves, launch and enrollment interleavings, stale grading, binary persistence, revision validation, duplicate requests, and retry acknowledgment after expiry.

Frontend:

```
node tools/test-irysc-save.cjs
GENERATE_SOURCEMAP=false BUILD_PATH=/tmp/irysc-fixed-build npm run cbuild
```

The React hook regression checks cover in-flight edits, serialization, conflicts, and retries with identical bodies. Browser-level interactions and real upload network failures still need staging verification.

## Rollout

Deploy the backend and updated student panel together before the next exam starts. Existing completed exams remain readable, and missing answer revisions are treated as zero. No data migration is required. Monitor `Exam answer saved`, `Exam answer conflict`, and write failure log events; they contain IDs/revisions rather than answer content. Older student-panel clients cannot save IRYSC answers because they do not send the required revision and request ID.

No fixed frontend artifact has been published and no application service has been restarted. The first validation command cleared the frontend's existing build output; that output was reconstructed from the backed-up pre-edit source. Subsequent validation outputs are under `/tmp`. Pre-edit source copies are in `/tmp/irysc-student-panel-backup`.
