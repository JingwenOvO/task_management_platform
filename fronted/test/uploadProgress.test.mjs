import test from 'node:test'
import assert from 'node:assert/strict'
import { isMeasurableUploadProgress, isTerminalUploadStatus, progressLabel } from '../src/uploadProgress.js'

test('formats parsing progress and recognizes terminal upload states', () => {
  assert.equal(
    progressLabel({ stage: '正在写入帧记录', processedFrames: 30, totalFrames: 120, progressPercent: 25 }),
    '正在写入帧记录：30 / 120 帧（25%）'
  )
  assert.equal(isTerminalUploadStatus('READY'), true)
  assert.equal(isTerminalUploadStatus('FAILED'), true)
  assert.equal(isTerminalUploadStatus('PARSING'), false)
})

test('shows a bar only for transferable or frame-counted progress', () => {
  assert.equal(isMeasurableUploadProgress({ status: 'UPLOADING', stage: '正在上传文件', progressPercent: 40 }), true)
  assert.equal(isMeasurableUploadProgress({ status: 'PARSING', stage: '正在发布原始文件', processedFrames: 0, totalFrames: 3602 }), false)
  assert.equal(isMeasurableUploadProgress({ status: 'PARSING', stage: '正在写入帧记录', processedFrames: 12, totalFrames: 3602 }), true)
})
