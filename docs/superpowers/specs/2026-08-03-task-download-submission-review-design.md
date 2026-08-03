# 任务下载、提交与整组审核

## 范围

完成标注员任务下载、单组/全部任务下载、部分提交、任务级审核锁定、整组通过/驳回和提交进度展示。

## 下载

- 标注员单组下载文件名为 `{数据包名}_{组名}.zip`，例如 `lxy_0.zip`；ZIP 内固定为 `lxy/0/human/*.obj`。
- “下载所有任务”文件名为 `all-tasks.zip`，仅包含当前可操作的 `ASSIGNED` 与 `REJECTED` 任务；内部按 `{数据包名}/{组名}/human/*.obj` 归类。
- 不在下载包中创建空 `skele` 文件夹，也不再输出任务 ID 命名的 ZIP。

## 标注提交与存储

- 提交 ZIP 的名称和外层目录不限制。服务端递归读取压缩包最底层的 `*_skeleton.obj`、`*_skeleton.json`，以去掉 `_skeleton` 后的帧名匹配任务帧。
- 每次提交保留原 ZIP：`submissions/{taskId}/{submissionId}/original.zip`。
- 每个匹配成功的 OBJ/JSON 覆盖当前有效结果：`source/{packageId}/{groupName}/skele/{frameName}_skeleton.obj|json`。
- `task_submissions` 与 `task_submission_frames` 保存提交版本和逐帧关联；`annotation_task_frames.current_submission_frame_id` 永远指向该帧最新有效提交。
- `ASSIGNED` 与 `PENDING_REVIEW` 可部分提交；重复帧以最新提交为准。`REJECTED` 只接受覆盖全组全部帧的重新提交。`UNDER_REVIEW`、`COMPLETED` 禁止提交。

## 状态

组任务 `annotation_tasks.status`：

| 状态 | 含义 |
|---|---|
| `ASSIGNED` | 已分配且仍有未提交帧。 |
| `PENDING_REVIEW` | 全部帧均有当前有效结果，管理员尚未开始审核；标注员仍可覆盖提交。 |
| `UNDER_REVIEW` | 管理员已开始审核并锁定结果，标注员不能提交。 |
| `REJECTED` | 整组被驳回，必须整组重提。 |
| `COMPLETED` | 整组审核通过。 |

帧任务 `annotation_task_frames.status`：`NOT_STARTED`、`PENDING_REVIEW`、`REJECTED`、`COMPLETED`。开始审核和取消审核不改变帧状态。

状态流转：

```text
ASSIGNED → PENDING_REVIEW → UNDER_REVIEW → COMPLETED
                ↑                 ↓
                └── REJECTED ─────┘
```

管理员可将 `UNDER_REVIEW` 取消为 `PENDING_REVIEW`，不改变文件和帧记录。

## 审核

- 管理员在数据包的“管理任务”界面，对 `PENDING_REVIEW` 组显示“开始审核并下载结果”。该操作先原子更新为 `UNDER_REVIEW`，随后下载 `source/{packageId}/{groupName}/skele` 为 ZIP。
- `UNDER_REVIEW` 组显示“审核通过”“整组驳回”“取消审核”。
- 审核通过：全部帧设为 `COMPLETED`，任务设为 `COMPLETED`。
- 整组驳回：管理员填写必填原因；全部帧设为 `REJECTED`，任务设为 `REJECTED`，原因写入 `task_reviews.comment`。标注员任务界面显示最新驳回原因。

## 进度

- 组提交进度：当前有效结果帧数 / 总帧数。`PENDING_REVIEW` 与 `COMPLETED` 算已提交；整组驳回后为 0%。
- 包提交进度：包内当前有效结果帧数 / 包内总帧数。
- 包完成进度：`COMPLETED` 帧数 / 包内总帧数。
- 包列表与管理任务页展示两种包级进度；每个组行展示提交进度。

## 数据库和接口影响

- 任务状态枚举增加 `UNDER_REVIEW`，现有 SQL 的 `VARCHAR(32)` 不需改列类型，但 SQL 文件中将同步记录状态说明。
- 不新增结果路径字段：当前有效文件路径可由包 ID、组名和帧名确定；版本关系由 `current_submission_frame_id` 保留。
- 新增接口：单组/全部任务下载、开始审核并下载结果、取消审核、整组通过、整组驳回；任务和数据包查询响应增加进度及最新驳回原因。

## 验证

- 后端集成测试：下载 ZIP 内部路径；部分提交覆盖；全帧提交进入待审核；审核锁定；取消审核；整组通过、整组驳回及完整重提；组/包进度。
- 前端测试：状态/进度映射与下载可用性。
- 执行 `mvn test`、前端 Node 测试和 `npm run build`。
