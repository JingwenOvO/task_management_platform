const HANDLE_DB = 'vector-card-review'
const HANDLE_STORE = 'directory-handles'
const HANDLE_KEY = 'data-root'
const REVIEW_FILE = 'review-state.json'

export const REVIEW_STATUS = Object.freeze({
  ACCEPTED: 'ACCEPTED',
  UNACCEPTED: 'UNACCEPTED'
})

export function supportsDirectoryAccess() {
  return typeof window !== 'undefined' &&
    'showDirectoryPicker' in window &&
    'indexedDB' in window
}

export async function chooseDataDirectory() {
  const handle = await window.showDirectoryPicker({mode: 'readwrite'})
  await rememberDirectoryHandle(handle)
  return handle
}

export async function restoreDirectoryHandle() {
  if (!supportsDirectoryAccess()) return null
  try {
    const db = await openHandleDatabase()
    return await new Promise((resolve, reject) => {
      const transaction = db.transaction(HANDLE_STORE, 'readonly')
      const request = transaction.objectStore(HANDLE_STORE).get(HANDLE_KEY)
      request.onsuccess = () => resolve(request.result || null)
      request.onerror = () => reject(request.error)
    })
  } catch {
    return null
  }
}

export async function getDirectoryPermission(handle, request = false) {
  const options = {mode: 'readwrite'}
  if (await handle.queryPermission(options) === 'granted') return 'granted'
  if (!request) return 'prompt'
  return handle.requestPermission(options)
}

export async function scanDataDirectory(rootHandle) {
  const students = []

  for await (const [name, handle] of rootHandle.entries()) {
    if (handle.kind !== 'directory' || name.startsWith('.')) continue

    const datasrcHandle = await handle.getDirectoryHandle('datasrc', {create: true})
    const acceptedHandle = await handle.getDirectoryHandle('accepted', {create: true})
    const unacceptedHandle = await handle.getDirectoryHandle('unaccepted', {create: true})
    const [sourceFiles, acceptedCount, unacceptedCount, storedDecisions] = await Promise.all([
      listSvgFiles(datasrcHandle),
      countSvgFiles(acceptedHandle),
      countSvgFiles(unacceptedHandle),
      readReviewState(handle)
    ])

    const files = sourceFiles.map(file => {
      const stored = storedDecisions.get(file.name)
      const currentDraft = stored?.lastModified === file.lastModified
      return {
        ...file,
        decision: currentDraft ? stored.status : null,
        decisionLastModified: currentDraft ? stored.lastModified : null,
        previewUrl: '',
        dimensions: '-- × --'
      }
    })
    const reviewedCount = acceptedCount + unacceptedCount

    students.push({
      name,
      handle,
      datasrcHandle,
      acceptedHandle,
      unacceptedHandle,
      files,
      pendingCount: files.length,
      acceptedCount,
      unacceptedCount,
      reviewedCount,
      passRate: reviewedCount ? roundRate(acceptedCount / reviewedCount) : null
    })
  }

  return sortStudents(students)
}

export async function loadSvgAsset(student, fileName) {
  const fileHandle = await student.datasrcHandle.getFileHandle(fileName)
  const file = await fileHandle.getFile()
  const source = await file.text()
  const blob = new Blob([source], {type: 'image/svg+xml'})
  return {
    previewUrl: URL.createObjectURL(blob),
    dimensions: readSvgDimensions(source)
  }
}

export async function saveReviewState(student, files) {
  const decisions = files
    .filter(file => file.decision)
    .map(file => ({
      fileName: file.name,
      status: file.decision,
      lastModified: file.decisionLastModified || file.lastModified
    }))

  const stateHandle = await student.handle.getFileHandle(REVIEW_FILE, {create: true})
  const writable = await stateHandle.createWritable()
  await writable.write(JSON.stringify({version: 1, decisions}, null, 2))
  await writable.close()
}

