# Project conventions

- Preserve existing formatting and keep diffs minimal. Do not run whole-file formatters or change unrelated whitespace, line breaks, indentation, or tabs. Match the surrounding style only for newly added or directly modified code.
- Keep each task strictly scoped to the requested change. Do not refactor, clean up, rename, or fix unrelated code unless explicitly requested; make additional edits only when strictly necessary to complete the requested change.
- Import classes and use their simple names. Do not write inline fully qualified references such as `x.y.z.MyClass`; retain qualification only when two required types have the same simple name.
- Use `generateSuccessMsg(value)` for standard `{status: "ok", data: value}` responses. Use the keyed overload for existing envelopes with additional top-level fields, and `generateErr` for errors. Preserve client-visible response shapes unless changing the contract explicitly.
- Keep persistence in repository instances initialized in `GachesefidApplication`. Preserve string IDs and conditional MongoDB writes where required.
- Validation builds for either panel must set `BUILD_PATH` to a temporary directory; never overwrite deployed build artifacts during validation.
- Do not keep methods in production code when their only callers are tests. Move test-only helpers into test sources, and remove unused production overloads or call the existing production API from tests.
