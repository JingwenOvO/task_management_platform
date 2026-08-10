<template>
  <section class="card-review">
    <section v-if="accessState !== 'ready'" class="card-review-access panel">
      <span class="access-mark" :class="accessState">{{ accessState === 'unsupported' ? '!' : 'SVG' }}</span>
      <h3>{{ accessContent.title }}</h3>
      <p>{{ accessContent.description }}</p>
      <button
        v-if="accessContent.action"
        class="primary access-button"
        :disabled="accessState === 'authorizing'"
        @click="authorizeDirectory"
      >
        {{ accessState === 'authorizing' ? '正在授权…' : accessContent.action }}
      </button>
    </section>

    <template v-else>
      <section class="card-review-summary panel">
        <div class="summary-heading">
          <div>
            <p class="section-kicker">LOCAL DATA SOURCE</p>
            <h3>{{ directoryName }}</h3>
            <span class="directory-state"><i></i>本地目录已连接</span>
          </div>
          <div class="summary-actions">
            <button :disabled="scanning" @click="refreshDirectory">
              {{ scanning ? '正在扫描…' : '刷新目录' }}
            </button>
            <button @click="changeDirectory">更换目录</button>
          </div>
        </div>
        <div class="review-metrics">
          <div v-for="metric in overviewMetrics" :key="metric.label" :class="metric.tone">
            <strong>{{ metric.value }}</strong>
            <span>{{ metric.label }}</span>
          </div>
        </div>
      </section>

      <section class="card-review-workspace">
        <section class="review-column student-column">
          <div class="column-heading">
            <div><p class="section-kicker">REVIEWERS</p><h3>同学列表</h3></div>
            <span>{{ students.length }}</span>
          </div>
          <div v-if="students.length" class="student-list">
            <button
              v-for="student in students"
              :key="student.name"
              class="student-item"
              :class="{selected: student.name === selectedStudentName, pending: student.pendingCount > 0}"
              @click="selectStudent(student.name)"
            >
              <i></i>
              <span class="student-copy">
                <strong>{{ student.name }}</strong>
                <small>{{ student.pendingCount ? `待处理 ${student.pendingCount}` : '暂无待处理' }}</small>
              </span>
              <span class="student-rate"><b>{{ formatRate(student.passRate) }}</b><small>通过率</small></span>
            </button>
          </div>
          <div v-else class="column-empty">目录中暂无同学数据</div>
        </section>

        <section class="review-column file-column">
          <div class="column-heading">
            <div><p class="section-kicker">SOURCE FILES</p><h3>{{ selectedStudent?.name || '文件列表' }}</h3></div>
            <span v-if="selectedStudent"><b>{{ markedCount }}</b>/{{ selectedStudent.files.length }}</span>
          </div>
          <div v-if="filesLoading" class="column-empty">正在读取 SVG…</div>
          <div v-else-if="selectedStudent?.files.length" class="file-list">
            <button
              v-for="fileItem in selectedStudent.files"
              :key="fileItem.name"
              class="file-item"
              :class="[decisionClass(fileItem.decision), {selected: fileItem.name === selectedFileName}]"
              @click="selectedFileName = fileItem.name"
            >
              <span class="file-thumb">
                <img v-if="fileItem.previewUrl" :src="fileItem.previewUrl" alt="" />
                <b v-else>SVG</b>
              </span>
              <span class="file-copy">
                <strong :title="fileItem.name">{{ fileItem.name }}</strong>
                <small>{{ decisionLabel(fileItem.decision) }}</small>
              </span>
              <span class="file-status">{{ decisionSymbol(fileItem.decision) }}</span>
            </button>
          </div>
          <div v-else class="column-empty">
            {{ selectedStudent ? 'datasrc 中暂无 SVG' : '请选择一名同学' }}
          </div>
        </section>

        <section class="review-column preview-column">
          <template v-if="selectedFile">
            <div class="preview-heading">
              <div><p class="section-kicker">VECTOR PREVIEW</p><h3 :title="selectedFile.name">{{ selectedFile.name }}</h3></div>
              <span>{{ selectedFile.dimensions }}</span>
            </div>
            <div class="preview-stage">
              <img v-if="selectedFile.previewUrl" :src="selectedFile.previewUrl" :alt="selectedFile.name" />
              <div v-else class="preview-unavailable"><b>!</b><span>SVG 预览读取失败</span></div>
            </div>
            <div class="preview-status" :class="decisionClass(selectedFile.decision)">
              <i></i>
              <span>{{ decisionLabel(selectedFile.decision) }}</span>
              <em>{{ selectedFileIndex + 1 }} / {{ selectedStudent.files.length }}</em>
            </div>
            <div class="review-actions">
              <button title="上一张" :disabled="selectedFileIndex <= 0" @click="goPrevious">←</button>
              <button title="取消标注" :disabled="!selectedFile.decision || savingDecision" @click="clearDecision">取消标注</button>
              <button
                class="reject-button"
                :class="{active: selectedFile.decision === REVIEW_STATUS.UNACCEPTED}"
                :disabled="savingDecision"
                @click="setDecision(REVIEW_STATUS.UNACCEPTED)"
              >不通过</button>
              <button
                class="accept-button"
                :class="{active: selectedFile.decision === REVIEW_STATUS.ACCEPTED}"
                :disabled="savingDecision"
                @click="setDecision(REVIEW_STATUS.ACCEPTED)"
              >通过</button>
              <button title="下一张" :disabled="selectedFileIndex >= selectedStudent.files.length - 1" @click="goNext">→</button>
              <button class="primary submit-button" :disabled="markedCount === 0 || submitting" @click="submitCurrentStudent">
                {{ submitting ? '提交中…' : '提交' }}
              </button>
            </div>
          </template>
          <div v-else class="preview-empty">
            <span>SVG</span>
            <h3>等待选择矢量图</h3>
            <p>从文件列表选择一个待审核文件</p>
          </div>
        </section>
      </section>
    </template>
  </section>
