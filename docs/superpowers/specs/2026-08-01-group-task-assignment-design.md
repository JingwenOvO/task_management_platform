# 按数据组分配点云姿态标注任务：设计说明

## 目标

管理员在数据集详情页按数据组分配或重新分配点云姿态标注任务。系统以一个数据组为一个任务粒度，并为组内全部原始帧创建帧任务，以支持逐帧提交、审核和进度统计。

## 数据集详情页

点击已上传数据包后，进入独立的数据集详情界面。页面逐组展示：

- 组名；
- 帧总数；
- 任务状态；
- 当前标注人员姓名；
- 任务首次创建时间；
- 最近一次分配时间；
- 分配任务或重新分配操作。

状态显示规则：

| 条件 | 页面状态 | 分配操作 |
|---|---|---|
| 不存在组任务记录 | 未分配 | 分配任务 |
| 任务状态为 ASSIGNED | 待完成 | 重新分配 |
| 任务状态为 PENDING_REVIEW | 待审核 | 重新分配 |
| 任务状态为 REJECTED | 已驳回 | 重新分配 |
| 任务状态为 COMPLETED | 已完成 | 不可分配 |

“未分配”是查询语义，不写入任务表。

## 人员选择

分配和重新分配均打开同一个单选人员窗口：

- 仅展示任务类型 POINT_CLOUD_POSE 的培训状态为 QUALIFIED 的标注人员；
- 不展示管理员；
- 支持姓名与用户名模糊搜索；
- 只能选择一人，后一次选择覆盖前一次；
- 点击确定后才调用分配接口。

## 分配接口

使用单组、幂等语义的接口：

~~~text
PUT /api/data-groups/{groupId}/assignment
{ "assigneeId": 12 }
~~~

后端在一个事务内根据该组是否已经有任务决定处理方式：

### 首次分配

1. 校验当前操作者为管理员。
2. 校验数据组存在，目标用户为启用的标注人员，且已经通过点云姿态标注培训。
3. 创建 annotation_tasks，写入组 ID、负责人、ASSIGNED、首次创建时间和分配时间。
4. 根据该组全部 data_frames 创建 annotation_task_frames，状态全部为 NOT_STARTED。
5. 写入一条 task_assignment_logs。

### 重新分配

1. 锁定该组现有任务，避免两个管理员并发创建或覆盖。
2. 若任务为 COMPLETED，拒绝操作并返回业务错误。
3. 更新任务的负责人和最近分配时间，任务状态重置为 ASSIGNED。
4. 该组全部帧任务重置为：

~~~text
status = NOT_STARTED
current_submission_frame_id = NULL
submitted_at = NULL
completed_at = NULL
~~~

5. 保留既有提交、审核和分配日志；新增一条分配日志。

即使任务中存在已通过的帧，只要组任务尚未整体完成且被重新分配，也全部回到待完成状态。

## 表结构

### data_groups

原始数据组表，只保存上传解析结果：

id, package_id, group_name, storage_path, human_storage_path, frame_count, created_at, updated_at

不存任务状态、负责人或任务 ID。

### data_frames

原始帧表，只保存待处理点云：

id, group_id, frame_name, source_filename, source_format, storage_path, sha256, size_bytes, created_at, updated_at

不存标注状态或人员。

### annotation_tasks

一组一项任务，group_id 保持唯一：

id, group_id, assignee_id, status, assigned_at, created_at, updated_at

删除 task_code。其中：

- assignee_id：当前负责人；
- assigned_at：最近一次分配或重新分配时间；
- created_at：首次创建任务时间，不因重新分配改变；
- status：ASSIGNED、PENDING_REVIEW、REJECTED、COMPLETED。

### annotation_task_frames

一个任务内每帧一条记录：

id, task_id, frame_id, ordinal, status, current_submission_frame_id, submitted_at, completed_at

保留 current_submission_frame_id。它指向该帧当前有效的提交明细，可避免在多次提交历史中反复排序查询。它是性能冗余字段，但由服务层在提交、审核和重新分配时维护。

帧状态：

| 代码 | 页面名称 | 进入条件 |
|---|---|---|
| NOT_STARTED | 待完成 | 首次分配或重新分配 |
| PENDING_REVIEW | 待审核 | 该帧有效结果已提交 |
| REJECTED | 已驳回 | 该帧审核驳回，直到重新提交 |
| COMPLETED | 已完成 | 该帧审核通过 |

帧任务不保存人员 ID，人员由 task_id -> annotation_tasks.assignee_id 确定。

### task_assignment_logs

记录每次首次分配及重新分配：

id, task_id, assignee_id, operator_id, created_at

- assignee_id：本次分配后的负责人；
- operator_id：执行操作的管理员。

不保存 from_user_id、to_user_id 或 reason。按任务和时间排序即可获知历次负责人。

## 进度

进度以帧任务为准：

| 指标 | 公式 |
|---|---|
| 分配进度 | 已创建任务的数据组数 / 数据组总数 |
| 标注提交进度 | (PENDING_REVIEW + COMPLETED) 帧数 / 帧总数 |
| 最终完成进度 | COMPLETED 帧数 / 帧总数 |

REJECTED 和 NOT_STARTED 不计入最终完成进度。

组状态在 annotation_tasks.status 冗余保存，以加快数据集详情列表读取；帧状态是逐帧进度的唯一来源。提交、审核与重新分配服务必须在同一事务中同步维护任务状态和帧状态。

## 索引与约束

- data_groups(package_id)：按数据包查询组；
- data_frames(group_id)：按组创建帧任务；
- annotation_tasks(group_id) 唯一：一组最多一项任务；
- annotation_task_frames(task_id, status)：按状态统计帧进度；
- 新增 annotation_tasks(assignee_id, status)：查询标注员任务列表；
- 分配接口使用事务和组任务行锁，防止并发重复分配。

## 本次范围

本次只实现按组创建、分配、重新分配、帧任务初始化/重置和数据集详情展示。提交结果文件、版本管理、审核如何更新任务状态的具体实现保留到“提交任务”功能设计阶段，但必须遵循本文定义的状态和进度口径。
