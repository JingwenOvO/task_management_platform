# Group Task Assignment Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (- [ ]) syntax for tracking.

**Goal:** Replace batch task initialization with on-demand single-group assignment, provide data-set group assignment UI, and persist the confirmed task, frame, progress, and reassignment rules.

**Architecture:** The backend exposes a transactional per-group assignment endpoint. A task is created only during first assignment; a reassignment updates its owner, resets the task and all frame states, and appends a compact audit row. The data-set detail response joins every raw data group with an optional task summary so that groups without a task display as unassigned.

**Tech Stack:** Spring Boot 2.7, Java 8, MyBatis-Plus, JPA user qualification repositories, MySQL 8, Vue 3, Vite, Axios, Node built-in test runner.

## Global Constraints

- Modify only CloudProject/sql/pointcloud_annotation_schema.sql for schema creation and migration-independent SQL changes.
- Keep data_groups and data_frames immutable after upload parsing; task state belongs to annotation_tasks and annotation_task_frames.
- A group has at most one annotation_tasks row.
- New assignment creates all group frame tasks as NOT_STARTED.
- Reassignment is denied only for COMPLETED tasks; otherwise it resets the task to ASSIGNED and every frame to NOT_STARTED.
- Reassignment must preserve submission, review, and assignment history rows, while clearing each frame's current_submission_frame_id, submitted_at, and completed_at.
- Only enabled ANNOTATOR users with QUALIFIED POINT_CLOUD_POSE qualification can be assigned.
- Use English enum codes in persistence and Chinese labels only in responses/pages.

---

## File Structure

- Modify: CloudProject/sql/pointcloud_annotation_schema.sql — task/log columns, status documentation, and assignment lookup index.
- Modify: CloudProject/backend/src/main/java/com/pointcloud/domain/TaskStatus.java — remove UNASSIGNED and add REJECTED.
- Modify: CloudProject/backend/src/main/java/com/pointcloud/entity/AnnotationTaskRecord.java — remove taskCode field.
- Modify: CloudProject/backend/src/main/java/com/pointcloud/entity/TaskAssignmentLogRecord.java — replace from/to/reason fields with assigneeId.
- Create: CloudProject/backend/src/main/java/com/pointcloud/dto/GroupAssignmentRequest.java — one-assignee request body.
- Create: CloudProject/backend/src/main/java/com/pointcloud/dto/DataPackageGroupTaskResponse.java — one raw group plus nullable task summary.
- Modify: CloudProject/backend/src/main/java/com/pointcloud/dto/DataPackageTaskResponse.java and ReviewTaskResponse.java — remove taskCode and expose task ID, createdAt, assignedAt where needed.
- Modify: CloudProject/backend/src/main/java/com/pointcloud/mapper/AnnotationTaskMapper.java — add locked group lookup and package group/task summary query.
- Modify: CloudProject/backend/src/main/java/com/pointcloud/service/DataPackageTaskService.java — replace batch initialization/assignment with listGroupTasks and assignGroup.
- Modify: CloudProject/backend/src/main/java/com/pointcloud/controller/AnnotationTaskController.java — expose group summary and single-group assignment routes; remove obsolete batch routes.
- Modify: CloudProject/backend/src/main/java/com/pointcloud/service/TaskSubmissionService.java and TaskReviewService.java — remove taskCode use and keep task status aligned with frame states, including REJECTED.
- Modify: CloudProject/backend/src/test/java/com/pointcloud/service/DataPackageServiceIntegrationTest.java and TaskSubmissionServiceIntegrationTest.java — replace batch assumptions and cover assignment/reset/status behavior.
- Create: CloudProject/backend/src/test/java/com/pointcloud/service/GroupTaskAssignmentIntegrationTest.java — endpoint/service-level first assignment, reassignment, completed denial, and qualified-user behavior.
- Modify: CloudProject/fronted/src/api.js — add group task summary and per-group assignment calls; remove batch calls.
- Create: CloudProject/fronted/src/taskAssignment.js — pure helpers for group status labels, action labels, and eligible-user filtering.
- Create: CloudProject/fronted/test/taskAssignment.test.mjs — Node tests for state/action mapping and search.
- Modify: CloudProject/fronted/src/App.vue — dataset list to detail transition, group table, assignment dialog, and local result refresh.
- Modify: CloudProject/fronted/src/style.css — detail layout, status tags, dialog, search and selected-user styles.

