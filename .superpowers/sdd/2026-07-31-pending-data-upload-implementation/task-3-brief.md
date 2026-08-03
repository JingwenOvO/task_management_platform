### Task 3: 提供数据包 API 并保留现有任务路由

**Files:**
- Modify: `backend/src/main/java/com/pointcloud/controller/DatasetController.java`
- Modify: `backend/src/main/java/com/pointcloud/service/DatasetService.java`
- Modify: `backend/src/main/java/com/pointcloud/dto/DatasetResponse.java`
- Test: `backend/src/test/java/com/pointcloud/service/DatasetUploadServiceIntegrationTest.java`

**Requirements:**
- Add administrator API aliases `/api/data-packages`, `/api/data-packages/{id}`, `/api/data-packages/{id}/groups` while preserving existing `/api/datasets` upload/list/detail/groups routes and `/api/datasets/{id}/tasks` task route.
- `POST /api/data-packages` accepts only multipart `file` and invokes the new `DatasetService.upload(Long, MultipartFile)` API.
- `GET /api/data-packages` returns `datasetService.listDatasets()`.
- `GET /api/data-packages/{id}/groups` returns `datasetService.listGroups(id)`.
- Do not modify submission/review/front-end. Project is not Git; do not commit.
- Keep the deprecated four-argument service overload only as backward compatibility for old `/datasets` upload; do not call it from the new API.

Add/keep this service isolation test:

```java
@Test
void returnsGroupsOnlyForRequestedPackage() throws Exception {
    DatasetResponse first = service.upload(adminId, zip("first.zip", "first/0/human/000001.obj", "v 0 0 0\n"));
    service.upload(adminId, zip("second.zip", "second/8/human/000002.obj", "v 0 0 0\n"));
    assertThat(service.listGroups(first.getId()))
        .extracting(DatasetGroupResponse::getGroupName)
        .containsExactly("0");
}
```

Run `mvn test -Dtest=DatasetUploadServiceIntegrationTest` and `mvn test -q`.

**Report contract:** write full report to `.superpowers/sdd/2026-07-31-pending-data-upload-implementation/task-3-report.md`, then return only status, one-line test summary, and concerns.
