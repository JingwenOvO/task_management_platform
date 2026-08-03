# 点云骨架姿态数据标注管理平台

用于管理点云骨架姿态标注的完整流程：待处理数据集上传、按数据组分配任务、标注员下载与提交、管理员审核、人员培训及项目进度概览。

## 主要功能

- 管理员上传 ZIP 数据包，系统自动解析一级数据组和 `human/*.obj` 点云帧。
- 一个数据组对应一个标注任务，支持分配、重新分配和任务进度查看。
- 标注员按组下载原始点云，提交骨架 OBJ/JSON 结果 ZIP。
- 管理员审核下载结果，可通过、整组驳回或取消审核。
- 培训资格管理：只有完成“点云姿态标注”培训的标注员可被分配任务。
- 管理员概览：数据包风险、帧完成进度、人员排行、培训情况和审核提醒。

## 目录说明

```text
task_menagement_platform/
├─ backend/                 # Spring Boot 后端
│  ├─ src/main/java/         # Java 源代码
│  ├─ src/main/resources/    # 后端配置
│  └─ data/                  # 本地运行数据，不提交 Git
├─ fronted/                 # Vue 3 + Vite 前端（目录名沿用现有拼写）
├─ sql/
│  └─ pointcloud_annotation_schema.sql  # 唯一数据库初始化 SQL
└─ docs/                    # 需求、设计与实现文档
```

## 文档索引

- [数据库设计与字段说明](数据库初步设计.md)：当前 MySQL 表、字段、关系、状态、存储约定和删除策略。
- [参考需求与技术设计](docs/reference/)：项目早期的功能构想与技术设计资料。
- [superpowers 设计与实施记录](docs/superpowers/)：按日期归档的需求设计和实施计划。

## 环境要求

- JDK 8 或更高版本
- Maven 3.8 或更高版本
- Node.js 18 或更高版本
- MySQL 8.x

## 数据库初始化

创建数据库、全部表、任务类型及初始管理员只需执行一次：

```powershell
mysql -u root -p < task_menagement_platform/sql/pointcloud_annotation_schema.sql
```

默认数据库名为 `pointcloud_db`。

初始管理员：

```text
用户名：admin
密码：123456
```

首次登录后请尽快修改管理员密码。生产环境不要使用默认管理员凭据。

## 本地环境变量

不要把真实 MySQL 密码、JWT 密钥或真实上传数据提交到 Git。启动后端前，可在 PowerShell 设置：

```powershell
$env:DB_URL = "jdbc:mysql://127.0.0.1:3306/pointcloud_db?useUnicode=true&characterEncoding=utf8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "你的MySQL密码"
$env:JWT_SECRET = "请替换为至少32位的随机字符串"
$env:POINT_CLOUD_STORAGE_ROOT = "./data/storage"
```

这些变量只在当前终端窗口有效。

## 启动项目

### 1. 启动后端

```powershell
cd task_menagement_platform/backend
mvn spring-boot:run
```

后端地址：`http://localhost:8080/api`

### 2. 启动前端

新开一个终端：

```powershell
cd task_menagement_platform/fronted
npm install
npm run dev
```

按 Vite 控制台显示的本地地址访问，通常为 `http://localhost:5173/` 或 `http://localhost:5174/`。

## 数据包与提交文件规则

### 待处理数据包

上传 ZIP 的一级文件夹视为数据组；每组的原始点云放在 `human` 文件夹：

```text
lxy.zip
└─ lxy/
   ├─ 0/human/6_frame_0000.obj
   ├─ 1/human/6_frame_0001.obj
   └─ ...
```

ZIP 外层数据包名不受限制，数据包名取 ZIP 文件名去除 `.zip` 后缀。

### 标注结果提交

提交 ZIP 的外层目录可以任意，后端会递归识别：

```text
6_frame_0000_skeleton.obj
6_frame_0000_skeleton.json
```

每帧的 OBJ 和 JSON 必须同名配对；文件名必须对应原始 OBJ 的帧名。JSON 应包含 `joints` 字段和 0 至 14 共 15 个三维关节坐标，OBJ 至少包含 15 个顶点。

当前有效结果保存于：

```text
backend/data/storage/source/{数据包ID}/{组名}/skele/
```

## 任务状态

组任务状态：

```text
ASSIGNED → PENDING_REVIEW → UNDER_REVIEW → COMPLETED
                  ↑                ↓
                  └── REJECTED ───┘
```

- `ASSIGNED`：待标注。
- `PENDING_REVIEW`：全部帧已提交，管理员尚未开始审核；标注员仍可覆盖提交。
- `UNDER_REVIEW`：管理员已审核下载；标注员不能提交。
- `REJECTED`：整组驳回，标注员须整组重新提交。
- `COMPLETED`：审核通过。

## 测试与构建

后端：

```powershell
cd task_menagement_platform/backend
mvn test
```

前端生产构建：

```powershell
cd task_menagement_platform/fronted
npm run build
```

## Git 提交建议

至少在根目录 `.gitignore` 中忽略：

```gitignore
**/target/
**/node_modules/
**/dist/
task_menagement_platform/backend/data/
.env
.env.*
*.log
.idea/
.vscode/
```

## 说明

数据库结构的唯一维护入口为：

`task_menagement_platform/sql/pointcloud_annotation_schema.sql`

后续修改表结构、初始化数据或索引时，请同步维护该文件。