## Task 1: Update the single SQL schema and persistence model

**Files:**
- Modify: CloudProject/sql/pointcloud_annotation_schema.sql
- Modify: CloudProject/backend/src/main/java/com/pointcloud/domain/TaskStatus.java
- Modify: CloudProject/backend/src/main/java/com/pointcloud/entity/AnnotationTaskRecord.java
- Modify: CloudProject/backend/src/main/java/com/pointcloud/entity/TaskAssignmentLogRecord.java
- Test: CloudProject/backend/src/test/java/com/pointcloud/config/SingleSchemaSqlFileTest.java

**Interfaces:**
- Produces task status values ASSIGNED, PENDING_REVIEW, REJECTED, COMPLETED.
- Produces annotation_tasks columns id, group_id, assignee_id, status, assigned_at, created_at, updated_at.
- Produces task_assignment_logs columns id, task_id, assignee_id, operator_id, created_at.

- [ ] **Step 1: Write a failing schema and model contract test**

Add assertions that the only SQL schema file contains:

~~~java
assertThat(schema).contains("CREATE TABLE annotation_tasks");
assertThat(schema).contains("assignee_id BIGINT NULL");
assertThat(schema).doesNotContain("task_code VARCHAR");
assertThat(schema).contains("CREATE TABLE task_assignment_logs");
assertThat(schema).contains("assignee_id BIGINT NOT NULL");
assertThat(schema).doesNotContain("from_user_id");
assertThat(schema).doesNotContain("to_user_id");
assertThat(schema).doesNotContain("reason VARCHAR");
String taskStatusSource = new String(Files.readAllBytes(Paths.get("src", "main", "java", "com", "pointcloud", "domain", "TaskStatus.java")), StandardCharsets.UTF_8);
assertThat(taskStatusSource).contains("REJECTED");
~~~

- [ ] **Step 2: Run the contract test and verify it fails**

Run:

~~~text
mvn -Dtest=SingleSchemaSqlFileTest test
~~~

Expected: failure because annotation_tasks still contains task_code and task_assignment_logs still contains from_user_id, to_user_id and reason.

- [ ] **Step 3: Apply the minimal schema and Java model changes**

Change the annotation_tasks definition to:

~~~sql
CREATE TABLE annotation_tasks (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    assignee_id BIGINT NULL,
    status VARCHAR(32) NOT NULL,
    assigned_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_task_group UNIQUE (group_id),
    CONSTRAINT fk_task_group FOREIGN KEY (group_id) REFERENCES data_groups(id),
    CONSTRAINT fk_task_assignee FOREIGN KEY (assignee_id) REFERENCES users(id)
);
~~~

Change the assignment log definition to:

~~~sql
CREATE TABLE task_assignment_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id BIGINT NOT NULL,
    assignee_id BIGINT NOT NULL,
    operator_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_assignment_task FOREIGN KEY (task_id) REFERENCES annotation_tasks(id),
    CONSTRAINT fk_assignment_assignee FOREIGN KEY (assignee_id) REFERENCES users(id),
    CONSTRAINT fk_assignment_operator FOREIGN KEY (operator_id) REFERENCES users(id)
);
CREATE INDEX idx_annotation_tasks_assignee_status ON annotation_tasks(assignee_id, status);
~~~

Remove TaskStatus.UNASSIGNED, add TaskStatus.REJECTED, remove AnnotationTaskRecord.taskCode, and replace TaskAssignmentLogRecord fields with:

~~~java
@TableField("assignee_id") private Long assigneeId;
@TableField("operator_id") private Long operatorId;
@TableField("created_at") private LocalDateTime createdAt;
~~~

- [ ] **Step 4: Run the contract test and verify it passes**

Run:

~~~text
mvn -Dtest=SingleSchemaSqlFileTest test
~~~

Expected: PASS.

- [ ] **Step 5: Commit the cohesive persistence-model change**

~~~text
git add CloudProject/sql/pointcloud_annotation_schema.sql CloudProject/backend/src/main/java/com/pointcloud/domain/TaskStatus.java CloudProject/backend/src/main/java/com/pointcloud/entity/AnnotationTaskRecord.java CloudProject/backend/src/main/java/com/pointcloud/entity/TaskAssignmentLogRecord.java CloudProject/backend/src/test/java/com/pointcloud/config/SingleSchemaSqlFileTest.java
git commit -m "feat: simplify group task assignment schema"
~~~