export async function submitReviewedFiles(student) {
  const reviewedFiles = student.files
    .filter(file => file.decision)
    .sort((left, right) => left.name.localeCompare(right.name, 'zh-CN', {numeric: true}))
  const results = []
  const submittedNames = new Set()

  for (const item of reviewedFiles) {
    let targetName = ''
    let targetDirectory = null
    try {
      const sourceHandle = await student.datasrcHandle.getFileHandle(item.name)
      const sourceFile = await sourceHandle.getFile()
      if (sourceFile.lastModified !== item.decisionLastModified) {
        throw new Error('源文件在标注后发生了变化，请重新审核')
      }

      targetDirectory = item.decision === REVIEW_STATUS.ACCEPTED
        ? student.acceptedHandle
        : student.unacceptedHandle
      targetName = await uniqueTargetName(targetDirectory, sourceFile.lastModified)
      const targetHandle = await targetDirectory.getFileHandle(targetName, {create: true})
      const writable = await targetHandle.createWritable()
      await writable.write(sourceFile)
      await writable.close()

      try {
        await student.datasrcHandle.removeEntry(item.name)
      } catch (error) {
        await targetDirectory.removeEntry(targetName).catch(() => {})
        throw error
      }

      submittedNames.add(item.name)
      results.push({sourceName: item.name, targetName, status: item.decision, success: true, reason: ''})
    } catch (error) {
      results.push({
        sourceName: item.name,
        targetName,
        status: item.decision,
        success: false,
        reason: readableError(error)
      })
    }
  }

  const remainingFiles = student.files.filter(file => !submittedNames.has(file.name))
  let stateSaveError = ''
  try {
    await saveReviewState(student, remainingFiles)
  } catch (error) {
    stateSaveError = readableError(error)
  }
  return {results, stateSaveError}
}

export function calculateOverview(students) {
  const overview = students.reduce((result, student) => {
    result.pendingCount += student.pendingCount
    result.acceptedCount += student.acceptedCount
    result.unacceptedCount += student.unacceptedCount
    return result
  }, {
    studentCount: students.length,
    pendingCount: 0,
    acceptedCount: 0,
    unacceptedCount: 0,
    passRate: null
  })
  const reviewedCount = overview.acceptedCount + overview.unacceptedCount
  overview.passRate = reviewedCount ? roundRate(overview.acceptedCount / reviewedCount) : null
  return overview
}

export function sortStudents(students) {
  return [...students].sort((left, right) => {
    const pendingOrder = Number(right.pendingCount > 0) - Number(left.pendingCount > 0)
    return pendingOrder || left.name.localeCompare(right.name, 'zh-CN', {numeric: true})
  })
}

export function formatTimestampSlug(timestamp) {
  const date = new Date(timestamp)
  return [
    date.getFullYear(),
    pad(date.getMonth() + 1),
    pad(date.getDate()),
    pad(date.getHours()),
    pad(date.getMinutes()),
    pad(date.getSeconds()),
    pad(date.getMilliseconds(), 3)
  ].join('-')
}

export function readSvgDimensions(source) {
  try {
    if (typeof DOMParser !== 'undefined') {
      const documentNode = new DOMParser().parseFromString(source, 'image/svg+xml')
      const svg = documentNode.documentElement
      if (svg.nodeName.toLowerCase() !== 'svg') return '-- × --'
      return dimensionsFromAttributes(
        svg.getAttribute('width'),
        svg.getAttribute('height'),
        svg.getAttribute('viewBox')
      )
    }

    const openingTag = source.match(/<svg\b[^>]*>/i)?.[0]
    if (!openingTag) return '-- × --'
    return dimensionsFromAttributes(
      readAttribute(openingTag, 'width'),
      readAttribute(openingTag, 'height'),
      readAttribute(openingTag, 'viewBox')
    )
  } catch {
    return '-- × --'
  }
}

// A future server-backed adapter can replace this module while keeping the
// component-facing operations: scan, preview, save review state and submit.

async function rememberDirectoryHandle(handle) {
  const db = await openHandleDatabase()
  await new Promise((resolve, reject) => {
    const transaction = db.transaction(HANDLE_STORE, 'readwrite')
    transaction.objectStore(HANDLE_STORE).put(handle, HANDLE_KEY)
    transaction.oncomplete = () => resolve()
    transaction.onerror = () => reject(transaction.error)
  })
}

