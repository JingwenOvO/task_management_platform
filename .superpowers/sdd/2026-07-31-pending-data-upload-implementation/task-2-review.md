# Task 2 Review

## Verdict

**APPROVED**

Critical findings: **0**  
Important findings: **0**

Task 2 satisfies the specified upload API, all-or-nothing validation behavior, staging and final layout, wrapper removal, persistent path semantics, and required test coverage. No implementation changes are required before the next task.

## Spec compliance

- `DatasetService` exposes the required `upload(Long uploaderId, MultipartFile archive)` API.
- The package name is derived by removing the case-insensitive `.zip` suffix from the uploaded filename, and `DatasetRepository.existsByName(packageName)` is checked before a dataset row or final target directory is created. The required duplicate message is emitted as `数据包包名已存在：{packageName}`.
- Extraction, dataset-root resolution, group enumeration, presence of each `human/` directory, presence of at least one OBJ, OBJ vertex validation, hashing, and sizing all complete before `datasetRepository.save(...)`. Therefore an invalid group cannot leave dataset, group, or frame rows and cannot publish a `source/{datasetId}` directory.
- Extraction and publish assembly occur under a UUID directory in `temporary/`. Only the assembled publish directory is moved to `source/{datasetId}`.
- The final archive is `source/{datasetId}/original.zip`; frames are copied to `source/{datasetId}/{group}/human/{frame}.obj`. The wrapper directory is removed, and no `content/` directory is produced.
- The internal parsed records contain sequence/frame names, SHA-256 values, and sizes only. Group paths and frame storage keys are constructed from the final dataset ID after the publish directory has moved.
- ZIP Slip prevention, archive entry count, extracted-byte limit, and valid OBJ vertex checks remain present.
- The temporary four-argument overload is a narrow deprecated delegating bridge. The review package identifies it as explicitly approved until the controller update in Task 3; it does not alter the two-argument implementation semantics.
- No submission, review, frontend, or controller implementation was changed as part of Task 2. The DTOs already exposed the required fields, so their lack of structural edits is not a compliance problem.

## Code quality and failure behavior

- Success publication is a same-root directory move, with an atomic move attempted first and a regular move fallback.
- Runtime and I/O failures after publication remove the final directory and staging directory; transaction rollback removes database mutations.
- Staging cleanup is also performed on validation failures, which occur before persistence and publication.
- A pre-existing target directory is not deleted when the move itself fails before this upload establishes ownership of it.
- Cleanup failure is preserved as a suppressed exception when a primary failure exists.
- The duplicate cleanup call from `catch` and `finally` is redundant but idempotent and does not constitute an important defect.

## Test verification

Reviewer reran:

1. `mvn test -Dtest=DatasetUploadServiceIntegrationTest`
   - Exit code: `0`
   - `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`
   - `BUILD SUCCESS`

2. `mvn test -q`
   - Exit code: `0`
   - No test failures.

The integration tests cover duplicate package rejection, rollback and absence of final storage for an invalid group, wrapper stripping, required final archive/frame paths, absence of `content/`, group ordering, final group relative path, and final frame storage key.

## Non-blocking observations

- Cleanup remains necessarily best-effort when the operating system refuses deletion, as already disclosed in the implementation report.
- The tests exercise an invalid group missing `human/`; empty-`human/` and invalid-vertex branches are implemented by the same pre-persistence scan but are not separately asserted in this Task 2 test class. This is optional hardening coverage, not a missed required test.
