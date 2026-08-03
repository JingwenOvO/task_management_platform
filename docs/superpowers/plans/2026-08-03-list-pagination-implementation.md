# 列表服务端分页 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为人员、数据包、数据组任务、审核和我的任务提供统一服务端分页。

**Architecture:** 后端新增通用 `PageResponse<T>`，各服务用 MyBatis-Plus `Page` 或分页 SQL 返回总数和当前页记录。前端复用一个分页条，根据当前页面、筛选条件和操作重新加载对应页。

**Tech Stack:** Spring Boot 2.7、MyBatis-Plus、Vue 3、Axios、JUnit/H2。

## Global Constraints

- 默认 `page=1&pageSize=10`，只允许 10、20、50。
- 返回 `records、total、page、pageSize、totalPages`。
- 人员搜索、培训状态筛选必须在数据库端完成。
- 不新增数据库表、不修改权限或状态流转。

---

### Task 1: 通用分页 DTO 与后端列表接口

**Files:**
- Create: `CloudProject/backend/src/main/java/com/pointcloud/dto/PageResponse.java`
- Modify: `UserManagementService.java`, `DataPackageService.java`, `GroupTaskAssignmentService.java`, `DataPackageTaskService.java`, `TaskReviewService.java`
- Modify: `UserController.java`, `DatasetController.java`, `AnnotationTaskController.java`, `MyTaskController.java`, `TaskReviewController.java`
- Test: `CloudProject/backend/src/test/java/com/pointcloud/service/PaginationIntegrationTest.java`

- [ ] Write failing tests for a 13-record list returning 10 records on page 1 and 3 on page 2.
- [ ] Run `mvn -q -Dtest=PaginationIntegrationTest test` and verify failure before implementation.
- [ ] Add `PageResponse.of(records,total,page,pageSize)` and validated page parameters.
- [ ] Use `Page<T>` queries or SQL LIMIT/OFFSET for each specified list with the approved sort order.
- [ ] Re-run the focused test.

### Task 2: 前端共享分页条与四个列表

**Files:**
- Create: `CloudProject/fronted/src/PaginationBar.vue`
- Modify: `CloudProject/fronted/src/api.js`, `CloudProject/fronted/src/App.vue`, `CloudProject/fronted/src/style.css`

- [ ] Add API methods accepting `{page,pageSize,...filters}` and reading `records` response values.
- [ ] Render `PaginationBar` below personnel, package, group-task, audit, and my-task tables.
- [ ] Reset page to 1 when filters, searches or page size change; reload current page after mutations.
- [ ] Run `npm run build`.

### Task 3: Regression verification

- [ ] Run `mvn -q test` in `CloudProject/backend`.
- [ ] Run `npm run build` in `CloudProject/fronted`.
