import assert from 'node:assert/strict'
import test from 'node:test'
import {
  REVIEW_STATUS,
  calculateOverview,
  formatTimestampSlug,
  readSvgDimensions,
  sortStudents,
  submitReviewedFiles
} from '../src/cardReviewData.js'

class MemoryDirectory {
  constructor(files = {}) {
    this.files = new Map(Object.entries(files))
  }

  async getFileHandle(name, options = {}) {
    if (!this.files.has(name)) {
      if (!options.create) throw new DOMException('not found', 'NotFoundError')
      this.files.set(name, {lastModified: Date.now(), content: ''})
    }
    const entry = this.files.get(name)
    return {
      getFile: async () => ({
        lastModified: entry.lastModified,
        text: async () => String(entry.content)
      }),
      createWritable: async () => ({
        write: async value => { entry.content = value },
        close: async () => {}
      })
    }
  }

  async removeEntry(name) {
    if (!this.files.delete(name)) throw new DOMException('not found', 'NotFoundError')
  }
}

test('待处理同学优先，同组内按姓名自然排序', () => {
  const students = [
    {name: '同学10', pendingCount: 0},
    {name: '同学2', pendingCount: 3},
    {name: '同学1', pendingCount: 1},
    {name: '同学3', pendingCount: 0}
  ]
  assert.deepEqual(sortStudents(students).map(item => item.name), ['同学1', '同学2', '同学3', '同学10'])
})

test('累计统计不包含 datasrc 中尚未提交的审核草稿', () => {
  const overview = calculateOverview([
    {pendingCount: 5, acceptedCount: 8, unacceptedCount: 2},
    {pendingCount: 3, acceptedCount: 1, unacceptedCount: 1}
  ])
  assert.deepEqual(overview, {
    studentCount: 2,
    pendingCount: 8,
    acceptedCount: 9,
    unacceptedCount: 3,
    passRate: 75
  })
})

test('没有已提交结果时通过率为空', () => {
  assert.equal(calculateOverview([{pendingCount: 2, acceptedCount: 0, unacceptedCount: 0}]).passRate, null)
})

test('最后修改时间转换为毫秒级本地时间 slug', () => {
  const timestamp = new Date(2026, 7, 9, 15, 30, 45, 123).getTime()
  assert.equal(formatTimestampSlug(timestamp), '2026-08-09-15-30-45-123')
})

test('优先读取 SVG 宽高，并在缺失时使用 viewBox', () => {
  assert.equal(readSvgDimensions('<svg width="800" height="600" viewBox="0 0 10 10"></svg>'), '800 × 600')
  assert.equal(readSvgDimensions('<svg viewBox="0 0 1024 768"></svg>'), '1024 × 768')
  assert.equal(readSvgDimensions('<svg width="100%" height="100%" viewBox="0 0 320 180"></svg>'), '320 × 180')
})

test('无法确定 SVG 尺寸时返回占位值', () => {
  assert.equal(readSvgDimensions('<svg></svg>'), '-- × --')
  assert.equal(readSvgDimensions('<html></html>'), '-- × --')
})

test('提交时按修改时间命名，目标重名时追加序号', async () => {
  const timestamp = new Date(2026, 7, 9, 15, 30, 45, 123).getTime()
  const baseName = `${formatTimestampSlug(timestamp)}.svg`
  const source = new MemoryDirectory({'source.svg': {lastModified: timestamp, content: '<svg></svg>'}})
  const accepted = new MemoryDirectory({[baseName]: {lastModified: timestamp, content: 'existing'}})
  const unaccepted = new MemoryDirectory()
  const state = new MemoryDirectory()
  const student = {
    handle: state,
    datasrcHandle: source,
    acceptedHandle: accepted,
    unacceptedHandle: unaccepted,
    files: [{
      name: 'source.svg',
      lastModified: timestamp,
      decision: REVIEW_STATUS.ACCEPTED,
      decisionLastModified: timestamp
    }]
  }

  const result = await submitReviewedFiles(student)
  assert.equal(result.results[0].success, true)
  assert.equal(result.results[0].targetName, `${formatTimestampSlug(timestamp)}-2.svg`)
  assert.equal(source.files.has('source.svg'), false)
  assert.equal(accepted.files.has(`${formatTimestampSlug(timestamp)}-2.svg`), true)
})

test('源文件在标注后发生变化时不移动文件', async () => {
  const reviewedAt = new Date(2026, 7, 9, 15, 30, 45, 123).getTime()
  const changedAt = reviewedAt + 1000
  const source = new MemoryDirectory({'changed.svg': {lastModified: changedAt, content: '<svg></svg>'}})
  const accepted = new MemoryDirectory()
  const student = {
    handle: new MemoryDirectory(),
    datasrcHandle: source,
    acceptedHandle: accepted,
    unacceptedHandle: new MemoryDirectory(),
    files: [{
      name: 'changed.svg',
      lastModified: reviewedAt,
      decision: REVIEW_STATUS.ACCEPTED,
      decisionLastModified: reviewedAt
    }]
  }

  const result = await submitReviewedFiles(student)
  assert.equal(result.results[0].success, false)
  assert.match(result.results[0].reason, /发生了变化/)
  assert.equal(source.files.has('changed.svg'), true)
  assert.equal(accepted.files.size, 0)
})
