# 待处理数据上传与逐帧进度设计

## 1. 范围

本设计覆盖点云骨架姿态任务的原始待处理数据上传、按数据组解析、数据集页面展示、部分结果提交的匹配规则，以及帧/组/包的完成进度计算。

本期不确定标注结果的最终磁盘目录规则；仅预留提交批次、帧版本和审核状态的数据关系。

## 2. 原始数据模型

### 2.1 数据包、数据组、数据帧

```text
data_packages 1 ── N data_groups 1 ── N data_frames
```

| 表 | 关键字段 | 职责 |
| --- | --- | --- |
| `data_packages` | `id`、`package_name`、`original_filename`、`task_type_id`、`archive_storage_path`、`uploaded_by`、`status`、`sha256`、`size_bytes` | 一行对应一个成功上传的完整 ZIP。`package_name` 为 ZIP 去掉 `.zip` 后的名称，成功数据包名唯一。 |
| `data_groups` | `id`、`package_id`、`group_name`、`storage_path`、`human_storage_path`、`frame_count` | 一行对应 ZIP 根目录下的一个一级数据组，如 `0`、`1`、`8`。同包内组名唯一。 |
| `data_frames` | `id`、`group_id`、`frame_name`、`source_filename`、`source_format`、`storage_path`、`sha256`、`size_bytes` | 一行对应 `human` 内一帧待处理 OBJ 点云。 |

原始数据只读；不在这三张表中记录标注完成状态。

### 2.2 原始数据存储路径

```text
data/storage/source/{数据包ID}/original.zip
data/storage/source/{数据包ID}/{组名}/human/{帧文件名}.obj
```

数据库仅保存相对路径，不保存机器绝对路径。

## 3. 数据包上传

### 3.1 输入结构与校验

- 管理员仅上传 ZIP，不填写自定义数据包名。
- ZIP 名去掉 `.zip` 后作为数据包名；已存在同名成功包时拒绝上传。
- 支持 ZIP 外有一层包装目录，例如 `lxy/0/human/*.obj`；也支持直接 `0/human/*.obj`。
- 以数据集根目录下直接包含 `human/` 的一级目录为数据组；组名不要求连续或从 `0` 开始。
- 每一个数据组必须有 `human/`，且其中至少有一个有效 OBJ 点云文件。
- `skele/` 不是待处理数据上传的必需目录。

### 3.2 原子流程

```text
选择 ZIP
  → 校验扩展名与包名
  → 存入临时目录
  → 安全解压、扫描并校验所有组和帧
  → 创建数据包以获得 ID
  → 移入 source/{数据包ID}/
  → 写入数据组、数据帧
  → 标记 READY 并返回
```

任一组或帧校验失败时，整个上传失败：删除临时/目标文件，回滚数据包、组、帧记录，向前端返回明确错误；修复 ZIP 后允许以同名重新上传。

### 3.3 上传与查询接口

| 方法 | 地址 | 说明 |
| --- | --- | --- |
| `POST` | `/api/data-packages` | 上传并解析 ZIP，表单字段仅 `file`。 |
| `GET` | `/api/data-packages` | 查询成功数据包列表和汇总进度。 |
| `GET` | `/api/data-packages/{id}` | 查询数据包详情。 |
| `GET` | `/api/data-packages/{id}/groups` | 查询该包全部数据组及其进度。 |
| `GET` | `/api/data-packages/{id}/groups/{groupId}/frames` | 查询某组的帧清单与当前状态。 |

### 3.4 数据集页面

- 上传控件只选择 ZIP。
- 数据包列表显示包名、任务类型、数据组数量、总帧数、上传时间、完成进度。
- 点击数据包项后，在同页展示所有数据组的名称、帧数、相对路径与完成进度。
- 一期不要求点云在线预览。

## 4. 任务与完成状态

```text
data_groups 1 ── 1 annotation_tasks 1 ── N annotation_task_frames
```

- 一个数据组对应一个标注任务；数据包本身不创建任务；每个帧也不创建独立任务。
- `annotation_task_frames` 是帧完成状态的唯一来源，字段包括 `task_id`、`frame_id`、`status`、`current_submission_frame_id`、`submitted_at`、`completed_at`。
- 帧状态为 `NOT_STARTED`、`PENDING_REVIEW`、`COMPLETED`、`REJECTED`。
- 组与包状态不冗余存储，由任务帧实时聚合：
  - 全部帧完成：已完成；
  - 全部帧待审核：待审核；
  - 存在完成/待审核/驳回但未全完成：处理中；
  - 否则：未开始。

## 5. 部分提交与逐帧审核

### 5.1 提交关系

| 表 | 关键字段 | 职责 |
| --- | --- | --- |
| `task_submissions` | `id`、`task_id`、`submitted_by`、`version`、`archive_storage_path`、`submitted_at` | 一次 ZIP 部分提交批次。 |
| `task_submission_frames` | `id`、`submission_id`、`task_frame_id`、`review_status`、`reviewed_by`、`reviewed_at`、`review_comment` | 一次提交中每个有效匹配帧及其逐帧审核结论；结果文件存储路径后续确定。 |
| `task_submission_errors` | `id`、`submission_id`、`source_name`、`error_code`、`error_message` | 记录未接收的错误文件或帧。 |

### 5.2 匹配与状态规则

- 原始 `human/000001.obj` 对应结果 `000001_skeleton.obj` 与 `000001_skeleton.json`。
- 仅 OBJ 和 JSON 成对、文件名可匹配、内容格式通过校验的帧被接收。
- 同一 ZIP 中正确帧照常接收；文件名无法匹配、缺少配对或格式不合法的帧被跳过，并写入错误清单。
- 接收成功的帧状态变为 `PENDING_REVIEW`，管理员按帧通过或驳回。
- 允许重传待审核或已完成帧。新提交逻辑覆盖旧的当前版本，帧重新变为 `PENDING_REVIEW`；旧版本保留为历史记录，不参与完成率统计。

## 6. 错误处理与验收

### 错误处理

- 拒绝非 ZIP、空 ZIP、路径越界条目、超出配置体积/文件数量上限的压缩包。
- 原始包解析失败时不生成可用数据包、数据组或任务。
- 部分结果提交失败只影响错误帧，不影响同一 ZIP 中正确帧。
- 所有错误响应包含面向用户的原因；提交错误清单可供前端展示。

### 验收场景

1. 上传合法 `lxy.zip`，正确生成数据包、一级数据组和 OBJ 帧记录。
2. 上传同名成功数据包被拒绝。
3. 任一组缺少 `human/` 时整个包失败且无可用数据记录。
4. 点击数据包可见该包所有组，点击组可见帧及进度。
5. 部分提交中，正确 OBJ/JSON 对进入待审核；错误帧返回清单且不影响正确帧。
6. 逐帧审核通过后，组与包完成率正确变化。
7. 重传已完成帧后，旧版本留存、新版本进入待审核，完成率按新版本重新计算。
