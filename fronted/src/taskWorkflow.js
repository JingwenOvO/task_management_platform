export const canSubmit = status => ['ASSIGNED', 'PENDING_REVIEW', 'REJECTED'].includes(status)
export const canDownload = status => ['ASSIGNED', 'REJECTED'].includes(status)
export const reviewActions = status => status === 'PENDING_REVIEW'
  ? ['start-download'] : status === 'UNDER_REVIEW' ? ['cancel', 'approve', 'reject'] : []
export const taskStatusText = status => ({
  ASSIGNED: '待完成', PENDING_REVIEW: '待审核', UNDER_REVIEW: '审核中', REJECTED: '已驳回', COMPLETED: '已完成'
}[status] || status)