</template>

<script setup>
import {computed, onBeforeUnmount, onMounted, ref, shallowRef, triggerRef} from 'vue'
import {
  REVIEW_STATUS,
  calculateOverview,
  chooseDataDirectory,
  getDirectoryPermission,
  loadSvgAsset,
  restoreDirectoryHandle,
  saveReviewState,
  scanDataDirectory,
  submitReviewedFiles,
  supportsDirectoryAccess
} from './cardReviewData.js'

const emit = defineEmits(['notice'])
const accessState = ref('loading')
const accessError = ref('')
const directoryName = ref('')
const rootHandle = shallowRef(null)
const students = shallowRef([])
const selectedStudentName = ref('')
const selectedFileName = ref('')
const filesLoading = ref(false)
const scanning = ref(false)
const savingDecision = ref(false)
const submitting = ref(false)
let assetLoadToken = 0

const selectedStudent = computed(() => students.value.find(student => student.name === selectedStudentName.value) || null)
const selectedFile = computed(() => selectedStudent.value?.files.find(item => item.name === selectedFileName.value) || null)
const selectedFileIndex = computed(() => selectedStudent.value?.files.findIndex(item => item.name === selectedFileName.value) ?? -1)
const markedCount = computed(() => selectedStudent.value?.files.filter(item => item.decision).length || 0)
const overview = computed(() => calculateOverview(students.value))
const overviewMetrics = computed(() => [
  {label: '同学总数', value: overview.value.studentCount, tone: 'blue'},
  {label: '待处理', value: overview.value.pendingCount, tone: 'yellow'},
  {label: '累计通过', value: overview.value.acceptedCount, tone: 'green'},
  {label: '累计未通过', value: overview.value.unacceptedCount, tone: 'red'},
  {label: '总体通过率', value: formatRate(overview.value.passRate), tone: 'blue'}
])

const accessContent = computed(() => {
  if (accessState.value === 'unsupported') return {
    title: '当前浏览器不支持本地目录访问',
    description: '请使用最新版 Chrome 或 Edge 打开本平台。',
    action: ''
  }
  if (accessState.value === 'loading' || accessState.value === 'scanning') return {
    title: '正在读取本地数据',
    description: '正在扫描同学目录和 SVG 审核结果。',
    action: ''
  }
  if (accessState.value === 'error') return {
    title: '目录读取失败',
    description: accessError.value || '请重新授权或选择其他数据目录。',
    action: '重新选择目录'
  }
  return {
    title: rootHandle.value ? '需要重新授权数据目录' : '选择抽卡数据目录',
    description: rootHandle.value
      ? '浏览器需要再次确认对此目录的读写权限。'
      : '授权后将直接读取本地同学目录，不会上传任何文件。',
    action: rootHandle.value ? '重新授权' : '选择数据目录'
  }
})

