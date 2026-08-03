# 数据集上传与解析进度 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为数据集 ZIP 上传提供真实的浏览器传输进度与后台解析进度，并优化上传区域布局。

**Architecture:** `POST /data-packages` 仅保存上传文件、创建 `UPLOADING` 数据包并提交后台任务；独立的异步处理服务完成解压、扫描、落盘和 MyBatis-Plus 写入。运行时进度保存在内存进度仓库，`GET /data-packages/{id}/progress` 提供给前端轮询；持久状态和失败原因仍写入 `data_packages`。

**Tech Stack:** Spring Boot 2.7、Java 8、MyBatis-Plus、Vue 3、Axios、Vite、Node test runner。

## Global Constraints

- 数据包、数据组、数据帧仍写入既有 MySQL 表；不新增 SQL 表或修改 SQL 文件。
- 仅管理员可上传或查询上传进度；仅 `READY` 数据包可分配任务。
- 不实现分片上传、断点续传、取消任务或解析队列。
- 当前工作区不是 Git 仓库，所有任务不执行提交操作。

---

### Task 1: 后端进度模型和异步配置

**Files:**
- Create: `CloudProject/backend/src/main/java/com/pointcloud/dto/DataPackageUploadProgressResponse.java`
- Create: `CloudProject/backend/src/main/java/com/pointcloud/service/DatasetUploadProgressStore.java`
- Create: `CloudProject/backend/src/main/java/com/pointcloud/config/AsyncUploadConfig.java`
- Test: `CloudProject/backend/src/test/java/com/pointcloud/service/DatasetUploadProgressStoreTest.java`

**Interfaces:**
- Produces `DatasetUploadProgressStore.start(Long id)`, `update(Long id, DatasetStatus status, String stage, long processed, long total)`, `complete(Long id, long total)`, `fail(Long id, String message)`, `get(Long id)`.
- Produces `DataPackageUploadProgressResponse(Long packageId, DatasetStatus status, String stage, long processedFrames, long totalFrames, int progressPercent, String failureReason)`.

- [ ] **Step 1: Write the failing test**

```java
@Test
void computesProgressAndKeepsFailureReason() {
    store.start(7L);
    store.update(7L, DatasetStatus.PARSING, "正在写入帧记录", 30, 120);
    assertThat(store.get(7L).getProgressPercent()).isEqualTo(25);
    store.fail(7L, "OBJ 文件格式错误");
    assertThat(store.get(7L).getStatus()).isEqualTo(DatasetStatus.FAILED);
    assertThat(store.get(7L).getFailureReason()).isEqualTo("OBJ 文件格式错误");
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -Dtest=DatasetUploadProgressStoreTest test`

Expected: compilation failure because `DatasetUploadProgressStore` does not exist.

- [ ] **Step 3: Write minimal implementation**

```java
public DataPackageUploadProgressResponse update(Long id, DatasetStatus status, String stage, long done, long total) {
    int percent = total <= 0 ? 0 : (int) Math.min(99, done * 100 / total);
    DataPackageUploadProgressResponse value = new DataPackageUploadProgressResponse(id, status, stage, done, total, percent, null);
    values.put(id, value);
    return value;
}
```

