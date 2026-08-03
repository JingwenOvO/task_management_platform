# 待处理数据上传 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 实现管理员上传待处理 ZIP 后的严格原子解析、按一级目录入库、按包查看数据组，以及简化后的数据集页面。

**Architecture:** 保持现有 Spring Boot + JPA 架构和 `Dataset`/`DatasetSequence`/`DataFrame` 实体，以“数据包/数据组/数据帧”作为其业务名称；本轮不实现部分提交、逐帧审核或结果文件存储。上传先在临时目录完成所有校验，再在同一事务中取得数据包 ID、移动至最终路径并写入数据库；任何失败均清理文件并回滚数据库。

**Tech Stack:** Java 8、Spring Boot 2.7、Spring Data JPA、Flyway、H2/MySQL、Vue 3、Vite、Axios、JUnit 5。

## Global Constraints

- 本轮仅实现待处理数据上传和数据包→数据组查询；不修改标注提交、审核、结果存储功能。
- ZIP 名去掉 `.zip` 后作为包名；成功数据包同名时拒绝上传。
- 每个数据组必须是数据集根目录下包含 `human/` 的一级文件夹，且 `human/` 至少含一个有效 OBJ；组名不要求连续或从 `0` 开始。
- 新上传的原始文件落盘规则固定为 `data/storage/source/{packageId}/original.zip` 和 `data/storage/source/{packageId}/{groupName}/human/{frame}.obj`，不得使用 `content/` 中间目录。
- 数据库仅保存相对存储路径；解析失败时不保留数据包、数据组、数据帧或目标文件。
- 当前工程不是 Git 仓库；所有任务完成后运行验证命令，不执行 Git 提交。

---

## File Structure

- Create: `backend/src/main/resources/sql/V4__make_dataset_package_name_unique.sql` — 新增成功数据包包名唯一约束。
- Modify: `backend/src/main/java/com/pointcloud/repository/DatasetRepository.java` — 提供同名数据包存在性查询。
- Modify: `backend/src/main/java/com/pointcloud/service/DatasetService.java` — 临时解析、原子落盘、严格校验、数据组查询。
- Modify: `backend/src/main/java/com/pointcloud/controller/DatasetController.java` — 让上传与查询路由同时兼容 `/datasets` 和 `/data-packages`。
- Modify: `backend/src/main/java/com/pointcloud/dto/DatasetResponse.java`、`DatasetGroupResponse.java` — 响应包名和组路径。
- Create: `backend/src/test/java/com/pointcloud/service/DatasetUploadServiceIntegrationTest.java` — 上传原子性与路径的集成测试。
- Create: `backend/src/test/resources/application.yml` — 测试专用内存 H2 与临时存储配置。
- Modify: `fronted/src/api.js` — 调用数据包上传、列表、组查询 API。
- Modify: `fronted/src/App.vue` — 移除手填包名；点击数据包展示数据组。
- Modify: `fronted/src/style.css` — 数据组详情面板样式。
- Modify: `sql/pointcloud_annotation_schema.sql`、`数据库初步设计.md` — 说明包名唯一和最终原始数据路径。

## Interfaces

```java
// DatasetService
DatasetResponse upload(Long uploaderId, MultipartFile archive) throws IOException;
List<DatasetResponse> listDatasets();
List<DatasetGroupResponse> listGroups(Long datasetId);

// DatasetRepository
boolean existsByName(String name);
```

```http
POST /api/data-packages
Content-Type: multipart/form-data
file=<ZIP>

GET /api/data-packages
GET /api/data-packages/{id}/groups
```

`DatasetResponse.name` 是 ZIP 去扩展名后的包名。`DatasetGroupResponse` 必须包含 `id`、`groupName`、`sourceRelativePath`、`frameCount`。

### Task 1: 建立上传约束与测试基础

