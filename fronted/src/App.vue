<script setup>
import {computed, onBeforeUnmount, onMounted, ref} from 'vue'
import * as api from './api'
import {filterAnnotators} from './personnel'
import {filterQualifiedAnnotators, groupActionText, groupStatusText} from './taskAssignment'
import {isMeasurableUploadProgress, isTerminalUploadStatus} from './uploadProgress'
import {canDownload, canSubmit, myTaskTabs, taskStatusText} from './taskWorkflow'
import {canViewRejectionReason} from './rejectionReason'
import {formatPackageProgress} from './packageProgress'
import CardReviewView from './CardReviewView.vue'

const token = ref(localStorage.getItem('pc_token'))
const current = ref(null)
const view = ref('home')
const notice = ref('')
const loading = ref(false)
const authMode = ref('login')
const form = ref({username: '', password: ''})
const registerForm = ref({displayName: '', username: '', password: ''})
const users = ref([])
const packages = ref([])
const tasks = ref([])
const groupTasks = ref([])
const my = ref([])
const reviews = ref([])
const overview = ref(null)
const file = ref(null)
const uploadProgress = ref(null)
const selectedDataset = ref(null)
const selectedUser = ref(null)
const assigningGroup = ref(null)
const assignmentSearch = ref('')
const selectedAssigneeId = ref(null)
const resultFiles = ref({})
const submissionProgress = ref({})
const rejectingReview = ref(null)
const rejectComment = ref('')
const rejectSubmitting = ref(false)
const rejectionReasonTask = ref(null)
const peoplePager = ref({page:1,pageSize:10,total:0,totalPages:0})
const packagePager = ref({page:1,pageSize:10,total:0,totalPages:0})
const groupPager = ref({page:1,pageSize:10,total:0,totalPages:0})
const myPager = ref({page:1,pageSize:10,total:0,totalPages:0})
const myTaskTab = ref('TODO')
const myTaskCounts = ref({TODO: 0, PENDING_REVIEW: 0, UNDER_REVIEW: 0, COMPLETED: 0})
const reviewPager = ref({page:1,pageSize:10,total:0,totalPages:0})
const peopleTab = ref('PENDING')
const peopleSearch = ref('')
let uploadPollTimer = null

const admin = computed(() => current.value?.role === 'ADMIN')
const viewMeta = computed(() => ({
  home: {eyebrow: 'POINT CLOUD ANNOTATION', title: '项目概览'},
  people: {eyebrow: 'POINT CLOUD ANNOTATION', title: '人员信息'},
  datasets: {eyebrow: 'POINT CLOUD ANNOTATION', title: '点云姿态标注'},
  my: {eyebrow: 'POINT CLOUD ANNOTATION', title: '我的任务'},
  reviews: {eyebrow: 'POINT CLOUD ANNOTATION', title: '任务审核'},
  vectorReview: {eyebrow: 'VECTOR CARD REVIEW', title: '矢量图抽卡审核'}
})[view.value] || {eyebrow: 'WORKFLOW PLATFORM', title: '任务平台'})
const annotators = computed(() => filterAnnotators(users.value, peopleTab.value, peopleSearch.value))
const qualifiedAssignmentUsers = computed(() => filterQualifiedAnnotators(users.value, assignmentSearch.value))
const peopleTabTitle = computed(() => peopleTab.value === 'QUALIFIED' ? '培训完成人员' : '待培训人员')
const uploadProgressHasBar = computed(() => isMeasurableUploadProgress(uploadProgress.value))
const uploadProgressText = computed(() => {
  const value = uploadProgress.value
  if (!value) return ''
  if (value.stage === '正在上传文件') return value.stage
  if (value.totalFrames && value.processedFrames > 0) return `${value.stage}：${value.processedFrames} / ${value.totalFrames} 帧`
  if (value.status === 'READY') return value.stage
  return `${value.stage}，处理中…`
})

const say = text => {
  notice.value = text
  setTimeout(() => { notice.value = '' }, 4000)
}

async function errorMessage(error, fallback) {
  const data = error.response?.data
  if (data instanceof Blob) {
    try {
      const payload = JSON.parse(await data.text())
      return payload.message || fallback
    } catch (_) {
      return fallback
    }
  }
  return data?.message || error.message || fallback
}

async function signIn() {
  try {
    loading.value = true
    const result = await api.login(form.value.username, form.value.password)
    localStorage.setItem('pc_token', result.token)
    token.value = result.token
    current.value = result.user
    view.value = 'home'
    say('登录成功')
  } catch (error) {
    say(error.response?.data?.message || '登录失败')
  } finally {
    loading.value = false
  }
}

