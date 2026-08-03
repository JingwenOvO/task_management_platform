export const isTerminalUploadStatus = status => status === 'READY' || status === 'FAILED'

export const isMeasurableUploadProgress = value =>
  value?.status === 'UPLOADING' || value?.status === 'READY' || value?.processedFrames > 0

export const progressLabel = value =>
  `${value.stage}：${value.processedFrames} / ${value.totalFrames} 帧（${value.progressPercent}%）`