**Files:**
- Create: `backend/src/main/resources/sql/V4__make_dataset_package_name_unique.sql`
- Modify: `backend/src/main/java/com/pointcloud/repository/DatasetRepository.java`
- Create: `backend/src/test/resources/application.yml`
- Create: `backend/src/test/java/com/pointcloud/service/DatasetUploadServiceIntegrationTest.java`

**Interfaces:**
- Consumes: 现有 `datasets`、`dataset_sequences`、`data_frames` 表和 Flyway `classpath:sql` 配置。
- Produces: `DatasetRepository.existsByName(String name)`，供上传服务在写文件前拒绝同名成功数据包。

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

- [ ] **Step 2: 运行测试并确认失败**

Run: `mvn test -Dtest=DatasetUploadServiceIntegrationTest`

Expected: FAIL，因为现有服务允许自定义名称、会保存失败数据包，并在路径中写入 `content`。

- [ ] **Step 3: 添加迁移与仓储查询**

在 `V4__make_dataset_package_name_unique.sql` 添加包名唯一约束；若当前数据库已有重复名称，迁移应失败并要求人工处理，不得静默删除数据。为 `DatasetRepository` 添加：

```java
boolean existsByName(String name);
```

测试配置使用独立内存库和临时目录：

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

- [ ] **Step 4: 运行迁移和仓储测试**

Run: `mvn test -Dtest=DatasetUploadServiceIntegrationTest`

Expected: 测试可加载 Flyway 架构；同名检查可被调用，但原子上传断言仍未全部通过。

### Task 2: 重写原始 ZIP 的严格原子上传

**Files:**
- Modify: `backend/src/main/java/com/pointcloud/service/DatasetService.java`
- Modify: `backend/src/main/java/com/pointcloud/dto/DatasetResponse.java`
- Modify: `backend/src/main/java/com/pointcloud/dto/DatasetGroupResponse.java`
- Test: `backend/src/test/java/com/pointcloud/service/DatasetUploadServiceIntegrationTest.java`

**Interfaces:**
- Consumes: `DatasetRepository.existsByName`、`DatasetSequenceRepository`、`DataFrameRepository`、`POST` 控制器传入的 ZIP。
- Produces: `DatasetService.upload(Long uploaderId, MultipartFile archive)`；成功返回 `READY` 数据包，失败抛出 `IllegalArgumentException` 且无持久化副作用。

- [ ] **Step 1: 写入成功路径和组查询失败测试**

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
    assertThat(service.listGroups(response.getId()).extracting(DatasetGroupResponse::getGroupName))
        .containsExactly("0", "5");
}
```

- [ ] **Step 2: 运行测试并确认失败**

Run: `mvn test -Dtest=DatasetUploadServiceIntegrationTest`

Expected: FAIL，因为当前 `DatasetService` 将 ZIP 解压到 `source/{id}/content`，并在解析前写入数据库。

- [ ] **Step 3: 实现临时解析、文件移动与数据库写入**

按以下顺序重构 `DatasetService.upload`：

```java
Path staging = rootPath.resolve("temporary").resolve("dataset-" + UUID.randomUUID());
Path archive = staging.resolve("original.zip");
Path extracted = staging.resolve("extracted");
try (InputStream input = archive.getInputStream()) {
    Files.copy(input, archive, StandardCopyOption.REPLACE_EXISTING);
}
extractArchive(archive, extracted);
List<ParsedSequence> parsed = scanHumanFrames(extracted); // ParsedSequence 保存源组目录、文件名、哈希、大小和相对路径
String packageName = stripZipExtension(originalFilename);
if (datasetRepository.existsByName(packageName)) {
    throw new IllegalArgumentException("数据包包名已存在：" + packageName);
}