async function signUp() {
  const value = registerForm.value
  if (!value.displayName || !value.username || !value.password) {
    return say('请完整填写姓名、用户名和密码')
  }
  try {
    loading.value = true
    await api.register(value)
    form.value = {username: value.username, password: value.password}
    registerForm.value = {displayName: '', username: '', password: ''}
    authMode.value = 'login'
    say('注册成功，请使用填写的账号登录')
  } catch (error) {
    say(error.response?.data?.message || '注册失败')
  } finally {
    loading.value = false
  }
}

function signOut() {
  stopUploadPolling()
  localStorage.removeItem('pc_token')
  token.value = null
  current.value = null
  authMode.value = 'login'
}

async function loadUsers() {
  const result = await api.users({page: peoplePager.value.page, pageSize: peoplePager.value.pageSize})
  users.value = result.records; Object.assign(peoplePager.value,result)
  selectedUser.value = users.value.find(user => user.role === 'ANNOTATOR' && user.qualificationStatus === 'QUALIFIED')?.id || null
}

async function loadPackages() {
  const result = await api.dataPackages({page: packagePager.value.page, pageSize: packagePager.value.pageSize})
  packages.value = result.records; Object.assign(packagePager.value,result)
}

async function deleteDataPackage(item) {
  if (!window.confirm(`确定彻底删除数据包“${item.packageName}”吗？相关数据组、帧、任务、提交、审核和分配记录将无法恢复。`)) return
  try {
    await api.deleteDataPackage(item.id)
    if (selectedDataset.value?.id === item.id) {
      selectedDataset.value = null
      groupTasks.value = []
    }
    await loadPackages()
    say(`已删除数据包：${item.packageName}`)
  } catch (error) {
    say(error.response?.data?.message || '删除数据包失败')
  }
}

async function openView(next) {
  view.value = next
  try {
    if (next === 'people') await loadUsers()
    if (next === 'datasets') await loadPackages()
    if (next === 'my') await refreshMine()
    if (next === 'reviews') { const result=await api.pendingReviews({page:reviewPager.value.page,pageSize:reviewPager.value.pageSize}); reviews.value=result.records; Object.assign(reviewPager.value,result) }
    if (next === 'home' && admin.value) overview.value = await api.overview()
  } catch (error) {
    say(error.response?.data?.message || '加载失败')
  }
}

async function changeQualification(user, status) {
  try {
    await api.qualify(user.id, status)
    await loadUsers()
    say(status === 'QUALIFIED' ? '已通过培训' : '已转为待培训')
  } catch (error) {
    say(error.response?.data?.message || '培训状态更新失败')
  }
}

async function upload() {
  if (!file.value) return say('请选择 ZIP 数据包')
  loading.value = true
  uploadProgress.value = {status: 'UPLOADING', stage: '正在上传文件', processedFrames: 0, totalFrames: 0, progressPercent: 0}
  try {
    const item = await api.uploadDataPackage(file.value, event => {
      if (!event.total) return
      uploadProgress.value = {status: 'UPLOADING', stage: '正在上传文件', processedFrames: 0, totalFrames: 0,
        progressPercent: Math.min(100, Math.round(event.loaded * 100 / event.total))}
    })
    uploadProgress.value = {status: item.status, stage: '文件已上传，等待服务器解析', processedFrames: 0, totalFrames: 0, progressPercent: 0}
    startUploadPolling(item)
  } catch (error) {
    say(error.response?.data?.message || '上传失败')
    loading.value = false
  }
}

function stopUploadPolling() {
  if (uploadPollTimer) window.clearInterval(uploadPollTimer)
  uploadPollTimer = null
}

async function refreshUploadProgress(item) {
  try {
    const result = await api.dataPackageUploadProgress(item.id)
    uploadProgress.value = result
    if (!isTerminalUploadStatus(result.status)) return
    stopUploadPolling()
    loading.value = false
    await loadPackages()
    if (result.status === 'READY') {
      file.value = null
      say(`上传成功：${item.packageName}，解析完成`)
    } else {
      say(`解析失败：${result.failureReason || '请检查压缩包结构'}`)
    }
  } catch (error) {
    stopUploadPolling()
    loading.value = false
    say(error.response?.data?.message || '查询解析进度失败')
  }
}

function startUploadPolling(item) {
  stopUploadPolling()
  refreshUploadProgress(item)
  uploadPollTimer = window.setInterval(() => refreshUploadProgress(item), 1000)
}

