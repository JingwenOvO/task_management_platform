### Task 4: 调整数据集页面为“上传包并查看组”

**Files:**
- Modify: `fronted/src/api.js`
- Modify: `fronted/src/App.vue`
- Modify: `fronted/src/style.css`

**Requirements:**
- Use `POST /api/data-packages`, `GET /api/data-packages`, and `GET /api/data-packages/{id}/groups`.
- Remove the `datasetName` state, data package name input, and `uploadDataset(datasetName, file)` use from the upload page.
- Add API methods:

```javascript
export const dataPackages = () => unwrap(api.get('/data-packages'))
export const uploadDataPackage = file => {
  const form = new FormData()
  form.append('file', file)
  return unwrap(api.post('/data-packages', form))
}
export const dataPackageGroups = id => unwrap(api.get(`/data-packages/${id}/groups`))
```

- Use page state `packages`, `selectedPackage`, and `groups`; selecting a package calls `dataPackageGroups(id)`.
- Upload success notice must show the ZIP-derived package name, group count and frame count; refresh list and open this package.
- List columns: package name, original filename, status, group count, frame count, upload time, actions.
- Add an in-page group detail table shown after click: group name, frame count, storage relative path.
- Keep task creation/distribution entry separate as “管理任务”; viewing groups must not create tasks.
- Preserve existing top-aligned layout, white panels, tables, and status badges. No changes to login, personnel, submission or review pages.
- Run `npm run build`. Project is not Git; do not commit.

**Report contract:** write full report to `.superpowers/sdd/2026-07-31-pending-data-upload-implementation/task-4-report.md`, then return status, one-line build summary, concerns.
