### Task 1: 建立上传约束与测试基础

**Files:**
- Create: `backend/src/main/resources/sql/V4__make_dataset_package_name_unique.sql`
- Modify: `backend/src/main/java/com/pointcloud/repository/DatasetRepository.java`
- Create: `backend/src/test/resources/application.yml`
- Create: `backend/src/test/java/com/pointcloud/service/DatasetUploadServiceIntegrationTest.java`

**Interfaces:**
- Consumes: 现有 `datasets`、`dataset_sequences`、`data_frames` 表和 Flyway `classpath:sql` 配置。
- Produces: `DatasetRepository.existsByName(String name)`，供上传服务在写文件前拒绝同名成功数据包。

**Global constraints binding this task:**
- 本轮只实现待处理数据上传和数据包→数据组查询；不修改标注提交、审核、结果存储功能。
- ZIP 名去掉 `.zip` 后作为包名；成功数据包同名时拒绝上传。
- 新上传目录不得使用 `content/`；解析失败不应保留数据包、数据组、数据帧或目标文件。
- 工程不是 Git 仓库；不要运行 Git 提交。

- [ ] **Step 1: 写入失败的同名与失败回滚测试**

```java
private MockMultipartFile zip(String filename, String... pathContentPairs) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
        for (int i = 0; i < pathContentPairs.length; i += 2) {
            zip.putNextEntry(new ZipEntry(pathContentPairs[i]));
            zip.write(pathContentPairs[i + 1].getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }
    return new MockMultipartFile("file", filename, "application/zip", bytes.toByteArray());
}

@Test
void rejectsDuplicatePackageNameWithoutCreatingSecondPackage() throws Exception {
    service.upload(adminId, zip("lxy.zip", "lxy/0/human/000001.obj", "v 0 0 0\n"));
    assertThatThrownBy(() -> service.upload(adminId, zip("lxy.zip", "lxy/1/human/000001.obj", "v 0 0 0\n")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("包名已存在");
    assertThat(datasetRepository.count()).isEqualTo(1);
}

@Test
void invalidGroupRollsBackRowsAndFinalStorage() throws Exception {
    assertThatThrownBy(() -> service.upload(adminId, zip("broken.zip",
        "broken/0/human/000001.obj", "v 0 0 0\n",
        "broken/1/readme.txt", "missing human")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("human");
    assertThat(datasetRepository.count()).isZero();
    try (Stream<Path> sourceEntries = Files.list(storageRoot.resolve("source"))) {
        assertThat(sourceEntries.count()).isZero();
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn test -Dtest=DatasetUploadServiceIntegrationTest`

Expected: FAIL because the current upload service allows custom names, writes failed data packages, and writes files under `content`.

- [ ] **Step 3: Add migration and repository query**

Create `V4__make_dataset_package_name_unique.sql` with a package-name unique constraint. If current records have duplicate names, migration must fail and require manual correction; do not delete data. Add this method to `DatasetRepository`:

```java
boolean existsByName(String name);
```

Create a test configuration with independent in-memory H2 and a test storage root:

```yaml
spring:
  datasource:
    url: jdbc:h2:mem:uploadtest;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE
  flyway:
    locations: classpath:sql
app:
  storage:
    root: ${TEST_STORAGE_ROOT:./target/test-storage}
```

- [ ] **Step 4: Run tests after the minimal test foundation is in place**

Run: `mvn test -Dtest=DatasetUploadServiceIntegrationTest`

Expected: the Spring test context and Flyway migrations load; behavior assertions can still fail until Task 2 implements atomic upload.

**Report contract:** Write a full report to `.superpowers/sdd/2026-07-31-pending-data-upload-implementation/task-1-report.md` with files changed, tests run and exact outputs, and self-review results. Return only `DONE`, `DONE_WITH_CONCERNS`, `NEEDS_CONTEXT`, or `BLOCKED`, plus one-line test summary and concerns.
