import assert from 'node:assert/strict'
import test from 'node:test'
import {filterAnnotators} from '../src/personnel.js'

const users = [
  {id: 1, username: 'admin', displayName: '系统管理员', role: 'ADMIN', qualificationStatus: 'QUALIFIED'},
  {id: 2, username: 'zhangsan', displayName: '张三', role: 'ANNOTATOR', qualificationStatus: 'PENDING'},
  {id: 3, username: 'lisi', displayName: '李四', role: 'ANNOTATOR', qualificationStatus: 'QUALIFIED'},
  {id: 4, username: 'wangwu', displayName: '王五', role: 'ANNOTATOR', qualificationStatus: 'PENDING'}
]

test('只展示所选培训状态的标注人员，不包含管理员', () => {
  assert.deepEqual(filterAnnotators(users, 'PENDING', ''), [users[1], users[3]])
  assert.deepEqual(filterAnnotators(users, 'QUALIFIED', ''), [users[2]])
})

test('支持按姓名和用户名检索当前培训状态的标注人员', () => {
  assert.deepEqual(filterAnnotators(users, 'PENDING', '张三'), [users[1]])
  assert.deepEqual(filterAnnotators(users, 'PENDING', 'wang'), [users[3]])
  assert.deepEqual(filterAnnotators(users, 'QUALIFIED', 'zhang'), [])
})
