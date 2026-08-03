# Task 1 fix-round 1 scoped re-review

## Verdict

All open findings are **ADDRESSED**.

1. **ADDRESSED — same effective `app.storage.root` for cleanup/assertions.**
   - `DatasetUploadServiceIntegrationTest` injects `@Value("${app.storage.root}")` into `configuredStorageRoot`.
   - Its `@BeforeEach` resolves `storageRoot` with `Paths.get(configuredStorageRoot).toAbsolutePath().normalize()`.
   - `DatasetService` resolves the same Spring property with `@Value("${app.storage.root}")` and initializes its `rootPath` using the same absolute-and-normalized conversion.
   - Test cleanup and the final-storage assertion both use this resolved `storageRoot`, so they target the service's effective storage root.

2. **ADDRESSED — post-V4 command and exact result recorded.**
   - `task-1-report.md` records `mvn test -Dtest=DatasetUploadServiceIntegrationTest` under “Post-V4 verification”.
   - It records the exact result: `Tests run: 2, Failures: 2, Errors: 0, Skipped: 0`, followed by `BUILD FAILURE`.
   - It explicitly states that Spring context and Flyway loaded successfully with V4 applied, while the two failures remain expected Task 2 behavior failures.

## Scope

Read-only re-review of the two findings listed in `task-1-fix-round-1-package.md`; no source changes made.