function selectUploadFile(event) {
  file.value = event.target.files?.[0] || null
  uploadProgress.value = null
}

function fileSize(value) {
  if (!value) return ''
  return value.size >= 1024 * 1024 ? `${(value.size / 1024 / 1024).toFixed(2)} MB` : `${Math.ceil(value.size / 1024)} KB`
}

async function openTasks(dataset) {
  selectedDataset.value = dataset
  const result = await api.dataPackageTaskGroups(dataset.id,{page:groupPager.value.page,pageSize:groupPager.value.pageSize})
  groupTasks.value = result.records; Object.assign(groupPager.value,result)
  if (!users.value.length) await loadUsers()
}

async function makeTasks() {
  tasks.value = await api.createTasks(selectedDataset.value.id)
  say(`已按小组创建 ${tasks.value.length} 项任务`)
}

async function assignTasks() {
  if (!selectedUser.value) return say('请选择已培训标注员')
  const taskIds = tasks.value.filter(task => task.status === 'UNASSIGNED').map(task => task.id)
  if (!taskIds.length) return say('没有待分配任务')
  await api.assign(taskIds, [selectedUser.value])
  tasks.value = await api.dataPackageTasks(selectedDataset.value.id)
  say('任务已分配')
}

function openAssignment(group) {
  assigningGroup.value = group
  assignmentSearch.value = ''
  selectedAssigneeId.value = null
}

async function confirmAssignment() {
  if (!assigningGroup.value || !selectedAssigneeId.value) return
  try {
    const updated = await api.assignGroup(assigningGroup.value.groupId, selectedAssigneeId.value)
    groupTasks.value = groupTasks.value.map(item => item.groupId === updated.groupId ? updated : item)
    assigningGroup.value = null
    say('任务分配已保存')
  } catch (error) {
    say(error.response?.data?.message || '任务分配失败')
  }
}

async function refreshMine() {
  const result = await api.myTasks({tab: myTaskTab.value, page:myPager.value.page,pageSize:myPager.value.pageSize})
  my.value = result.records; Object.assign(myPager.value,result)
  myTaskCounts.value = await api.myTaskTabCounts()
}

async function selectMyTaskTab(tab) {
  if (myTaskTab.value === tab) return refreshMine()
  myTaskTab.value = tab
  myPager.value.page = 1
  await refreshMine()
}

async function submitTask(task) {
  const resultFile = resultFiles.value[task.id]
  if (!resultFile) return say('请选择结果 ZIP')
  submissionProgress.value[task.id] = {stage: '正在上传提交文件', percent: 0}
  try {
    const result = await api.submit(task.id, resultFile, event => {
      if (!event.total) return
      const percent = Math.min(100, Math.round(event.loaded * 100 / event.total))
      submissionProgress.value[task.id] = {stage: percent === 100 ? '上传完成，正在解析并校验文件' : '正在上传提交文件', percent}
    })
    submissionProgress.value[task.id] = {stage: `解析完成：已匹配 ${result.frameCount} 帧`, percent: 100}
    say('提交成功，等待审核')
    await refreshMine()
  } catch (error) {
    const message = error.response?.data?.message || error.message || '提交失败，请检查 ZIP 文件后重试'
    submissionProgress.value[task.id] = {stage: `提交失败：${message}`, percent: null}
    say(message)
  }
}

async function doReview(review, decision) {
  try {
    if (decision === 'APPROVED') await api.approveReview(review.taskId)
    else return openRejectDialog(review)
    await openView('reviews')
    say('审核已通过')
  } catch (error) {
    say(error.response?.data?.message || '审核失败')
  }
}

function openRejectDialog(review) {
  rejectingReview.value = review
  rejectComment.value = ''
}

function closeRejectDialog() {
  if (rejectSubmitting.value) return
  rejectingReview.value = null
  rejectComment.value = ''
}

async function confirmReject() {
  const comment = rejectComment.value.trim()
  if (!comment) return say('请填写驳回原因')
  try {
    rejectSubmitting.value = true
    await api.rejectReview(rejectingReview.value.taskId, comment)
    rejectingReview.value = null
    rejectComment.value = ''
    await openView('reviews')
    say('已驳回，任务已退回标注员')
  } catch (error) {
    say(await errorMessage(error, '驳回失败'))
  } finally {
    rejectSubmitting.value = false
  }
}

function openRejectionReason(task) {
  rejectionReasonTask.value = task
}

