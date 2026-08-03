import assert from 'node:assert/strict'
import test from 'node:test'
import {filterMyTasks, myTaskTabCounts} from '../src/taskWorkflow.js'

const tasks = [
  {id: 1, status: 'ASSIGNED'},
  {id: 2, status: 'REJECTED'},
  {id: 3, status: 'PENDING_REVIEW'},
  {id: 4, status: 'UNDER_REVIEW'},
  {id: 5, status: 'COMPLETED'}
]

test('groups annotator tasks into four actionable tabs', () => {
  assert.deepEqual(filterMyTasks(tasks, 'TODO').map(item => item.id), [1, 2])
  assert.deepEqual(filterMyTasks(tasks, 'PENDING_REVIEW').map(item => item.id), [3])
  assert.deepEqual(filterMyTasks(tasks, 'UNDER_REVIEW').map(item => item.id), [4])
  assert.deepEqual(filterMyTasks(tasks, 'COMPLETED').map(item => item.id), [5])
})

test('counts tasks for all four tabs', () => {
  assert.deepEqual(myTaskTabCounts(tasks), {TODO: 2, PENDING_REVIEW: 1, UNDER_REVIEW: 1, COMPLETED: 1})
})