## Task 2: Implement transactional single-group task creation and reassignment

**Files:**
- Create: CloudProject/backend/src/main/java/com/pointcloud/dto/GroupAssignmentRequest.java
- Create: CloudProject/backend/src/main/java/com/pointcloud/dto/DataPackageGroupTaskResponse.java
- Modify: CloudProject/backend/src/main/java/com/pointcloud/mapper/AnnotationTaskMapper.java
- Modify: CloudProject/backend/src/main/java/com/pointcloud/service/DataPackageTaskService.java
- Modify: CloudProject/backend/src/main/java/com/pointcloud/controller/AnnotationTaskController.java
- Test: CloudProject/backend/src/test/java/com/pointcloud/service/GroupTaskAssignmentIntegrationTest.java

**Interfaces:**
- Consumes PUT /data-groups/{groupId}/assignment with GroupAssignmentRequest { Long assigneeId }.
- Produces DataPackageGroupTaskResponse { Long groupId, String groupName, Integer frameCount, Long taskId, TaskStatus status, Long assigneeId, String assigneeName, LocalDateTime createdAt, LocalDateTime assignedAt, long submittedFrameCount, long completedFrameCount }.
- Produces GET /data-packages/{packageId}/task-groups returning all raw groups, including groups without tasks.

- [ ] **Step 1: Write failing integration tests for first assignment**

Create a ready package, a group with two data_frames, an ADMIN operator and a QUALIFIED ANNOTATOR. Assert:

~~~java
DataPackageGroupTaskResponse result = service.assignGroup(adminId, groupId, new GroupAssignmentRequest(annotatorId));
assertThat(result.getStatus()).isEqualTo(TaskStatus.ASSIGNED);
assertThat(result.getAssigneeId()).isEqualTo(annotatorId);
assertThat(taskMapper.selectCount(new LambdaQueryWrapper<AnnotationTaskRecord>()
        .eq(AnnotationTaskRecord::getGroupId, groupId))).isEqualTo(1);
assertThat(taskFrameMapper.selectByTaskId(result.getTaskId()))
        .extracting(AnnotationTaskFrameRecord::getStatus)
        .containsOnly("NOT_STARTED");
assertThat(assignmentLogMapper.selectCount(new LambdaQueryWrapper<TaskAssignmentLogRecord>()
        .eq(TaskAssignmentLogRecord::getTaskId, result.getTaskId()))).isEqualTo(1);
~~~

- [ ] **Step 2: Run the first-assignment test and verify it fails**

Run:

~~~text
mvn -Dtest=GroupTaskAssignmentIntegrationTest#firstAssignmentCreatesTaskFramesAndLog test
~~~

Expected: compilation failure because assignGroup and GroupAssignmentRequest do not exist.

- [ ] **Step 3: Implement request/response and mapper methods**

Use:

~~~java
public class GroupAssignmentRequest {
    @NotNull
    private Long assigneeId;
}
~~~

Add these mapper methods:

~~~java
@Select("SELECT * FROM annotation_tasks WHERE group_id = #{groupId} FOR UPDATE")
AnnotationTaskRecord selectByGroupIdForUpdate(@Param("groupId") Long groupId);

@Select("SELECT t.* FROM annotation_tasks t WHERE t.group_id = #{groupId}")
AnnotationTaskRecord selectByGroupId(@Param("groupId") Long groupId);
~~~

The package detail query must start from data_groups and LEFT JOIN annotation_tasks, so a group with no task still appears.

- [ ] **Step 4: Implement assignGroup in one transaction**

Implement:

~~~java
@Transactional
public DataPackageGroupTaskResponse assignGroup(Long operatorId, Long groupId, GroupAssignmentRequest request)
~~~

It must:

1. validate ADMIN operator, existing group in a READY package, enabled ANNOTATOR, and QUALIFIED package task type;
2. lock/load the group task;
3. on absent task, create ASSIGNED task with assigneeId, createdAt and assignedAt set to now, then create one NOT_STARTED task frame for every ordered data frame;
4. on existing COMPLETED task, throw IllegalArgumentException;
5. on other existing task, update assigneeId, assignedAt, updatedAt and status ASSIGNED, then reset every existing task frame to NOT_STARTED and clear currentSubmissionFrameId, submittedAt and completedAt;
6. insert TaskAssignmentLogRecord with taskId, assigneeId, operatorId and createdAt;
7. return the refreshed group-task response.