async function startReview(group) {
  try { await api.startReview(group.taskId); await openTasks(selectedDataset.value); say('已开始审核，提交已锁定') }
  catch (error) { say(await errorMessage(error, '开始审核失败')) }
}
async function startReviewFromQueue(review) {
  try {
    await api.startReview(review.taskId)
    await openView('reviews')
    say('已开始审核，提交已锁定')
  } catch (error) {
    say(await errorMessage(error, '审核下载失败'))
  }
}
async function cancelReviewFromQueue(review) {
  try { await api.cancelReview(review.taskId); await openView('reviews'); say('已取消审核，标注员可继续提交') }
  catch (error) { say(error.response?.data?.message || '取消审核失败') }
}
async function cancelReview(group) {
  try { await api.cancelReview(group.taskId); await openTasks(selectedDataset.value); say('已取消审核，可继续提交') }
  catch (error) { say(error.response?.data?.message || '取消审核失败') }
}
async function approveReview(group) {
  try { await api.approveReview(group.taskId); await openTasks(selectedDataset.value); say('审核已通过') }
  catch (error) { say(error.response?.data?.message || '审核通过失败') }
}
async function rejectReview(group) {
  openRejectDialog(group)
}

onMounted(async () => {
  if (!token.value) return
  try {
    current.value = await api.me()
    await openView('home')
  } catch {
    signOut()
  }
})

onBeforeUnmount(stopUploadPolling)
</script>

