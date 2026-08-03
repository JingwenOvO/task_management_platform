# 任务下载、提交与整组审核 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让标注员能够按组下载、提交骨架结果，让管理员按组开始审核、通过或整组驳回，并准确显示组与数据包进度。

**Architecture:** 下载服务按 `data_packages → data_groups → data_frames` 生成 ZIP；提交服务解析 ZIP 中的骨架 OBJ/JSON 对，写入提交历史并覆盖组目录下的当前有效 `skele` 文件。审核以 `annotation_tasks` 为聚合根：待审核任务可开始审核锁定，审核中任务可通过、整组驳回或取消审核。

**Tech Stack:** Spring Boot 2.7、Java 8、MyBatis-Plus、MySQL、Vue 3、Vite、Axios、JUnit/H2。

## Global Constraints

- SQL 的唯一维护入口是 `CloudProject/sql/pointcloud_annotation_schema.sql`。
- 原始文件只读，保留在 `data/storage/source/{packageId}/{groupName}/human/`。
- 当前有效标注结果固定写入 `data/storage/source/{packageId}/{groupName}/skele/`。
- 单组下载文件名为 `{packageName}_{groupName}.zip`，ZIP 内路径为 `{packageName}/{groupName}/human/*.obj`。
- 所有任务下载只包含 `ASSIGNED`、`REJECTED` 任务。
- 组任务状态为 `ASSIGNED`、`PENDING_REVIEW`、`UNDER_REVIEW`、`REJECTED`、`COMPLETED`；帧状态为 `NOT_STARTED`、`PENDING_REVIEW`、`REJECTED`、`COMPLETED`。
- `UNDER_REVIEW` 与 `COMPLETED` 均禁止标注员提交；`PENDING_REVIEW` 仍可覆盖式部分提交；`REJECTED` 必须整组完整重提。

---

### Task 1: 状态、查询 DTO 与数据库契约

**Files:**
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/domain/TaskStatus.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/dto/DataPackageGroupTaskResponse.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/dto/DataPackageTaskResponse.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/service/DataPackageTaskService.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/service/GroupTaskAssignmentService.java`
- Modify: `CloudProject/sql/pointcloud_annotation_schema.sql`
- Test: `CloudProject/backend/src/test/java/com/pointcloud/service/GroupTaskAssignmentIntegrationTest.java`

**Interfaces:**
- Produces `TaskStatus.UNDER_REVIEW` and group/task response fields `submittedFrameCount`, `completedFrameCount`, `lastReviewComment`.
- `GET /data-packages/{packageId}/task-groups` reports current frame submission and completed counts.

- [ ] **Step 1: Write failing status/progress integration tests**

```java
assertThat(TaskStatus.valueOf("UNDER_REVIEW")).isEqualTo(TaskStatus.UNDER_REVIEW);
assertThat(group.getSubmittedFrameCount()).isEqualTo(2);
assertThat(group.getCompletedFrameCount()).isEqualTo(1);
```

- [ ] **Step 2: Run the focused test and verify it fails because the enum/response fields are absent**

Run: `mvn -q -Dtest=GroupTaskAssignmentIntegrationTest test`

- [ ] **Step 3: Add the enum value, aggregate frame counts, review comment lookup, and SQL status documentation**

```java
UNDER_REVIEW,
```

- [ ] **Step 4: Re-run the focused test and verify it passes**

Run: `mvn -q -Dtest=GroupTaskAssignmentIntegrationTest test`

### Task 2: 标注员任务下载

**Files:**
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/service/DataPackageTaskDownloadService.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/controller/MyTaskController.java`
- Test: `CloudProject/backend/src/test/java/com/pointcloud/service/DataPackageTaskDownloadServiceIntegrationTest.java`

**Interfaces:**
- Produces `download(Long requesterId, Long taskId, HttpServletResponse response)` for one task.
- Produces `downloadAll(Long requesterId, HttpServletResponse response)` for all downloadable tasks.
- Adds `GET /my/tasks/download` while retaining `GET /my/tasks/{taskId}/download`.

