export const canViewRejectionReason = task => task.status === 'REJECTED' && Boolean(task.lastReviewComment?.trim())