Remove initializeGroupTasks and assignBatch from the service and remove POST /data-packages/{packageId}/tasks and POST /tasks/assignments from the controller.

- [ ] **Step 5: Run the first-assignment test and verify it passes**

Run:

~~~text
mvn -Dtest=GroupTaskAssignmentIntegrationTest#firstAssignmentCreatesTaskFramesAndLog test
~~~

Expected: PASS.

- [ ] **Step 6: Add and run failing reassignment tests**

Add tests asserting:

~~~java
service.assignGroup(adminId, groupId, new GroupAssignmentRequest(secondAnnotatorId));
assertThat(task.getAssigneeId()).isEqualTo(secondAnnotatorId);
assertThat(task.getStatus()).isEqualTo(TaskStatus.ASSIGNED);
assertThat(taskFrameMapper.selectByTaskId(task.getId()))
        .allSatisfy(frame -> {
            assertThat(frame.getStatus()).isEqualTo("NOT_STARTED");
            assertThat(frame.getCurrentSubmissionFrameId()).isNull();
            assertThat(frame.getSubmittedAt()).isNull();
            assertThat(frame.getCompletedAt()).isNull();
        });
assertThat(assignmentLogCount).isEqualTo(2);
~~~

Also set task status COMPLETED, call assignGroup, and assert IllegalArgumentException.

Run:

~~~text
mvn -Dtest=GroupTaskAssignmentIntegrationTest#reassignmentResetsFramesAndCompletedTaskIsRejected test
~~~

Expected: FAIL until reset and completed-task guards are implemented.

- [ ] **Step 7: Implement the reset and completed-task guard, then rerun**

Use the existing AnnotationTaskFrameMapper.selectByTaskId query, update every record inside the same transaction, and rerun the command from Step 6.

Expected: PASS.

- [ ] **Step 8: Commit the assignment API**

~~~text
git add CloudProject/backend/src/main/java/com/pointcloud/dto CloudProject/backend/src/main/java/com/pointcloud/mapper/AnnotationTaskMapper.java CloudProject/backend/src/main/java/com/pointcloud/service/DataPackageTaskService.java CloudProject/backend/src/main/java/com/pointcloud/controller/AnnotationTaskController.java CloudProject/backend/src/test/java/com/pointcloud/service/GroupTaskAssignmentIntegrationTest.java
git commit -m "feat: assign point-cloud tasks by group"
~~~

## Task 3: Preserve status semantics after submission and review

**Files:**
- Modify: CloudProject/backend/src/main/java/com/pointcloud/service/TaskSubmissionService.java
- Modify: CloudProject/backend/src/main/java/com/pointcloud/service/TaskReviewService.java
- Modify: CloudProject/backend/src/main/java/com/pointcloud/dto/ReviewTaskResponse.java
- Test: CloudProject/backend/src/test/java/com/pointcloud/service/TaskSubmissionServiceIntegrationTest.java

**Interfaces:**
- Consumes existing partial result ZIP submission and review APIs.
- Produces group status PENDING_REVIEW after a valid submission, REJECTED after a rejected current frame submission, COMPLETED only when every task frame is COMPLETED, otherwise ASSIGNED.

- [ ] **Step 1: Write failing review status tests**

Create a task with one current submitted frame and one NOT_STARTED frame. After a rejected review, assert:

~~~java
assertThat(taskMapper.selectById(taskId).getStatus()).isEqualTo(TaskStatus.REJECTED);
assertThat(taskFrameMapper.selectById(taskFrameId).getStatus()).isEqualTo("REJECTED");
~~~

After an approved review with remaining NOT_STARTED frames, assert ASSIGNED; after all frames approved, assert COMPLETED.

- [ ] **Step 2: Run the review status test and verify it fails**

Run:

~~~text
mvn -Dtest=TaskSubmissionServiceIntegrationTest test
~~~

Expected: failure because TaskReviewService currently converts every incomplete task to ASSIGNED and TaskStatus lacks REJECTED.

