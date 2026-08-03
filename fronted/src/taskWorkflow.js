export const canSubmit = status => ['ASSIGNED', 'PENDING_REVIEW', 'REJECTED'].includes(status)
export const canDownload = status => ['ASSIGNED', 'REJECTED'].includes(status)
export const myTaskTabs = [
  {key: 'TODO', label: '待完成'},
  {key: 'PENDING_REVIEW', label: '待审核'},
  {key: 'UNDER_REVIEW', label: '审核中'},
  {key: 'COMPLETED', label: '已完成'}
]

const myTaskTabStatuses = {
  TODO: ['ASSIGNED', 'REJECTED'],
  PENDING_REVIEW: ['PENDING_REVIEW'],
  UNDER_REVIEW: ['UNDER_REVIEW'],
  COMPLETED: ['COMPLETED']
}

export const filterMyTasks = (tasks, tab) => tasks.filter(task => (myTaskTabStatuses[tab] || []).includes(task.status))
export const myTaskTabCounts = tasks => Object.fromEntries(myTaskTabs.map(tab => [tab.key, filterMyTasks(tasks, tab.key).length]))

export const reviewActions = status => status === 'PENDING_REVIEW'
  ? ['start-download'] : status === 'UNDER_REVIEW' ? ['cancel', 'approve', 'reject'] : []
export const taskStatusText = status => ({
  ASSIGNED: '待完成', PENDING_REVIEW: '待审核', UNDER_REVIEW: '审核中', REJECTED: '已驳回', COMPLETED: '已完成'
}[status] || status)
