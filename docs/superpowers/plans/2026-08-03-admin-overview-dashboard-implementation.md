# 管理员项目概览 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为管理员提供数据包推进、人员效率、培训覆盖、审核积压与近期动态的单页全局概览。

**Architecture:** 后端以一个受管理员权限保护的 `GET /overview` 返回 MySQL 聚合后的指标，避免前端或 Java 服务层遍历全量帧记录。Vue 概览页只在管理员进入时请求该接口，复用现有数据包任务管理入口。

**Tech Stack:** Spring Boot 2.7、Java 8、MyBatis-Plus、Spring Data JPA、Vue 3、Axios、JUnit/H2。

## Global Constraints

- `ADMIN` 可以获取全局概览；`ANNOTATOR` 不请求全局统计。
- 总帧以 `data_frames` 为准；待完成帧为 `NOT_STARTED` 与 `REJECTED`，待审核帧为 `PENDING_REVIEW`，已完成帧为 `COMPLETED`。
- 数据包风险按未完成帧降序、包名升序，最多显示 5 项。
- 人员排行按已完成帧降序、已通过组数降序、驳回组数升序、用户 ID 升序，最多显示 5 人。
- 不新增数据库表，也不改变任务、审核和培训状态。

---

### Task 1: 概览 DTO、聚合查询与管理员接口

**Files:**
- Create: `CloudProject/backend/src/main/java/com/pointcloud/dto/OverviewResponse.java`
- Create: `CloudProject/backend/src/main/java/com/pointcloud/service/OverviewService.java`
- Create: `CloudProject/backend/src/main/java/com/pointcloud/controller/OverviewController.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/mapper/AnnotationTaskMapper.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/mapper/AnnotationTaskFrameMapper.java`
- Modify: `CloudProject/backend/src/main/java/com/pointcloud/mapper/TaskReviewMapper.java`
- Test: `CloudProject/backend/src/test/java/com/pointcloud/service/OverviewServiceIntegrationTest.java`

**Interfaces:**
- Produces `OverviewResponse getOverview()`.
- Produces `GET /overview`, protected by `hasRole('ADMIN')`.
- Response contains global frame/package/group counts, five package risks, five personnel ranks, training summary, audit summary, and five recent activities.

- [ ] **Step 1: Write a failing integration test for status metrics and ordered package/personnel output**

```java
OverviewResponse response = service.getOverview();
assertThat(response.getGlobal().getCompletedFrameCount()).isEqualTo(4);
assertThat(response.getPackages().get(0).getPackageName()).isEqualTo("risk-package");
assertThat(response.getPersonnel().get(0).getUsername()).isEqualTo("top-annotator");
assertThat(response.getTraining().getQualifiedCount()).isEqualTo(2);
```

- [ ] **Step 2: Run the focused test and verify it fails because the overview service is absent**

Run: `mvn -q -Dtest=OverviewServiceIntegrationTest test`

- [ ] **Step 3: Implement mapper-level MySQL aggregate queries and assemble only their small result sets in the service**

```java
@Select("SELECT COUNT(*) FROM data_frames")
long countTotalFrames();
```

- [ ] **Step 4: Add the controller endpoint and validate ADMIN-only access with MockMvc**

```java
@GetMapping("/overview")
@PreAuthorize("hasRole('ADMIN')")
public Result<OverviewResponse> overview() { return Result.success(service.getOverview()); }
```

- [ ] **Step 5: Re-run the focused overview tests**

Run: `mvn -q -Dtest=OverviewServiceIntegrationTest test`

### Task 2: 管理员概览前端工作台

**Files:**
- Modify: `CloudProject/fronted/src/api.js`
- Modify: `CloudProject/fronted/src/App.vue`
- Modify: `CloudProject/fronted/src/style.css`
- Create: `CloudProject/fronted/src/overview.js`

**Interfaces:**
- `api.overview()` calls `GET /overview`.
- `formatRate(numerator, denominator)` returns a whole-number percentage or `—` when denominator is zero.
- The administrator home view renders global cards, package risks, personnel ranking, training summary, audit reminder and recent activity; annotator home view does not call the API.

- [ ] **Step 1: Write a failing helper test for completion and approval-rate formatting**

```js
expect(formatRate(3, 4)).toBe('75%')
expect(formatRate(0, 0)).toBe('—')
```

- [ ] **Step 2: Run the helper test and verify it fails because the helper is absent**

Run: `npm test -- overview.test.js`

- [ ] **Step 3: Add the API method, administrator-only loading branch and dashboard sections**

```js
if (next === 'home' && admin.value) overview.value = await api.overview()
```

- [ ] **Step 4: Add package-risk links that call the existing `openTasks(package)` flow**

```vue
<button @click="openTasks(item)">管理任务</button>
```

- [ ] **Step 5: Re-run frontend helper test and production build**

Run: `npm test -- overview.test.js; npm run build`

### Task 3: 全量回归与交付检查

**Files:**
- Modify: `CloudProject/backend/src/test/java/com/pointcloud/service/OverviewServiceIntegrationTest.java` only if an uncovered status aggregation requires a regression case.

- [ ] **Step 1: Run complete backend test suite**

Run: `mvn -q test`

- [ ] **Step 2: Run frontend production build**

Run: `npm run build`

- [ ] **Step 3: Inspect endpoint authorization and all required overview sections**

Run: `rg -n "GET /overview|hasRole\('ADMIN'\)|数据包|人员|培训|审核" CloudProject/backend/src/main/java CloudProject/fronted/src/App.vue`