- [ ] **Step 3: Implement status aggregation and taskCode removal**

In TaskReviewService, compute task status from the current annotation_task_frames:

~~~java
if (frames.stream().allMatch(frame -> "COMPLETED".equals(frame.getStatus()))) return TaskStatus.COMPLETED;
if (frames.stream().anyMatch(frame -> "REJECTED".equals(frame.getStatus()))) return TaskStatus.REJECTED;
if (frames.stream().anyMatch(frame -> "PENDING_REVIEW".equals(frame.getStatus()))) return TaskStatus.PENDING_REVIEW;
return TaskStatus.ASSIGNED;
~~~

Replace all task.getTaskCode() and DTO taskCode fields with task.getId() plus existing packageName/groupName fields. In TaskSubmissionService, store taskId rather than taskCode in manifest JSON.

Do not alter previous submission history when a later reassignment has cleared currentSubmissionFrameId; only update a task frame if the reviewed submission frame remains its currentSubmissionFrameId.

- [ ] **Step 4: Run review/submission tests and verify they pass**

Run:

~~~text
mvn -Dtest=TaskSubmissionServiceIntegrationTest test
~~~

Expected: PASS.

- [ ] **Step 5: Commit status consistency**

~~~text
git add CloudProject/backend/src/main/java/com/pointcloud/service/TaskSubmissionService.java CloudProject/backend/src/main/java/com/pointcloud/service/TaskReviewService.java CloudProject/backend/src/main/java/com/pointcloud/dto CloudProject/backend/src/test/java/com/pointcloud/service/TaskSubmissionServiceIntegrationTest.java
git commit -m "fix: preserve frame-derived task status"
~~~

## Task 4: Add frontend state helpers and API boundary

**Files:**
- Modify: CloudProject/fronted/src/api.js
- Create: CloudProject/fronted/src/taskAssignment.js
- Create: CloudProject/fronted/test/taskAssignment.test.mjs

**Interfaces:**
- Produces getPackageTaskGroups(packageId) for GET /data-packages/{packageId}/task-groups.
- Produces assignGroup(groupId, assigneeId) for PUT /data-groups/{groupId}/assignment.
- Produces groupStatusText(status) and groupActionText(status) helpers.

- [ ] **Step 1: Write failing frontend helper tests**

Create tests with literal inputs:

~~~js
assert.equal(groupStatusText(null), '未分配')
assert.equal(groupStatusText('ASSIGNED'), '待完成')
assert.equal(groupStatusText('PENDING_REVIEW'), '待审核')
assert.equal(groupStatusText('REJECTED'), '已驳回')
assert.equal(groupStatusText('COMPLETED'), '已完成')
assert.equal(groupActionText(null), '分配任务')
assert.equal(groupActionText('ASSIGNED'), '重新分配')
assert.equal(groupActionText('COMPLETED'), null)
assert.deepEqual(filterQualifiedAnnotators(users, 'li'), [users[1]])
~~~

- [ ] **Step 2: Run the frontend tests and verify they fail**

Run:

~~~text
node --test test/taskAssignment.test.mjs
~~~

Expected: module-not-found failure for taskAssignment.js.

- [ ] **Step 3: Implement the helpers and API calls**

Implement:

~~~js
export const getPackageTaskGroups = id => unwrap(api.get('/data-packages/' + id + '/task-groups'))
export const assignGroup = (groupId, assigneeId) => unwrap(api.put('/data-groups/' + groupId + '/assignment', {assigneeId}))
~~~

Implement state helper behavior exactly as asserted in Step 1. filterQualifiedAnnotators must accept users with role ANNOTATOR and qualificationStatus QUALIFIED only, then match trimmed lowercase displayName or username.

Remove api.createTasks and api.assign after App.vue no longer calls them.

- [ ] **Step 4: Run the frontend helper tests and verify they pass**

Run:

~~~text
node --test test/taskAssignment.test.mjs
~~~

Expected: PASS.

- [ ] **Step 5: Commit the frontend boundary**

~~~text
git add CloudProject/fronted/src/api.js CloudProject/fronted/src/taskAssignment.js CloudProject/fronted/test/taskAssignment.test.mjs
git commit -m "feat: add group assignment frontend API"
~~~

## Task 5: Replace the batch task panel with data-set detail assignment UI

