# 概览统计性能优化 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 用组任务级别的可重建帧计数和短缓存降低管理员概览页的查询成本。

**Architecture:** `annotation_task_frames` 仍是状态事实来源；`annotation_tasks` 保存当前提交与完成帧数。写流程在同一事务内重算当前任务计数，概览只连接数据包、数据组、组任务。`OverviewSnapshotCache` 为概览响应提供 5 秒 TTL 和主动失效。

**Tech Stack:** Spring Boot 2.7、MyBatis-Plus、MySQL/H2、JUnit 5。

## Global Constraints

- 不改变帧状态机和已有接口响应字段语义。
- `annotation_task_frames.status` 是唯一逐帧状态来源；组任务计数可由其重建。
- 所有 SQL 表结构改动写入 `sql/pointcloud_annotation_schema.sql`。

---

### Task 1: 组任务计数与回填 SQL

**Files:**
- Modify: `sql/pointcloud_annotation_schema.sql`
- Modify: `backend/src/main/java/com/pointcloud/entity/AnnotationTaskRecord.java`
- Create: `backend/src/main/java/com/pointcloud/service/TaskProgressService.java`
- Test: `backend/src/test/java/com/pointcloud/service/TaskProgressServiceIntegrationTest.java`

- [ ] 写失败测试：创建 `NOT_STARTED`、`PENDING_REVIEW`、`COMPLETED` 和 `REJECTED` 帧，调用 `recalculate(taskId)`，断言组任务写入提交数 2、完成数 1。
- [ ] 运行 `mvn -q -Dtest=TaskProgressServiceIntegrationTest test`，确认因计数列和服务缺失失败。
- [ ] 在 `annotation_tasks` 定义两个非空整数列，并在统一 SQL 文件尾部提供已有 MySQL 数据库的 `ALTER TABLE` 和按任务聚合的回填 SQL。
- [ ] 实现 `TaskProgressService.recalculate(Long taskId)`：加载该任务帧，统计 `PENDING_REVIEW`/`COMPLETED` 与 `COMPLETED`，更新 `annotation_tasks` 后返回计数。
- [ ] 重跑目标测试，确认通过。

### Task 2: 在写流程同步计数并加概览缓存

**Files:**
- Create: `backend/src/main/java/com/pointcloud/service/OverviewSnapshotCache.java`
- Modify: `backend/src/main/java/com/pointcloud/service/GroupTaskAssignmentService.java`
- Modify: `backend/src/main/java/com/pointcloud/service/TaskSubmissionService.java`
- Modify: `backend/src/main/java/com/pointcloud/service/TaskReviewService.java`
- Modify: `backend/src/main/java/com/pointcloud/service/UserManagementService.java`
- Modify: `backend/src/main/java/com/pointcloud/service/DataPackageService.java`
- Test: `backend/src/test/java/com/pointcloud/service/OverviewSnapshotCacheTest.java`

- [ ] 写失败测试：缓存首次加载调用加载器、未过期的第二次读取复用快照、`invalidate()` 后重新加载。
- [ ] 运行 `mvn -q -Dtest=OverviewSnapshotCacheTest test`，确认缓存类不存在而失败。
- [ ] 在分配/重新分配后将计数归零；提交后调用 `recalculate`；审核通过或驳回后调用 `recalculate`。
- [ ] 在上传完成、删除、分配、提交、开始/取消审核、通过/驳回与培训状态更新成功后调用缓存失效。
- [ ] 实现线程安全的 5 秒 `OverviewSnapshotCache`，并让 `OverviewService.getOverview()` 通过它读取或重建响应。
- [ ] 重跑缓存与写流程相关测试，确认通过。

### Task 3: 使用组任务计数重写概览统计

**Files:**
- Modify: `backend/src/main/java/com/pointcloud/mapper/OverviewMapper.java`
- Modify: `backend/src/main/java/com/pointcloud/service/GroupTaskAssignmentService.java`
- Test: `backend/src/test/java/com/pointcloud/service/OverviewServiceIntegrationTest.java`

- [ ] 写失败测试：一个数据包的组任务计数为提交 2、完成 1，断言概览数据包与人员排行返回相同计数。
- [ ] 运行 `mvn -q -Dtest=OverviewServiceIntegrationTest test`，确认旧全量帧任务查询未满足组任务冗余字段口径。
- [ ] 将全局、数据包和人员排行 SQL 改为汇总 `data_groups.frame_count` 与 `annotation_tasks` 两个计数，移除这些统计中的 `annotation_task_frames` 连接；将组任务详情直接读取任务计数。
- [ ] 重跑目标测试，并运行 `mvn -q test`。

### Task 4: 完整验证

**Files:**
- Verify only.

- [ ] 运行 `mvn -q test`。
- [ ] 运行 `node --test test/*.test.mjs; npm run build`。
- [ ] 运行 `git diff --check`。
