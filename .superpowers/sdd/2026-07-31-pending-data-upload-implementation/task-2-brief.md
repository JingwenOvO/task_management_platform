### Task 2: 重写原始 ZIP 的严格原子上传

**Files:**
- Modify: `backend/src/main/java/com/pointcloud/service/DatasetService.java`
- Modify: `backend/src/main/java/com/pointcloud/dto/DatasetResponse.java`
- Modify: `backend/src/main/java/com/pointcloud/dto/DatasetGroupResponse.java`
- Modify: `backend/src/test/java/com/pointcloud/service/DatasetUploadServiceIntegrationTest.java`

**Requirements:**
- Change upload signature to `DatasetResponse upload(Long uploaderId, MultipartFile archive)`.
- ZIP name minus `.zip` is package name; use `DatasetRepository.existsByName` before writing final files and throw `IllegalArgumentException("数据包包名已存在：" + packageName)`.
- Validate all groups before persistence. A group is an immediate child containing `human/` with at least one valid OBJ. One invalid group makes the entire upload fail without package/group/frame rows or target files.
- Use temporary staging. Final layout: `source/{datasetId}/original.zip` and `source/{datasetId}/{groupName}/human/{frame}.obj`; remove wrapper directory such as `lxy/`; never create `content/`.
- Parsed records must contain relative names/hashes/sizes, not temporary storage keys. Persist final storage keys only after moves.
- Retain current ZIP Slip, archive count/size, and OBJ vertex validation.
- No changes to submissions/review/front-end/controllers.
- Project has no Git repository; do not commit.

**Required tests:** update current tests to two-argument service API and add this passing case:

```java
@Test
void storesArchiveAndGroupsWithoutContentDirectory() throws Exception {
    DatasetResponse response = service.upload(adminId, zip("lxy.zip",
        "lxy/0/human/000001.obj", "v 0 0 0\n",
        "lxy/5/human/000002.obj", "v 1 1 1\n"));
    assertThat(response.getName()).isEqualTo("lxy");
    assertThat(response.getSequenceCount()).isEqualTo(2);
    assertThat(Files.exists(storageRoot.resolve("source").resolve(String.valueOf(response.getId())).resolve("original.zip"))).isTrue();
    assertThat(Files.exists(storageRoot.resolve("source").resolve(String.valueOf(response.getId())).resolve("0/human/000001.obj"))).isTrue();
    assertThat(Files.exists(storageRoot.resolve("source").resolve(String.valueOf(response.getId())).resolve("content"))).isFalse();
    assertThat(service.listGroups(response.getId()).extracting(DatasetGroupResponse::getGroupName)).containsExactly("0", "5");
}
```

Also assert first group path equals `source/{id}/0` and first frame storage key equals `source/{id}/0/human/000001.obj`.

Run: `mvn test -Dtest=DatasetUploadServiceIntegrationTest` and `mvn test -q`.

**Report contract:** write a complete report to `.superpowers/sdd/2026-07-31-pending-data-upload-implementation/task-2-report.md` with changed files, exact test outputs, and self-review. Return only status, one-line test summary, and concerns.