function openHandleDatabase() {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(HANDLE_DB, 1)
    request.onupgradeneeded = () => {
      if (!request.result.objectStoreNames.contains(HANDLE_STORE)) {
        request.result.createObjectStore(HANDLE_STORE)
      }
    }
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  })
}

async function listSvgFiles(directoryHandle) {
  const files = []
  for await (const [name, handle] of directoryHandle.entries()) {
    if (handle.kind !== 'file' || !isSvg(name)) continue
    try {
      const file = await handle.getFile()
      files.push({name, lastModified: file.lastModified})
    } catch {
      // The file may have been removed while scanning the directory.
    }
  }
  return files.sort((left, right) => left.name.localeCompare(right.name, 'zh-CN', {numeric: true}))
}

async function countSvgFiles(directoryHandle) {
  let count = 0
  for await (const [name, handle] of directoryHandle.entries()) {
    if (handle.kind === 'file' && isSvg(name)) count += 1
  }
  return count
}

async function readReviewState(studentHandle) {
  const decisions = new Map()
  try {
    const stateHandle = await studentHandle.getFileHandle(REVIEW_FILE)
    const stateFile = await stateHandle.getFile()
    const state = JSON.parse(await stateFile.text())
    if (!Array.isArray(state.decisions)) return decisions

    for (const item of state.decisions) {
      if (!item || typeof item.fileName !== 'string') continue
      if (![REVIEW_STATUS.ACCEPTED, REVIEW_STATUS.UNACCEPTED].includes(item.status)) continue
      decisions.set(item.fileName, item)
    }
  } catch (error) {
    if (error?.name !== 'NotFoundError' && !(error instanceof SyntaxError)) throw error
  }
  return decisions
}

async function uniqueTargetName(directoryHandle, lastModified) {
  const base = formatTimestampSlug(lastModified)
  let suffix = 1
  let candidate = `${base}.svg`
  while (await fileExists(directoryHandle, candidate)) {
    suffix += 1
    candidate = `${base}-${suffix}.svg`
  }
  return candidate
}

async function fileExists(directoryHandle, name) {
  try {
    await directoryHandle.getFileHandle(name)
    return true
  } catch (error) {
    if (error?.name === 'NotFoundError') return false
    throw error
  }
}

function dimensionsFromAttributes(widthValue, heightValue, viewBoxValue) {
  let width = parseDimension(widthValue)
  let height = parseDimension(heightValue)
  const viewBox = (viewBoxValue || '').trim().split(/[\s,]+/).map(Number)
  if ((!width || !height) && viewBox.length === 4 && viewBox.every(Number.isFinite)) {
    width ||= Math.abs(viewBox[2])
    height ||= Math.abs(viewBox[3])
  }
  if (!width || !height) return '-- × --'
  return `${formatDimension(width)} × ${formatDimension(height)}`
}

function readAttribute(tag, name) {
  const match = tag.match(new RegExp(`\\s${name}\\s*=\\s*(["'])(.*?)\\1`, 'i'))
  return match?.[2] || null
}

function parseDimension(value) {
  if (!value || value.trim().endsWith('%')) return null
  const matched = value.trim().match(/^([0-9]*\.?[0-9]+)/)
  const result = matched ? Number(matched[1]) : NaN
  return Number.isFinite(result) && result > 0 ? result : null
}

function formatDimension(value) {
  return Number.isInteger(value) ? String(value) : value.toFixed(2).replace(/\.00$/, '')
}

function roundRate(value) {
  return Math.round(value * 1000) / 10
}

function isSvg(name) {
  return name.toLowerCase().endsWith('.svg')
}

function pad(value, length = 2) {
  return String(value).padStart(length, '0')
}

function readableError(error) {
  if (error?.name === 'NotAllowedError') return '没有目录写入权限'
  if (error?.name === 'NotFoundError') return '源文件不存在'
  return error?.message || '文件处理失败'
}