**Files:**
- Modify: CloudProject/fronted/src/App.vue
- Modify: CloudProject/fronted/src/style.css
- Test: CloudProject/fronted/test/taskAssignment.test.mjs

**Interfaces:**
- Consumes getPackageTaskGroups, assignGroup, groupStatusText, groupActionText and filterQualifiedAnnotators.
- Produces a dataset-detail view with one group row per raw group and a single-assignee dialog.

- [ ] **Step 1: Extend the existing helper test for search selection behavior**

Add a test that verifies matching a qualified user's username returns exactly that user and that a non-qualified user is excluded. Keep selection state in App.vue; no helper is needed for a plain single selected ID.

- [ ] **Step 2: Run the frontend test and verify it fails**

Run:

~~~text
node --test test/taskAssignment.test.mjs
~~~

Expected: failure until filterQualifiedAnnotators honors role, qualification and query together.

- [ ] **Step 3: Implement data-set detail navigation**

In App.vue:

1. replace selectedDataset/tasks/makeTasks/assignTasks state with selectedDataset and groupTasks;
2. clicking a READY package opens a dataset-detail view and calls getPackageTaskGroups(packageId);
3. display package name, a back button to the package list, and a table of groupName, frameCount, status text, assigneeName, createdAt, assignedAt and action;
4. use the status helper so absent taskId renders “未分配”.

- [ ] **Step 4: Implement the assignment dialog**

The dialog must:

1. load users using the existing admin GET /users endpoint;
2. filter only qualified annotators via filterQualifiedAnnotators;
3. expose a search input for display name or username;
4. render selectable rows/cards with exactly one selectedAssigneeId;
5. disable confirm until one person is selected;
6. call assignGroup(activeGroupId, selectedAssigneeId);
7. on success replace the matching group row with the returned response, close and clear dialog state, and show a success notice;
8. show the backend business message on rejected assignment, including completed tasks.

Use modal text “分配任务” for a null taskId and “重新分配任务” otherwise.

- [ ] **Step 5: Add minimal responsive styles**

Add styles for a top-aligned data-set detail panel, state badges for unassigned/review/rejected/completed, a fixed overlay, a centered dialog, selectable user rows, selected-row highlight and mobile table overflow. Preserve the existing top-to-bottom content layout.

- [ ] **Step 6: Run the frontend test and production build**

Run:

~~~text
node --test test/taskAssignment.test.mjs
npm run build
~~~

Expected: all helper tests PASS and Vite build succeeds.

- [ ] **Step 7: Commit the assignment UI**

~~~text
git add CloudProject/fronted/src/App.vue CloudProject/fronted/src/style.css CloudProject/fronted/src/api.js CloudProject/fronted/src/taskAssignment.js CloudProject/fronted/test/taskAssignment.test.mjs
git commit -m "feat: assign annotation tasks from dataset detail"
~~~

## Task 6: Final verification and manual acceptance

**Files:**
- Verify: CloudProject/sql/pointcloud_annotation_schema.sql
- Verify: CloudProject/backend
- Verify: CloudProject/fronted

- [ ] **Step 1: Run all backend tests**

Run:

~~~text
mvn test
~~~

Expected: every backend test passes, including GroupTaskAssignmentIntegrationTest and the schema-file test.

- [ ] **Step 2: Run all frontend tests and build**

Run:

~~~text
node --test test/personnel.test.mjs test/taskAssignment.test.mjs
npm run build
~~~

Expected: all tests pass and Vite produces dist successfully.

- [ ] **Step 3: Perform browser acceptance against a restarted backend**

1. Re-import CloudProject/sql/pointcloud_annotation_schema.sql into an empty pointcloud_db when testing a new database.
2. Start the backend with mvn spring-boot:run and the frontend with npm run dev.
3. Log in as an administrator, upload/open a READY package, and confirm every group initially shows 未分配.
4. Assign a qualified annotator to one group and confirm that one task, all frame tasks and one assignment log row are created.
5. Reassign the unfinished group, verify the new assignee and that all frame status values are NOT_STARTED.
6. Set a task to completed through the established review flow and verify its page action is disabled and the backend rejects PUT reassignment.

- [ ] **Step 4: Commit verification-only documentation if needed**

Do not commit generated target, dist, data storage or temporary files.
