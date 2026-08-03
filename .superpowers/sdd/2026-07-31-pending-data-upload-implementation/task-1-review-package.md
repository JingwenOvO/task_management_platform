# Task 1 review package

Git diff is unavailable because `CloudProject` is not a Git repository. Review the current contents of only these Task 1 files:

- `backend/src/main/resources/sql/V4__make_dataset_package_name_unique.sql`
- `backend/src/main/java/com/pointcloud/repository/DatasetRepository.java`
- `backend/src/test/resources/application.yml`
- `backend/src/test/java/com/pointcloud/service/DatasetUploadServiceIntegrationTest.java`

Expected scope:

1. Add the `datasets.name` uniqueness constraint without deleting existing data.
2. Add `boolean existsByName(String name)` to `DatasetRepository`.
3. Provide an isolated H2/Flyway test configuration.
4. Provide red tests for duplicate ZIP-derived package names and invalid-group rollback. The existing service intentionally still fails these behavior assertions until Task 2.

The implementation report is `task-1-report.md`; requirements are in `task-1-brief.md` in this same directory.
