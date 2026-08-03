# 数据集删除 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 管理员能安全彻底删除已完成或失败的数据集并允许同名重传。

**Architecture:** 新增事务性删除服务，手动按当前 MySQL 外键依赖顺序清理记录，并在事务提交后删除数据包源目录与提交结果目录；前端新增危险操作确认。

### Task 1: 后端级联删除

**Files:** `DataPackageService.java`、相关 MyBatis Mapper、`DatasetController.java`、`DataPackageServiceIntegrationTest.java`。

- [ ] 先写失败测试：创建包、组、帧和任务，再调用 `deletePackage`，断言关联行及源目录被移除。
- [ ] 验证测试失败。
- [ ] 实现 `DELETE /data-packages/{id}`：拒绝处理中状态；清空双向提交外键后删除审核、提交、日志、任务、帧、组、包；提交后清理文件。
- [ ] 运行后端测试。

### Task 2: 前端删除入口

**Files:** `fronted/src/api.js`、`fronted/src/App.vue`、`fronted/src/style.css`。

- [ ] 增加删除 API 与确认操作；`READY` / `FAILED` 显示红色删除按钮，处理中禁用。
- [ ] 成功后刷新列表并提示，失败显示后端原因。
- [ ] 运行前端测试与 Vite 构建。
