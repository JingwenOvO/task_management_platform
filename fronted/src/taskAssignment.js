const statusLabels = {
  ASSIGNED: '待完成',
  PENDING_REVIEW: '待审核',
  UNDER_REVIEW: '审核中',
  REJECTED: '已驳回',
  COMPLETED: '已完成'
}

export const groupStatusText = status => status ? (statusLabels[status] || status) : '未分配'
export const groupActionText = status => ['COMPLETED', 'UNDER_REVIEW'].includes(status) ? null : (status ? '重新分配' : '分配任务')
export function filterQualifiedAnnotators(users, searchText) {
  const query = (searchText || '').trim().toLocaleLowerCase()
  return users.filter(user => user.role === 'ANNOTATOR' && user.qualificationStatus === 'QUALIFIED'
    && (!query || user.displayName.toLocaleLowerCase().includes(query) || user.username.toLocaleLowerCase().includes(query)))
}