onMounted(initializeDirectory)
onBeforeUnmount(() => {
  assetLoadToken += 1
  revokePreviewUrls()
})

async function initializeDirectory() {
  if (!supportsDirectoryAccess()) {
    accessState.value = 'unsupported'
    return
  }
  const restored = await restoreDirectoryHandle()
  if (!restored) {
    accessState.value = 'needsAuthorization'
    return
  }
  rootHandle.value = restored
  directoryName.value = restored.name
  try {
    const permission = await getDirectoryPermission(restored)
    if (permission === 'granted') await scanDirectory()
    else accessState.value = 'needsAuthorization'
  } catch (error) {
    showAccessError(error)
  }
}

async function authorizeDirectory() {
  const chooseNewDirectory = accessState.value === 'error'
  accessState.value = 'authorizing'
  accessError.value = ''
  try {
    let handle = chooseNewDirectory ? null : rootHandle.value
    if (handle) {
      const permission = await getDirectoryPermission(handle, true)
      if (permission !== 'granted') {
        accessState.value = 'needsAuthorization'
        return
      }
    } else {
      handle = await chooseDataDirectory()
      rootHandle.value = handle
      directoryName.value = handle.name
    }
    await scanDirectory()
  } catch (error) {
    if (error?.name === 'AbortError') accessState.value = 'needsAuthorization'
    else showAccessError(error)
  }
}

async function changeDirectory() {
  try {
    const handle = await chooseDataDirectory()
    rootHandle.value = handle
    directoryName.value = handle.name
    await scanDirectory()
  } catch (error) {
    if (error?.name !== 'AbortError') showAccessError(error)
  }
}

async function refreshDirectory() {
  scanning.value = true
  try {
    await scanDirectory(selectedStudentName.value)
  } finally {
    scanning.value = false
  }
}

async function scanDirectory(preferredStudent = '') {
  accessState.value = 'scanning'
  accessError.value = ''
  revokePreviewUrls()
  try {
    const result = await scanDataDirectory(rootHandle.value)
    students.value = result
    directoryName.value = rootHandle.value.name
    accessState.value = 'ready'
    const preferred = result.find(student => student.name === preferredStudent)
    const target = preferred || result.find(student => student.pendingCount > 0) || result[0]
    if (target) await selectStudent(target.name)
    else {
      selectedStudentName.value = ''
      selectedFileName.value = ''
    }
  } catch (error) {
    showAccessError(error)
  }
}

async function selectStudent(name) {
  if (selectedStudentName.value === name && selectedStudent.value?.files.some(item => item.previewUrl)) return
  selectedStudentName.value = name
  const student = selectedStudent.value
  selectedFileName.value = student?.files.find(item => !item.decision)?.name || student?.files[0]?.name || ''
  await loadStudentAssets(student)
}

async function loadStudentAssets(student) {
  const token = ++assetLoadToken
  revokePreviewUrls()
  if (!student?.files.length) {
    filesLoading.value = false
    return
  }
  filesLoading.value = true
  const assets = await Promise.all(student.files.map(async item => {
    try {
      return {item, ...(await loadSvgAsset(student, item.name))}
    } catch {
      return {item, previewUrl: '', dimensions: '-- × --'}
    }
  }))
  if (token !== assetLoadToken) {
    assets.forEach(asset => asset.previewUrl && URL.revokeObjectURL(asset.previewUrl))
    return
  }
  assets.forEach(({item, previewUrl, dimensions}) => {
    item.previewUrl = previewUrl
    item.dimensions = dimensions
  })
  filesLoading.value = false
  triggerRef(students)
}

async function setDecision(status) {
  if (!selectedFile.value || savingDecision.value) return
  const item = selectedFile.value
  const previous = {decision: item.decision, decisionLastModified: item.decisionLastModified}
  item.decision = status
  item.decisionLastModified = item.lastModified
  triggerRef(students)
  savingDecision.value = true
  try {
    await saveReviewState(selectedStudent.value, selectedStudent.value.files)
    selectNextUnmarked()
  } catch (error) {
    Object.assign(item, previous)
    triggerRef(students)
    emit('notice', `审核状态保存失败：${error.message || '无法写入目录'}`)
  } finally {
    savingDecision.value = false
  }
}

