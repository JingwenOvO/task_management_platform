import assert from 'node:assert/strict'
import test from 'node:test'
import {filterQualifiedAnnotators, groupActionText, groupStatusText} from '../src/taskAssignment.js'

const users = [
  {username: 'admin', displayName: '管理员', role: 'ADMIN', qualificationStatus: 'QUALIFIED'},
  {username: 'lihua', displayName: '李华', role: 'ANNOTATOR', qualificationStatus: 'QUALIFIED'},
  {username: 'wangwu', displayName: '王五', role: 'ANNOTATOR', qualificationStatus: 'PENDING'}
]

test('maps group task states to visible status and action', () => {
  assert.equal(groupStatusText(null), '未分配')
  assert.equal(groupStatusText('ASSIGNED'), '待完成')
  assert.equal(groupStatusText('PENDING_REVIEW'), '待审核')
  assert.equal(groupStatusText('REJECTED'), '已驳回')
  assert.equal(groupStatusText('COMPLETED'), '已完成')
  assert.equal(groupActionText(null), '分配任务')
  assert.equal(groupActionText('ASSIGNED'), '重新分配')
  assert.equal(groupActionText('COMPLETED'), null)
})

test('searches qualified annotators only', () => {
  assert.deepEqual(filterQualifiedAnnotators(users, 'li'), [users[1]])
  assert.deepEqual(filterQualifiedAnnotators(users, '王'), [])
})