- [ ] **Step 1: Write failing ZIP integration tests**

```java
assertThat(zipEntries(singleZip)).contains("lxy/0/human/6_frame_0000.obj");
assertThat(disposition(singleZip)).contains("lxy_0.zip");
assertThat(zipEntries(allZip)).contains("lxy/0/human/6_frame_0000.obj");
assertThat(zipEntries(allZip)).doesNotContain("lxy/1/human/blocked.obj");
```

- [ ] **Step 2: Run the download test and verify it fails against the former `human/` ZIP layout**

Run: `mvn -q -Dtest=DataPackageTaskDownloadServiceIntegrationTest test`

- [ ] **Step 3: Generate group-relative ZIP entries and all-task package/group hierarchy; authorize only task assignee and `ASSIGNED`/`REJECTED` tasks**

```java
String entry = packageName + "/" + groupName + "/human/" + frame.getSourceFilename();
```

- [ ] **Step 4: Re-run the focused download test**

Run: `mvn -q -Dtest=DataPackageTaskDownloadServiceIntegrationTest test`

### Task 3: 提交解析、版本记录与当前 skele 文件

**Files:**
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/service/TaskSubmissionService.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/mapper/AnnotationTaskFrameMapper.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/mapper/TaskSubmissionFrameMapper.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/dto/SubmissionResponse.java`
- Test: `CloudProject/backend/src/test/java/com/pointcloud/service/TaskSubmissionServiceIntegrationTest.java`

**Interfaces:**
- `submit(Long userId, Long taskId, MultipartFile archive)` writes one `task_submissions` version and valid `task_submission_frames`.
- Valid current results are copied to `source/{packageId}/{groupName}/skele/{frameName}_skeleton.{obj,json}`.

- [ ] **Step 1: Write failing submission tests for partial, full, rejected and locked cases**

```java
assertThat(taskAfterPartial.getStatus()).isEqualTo(TaskStatus.ASSIGNED);
assertThat(taskAfterAllFrames.getStatus()).isEqualTo(TaskStatus.PENDING_REVIEW);
assertThat(skeleRoot.resolve("6_frame_0000_skeleton.obj")).exists();
assertThatThrownBy(() -> submit(rejectedTask, partialZip)).hasMessageContaining("完整");
assertThatThrownBy(() -> submit(underReviewTask, validZip)).hasMessageContaining("审核中");
```

- [ ] **Step 2: Run the submission test and verify the former behavior fails these cases**

Run: `mvn -q -Dtest=TaskSubmissionServiceIntegrationTest test`

- [ ] **Step 3: Parse leaf pairs, preserve the original archive, insert a submission version, overwrite canonical `skele` pairs, and recalculate task state from all task frames**

```java
boolean allSubmitted = taskFrames.stream()
    .allMatch(frame -> "PENDING_REVIEW".equals(frame.getStatus()) || "COMPLETED".equals(frame.getStatus()));
task.setStatus(allSubmitted ? TaskStatus.PENDING_REVIEW : TaskStatus.ASSIGNED);
```

- [ ] **Step 4: Require all assigned frames in a REJECTED task, then reset the task to PENDING_REVIEW after a complete re-submit**

```java
if (task.getStatus() == TaskStatus.REJECTED && acceptedFrameIds.size() != taskFrames.size()) {
    throw new IllegalArgumentException("已驳回任务必须重新提交完整数据组");
}
```

- [ ] **Step 5: Re-run the focused submission tests**

Run: `mvn -q -Dtest=TaskSubmissionServiceIntegrationTest test`

### Task 4: 整组审核状态流转与提交结果下载

**Files:**
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/service/TaskReviewService.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/controller/TaskReviewController.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/dto/ReviewTaskResponse.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/dto/ReviewRequest.java`
- Test: `CloudProject/backend/src/test/java/com/pointcloud/service/TaskReviewServiceIntegrationTest.java`