async function clearDecision() {
  if (!selectedFile.value?.decision || savingDecision.value) return
  const item = selectedFile.value
  const previous = {decision: item.decision, decisionLastModified: item.decisionLastModified}
  item.decision = null
  item.decisionLastModified = null
  triggerRef(students)
  savingDecision.value = true
  try {
    await saveReviewState(selectedStudent.value, selectedStudent.value.files)
  } catch (error) {
    Object.assign(item, previous)
    triggerRef(students)
    emit('notice', `取消标注失败：${error.message || '无法写入目录'}`)
  } finally {
    savingDecision.value = false
  }
}

function selectNextUnmarked() {
  const files = selectedStudent.value?.files || []
  for (let offset = 1; offset <= files.length; offset += 1) {
    const candidate = files[(selectedFileIndex.value + offset) % files.length]
    if (!candidate.decision) {
      selectedFileName.value = candidate.name
      return
    }
  }
}

function goPrevious() {
  if (selectedFileIndex.value > 0) selectedFileName.value = selectedStudent.value.files[selectedFileIndex.value - 1].name
}

function goNext() {
  if (selectedFileIndex.value < selectedStudent.value.files.length - 1) {
    selectedFileName.value = selectedStudent.value.files[selectedFileIndex.value + 1].name
  }
}

async function submitCurrentStudent() {
  const student = selectedStudent.value
  if (!student || markedCount.value === 0) return
  const accepted = student.files.filter(item => item.decision === REVIEW_STATUS.ACCEPTED).length
  const unaccepted = student.files.filter(item => item.decision === REVIEW_STATUS.UNACCEPTED).length
  const unmarked = student.files.length - accepted - unaccepted
  const confirmed = window.confirm(
    `提交 ${student.name} 的审核结果？\n通过 ${accepted} 张，不通过 ${unaccepted} 张，未标注 ${unmarked} 张。\n未标注文件将保留在 datasrc。`
  )
  if (!confirmed) return

  submitting.value = true
  try {
    const currentStudentName = student.name
    const {results, stateSaveError} = await submitReviewedFiles(student)
    const succeeded = results.filter(result => result.success).length
    const failed = results.filter(result => !result.success)
    await rescanAfterSubmit(currentStudentName)
    if (failed.length) emit('notice', `已提交 ${succeeded} 张，${failed.length} 张失败：${failed[0].reason}`)
    else if (stateSaveError) emit('notice', `文件已提交，审核草稿刷新失败：${stateSaveError}`)
    else emit('notice', `已提交 ${succeeded} 张 SVG`)
  } catch (error) {
    emit('notice', `提交失败：${error.message || '无法处理本地文件'}`)
  } finally {
    submitting.value = false
  }
}

async function rescanAfterSubmit(currentStudentName) {
  revokePreviewUrls()
  const result = await scanDataDirectory(rootHandle.value)
  students.value = result
  const current = result.find(student => student.name === currentStudentName)
  const target = current?.pendingCount
    ? current
    : result.find(student => student.pendingCount > 0) || current || result[0]
  if (target) await selectStudent(target.name)
}

function revokePreviewUrls() {
  students.value.forEach(student => student.files.forEach(item => {
    if (item.previewUrl) URL.revokeObjectURL(item.previewUrl)
    item.previewUrl = ''
  }))
}

function showAccessError(error) {
  accessError.value = error?.name === 'NotAllowedError'
    ? '没有获得该目录的读写权限。'
    : error?.message || '无法读取所选目录。'
  accessState.value = 'error'
}

function decisionClass(status) {
  if (status === REVIEW_STATUS.ACCEPTED) return 'accepted'
  if (status === REVIEW_STATUS.UNACCEPTED) return 'unaccepted'
  return 'unmarked'
}

function decisionLabel(status) {
  if (status === REVIEW_STATUS.ACCEPTED) return '审核通过'
  if (status === REVIEW_STATUS.UNACCEPTED) return '审核不通过'
  return '待标注'
}

function decisionSymbol(status) {
  if (status === REVIEW_STATUS.ACCEPTED) return '✓'
  if (status === REVIEW_STATUS.UNACCEPTED) return '×'
  return ''
}

function formatRate(rate) {
  return rate === null || rate === undefined ? '--' : `${rate}%`
}
</script>

