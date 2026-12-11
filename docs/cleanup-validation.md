# Cleanup and pagination

## Changes

- Preserve `changes` guards: they are consumed in the atomic update filter and prevent stale writes.
- Standard two-argument data responses now use `generateSuccessMsg(value)`. Existing keyed envelopes with extra top-level fields remain keyed; answer-save and error envelopes use the existing helpers without moving their fields.
- Psychology definitions, settings, attempts, ratings, and media have string-ID repository instances initialized in `GachesefidApplication`. They do not use `Common` methods that cast IDs to ObjectId. Conditional updates and upserts retain their result counts.
- Feedback methods are merged into `PsychologyService`. Comment list reference resolution is batched in `findRefs`, including psychology hashed reference IDs. Public getComments does not run admin-only reference enrichment. Single-reference validation for comment creation/tickets remains supported.
- Removed `/psychology/public/art` and `/psychology/mine`: no consumers were found in either panel. Retained `/psychology/public/media/{id}/{kind}`: student cards/detail, admin exam/editor pages, and the SEO renderer use it.
- Root `AGENTS.md` documents formatting, imports, response helpers, repository conventions, and temporary validation-build outputs.

## Transaction history contract

`GET /user/myTransactions?pageIndex=1` uses one-based pages of 20 successful transactions belonging to the authenticated user. Invalid/overflowing page indices return the existing error envelope. The order is `created_at DESC, _id DESC`.

The success envelope is `{status:"ok",data:{rows,total,pageIndex,pageSize,hasNextPage}}`. Receipt row fields are unchanged. Both panels use server pagination and ignore responses from outdated page requests. Per-row title lookups intentionally remain unchanged; see the N+1 audit.

## Audits

- `database-query-audit.md`: confirmed call-path findings plus a reproducible appendix of 172 direct loop query locations. Static candidates are not measured query counts; caches and indirect calls are explicitly discussed. Regenerate with `python3 tools/database/audit-nplusone.py`.
- `mongodb-index-inventory.json`: read-only inventory of 73 configured database collections.
- `mongodb-index-plan.md` and `tools/database/indexes.js`: three proposed non-unique compound indexes. The migration is dry-run by default; it was not applied. No live indexes or application records were changed.

## Verification

Backend: 30 selected tests passed, including 11 psychology integration tests and transaction page/ownership/timestamp-tie tests. Test MongoDB processes used temporary localhost databases, not the configured application database. `PsychologyIntegrationTest` accepts `psychology.test.uri` so its payment/refund tests can also run locally.

Frontend: `node tools/test-history-pagination.cjs` exercises both real History components with mocked transport, including page requests, stale responses, and receipt selection. Both panel production builds target `/tmp/gach-cleanup-*-build` and do not overwrite deployed artifacts.

The old authorization test assumed a controller override that the current admin route no longer invokes. It now verifies explicit authorization in the settings/save/participants handlers. Existing SecurityConfig role rules were left unchanged.

No services were restarted and no changes were deployed. Deploy the coordinated backend and history clients together because transaction history's response data is now paginated.
