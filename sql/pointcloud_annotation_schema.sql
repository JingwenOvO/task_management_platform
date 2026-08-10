-- 点云骨架姿态数据标注管理系统：MySQL 建库与完整建表脚本
-- 用途：用于新建空数据库、查看当前全量表结构。
-- 本项目只保留这一份 SQL：执行它可完成建库、建表和初始数据写入。

CREATE DATABASE IF NOT EXISTS pointcloud_db
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_unicode_ci;

USE pointcloud_db;

CREATE TABLE task_types (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(128) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(128) NOT NULL,
    role VARCHAR(32) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 初始登录凭据：admin / 123456。仅保存 BCrypt 哈希，首次登录后应立即修改密码。
INSERT INTO users (username, password_hash, display_name, role, enabled)
VALUES ('admin', '$2a$10$e/8vwAshIBBboafS4kNgDeSKMt7RhlE.tVRnsVntIirUVaH3KYByy', '系统管理员', 'ADMIN', TRUE);

-- 用户与任务类型的培训/资格关系；管理员不需要创建此记录。
CREATE TABLE user_task_qualifications (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    task_type_id BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    qualified_at TIMESTAMP NULL,
    qualified_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_user_task_qualification UNIQUE (user_id, task_type_id),
    CONSTRAINT fk_qualification_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_qualification_task_type FOREIGN KEY (task_type_id) REFERENCES task_types(id),
    CONSTRAINT fk_qualification_operator FOREIGN KEY (qualified_by) REFERENCES users(id)
);

-- 原始待处理数据：一个 ZIP 对应一个数据包，只读保存其原始内容与解析结果。
CREATE TABLE data_packages (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    package_name VARCHAR(255) NOT NULL UNIQUE,
    original_filename VARCHAR(512) NULL,
    task_type_id BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    archive_storage_path VARCHAR(1024) NULL,
    content_storage_path VARCHAR(1024) NULL,
    sha256 VARCHAR(64) NULL,
    size_bytes BIGINT NULL,
    uploaded_by BIGINT NOT NULL,
    failure_reason TEXT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_package_task_type FOREIGN KEY (task_type_id) REFERENCES task_types(id),
    CONSTRAINT fk_package_uploader FOREIGN KEY (uploaded_by) REFERENCES users(id)
);

-- 一个数据包根目录的一级文件夹对应一个数据组，例如 0、1、8。
CREATE TABLE data_groups (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    package_id BIGINT NOT NULL,
    group_name VARCHAR(128) NOT NULL,
    storage_path VARCHAR(1024) NOT NULL,
    human_storage_path VARCHAR(1024) NOT NULL,
    frame_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_package_group UNIQUE (package_id, group_name),
    CONSTRAINT fk_group_package FOREIGN KEY (package_id) REFERENCES data_packages(id)
);

-- 一行代表 human 文件夹内的一帧待处理 OBJ 点云。
CREATE TABLE data_frames (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    frame_name VARCHAR(255) NOT NULL,
    source_filename VARCHAR(512) NULL,
    source_format VARCHAR(32) NULL,
    storage_path VARCHAR(1024) NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    size_bytes BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_group_frame UNIQUE (group_id, frame_name),
    CONSTRAINT fk_frame_group FOREIGN KEY (group_id) REFERENCES data_groups(id)
);

-- 一行代表一个完整数据组的标注任务；一期约束为一组一个任务。
CREATE TABLE annotation_tasks (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    assignee_id BIGINT NULL,
    status VARCHAR(32) NOT NULL COMMENT 'ASSIGNED/PENDING_REVIEW/UNDER_REVIEW/REJECTED/COMPLETED',
    submitted_frame_count INT NOT NULL DEFAULT 0 COMMENT '当前已提交帧数，状态为 PENDING_REVIEW 或 COMPLETED',
    completed_frame_count INT NOT NULL DEFAULT 0 COMMENT '当前审核通过帧数，状态为 COMPLETED',
    assigned_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_task_group UNIQUE (group_id),
    CONSTRAINT fk_task_group FOREIGN KEY (group_id) REFERENCES data_groups(id),
    CONSTRAINT fk_task_assignee FOREIGN KEY (assignee_id) REFERENCES users(id)
);

-- 固化任务中的帧清单、顺序和当前完成状态；这是帧完成状态的唯一来源。
CREATE TABLE annotation_task_frames (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id BIGINT NOT NULL,
    frame_id BIGINT NOT NULL,
    ordinal INT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'NOT_STARTED',
    current_submission_frame_id BIGINT NULL,
    submitted_at TIMESTAMP NULL,
    completed_at TIMESTAMP NULL,
    CONSTRAINT uk_task_frame UNIQUE (task_id, frame_id),
    CONSTRAINT uk_task_frame_ordinal UNIQUE (task_id, ordinal),
    CONSTRAINT fk_task_frame_task FOREIGN KEY (task_id) REFERENCES annotation_tasks(id),
    CONSTRAINT fk_task_frame_frame FOREIGN KEY (frame_id) REFERENCES data_frames(id)
);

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

-- 标注员提交的结果 ZIP 版本；结果帧的具体文件路径后续再补充。
CREATE TABLE task_submissions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id BIGINT NOT NULL,
    version INT NOT NULL,
    submitted_by BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    archive_storage_path VARCHAR(1024) NOT NULL,
    archive_sha256 VARCHAR(64) NOT NULL,
    archive_size_bytes BIGINT NOT NULL,
    manifest_json TEXT NOT NULL,
    submitted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_task_submission_version UNIQUE (task_id, version),
    CONSTRAINT fk_submission_task FOREIGN KEY (task_id) REFERENCES annotation_tasks(id),
    CONSTRAINT fk_submission_user FOREIGN KEY (submitted_by) REFERENCES users(id)
);