Provide a named executor `datasetUploadExecutor` using a single worker thread, so parsing jobs are serial and do not exhaust disk or database I/O.

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn -Dtest=DatasetUploadProgressStoreTest test`

Expected: PASS.

### Task 2: 异步上传、解析和进度查询 API

**Files:**
- Create: `CloudProject/backend/src/main/java/com/pointcloud/service/DataPackageProcessingService.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/service/DataPackageService.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/controller/DatasetController.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/mapper/DataPackageMapper.java`
- Test: `CloudProject/backend/src/test/java/com/pointcloud/service/DataPackageServiceIntegrationTest.java`

**Interfaces:**
- `DataPackageService.startUpload(Long uploaderId, MultipartFile archive)` returns `DataPackageResponse` in `UPLOADING` status.
- `DataPackageService.getUploadProgress(Long packageId)` returns `DataPackageUploadProgressResponse`.
- `DataPackageProcessingService.process(Long packageId, Path stagingArchive)` performs publication and persistence asynchronously.
- `GET /data-packages/{id}/progress` returns `Result<DataPackageUploadProgressResponse>`.

- [ ] **Step 1: Write the failing test**

```java
@Test
void startsUploadBeforeProcessingAndExposesItsProgress() throws Exception {
    DataPackageResponse started = service.startUpload(adminId, zipFile("demo.zip"));
    assertThat(started.getStatus()).isEqualTo(DatasetStatus.UPLOADING);
    assertThat(service.getUploadProgress(started.getId()).getStage()).isEqualTo("等待解析");
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn -Dtest=DataPackageServiceIntegrationTest test`

Expected: compilation failure because `startUpload` and `getUploadProgress` do not exist.

- [ ] **Step 3: Write minimal implementation**

```java
public DataPackageResponse startUpload(Long uploaderId, MultipartFile archive) {
    DataPackage item = createUploadingPackage(uploaderId, archive);
    Path stagingArchive = saveArchiveToTemporaryDirectory(item.getId(), archive);
    progressStore.start(item.getId());
    processingService.process(item.getId(), stagingArchive);
    return toResponse(item, taskTypeCode(item.getTaskTypeId()));
}
```

In `process`, update persistent state to `PARSING`, report scan and frame-insert counts, then set `READY`. Catch all processing failures, clean temporary/published files, set persistent `FAILED` and `failure_reason`, and call `progressStore.fail`.

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn -Dtest=DataPackageServiceIntegrationTest test`

Expected: PASS; existing synchronous upload integration tests are updated to wait for the terminal status instead of expecting an immediate `READY` response.

- [ ] **Step 5: Run backend regression tests**

Run: `mvn test`

Expected: all tests PASS.

### Task 3: 前端上传进度和上传区布局

**Files:**
- Create: `CloudProject/fronted/src/uploadProgress.js`
- Create: `CloudProject/fronted/test/uploadProgress.test.mjs`
- Modify: `CloudProject/fronted/src/api.js`
- Modify: `CloudProject/fronted/src/App.vue`
- Modify: `CloudProject/fronted/src/style.css`

**Interfaces:**
- `uploadProgress.js` exports `progressLabel(progress)` and `isTerminalUploadStatus(status)`.
- `api.uploadDataPackage(file, onUploadProgress)` passes Axios `onUploadProgress` callback.
- `api.dataPackageUploadProgress(id)` requests `GET /data-packages/{id}/progress`.

- [ ] **Step 1: Write the failing test**

```js
import test from 'node:test'
import assert from 'node:assert/strict'
import { isTerminalUploadStatus, progressLabel } from '../src/uploadProgress.js'

test('formats parsing progress and recognizes terminal upload states', () => {
  assert.equal(progressLabel({ stage: '正在写入帧记录', processedFrames: 30, totalFrames: 120, progressPercent: 25 }), '正在写入帧记录：30 / 120 帧（25%）')
  assert.equal(isTerminalUploadStatus('READY'), true)
  assert.equal(isTerminalUploadStatus('PARSING'), false)
})
```

- [ ] **Step 2: Run test to verify it fails**

Run: `node --test test/uploadProgress.test.mjs`

Expected: module-not-found failure because `uploadProgress.js` does not exist.

- [ ] **Step 3: Write minimal implementation**

```js
export const isTerminalUploadStatus = status => status === 'READY' || status === 'FAILED'
export const progressLabel = value => `${value.stage}：${value.processedFrames} / ${value.totalFrames} 帧（${value.progressPercent}%）`
```

In `App.vue`, use Axios transport events for the first progress stage, then poll the progress API every second until `READY` or `FAILED`. Clear timers on completion, API failure, logout, and component unmount. Render a native `progress` element plus accessible percentage text. Replace the bare file input with a labelled, aligned file card.

- [ ] **Step 4: Run test to verify it passes**

Run: `node --test test/uploadProgress.test.mjs`

Expected: PASS.

- [ ] **Step 5: Run frontend regression checks**

Run: `node --test test/personnel.test.mjs test/taskAssignment.test.mjs test/uploadProgress.test.mjs && npm run build`

Expected: all tests PASS and Vite production build succeeds.
