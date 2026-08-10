import assert from 'node:assert/strict'
import test from 'node:test'
import {canViewRejectionReason} from '../src/rejectionReason.js'

test('only rejected tasks with an actual comment expose the rejection reason action', () => {
  assert.equal(canViewRejectionReason({status: 'REJECTED', lastReviewComment: '请修改第 12 帧'}), true)
  assert.equal(canViewRejectionReason({status: 'REJECTED', lastReviewComment: '   '}), false)
  assert.equal(canViewRejectionReason({status: 'PENDING_REVIEW', lastReviewComment: '旧驳回意见'}), false)
})