Dataset dataset = new Dataset();
dataset.setName(packageName);
dataset.setOriginalFilename(originalFilename);
dataset.setTaskType(pointCloudPoseTaskType);
dataset.setUploadedBy(uploader);
dataset.setStatus(DatasetStatus.PARSING);
dataset = datasetRepository.saveAndFlush(dataset);
Path target = rootPath.resolve("source").resolve(String.valueOf(dataset.getId()));
Files.createDirectories(target);
Files.move(archive, target.resolve("original.zip"), StandardCopyOption.ATOMIC_MOVE);
for (ParsedSequence sequence : parsed) {
    Files.move(sequence.sourceDirectory, target.resolve(sequence.sequenceCode), StandardCopyOption.ATOMIC_MOVE);
}
persistParsedFramesUsingFinalStorageKeys(dataset, parsed, target);
dataset.setStatus(DatasetStatus.READY);
```

实现要求：

- 仅允许 `.zip`，并继续保留 Zip Slip、文件数量、解压总量和 OBJ 顶点校验；
- 根据 ZIP 原始文件名生成包名，删除 `requestedName` 参数；
- 将包装根目录（如 `lxy/`）去掉后再移动一级组目录，最终不得出现 `content/` 或 `lxy/` 中间目录；
- 出现任意异常时删除 `target` 与 `staging`，并抛出异常以触发事务回滚；
- 成功后 `datasets.source_storage_key` 指向 `source/{id}/original.zip`，组和帧记录都使用最终相对路径。

- [ ] **Step 4: 扩充并运行上传服务测试**

补充以下断言后运行：

```java
assertThat(service.listGroups(response.getId()).get(0).getSourceRelativePath())
    .isEqualTo("source/" + response.getId() + "/0");
Long groupId = service.listGroups(response.getId()).get(0).getId();
assertThat(frameRepository.findAllBySequenceIdOrderByFrameKeyAsc(groupId).get(0).getSourceStorageKey())
    .isEqualTo("source/" + response.getId() + "/0/human/000001.obj");
```

Run: `mvn test -Dtest=DatasetUploadServiceIntegrationTest`

Expected: PASS，覆盖合法上传、同名拒绝、异常组原子回滚、最终路径和组查询。

### Task 3: 提供数据包 API 并保留现有任务路由

**Files:**
- Modify: `backend/src/main/java/com/pointcloud/controller/DatasetController.java`
- Modify: `backend/src/main/java/com/pointcloud/service/DatasetService.java`
- Modify: `backend/src/main/java/com/pointcloud/dto/DatasetResponse.java`
- Test: `backend/src/test/java/com/pointcloud/service/DatasetUploadServiceIntegrationTest.java`

**Interfaces:**
- Consumes: `DatasetService.upload(Long, MultipartFile)`、`listDatasets()`、`listGroups(Long)`。
- Produces: 管理员专用的 `/api/data-packages` 上传、列表、详情、组列表接口；现有 `/api/datasets/{id}/tasks` 路由不改动。

- [ ] **Step 1: 写入 API 服务层断言**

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

- [ ] **Step 2: 运行测试并确认服务行为**

Run: `mvn test -Dtest=DatasetUploadServiceIntegrationTest`

Expected: PASS；这是新增 HTTP 路由前的数据隔离保护。

- [ ] **Step 3: 添加数据包路由**

将现有类级路由改为同时接受 `/datasets` 和 `/data-packages`，因此不会把 `/data-packages` 错误拼接为 `/datasets/data-packages`。上传仅接受 `file`：

```java
@RequestMapping({"/datasets", "/data-packages"})

@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
public Result<DatasetResponse> uploadDataPackage(
        @RequestPart("file") MultipartFile file, Authentication authentication) throws IOException {
    return Result.success(datasetService.upload((Long) authentication.getPrincipal(), file));
}

@GetMapping
public Result<List<DatasetResponse>> listDataPackages() {
    return Result.success(datasetService.listDatasets());
}

