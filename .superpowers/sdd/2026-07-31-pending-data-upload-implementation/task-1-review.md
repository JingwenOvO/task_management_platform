# Task 1 review

## Verdict: NEEDS_CHANGES

The SQL migration, repository method, and H2/Flyway configuration meet the stated scope. `mvn test -Dtest=DatasetUploadServiceIntegrationTest` was rerun after V4: Flyway applied V1--V4 successfully and the two behavior tests remain red, as intended before Task 2. The duplicate test currently fails with the database `DataIntegrityViolationException`; it should become the required `IllegalArgumentException` once Task 2 uses `existsByName` before writing.

## Important findings

1. **Test storage-root mismatch.** Spring resolves `app.storage.root` from the `TEST_STORAGE_ROOT` environment variable, while the test cleanup/assertion uses `System.getProperty("TEST_STORAGE_ROOT", "./target/test-storage")`. If `TEST_STORAGE_ROOT` is set as specified by the YAML, the service writes to one directory and the test clears/asserts another; rollback storage coverage becomes invalid and may leave files behind. Obtain the effective value from Spring (for example `@Value("${app.storage.root}")`) or use the same environment-variable resolution in the test.
2. **Required post-migration test result was omitted from the implementation report.** The report explicitly says it was interrupted before the final run, despite Step 4 requiring it. The rerun now verifies migration loading, but the task report should be corrected so its claimed test evidence is complete and accurate.
