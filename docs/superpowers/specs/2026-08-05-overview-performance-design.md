# 概览统计性能优化设计

## 目标

将管理员概览页的主要统计从“每次扫描全部帧与帧任务”改为“汇总数据组和组任务”，使数据包排行、人员排行和全局进度的查询成本随数据组数量增长，而非随点云帧数量增长。

## 数据模型

在 `annotation_tasks` 增加以下冗余字段：

- `submitted_frame_count INT NOT NULL DEFAULT 0`：当前任务中状态为 `PENDING_REVIEW` 或 `COMPLETED` 的帧数。
- `completed_frame_count INT NOT NULL DEFAULT 0`：当前任务中状态为 `COMPLETED` 的帧数。

帧状态仍以 `annotation_task_frames.status` 为唯一事实来源。上述字段是可重建的派生汇总，不记录历史版本，不替代逐帧状态。

现有数据库通过一条按 `task_id` 聚合 `annotation_task_frames` 的回填 SQL 初始化这两个字段；新建数据库使用默认值零。

## 一致性规则

每次在同一事务内修改帧任务后，重新统计该任务的帧状态并写回两个汇总字段。重新统计限定在单个数据组任务，避免通过增减数维护导致重复提交、覆盖提交或异常重试时产生累计误差。

- 首次分配与重新分配：帧任务置为 `NOT_STARTED`，两个计数置零。
- 标注提交：有效帧置为 `PENDING_REVIEW` 后重新统计；任务全量提交时状态变为 `PENDING_REVIEW`。
- 开始审核、取消审核：仅改变组任务状态，两个计数不变。
- 审核通过：全部帧置为 `COMPLETED`，提交数和完成数均为组总帧数。
- 整组驳回：全部帧置为 `REJECTED`，两个计数置零；重新整组提交后重新统计。

## 概览查询

数据包排行改为 `data_packages → data_groups → annotation_tasks`：

- 总帧数：`SUM(data_groups.frame_count)`。
- 提交帧数：`SUM(annotation_tasks.submitted_frame_count)`。
- 完成帧数：`SUM(annotation_tasks.completed_frame_count)`。
- 未完成帧数：总帧数减提交帧数。

人员排行按标注人员汇总其名下 `annotation_tasks.completed_frame_count`，不再关联 `annotation_task_frames`。数据组任务详情也直接读取这两个字段，不再为每个组加载整组帧任务后在 Java 中计数。

## 缓存与失效

增加进程内概览快照缓存，TTL 为 5 秒。概览接口先读取未过期快照；过期时重建。以下操作成功提交后主动使缓存失效：数据包上传完成或删除、任务分配或重新分配、标注提交、开始或取消审核、审核通过或驳回、人员培训状态变更。

缓存仅是读取加速层；服务重启、缓存失效或 TTL 到期后都从数据库重新计算，因此不会成为数据真相来源。

## 验证

- 测试覆盖提交、通过、驳回、重新分配后两个计数的正确值。
- 测试已有帧任务数据的回填 SQL。
- 测试概览数据包与人员统计不需要连接 `annotation_task_frames`。
- 测试缓存命中、TTL 过期和任一写操作后的失效行为。