@GetMapping("/{id}/groups")
public Result<List<DatasetGroupResponse>> listDataPackageGroups(@PathVariable Long id) {
    return Result.success(datasetService.listGroups(id));
}
```

保留现有 `/datasets` 路由，避免本轮破坏任务创建和分配接口；前端上传页改用新路由。

- [ ] **Step 4: 编译并手工验证接口**

Run: `mvn test -q`

Then run: `mvn spring-boot:run`

Use PowerShell:

```powershell
Invoke-RestMethod -Method Get -Uri http://localhost:8080/api/data-packages -Headers @{Authorization='Bearer <管理员令牌>'}
```

Expected: 返回数据包列表；通过 `GET /api/data-packages/{id}/groups` 返回且只返回该包的数据组。

### Task 4: 调整数据集页面为“上传包并查看组”

**Files:**
- Modify: `fronted/src/api.js`
- Modify: `fronted/src/App.vue`
- Modify: `fronted/src/style.css`

**Interfaces:**
- Consumes: `POST /api/data-packages`、`GET /api/data-packages`、`GET /api/data-packages/{id}/groups`。
- Produces: 不含手填数据包名称的上传界面；点击一个数据包后展示其数据组名称、帧数和相对路径。

- [ ] **Step 1: 添加前端 API 函数**

在 `fronted/src/api.js` 定义：

```javascript
export const dataPackages = () => unwrap(api.get('/data-packages'))
export const uploadDataPackage = file => {
  const form = new FormData()
  form.append('file', file)
  return unwrap(api.post('/data-packages', form))
}
export const dataPackageGroups = id => unwrap(api.get(`/data-packages/${id}/groups`))
```

- [ ] **Step 2: 修改页面状态与上传动作**

删除 `datasetName`、名称输入框和 `uploadDataset(datasetName, file)` 调用；替换为：

```javascript
const packages = ref([])
const selectedPackage = ref(null)
const groups = ref([])

async function openPackage(item) {
  selectedPackage.value = item
  groups.value = await api.dataPackageGroups(item.id)
}

async function upload() {
  if (!file.value) return say('请选择 ZIP 数据包')
  const item = await api.uploadDataPackage(file.value)
  say(`上传成功：${item.name}，${item.sequenceCount} 个小组、${item.frameCount} 帧`)
  await loadPackages()
  await openPackage(item)
}
```

- [ ] **Step 3: 修改数据集页面模板和样式**

列表列固定为“包名、原始文件名、状态、小组数、帧数、上传时间”；点击“查看数据组”调用 `openPackage`。在列表下增加组详情表，列为“组名、帧数、存储相对路径”；没有选中包时不显示详情。保留“管理任务”入口但与“查看数据组”分开，防止查看数据结构时误创建任务。

添加 `.group-panel` 与 `.package-row` 样式，使用现有白色面板、表格、状态徽标风格；不改变全站顶部对齐布局。

- [ ] **Step 4: 构建与浏览器验收**

Run: `npm run build`

Then run: `npm run dev`

Expected: 管理员可选择 ZIP；页面不再显示数据包名称输入框；上传成功后出现 ZIP 派生包名；点击数据包可看到其数据组。

### Task 5: 同步管理 SQL 与设计文档

**Files:**
- Modify: `sql/pointcloud_annotation_schema.sql`
- Modify: `数据库初步设计.md`
- Modify: `docs/superpowers/specs/2026-07-31-pending-data-upload-design.md`

**Interfaces:**
- Consumes: Task 1 的唯一约束和 Task 2 的最终路径。
- Produces: 与实际运行代码一致的管理 SQL 和需求文档。

- [ ] **Step 1: 更新 SQL 约束说明**

在 `datasets.name` 上增加唯一约束，并在 `datasets` 注释中说明 `name` 的业务含义是 ZIP 去扩展名后的数据包名；保留 `original_filename` 追溯完整 ZIP 名称。

- [ ] **Step 2: 更新设计文档**

将所有 `source/{id}/content/{group}` 示例替换为 `source/{id}/{group}`；明确本期未实现部分结果提交、逐帧审核和结果存储。

- [ ] **Step 3: 最终验证**

Run: `mvn test -q`

Run: `npm run build`

Expected: 后端测试和前端构建均通过；SQL、设计文档、API 路由和页面展示使用同一套“数据包/数据组”语义。
