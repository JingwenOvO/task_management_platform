# Task 2 report: atomic raw ZIP upload

## Status

DONE_WITH_CONCERNS

## Changed files

- `backend/src/main/java/com/pointcloud/service/DatasetService.java`
  - Added the two-argument `upload(Long, MultipartFile)` transaction.
  - Derives the package name from the ZIP filename and rejects an existing name before final-file publication.
  - Extracts and validates all immediate groups in a UUID staging directory before any dataset, group, frame, or final-storage record is created.
  - Publishes only `source/{datasetId}/original.zip` and selected `source/{datasetId}/{group}/human/{frame}.obj` files; no `content/` directory is published.
  - Stores final relative group paths and frame storage keys only after the publish directory has moved to `source/{datasetId}`.
  - Keeps ZIP Slip, entry-count, extracted-size, and OBJ vertex checks; failed uploads delete staging and any already-published target directory while the transaction rolls database changes back.
  - Retains a deprecated, transactional four-argument delegating overload solely as the approved temporary controller compatibility bridge for Task 3.
- `backend/src/test/java/com/pointcloud/service/DatasetUploadServiceIntegrationTest.java`
  - Switched the existing tests to the two-argument service API.
  - Added the required wrapper-ZIP success case and assertions for no `content/`, group ordering, `source/{id}/0`, and `source/{id}/0/human/000001.obj`.

`DatasetResponse` and `DatasetGroupResponse` did not need structural changes: their existing fields expose the package name/counts and stored group path required by this task.

## Test evidence

1. RED: after switching the test to the target API and before implementing it:

   Command: `mvn test -Dtest=DatasetUploadServiceIntegrationTest`

   Exact outcome: `BUILD FAILURE` during `testCompile`, with eight errors stating that `DatasetService.upload` required `(Long, String, String, MultipartFile)` but the test supplied `(Long, MockMultipartFile)`. This verified that the requested two-argument API was absent.

2. Targeted integration test:

   Command: `mvn test -Dtest=DatasetUploadServiceIntegrationTest`

   Exact output summary: `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS`; `Total time: 58.161 s`; exit code `0`.

3. Full suite:

   Command: `mvn test -q`

   Exact process result: exit code `0` (the quiet command emitted no Maven summary or test failures).

4. Final compile check:

   Command: `mvn -q -DskipTests compile`

   Exact process result: exit code `0` (no output).

## Self-review

- Validation completes before `Dataset` persistence and final-directory creation; an immediate child directory without `human/`, an empty `human/`, or an OBJ without a valid vertex throws and leaves no target dataset directory.
- Parsed sequence/frame objects retain only sequence/frame names, hashes, and sizes. They do not retain staging paths or staging storage keys.
- Final group/frame paths are built from the saved dataset ID after the staged publish directory moves under `source/`.
- Existing ZIP traversal and archive-limit checks remain unchanged.
- No controller, frontend, submission, or review code changed. No Git command or commit was made.

## Concerns

- The deprecated four-argument overload remains until Task 3 updates `DatasetController`; this was explicitly approved to preserve compilation across task boundaries.
- Cleanup is best-effort if the operating system refuses a delete (the original exception retains cleanup failures as suppressed exceptions). The tested failure and success paths clean up correctly.