-- 一次部分提交中，每一帧的有效结果和逐帧审核结论。
CREATE TABLE task_submission_frames (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    submission_id BIGINT NOT NULL,
    task_frame_id BIGINT NOT NULL,
    review_status VARCHAR(32) NOT NULL DEFAULT 'PENDING_REVIEW',
    reviewed_by BIGINT NULL,
    reviewed_at TIMESTAMP NULL,
    review_comment VARCHAR(2000) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_submission_task_frame UNIQUE (submission_id, task_frame_id),
    CONSTRAINT fk_submission_frame_submission FOREIGN KEY (submission_id) REFERENCES task_submissions(id),
    CONSTRAINT fk_submission_frame_task_frame FOREIGN KEY (task_frame_id) REFERENCES annotation_task_frames(id),
    CONSTRAINT fk_submission_frame_reviewer FOREIGN KEY (reviewed_by) REFERENCES users(id)
);

-- 记录一次部分提交中无法接收的文件或帧，便于向标注员反馈。
CREATE TABLE task_submission_errors (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    submission_id BIGINT NOT NULL,
    source_name VARCHAR(1024) NOT NULL,
    error_code VARCHAR(64) NOT NULL,
    error_message VARCHAR(2000) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_submission_error_submission FOREIGN KEY (submission_id) REFERENCES task_submissions(id)
);

-- 因任务帧和提交帧相互关联，该外键在两表创建后再添加。
ALTER TABLE annotation_task_frames
    ADD CONSTRAINT fk_task_frame_current_submission_frame
    FOREIGN KEY (current_submission_frame_id) REFERENCES task_submission_frames(id);

-- 整组审核记录关联该任务最近一次有效提交；逐帧审核结论以 task_submission_frames 为准。
CREATE TABLE task_reviews (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    submission_id BIGINT NOT NULL,
    reviewer_id BIGINT NOT NULL,
    decision VARCHAR(32) NOT NULL,
    comment VARCHAR(2000) NULL,
    reviewed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_review_submission FOREIGN KEY (submission_id) REFERENCES task_submissions(id),
    CONSTRAINT fk_review_user FOREIGN KEY (reviewer_id) REFERENCES users(id)
);

CREATE INDEX idx_data_groups_package ON data_groups(package_id);
CREATE INDEX idx_data_frames_group ON data_frames(group_id);
CREATE INDEX idx_annotation_tasks_group ON annotation_tasks(group_id);
CREATE INDEX idx_annotation_tasks_assignee_status ON annotation_tasks(assignee_id, status);
CREATE INDEX idx_task_frames_task_status ON annotation_task_frames(task_id, status);
CREATE INDEX idx_task_frames_task_frame_status ON annotation_task_frames(task_id, frame_id, status);
CREATE INDEX idx_submission_frames_task_frame ON task_submission_frames(task_frame_id);
CREATE INDEX idx_submission_errors_submission ON task_submission_errors(submission_id);

-- 已存在的 pointcloud_db 升级时，请单独执行以下语句一次（新建数据库无需执行）：
-- ALTER TABLE annotation_tasks ADD COLUMN submitted_frame_count INT NOT NULL DEFAULT 0 COMMENT '当前已提交帧数，状态为 PENDING_REVIEW 或 COMPLETED' AFTER status;
-- ALTER TABLE annotation_tasks ADD COLUMN completed_frame_count INT NOT NULL DEFAULT 0 COMMENT '当前审核通过帧数，状态为 COMPLETED' AFTER submitted_frame_count;
-- UPDATE annotation_tasks t LEFT JOIN (
--   SELECT task_id,
--          SUM(CASE WHEN status IN ('PENDING_REVIEW', 'COMPLETED') THEN 1 ELSE 0 END) AS submitted_count,
--          SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END) AS completed_count
--   FROM annotation_task_frames GROUP BY task_id
-- ) f ON f.task_id = t.id
-- SET t.submitted_frame_count = COALESCE(f.submitted_count, 0),
--     t.completed_frame_count = COALESCE(f.completed_count, 0);

-- 一期任务类型：点云骨架姿态标注。
INSERT INTO task_types (code, name, enabled)
VALUES ('POINT_CLOUD_POSE', '点云骨架姿态标注', TRUE);