<style scoped>
.card-review { min-width: 1000px; }
.card-review .panel { padding: 22px; }
.card-review-access { min-height: calc(100vh - 160px); display: flex; flex-direction: column; align-items: center; justify-content: center; text-align: center; }
.access-mark { display: grid; place-items: center; width: 68px; height: 68px; border-radius: 12px; background: #eff6ff; border: 1px solid #bfdbfe; color: #2563eb; font: 700 16px 'DM Mono'; }
.access-mark.unsupported, .access-mark.error { color: #b54708; background: #fffaeb; border-color: #fedf89; font-size: 28px; }
.card-review-access h3 { margin-top: 20px; font-size: 19px; }
.card-review-access p { max-width: 490px; margin: 9px 0 0; color: #667085; font-size: 14px; line-height: 1.7; }
.access-button { margin-top: 22px; min-width: 140px; }

.card-review-summary { margin-bottom: 16px; }
.summary-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 20px; }
.summary-heading h3 { margin-top: 4px; font-size: 18px; }
.section-kicker { margin: 0; color: #2563eb; font: 11px 'DM Mono'; letter-spacing: 1px; }
.directory-state { display: inline-flex; align-items: center; gap: 6px; margin-top: 8px; color: #27815b; font-size: 12px; }
.directory-state i { width: 7px; height: 7px; border-radius: 50%; background: #32a66f; box-shadow: 0 0 0 3px #d1fadf; }
.summary-actions { display: flex; gap: 8px; }
.review-metrics { display: grid; grid-template-columns: repeat(5, minmax(110px, 1fr)); gap: 10px; margin-top: 20px; }
.review-metrics div { padding: 14px 16px; border-radius: 10px; background: #f8fafc; border: 1px solid #eaecf0; }
.review-metrics strong { display: block; font: 700 24px 'DM Mono'; color: #2563eb; }
.review-metrics span { display: block; margin-top: 4px; color: #667085; font-size: 12px; }
.review-metrics .yellow strong { color: #b7791f; }
.review-metrics .green strong { color: #27815b; }
.review-metrics .red strong { color: #c4322b; }

.card-review-workspace { display: grid; grid-template-columns: 230px 300px minmax(470px, 1fr); gap: 14px; min-height: 610px; height: calc(100vh - 330px); }
.review-column { min-width: 0; min-height: 0; display: flex; flex-direction: column; overflow: hidden; background: #fff; border: 1px solid #e6eaf0; border-radius: 13px; box-shadow: 0 2px 6px #10182808; }
.column-heading, .preview-heading { min-height: 67px; padding: 14px 16px; display: flex; align-items: center; justify-content: space-between; gap: 12px; border-bottom: 1px solid #eaecf0; }
.column-heading h3, .preview-heading h3 { max-width: 100%; margin-top: 5px; overflow: hidden; font-size: 15px; text-overflow: ellipsis; white-space: nowrap; }
.column-heading > span, .preview-heading > span { flex: 0 0 auto; padding: 5px 8px; border-radius: 6px; background: #eff6ff; color: #2563eb; font: 12px 'DM Mono'; }
.column-heading > span b { color: #27815b; }
.student-list, .file-list { min-height: 0; flex: 1; padding: 8px; overflow-y: auto; }
.student-item, .file-item { width: 100%; margin: 0; border: 1px solid transparent; background: transparent; text-align: left; }
.student-item + .student-item, .file-item + .file-item { margin-top: 4px; }
.student-item { min-height: 64px; padding: 9px 8px; display: grid; grid-template-columns: 4px minmax(0, 1fr) auto; align-items: center; gap: 9px; }
.student-item:hover, .file-item:hover { filter: none; border-color: #dbe6f7; background: #f8fbff; }
.student-item.selected, .file-item.selected { border-color: #93b4ef; background: #eff6ff; }
.student-item > i { width: 4px; height: 32px; border-radius: 3px; background: #d0d5dd; }
.student-item.pending > i { background: #e6a817; }
.student-item.pending .student-copy strong, .student-item.pending .student-copy small { color: #946200; }
.student-copy, .student-rate, .file-copy { min-width: 0; display: flex; flex-direction: column; }
.student-copy strong, .file-copy strong { overflow: hidden; color: #344054; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.student-copy small, .student-rate small, .file-copy small { margin-top: 4px; color: #98a2b3; font-size: 10px; }
.student-rate { align-items: flex-end; }
.student-rate b { color: #344054; font: 700 12px 'DM Mono'; }
.column-empty { min-height: 0; flex: 1; display: grid; place-items: center; padding: 20px; color: #98a2b3; font-size: 13px; text-align: center; }

.file-item { height: 56px; padding: 5px; display: grid; grid-template-columns: 44px minmax(0, 1fr) 22px; align-items: center; gap: 9px; }
.file-item.accepted { border-left-color: #32a66f; }
.file-item.unaccepted { border-left-color: #e05852; }
.file-thumb { width: 44px; height: 44px; display: grid; place-items: center; overflow: hidden; border: 1px solid #e4e7ec; border-radius: 6px; background-color: #f8fafc; background-image: linear-gradient(45deg, #edf0f5 25%, transparent 25%), linear-gradient(-45deg, #edf0f5 25%, transparent 25%); background-size: 8px 8px; color: #98a2b3; font: 10px 'DM Mono'; }
.file-thumb img { width: 100%; height: 100%; object-fit: contain; }
.file-item.accepted .file-copy small, .file-item.accepted .file-status { color: #27815b; }
.file-item.unaccepted .file-copy small, .file-item.unaccepted .file-status { color: #c4322b; }
.file-status { color: #98a2b3; font-size: 18px; font-weight: 700; text-align: center; }

.preview-heading { flex: 0 0 67px; }
.preview-heading > div { min-width: 0; }
.preview-stage { min-height: 0; flex: 1; margin: 14px 16px 0; padding: 20px; display: flex; align-items: center; justify-content: center; overflow: hidden; border: 1px solid #e4e7ec; border-radius: 9px; background-color: #f8fafc; background-image: linear-gradient(45deg, #edf0f5 25%, transparent 25%), linear-gradient(-45deg, #edf0f5 25%, transparent 25%); background-position: 0 0, 0 4px; background-size: 8px 8px; }
.preview-stage img { display: block; max-width: 100%; max-height: 100%; object-fit: contain; }
.preview-unavailable { display: flex; flex-direction: column; align-items: center; gap: 9px; color: #98a2b3; font-size: 13px; }
.preview-unavailable b { display: grid; place-items: center; width: 42px; height: 42px; border-radius: 50%; background: #fff1f0; color: #c4322b; font-size: 20px; }
.preview-status { height: 36px; margin: 0 16px; display: flex; align-items: center; gap: 7px; color: #667085; font-size: 12px; }
.preview-status i { width: 7px; height: 7px; border-radius: 50%; background: #98a2b3; }
.preview-status em { margin-left: auto; color: #667085; font: normal 11px 'DM Mono'; }
.preview-status.accepted { color: #27815b; }
.preview-status.accepted i { background: #32a66f; }
.preview-status.unaccepted { color: #c4322b; }
.preview-status.unaccepted i { background: #e05852; }
.review-actions { min-height: 66px; padding: 10px 16px 12px; display: flex; align-items: center; justify-content: center; gap: 8px; border-top: 1px solid #eaecf0; }
.review-actions button { min-height: 38px; white-space: nowrap; }
.review-actions button[title] { width: 38px; padding-left: 0; padding-right: 0; font-size: 18px; }
.reject-button { color: #c4322b; background: #fff1f0; }
.reject-button.active, .reject-button:hover:not(:disabled) { filter: none; color: #fff; background: #c4322b; }
.accept-button { color: #16794c; background: #eafaf0; }
.accept-button.active, .accept-button:hover:not(:disabled) { filter: none; color: #fff; background: #27815b; }
.submit-button { margin-left: 4px; }
.preview-empty { flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; text-align: center; }
.preview-empty > span { display: grid; place-items: center; width: 64px; height: 64px; border-radius: 12px; background: #eff6ff; border: 1px solid #bfdbfe; color: #2563eb; font: 700 16px 'DM Mono'; }
.preview-empty h3 { margin-top: 18px; color: #475467; }
.preview-empty p { margin: 7px 0 0; color: #98a2b3; font-size: 13px; }

@media (max-width: 1350px) {
  .card-review-workspace { grid-template-columns: 210px 270px minmax(470px, 1fr); }
  .review-actions { gap: 5px; }
  .review-actions button { padding-left: 9px; padding-right: 9px; }
}
</style>