**Interfaces:**
- `POST /tasks/{taskId}/review/start-download` changes PENDING_REVIEW → UNDER_REVIEW and downloads canonical skele files.
- `POST /tasks/{taskId}/review/cancel` changes UNDER_REVIEW → PENDING_REVIEW.
- `POST /tasks/{taskId}/review/approve` marks task and all frames completed.
- `POST /tasks/{taskId}/review/reject` requires `comment`, marks task and all frames rejected.

- [ ] **Step 1: Write failing approval/rejection/lock tests**

```java
service.startReviewAndDownload(adminId, taskId, response);
assertThat(task(taskId).getStatus()).isEqualTo(TaskStatus.UNDER_REVIEW);
service.reject(adminId, taskId, new ReviewRequest("REJECTED", "第 6 帧骨架缺失"));
assertThat(taskFrames(taskId)).allMatch(frame -> frame.getStatus().equals("REJECTED"));
```

- [ ] **Step 2: Run the review integration test and verify it fails because the old API reviews a single submission**

Run: `mvn -q -Dtest=TaskReviewServiceIntegrationTest test`

- [ ] **Step 3: Implement task-level transitions, current-submission-frame review records, required rejection reason, cancel-review transition, and skele-only result ZIP**

```java
if (task.getStatus() != TaskStatus.PENDING_REVIEW) {
    throw new IllegalArgumentException("只有待审核任务可以开始审核");
}
task.setStatus(TaskStatus.UNDER_REVIEW);
```

- [ ] **Step 4: Re-run the review test**

Run: `mvn -q -Dtest=TaskReviewServiceIntegrationTest test`

### Task 5: Vue 任务页、管理任务页与状态展示

**Files:**
- Modify: `CloudProject/fronted/src/api.js`
- Modify: `CloudProject/fronted/src/taskAssignment.js`
- Modify: `CloudProject/fronted/src/App.vue`
- Create: `CloudProject/fronted/src/taskWorkflow.js`
- Test: `CloudProject/fronted/src/taskWorkflow.test.js`

**Interfaces:**
- `downloadTask(taskId)` and `downloadAllTasks()` create browser downloads using server filenames.
- `canSubmit(status)` is true only for ASSIGNED, PENDING_REVIEW, REJECTED.
- `reviewActions(status)` returns start/cancel/approve/reject actions matching status.

- [ ] **Step 1: Write failing pure-helper tests**

```js
expect(canSubmit('PENDING_REVIEW')).toBe(true)
expect(canSubmit('UNDER_REVIEW')).toBe(false)
expect(reviewActions('PENDING_REVIEW')).toEqual(['start-download'])
expect(reviewActions('UNDER_REVIEW')).toEqual(['cancel', 'approve', 'reject'])
```

- [ ] **Step 2: Run the frontend helper test and verify it fails because the helpers do not exist**

Run: `npm test -- taskWorkflow.test.js`

- [ ] **Step 3: Add API methods and render group progress, result-download/review controls in the management dialog, plus task list categories, download-all and status-aware submit controls**

```js
export const canSubmit = status => ['ASSIGNED', 'PENDING_REVIEW', 'REJECTED'].includes(status)
```

- [ ] **Step 4: Re-run frontend tests and production build**

Run: `npm test -- taskWorkflow.test.js; npm run build`

### Task 6: 全量回归与交付检查

**Files:**
- Modify: `CloudProject/sql/pointcloud_annotation_schema.sql` only if test-driven implementation uncovered a missing schema contract.

- [ ] **Step 1: Run all backend tests**

Run: `mvn -q test`

- [ ] **Step 2: Run frontend production build**

Run: `npm run build`

- [ ] **Step 3: Inspect SQL/schema and changed endpoints against the approved specification**

Run: `rg -n "UNDER_REVIEW|annotation_tasks|annotation_task_frames|task_submissions|task_submission_frames|task_reviews" CloudProject/sql/pointcloud_annotation_schema.sql`

- [ ] **Step 4: Record exact verification output in the handoff**
