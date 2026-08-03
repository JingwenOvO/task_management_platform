# Task 4 Report: 数据包上传与数据组列表前端

## Scope

Implemented only the requested data-package upload and group-list frontend work. The functional source changes are limited to:

- `fronted/src/api.js`
- `fronted/src/App.vue`
- `fronted/src/style.css`

No backend, personnel, submission, or review behavior was changed. The project is not a Git repository, so no commit was created.

## Implementation

- Added `dataPackages`, `uploadDataPackage`, and `dataPackageGroups` API helpers using the `/data-packages` endpoints. Upload appends only the ZIP `file` multipart field.
- Replaced the upload-page package-name state and input with `packages`, `selectedPackage`, and `groups` state.
- Upload success now reports the server-derived ZIP package name, group count, and frame count; it refreshes the package list and opens the newly uploaded package's data groups.
- Added the data-package list columns: package name, original filename, status, group count, frame count, upload time, and actions.
- Added a separate “查看数据组” action that loads and displays group name, frame count, and storage relative path.
- Preserved task creation and distribution under the separate “管理任务” action and panel, so viewing groups has no task-creation side effect.
- Added selected-package and action-cell styling while retaining the existing white-panel, table, badge, and top-aligned layout.

## Verification

Command run from `fronted`:

```text
npm run build
```

Result: Vite completed successfully (64 modules transformed; production bundle generated in `dist/`).

The frontend package has no automated test script, and no authenticated running backend was available for an end-to-end upload exercise. Static checks confirm the legacy `datasetName`, `loadDatasets`, and `uploadDataset(datasetName, ...)` upload-page usage are absent, and the new data-package API helpers and UI actions are present.

## Concerns

- Upload and group-list flows still require a running backend at `http://localhost:8080/api` plus an administrator session for runtime acceptance.
- `createdAt` is rendered as the API-provided timestamp without client-side formatting, matching the existing table convention.