<template>
  <main v-if="!token || !current" class="login-page">
    <section class="login-card">
      <span class="brand-mark">PC</span>
      <template v-if="authMode === 'login'">
        <h1>点云标注任务平台</h1>
        <p>管理数据分发、标注提交与质量审核</p>
        <label>用户名<input v-model="form.username" autocomplete="username" @keyup.enter="signIn" /></label>
        <label>密码<input v-model="form.password" type="password" autocomplete="current-password" @keyup.enter="signIn" /></label>
        <button class="primary" :disabled="loading" @click="signIn">{{ loading ? '登录中…' : '登录' }}</button>
        <p class="auth-switch">还没有账号？<button class="link-button" @click="authMode = 'register'">立即注册</button></p>
      </template>
      <template v-else>
        <h1>注册标注人员</h1>
        <p>注册角色固定为标注人员，注册后需完成培训。</p>
        <label>姓名<input v-model="registerForm.displayName" autocomplete="name" @keyup.enter="signUp" /></label>
        <label>用户名<input v-model="registerForm.username" autocomplete="username" @keyup.enter="signUp" /></label>
        <label>密码<input v-model="registerForm.password" type="password" autocomplete="new-password" @keyup.enter="signUp" /></label>
        <button class="primary" :disabled="loading" @click="signUp">{{ loading ? '注册中…' : '注册' }}</button>
        <p class="auth-switch">已有账号？<button class="link-button" @click="authMode = 'login'">返回登录</button></p>
      </template>
    </section>
  </main>

  <main v-else class="app">
    <aside>
      <div class="logo">
        <span class="brand-mark">PC</span>
        <div><b>点云标注</b><small>WORKFLOW PLATFORM</small></div>
      </div>
      <nav>
        <button :class="{active:view === 'home'}" @click="openView('home')">概览</button>
        <button v-if="admin" :class="{active:view === 'people'}" @click="openView('people')">人员信息</button>
        <button v-if="admin" :class="{active:view === 'datasets'}" @click="openView('datasets')">点云姿态标注</button>
        <button v-if="!admin" :class="{active:view === 'my'}" @click="openView('my')">我的任务</button>
        <button v-if="admin" :class="{active:view === 'reviews'}" @click="openView('reviews')">任务审核</button>
        <button v-if="admin" :class="{active:view === 'vectorReview'}" @click="openView('vectorReview')">矢量图抽卡审核</button>
      </nav>
      <div class="profile">
        <b>{{ current.displayName }}</b>
        <small>{{ admin ? '管理员' : '标注员' }}</small>
        <button @click="signOut">退出登录</button>
      </div>
    </aside>

    <section class="content">
      <header>
        <div>
          <p class="eyebrow">{{ viewMeta.eyebrow }}</p>
          <h2>{{ viewMeta.title }}</h2>
        </div>
        <span v-if="notice" class="notice">{{ notice }}</span>
      </header>

      <section v-if="view === 'home' && admin" class="home">
        <div v-if="overview" class="overview-grid">
          <article class="overview-card overview-wide"><div><h3>项目数据总览</h3><p>完成率 {{ overview.global.totalFrameCount ? Math.round(overview.global.completedFrameCount * 100 / overview.global.totalFrameCount) : 0 }}%</p></div><div class="overview-metrics"><span><b>{{ overview.global.packageCount }}</b>数据包</span><span><b>{{ overview.global.groupCount }}</b>数据组</span><span><b>{{ overview.global.totalFrameCount }}</b>总帧数</span><span><b>{{ overview.global.completedFrameCount }}</b>已完成</span><span><b>{{ overview.global.pendingWorkFrameCount }}</b>待完成</span><span><b>{{ overview.global.pendingReviewFrameCount }}</b>待审核</span><span><b>{{ overview.global.rejectedFrameCount }}</b>已驳回帧</span></div></article>
          <article class="overview-card overview-wide"><div class="toolbar"><div><h3>数据包推进与风险</h3><p>按未完成帧数排序</p></div></div><table><thead><tr><th>数据包</th><th>未完成</th><th>提交进度</th><th>完成进度</th><th>审核积压</th><th></th></tr></thead><tbody><tr v-for="item in overview.packages" :key="item.packageId"><td>{{ item.packageName }}</td><td>{{ item.pendingWorkFrameCount }}/{{ item.totalFrameCount }}</td><td>{{ item.submittedFrameCount }}/{{ item.totalFrameCount }}</td><td>{{ item.completedFrameCount }}/{{ item.totalFrameCount }}</td><td>待审核 {{ item.pendingReviewGroupCount }} · 审核中 {{ item.underReviewGroupCount }}</td><td><button @click="openTasks({id:item.packageId, packageName:item.packageName})">管理任务</button></td></tr></tbody></table></article>
          <article class="overview-card"><h3>人员效率排行</h3><table><thead><tr><th>人员</th><th>完成帧</th><th>通过组</th><th>驳回组</th></tr></thead><tbody><tr v-for="person in overview.personnel" :key="person.userId"><td>{{ person.displayName }}<small>{{ person.username }}</small></td><td>{{ person.completedFrameCount }}</td><td>{{ person.approvedGroupCount }}</td><td>{{ person.rejectedGroupCount }}</td></tr></tbody></table></article>
          <article class="overview-card"><h3>人员培训</h3><div class="training-count"><b>{{ overview.training.qualifiedCount }}</b> 人已培训 · <b>{{ overview.training.pendingCount }}</b> 人待培训</div><ul><li v-for="person in overview.training.pendingUsers" :key="person.userId">{{ person.displayName }}（{{ person.username }}）</li><li v-if="!overview.training.pendingUsers.length">暂无待培训人员</li></ul></article>
          <article class="overview-card"><h3>审核提醒</h3><div class="audit-count"><b>{{ overview.audit.pendingReviewGroupCount }}</b><span>待审核组</span><b>{{ overview.audit.underReviewGroupCount }}</b><span>审核中组</span></div></article>
          <article class="overview-card"><h3>近期动态</h3><ul class="activity-list"><li v-for="item in overview.activities" :key="item.occurredAt + item.action"><b>{{ item.action }}</b><span>{{ item.packageName }} / {{ item.groupName }}</span><small>{{ item.displayName }} · {{ item.occurredAt }}</small></li><li v-if="!overview.activities.length">暂无动态</li></ul></article>
        </div>
        <article v-else><p>正在加载项目统计…</p></article>
      </section>
      <section v-else-if="view === 'home'" class="home"><article><b>欢迎使用点云姿态标注平台</b><p>请前往“我的任务”查看分配给你的数据组。</p></article></section>

      <CardReviewView v-if="admin && view === 'vectorReview'" @notice="say" />

      <section v-if="view === 'people'" class="panel">
        <div class="toolbar people-toolbar">
          <div class="person-tabs" aria-label="培训状态筛选">
            <button :class="{primary: peopleTab === 'QUALIFIED'}" @click="peopleTab = 'QUALIFIED'">培训完成人员</button>
            <button :class="{primary: peopleTab === 'PENDING'}" @click="peopleTab = 'PENDING'">待培训人员</button>
          </div>
          <button @click="loadUsers">刷新</button>
        </div>
        <div class="people-intro">
          <div>
            <h3>{{ peopleTabTitle }}</h3>
            <p>仅展示标注人员；管理员不参与培训。</p>
          </div>
          <label class="people-search">搜索姓名或用户名<input v-model="peopleSearch" placeholder="输入姓名或用户名" /></label>
        </div>
        <table>
          <thead><tr><th>姓名</th><th>用户名</th><th>点云标注培训</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="user in annotators" :key="user.id">
              <td>{{ user.displayName }}</td>
              <td>{{ user.username }}</td>
              <td><span :class="['badge', user.qualificationStatus === 'QUALIFIED' ? 'ok' : 'muted']">{{ user.qualificationStatus === 'QUALIFIED' ? '已通过' : '待培训' }}</span></td>
              <td>
                <button v-if="peopleTab === 'PENDING'" class="primary" @click="changeQualification(user, 'QUALIFIED')">通过培训</button>
                <button v-else @click="changeQualification(user, 'PENDING')">重新培训</button>
              </td>
            </tr>
            <tr v-if="!annotators.length"><td colspan="4" class="empty">没有符合条件的{{ peopleTabTitle }}。</td></tr>
          </tbody>
        </table>
      </section>

      <section v-if="view === 'datasets'" class="split">
        <article v-if="!selectedDataset" class="panel upload">
          <div class="upload-heading"><h3>上传待处理数据包</h3><p>ZIP 内应为 <code>lxy/0/human/*.obj</code>、<code>lxy/1/human/*.obj</code> 等结构。数据包名称由 ZIP 文件名自动生成，一级小文件夹自动成为数据组。</p></div>
          <div class="upload-form">
            <div class="file-summary"><span>待上传 ZIP 数据包</span><strong>{{ file?.name || '尚未选择文件' }}</strong><small v-if="file">{{ fileSize(file) }}</small></div>
            <button class="primary upload-button" :disabled="loading || !file" @click="upload">{{ loading ? '正在处理…' : '上传并解析' }}</button>
            <label :class="['file-select-button', {disabled: loading}]"><input type="file" accept=".zip" :disabled="loading" @change="selectUploadFile" /><span>{{ file ? '重新选择文件' : '选择文件' }}</span></label>
          </div>
          <div v-if="uploadProgress" class="upload-progress" aria-live="polite"><div><strong>{{ uploadProgressText }}</strong><span v-if="uploadProgressHasBar">{{ uploadProgress.progressPercent }}%</span></div><progress v-if="uploadProgressHasBar" :value="uploadProgress.progressPercent" max="100">{{ uploadProgress.progressPercent }}%</progress></div>
        </article>
        <article v-if="!selectedDataset" class="panel">
          <div class="toolbar"><h3>已上传数据包</h3><button @click="loadPackages">刷新</button></div>
          <table>
            <thead><tr><th>包名</th><th>原始文件名</th><th>状态</th><th>小组数</th><th>帧数</th><th>提交进度</th><th>完成进度</th><th>上传时间</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="item in packages" :key="item.id">
                <td>{{ item.packageName }}</td><td>{{ item.originalFilename }}</td><td><span :class="['badge', item.status === 'READY' ? 'ok' : 'muted']">{{ item.status }}</span></td><td>{{ item.groupCount }}</td><td>{{ item.frameCount }}</td><td>{{ formatPackageProgress(item.submittedFrameCount, item.frameCount) }}</td><td>{{ formatPackageProgress(item.completedFrameCount, item.frameCount) }}</td><td>{{ item.createdAt }}</td>
                <td class="package-actions"><button :disabled="item.status !== 'READY'" @click="openTasks(item)">管理任务</button><button v-if="item.status === 'READY' || item.status === 'FAILED'" class="danger" @click="deleteDataPackage(item)">删除</button></td>
              </tr>
              <tr v-if="!packages.length"><td colspan="9" class="empty">暂无数据包，请先上传 ZIP 文件。</td></tr>
            </tbody>
          </table>
        </article>
        <article v-if="selectedDataset" class="panel task-panel">
          <div class="toolbar"><div><h3>数据集任务详情：{{ selectedDataset.packageName }}</h3><p>按数据组逐项分配；已完成任务不可重新分配。</p></div><button @click="selectedDataset = null; groupTasks = []">返回数据包列表</button></div>
          <table>
            <thead><tr><th>组名</th><th>帧数</th><th>状态</th><th>标注人员</th><th>任务创建时间</th><th>最近分配时间</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="group in groupTasks" :key="group.groupId">
                <td>{{ group.groupName }}</td><td>{{ group.frameCount }}</td>
                <td><span :class="['badge', group.status === 'COMPLETED' ? 'ok' : group.status === 'REJECTED' ? 'danger-badge' : group.status === 'PENDING_REVIEW' || group.status === 'UNDER_REVIEW' ? 'warn' : 'muted']">{{ groupStatusText(group.status) }}</span><small v-if="group.taskId"> 提交 {{ group.submittedFrameCount || 0 }}/{{ group.frameCount }}，完成 {{ group.completedFrameCount || 0 }}/{{ group.frameCount }}</small></td>
                <td>{{ group.assigneeName || '未分配' }}</td><td>{{ group.createdAt || '-' }}</td><td>{{ group.assignedAt || '-' }}</td>
                <td><button v-if="groupActionText(group.status)" :class="{primary: !group.taskId}" @click="openAssignment(group)">{{ groupActionText(group.status) }}</button></td>
              </tr>
              <tr v-if="!groupTasks.length"><td colspan="7" class="empty">该数据包暂无数据组。</td></tr>
            </tbody>
          </table>
        </article>
        <article v-if="false && selectedDataset" class="panel task-panel">
          <div class="toolbar">
            <div><h3>管理任务：{{ selectedDataset.packageName }}</h3><p>一个数据组对应一个完整任务；仅在此处创建和分配任务。</p></div>
            <div><button @click="makeTasks">按小组创建任务</button><select v-model="selectedUser"><option :value="null">选择已培训标注员</option><option v-for="user in users.filter(item => item.role === 'ANNOTATOR' && item.qualificationStatus === 'QUALIFIED')" :key="user.id" :value="user.id">{{ user.displayName }}</option></select><button class="primary" @click="assignTasks">分配待分配任务</button></div>
          </div>
          <table><thead><tr><th>小组</th><th>帧数</th><th>状态</th><th>负责人</th></tr></thead><tbody><tr v-for="task in tasks" :key="task.id"><td>{{ task.groupName }}</td><td>{{ task.frameCount }}</td><td>{{ task.status }}</td><td>{{ task.assigneeName || '未分配' }}</td></tr><tr v-if="!tasks.length"><td colspan="4" class="empty">暂未创建任务。</td></tr></tbody></table>
        </article>
      </section>

      <div v-if="assigningGroup" class="modal-mask" @click.self="assigningGroup = null">
        <section class="assignment-modal">
          <div class="toolbar"><div><h3>{{ assigningGroup.taskId ? '重新分配任务' : '分配任务' }}</h3><p>{{ assigningGroup.groupName }} · {{ assigningGroup.frameCount }} 帧</p></div><button @click="assigningGroup = null">关闭</button></div>
          <label class="people-search">搜索姓名或用户名<input v-model="assignmentSearch" placeholder="输入姓名或用户名" /></label>
          <div class="assignee-list">
            <button v-for="user in qualifiedAssignmentUsers" :key="user.id" :class="{selected: selectedAssigneeId === user.id}" @click="selectedAssigneeId = user.id">{{ user.displayName }}（{{ user.username }}）</button>
            <p v-if="!qualifiedAssignmentUsers.length" class="empty">暂无培训通过的标注人员。</p>
          </div>
          <button class="primary" :disabled="!selectedAssigneeId" @click="confirmAssignment">确定分配</button>
        </section>
      </div>

      <div v-if="rejectingReview" class="modal-mask" @click.self="closeRejectDialog">
        <section class="review-dialog" role="dialog" aria-modal="true" aria-labelledby="reject-dialog-title">
          <div class="toolbar"><div><h3 id="reject-dialog-title">整组驳回</h3><p>{{ rejectingReview.packageName || selectedDataset?.packageName }} / {{ rejectingReview.groupName }}</p></div><button :disabled="rejectSubmitting" @click="closeRejectDialog">关闭</button></div>
          <label class="review-comment-label">驳回原因<textarea v-model="rejectComment" :disabled="rejectSubmitting" maxlength="2000" placeholder="请说明需要修改的问题、涉及帧和修改建议。" rows="7"></textarea></label>
          <small class="comment-count">{{ rejectComment.length }}/2000</small>
          <div class="dialog-actions"><button :disabled="rejectSubmitting" @click="closeRejectDialog">取消</button><button class="danger" :disabled="rejectSubmitting || !rejectComment.trim()" @click="confirmReject">{{ rejectSubmitting ? '正在驳回…' : '确认驳回' }}</button></div>
        </section>
      </div>

      <div v-if="rejectionReasonTask" class="modal-mask" @click.self="rejectionReasonTask = null">
        <section class="review-dialog" role="dialog" aria-modal="true" aria-labelledby="reason-dialog-title">
          <div class="toolbar"><div><h3 id="reason-dialog-title">驳回原因</h3><p>{{ rejectionReasonTask.taskCode }} / {{ rejectionReasonTask.groupName }}</p></div><button @click="rejectionReasonTask = null">关闭</button></div>
          <p class="reason-content">{{ rejectionReasonTask.lastReviewComment }}</p>
        </section>
      </div>

      <section v-if="view === 'my'" class="panel">
        <div class="my-task-toolbar">
          <div class="task-tabs" role="tablist" aria-label="我的任务状态">
            <button v-for="tab in myTaskTabs" :key="tab.key" :class="{primary: myTaskTab === tab.key}" @click="selectMyTaskTab(tab.key)">{{ tab.label }}（{{ myTaskCounts[tab.key] || 0 }}）</button>
          </div>
          <div class="task-toolbar-actions"><button @click="api.downloadAll()">下载所有任务</button><button @click="refreshMine">刷新</button></div>
        </div>
        <p class="my-task-tip">下载后保留数据包、小组和 human 路径；提交 ZIP 可使用任意外层目录，但每帧必须含 <code>*_skeleton.obj</code> 与 <code>*_skeleton.json</code>。</p>
        <table>
          <thead><tr><th>任务</th><th>小组</th><th>帧数</th><th>提交进度</th><th>状态</th><th>下载</th><th>提交</th></tr></thead>
          <tbody>
            <tr v-for="task in my" :key="task.id">
              <td>{{ task.taskCode }}</td><td>{{ task.groupName }}</td><td>{{ task.frameCount }}</td><td>{{ task.submittedFrameCount || 0 }}/{{ task.frameCount }}</td>
              <td>
                <span :class="['badge', task.status === 'COMPLETED' ? 'ok' : task.status === 'REJECTED' ? 'danger-badge' : task.status === 'PENDING_REVIEW' || task.status === 'UNDER_REVIEW' ? 'warn' : 'muted']">{{ taskStatusText(task.status) }}</span>
                <button v-if="canViewRejectionReason(task)" class="reason-button" @click="openRejectionReason(task)">查看驳回原因</button>
              </td>
              <td><button v-if="canDownload(task.status)" @click="api.download(task.id)">下载任务</button><span v-else class="empty-action">—</span></td>
              <td>
                <div v-if="canSubmit(task.status)" class="submit-cell">
                  <div class="submit-controls"><label class="task-file-select"><input type="file" accept=".zip" @change="event => { resultFiles[task.id] = event.target.files[0]; submissionProgress[task.id] = null }" /><span>{{ resultFiles[task.id]?.name || '选择结果 ZIP' }}</span></label><button class="primary" @click="submitTask(task)">提交任务</button></div>
                  <div v-if="submissionProgress[task.id]" :class="['submission-progress', {failed: submissionProgress[task.id].percent === null}]"><span>{{ submissionProgress[task.id].stage }}</span><progress v-if="submissionProgress[task.id].percent !== null" :value="submissionProgress[task.id].percent" max="100"></progress></div>
                </div>
                <span v-else class="empty-action">—</span>
              </td>
            </tr>
          </tbody>
        </table>
        <p v-if="!my.length" class="empty">当前分类暂无任务。</p>
      </section>

      <section v-if="view === 'reviews'" class="panel">
        <div class="toolbar"><p>待审核任务首次“审核下载”会锁定标注提交；审核中任务可多次下载、通过、驳回或取消审核。</p><button @click="openView('reviews')">刷新</button></div>
        <table><thead><tr><th>任务</th><th>数据包 / 小组</th><th>提交人</th><th>版本</th><th>状态</th><th>提交时间</th><th>审核</th><th>结果</th></tr></thead><tbody><tr v-for="review in reviews" :key="review.taskId"><td>{{ review.taskCode }}</td><td>{{ review.packageName }} / {{ review.groupName }}</td><td>{{ review.submitterName }}</td><td>V{{ review.version }}</td><td><span :class="['badge', review.status === 'UNDER_REVIEW' ? 'warn' : 'muted']">{{ taskStatusText(review.status) }}</span></td><td>{{ review.submittedAt }}</td><td><div class="review-cell"><button class="primary" @click="startReviewFromQueue(review)">审核下载</button><button v-if="review.status === 'UNDER_REVIEW'" @click="cancelReviewFromQueue(review)">取消审核</button></div></td><td><div v-if="review.status === 'UNDER_REVIEW'" class="review-cell"><button class="primary" @click="doReview(review, 'APPROVED')">审核通过</button><button class="danger" @click="doReview(review, 'REJECTED')">整组驳回</button></div><span v-else class="empty-action">—</span></td></tr><tr v-if="!reviews.length"><td colspan="8" class="empty">暂无待审核或审核中任务。</td></tr></tbody></table>
      </section>
    </section>
  </main>
</template>
