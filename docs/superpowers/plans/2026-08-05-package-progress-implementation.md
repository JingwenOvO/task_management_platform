# 数据包列表进度 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在管理员数据包分页列表中展示当前数据包的提交进度和完成进度，并使查询只处理当前页数据。

**Architecture:** 后端先使用 `data_packages` 的数据库分页查询取当前页数据包，再以该页 ID 集合执行一次帧状态聚合查询。`DataPackageResponse` 承载聚合值，Vue 只将计数格式化为“数量/总数（百分比）”。

**Tech Stack:** Spring Boot 2.7、MyBatis-Plus、MySQL/H2、Vue 3、Node test runner。

## Global Constraints

- 保持 `GET /api/data-packages?page=&pageSize=` 的已有分页响应结构。
- 只读聚合，不向 `data_packages` 增加冗余列，也不修改 SQL 建表文件。
- 提交计数仅包含 `PENDING_REVIEW` 与 `COMPLETED` 帧；完成计数仅包含 `COMPLETED` 帧。

---

### Task 1: 数据库分页和当前页统计

**Files:**
- Create: `backend/src/main/java/com/pointcloud/dto/DataPackageProgressRow.java`
- Modify: `backend/src/main/java/com/pointcloud/mapper/DataPackageMapper.java`
- Modify: `backend/src/main/java/com/pointcloud/dto/DataPackageResponse.java`
- Modify: `backend/src/main/java/com/pointcloud/service/DataPackageService.java`
- Modify: `backend/src/main/java/com/pointcloud/controller/DatasetController.java`
- Test: `backend/src/test/java/com/pointcloud/service/DataPackageServiceIntegrationTest.java`

**Interfaces:**
- Produces: `DataPackageService.listPackages(Integer page, Integer pageSize): PageResponse<DataPackageResponse>`.
- Produces: `DataPackageResponse.submittedFrameCount: Long` and `completedFrameCount: Long`.

- [ ] **Step 1: Write the failing integration test**

```java
assertThat(service.listPackages(1, 10).getRecords().get(0))
        .extracting(DataPackageResponse::getSubmittedFrameCount,
                DataPackageResponse::getCompletedFrameCount)
        .containsExactly(2L, 1L);
```

Insert a package with three frames whose task-frame statuses are `NOT_STARTED`, `PENDING_REVIEW`, and `COMPLETED`; assert that page one contains one package and the counts above.

- [ ] **Step 2: Run the test to verify it fails**

Run: `mvn -q -Dtest=DataPackageServiceIntegrationTest test`

Expected: compilation failure because `DataPackageResponse` does not yet expose progress counts or `listPackages(page, pageSize)` does not exist.

- [ ] **Step 3: Add minimal mapper, DTO, service, and controller support**

```java
@Select("SELECT * FROM data_packages ORDER BY created_at DESC LIMIT #{limit} OFFSET #{offset}")
List<DataPackage> selectPageByCreatedAtDesc(@Param("offset") long offset, @Param("limit") int limit);

@Select("<script>SELECT g.package_id package_id, COUNT(f.id) frame_count, " +
        "COALESCE(SUM(CASE WHEN tf.status IN ('PENDING_REVIEW','COMPLETED') THEN 1 ELSE 0 END),0) submitted_frame_count, " +
        "COALESCE(SUM(CASE WHEN tf.status='COMPLETED' THEN 1 ELSE 0 END),0) completed_frame_count " +
        "FROM data_groups g LEFT JOIN data_frames f ON f.group_id=g.id " +
        "LEFT JOIN annotation_tasks t ON t.group_id=g.id " +
        "LEFT JOIN annotation_task_frames tf ON tf.task_id=t.id AND tf.frame_id=f.id " +
        "WHERE g.package_id IN <foreach collection='packageIds' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
        "GROUP BY g.package_id</script>")
List<DataPackageProgressRow> selectProgressByPackageIds(@Param("packageIds") List<Long> packageIds);
```

Normalize page parameters using `PageRequest.page` and `PageRequest.size`, query total count, query the page, bulk-query statistics when the page is nonempty, and use zero values when a package has no groups. Change `DatasetController` to return the service `PageResponse` directly.

- [ ] **Step 4: Run the test to verify it passes**

Run: `mvn -q -Dtest=DataPackageServiceIntegrationTest test`

Expected: PASS with the mixed frame-status count assertion passing.

### Task 2: 数据集列表渲染

**Files:**
- Create: `fronted/src/packageProgress.js`
- Create: `fronted/test/packageProgress.test.mjs`
- Modify: `fronted/src/App.vue`

**Interfaces:**
- Produces: `formatPackageProgress(done, total): String`.
- Consumes: API fields `submittedFrameCount`, `completedFrameCount`, and `frameCount`.

- [ ] **Step 1: Write the failing formatting test**

```js
assert.equal(formatPackageProgress(9, 20), '9/20（45%）')
assert.equal(formatPackageProgress(0, 0), '0/0（0%）')
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `node --test test/packageProgress.test.mjs`

Expected: failure because `packageProgress.js` does not exist.

- [ ] **Step 3: Add the formatter and two table columns**

```js
export function formatPackageProgress(done, total) {
  const resolvedDone = Number(done) || 0
  const resolvedTotal = Number(total) || 0
  const percent = resolvedTotal ? Math.round(resolvedDone * 100 / resolvedTotal) : 0
  return `${resolvedDone}/${resolvedTotal}（${percent}%）`
}
```

Import this helper in `App.vue`; add the headers “提交进度”“完成进度” after “帧数”, render both fields for each package, and update the empty-row `colspan` from 7 to 9.

- [ ] **Step 4: Run the test and production build**

Run: `node --test test/packageProgress.test.mjs; npm run build`

Expected: the formatter tests and Vite build pass.

### Task 3: Full verification

**Files:**
- Verify only; no production file changes.

- [ ] **Step 1: Run complete backend suite**

Run: `mvn -q test` in `backend`.

Expected: all Spring/H2 integration tests pass.

- [ ] **Step 2: Run complete frontend suite and build**

Run: `node --test test/*.test.mjs; npm run build` in `fronted`.

Expected: all frontend tests pass and Vite completes successfully.

- [ ] **Step 3: Check patch hygiene**

Run: `git diff --check` in the project root.

Expected: no whitespace errors.
