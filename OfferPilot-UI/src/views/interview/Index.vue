<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import {
  Promotion,
  Opportunity,
  Star,
  StarFilled,
  VideoPause,
  Plus,
  ArrowRight,
  Clock,
  FullScreen,
  ArrowDown,
  ArrowUp
} from '@element-plus/icons-vue';
import { listJobs } from '../../api/jobs';
import { listResumes } from '../../api/resume';
import { answerInterview, getInterview, getInterviewHint, listInterviews, startInterview } from '../../api/interview';
import type { Interview, InterviewSummary } from '../../api/interview';
import { collectSessionWeakQuestions, collectSingleQuestion } from '../../api/questionBank';
import InterviewStrategyPopover from '../../components/InterviewStrategyPopover.vue';

const route = useRoute();
const router = useRouter();

const resumes = ref<{ id: number; title: string }[]>([]);
const jobs = ref<{ id: number; jobName: string }[]>([]);
const history = ref<InterviewSummary[]>([]);
const session = ref<Interview>();

const resumeId = ref<number>();
const jobId = ref<number>();
const difficulty = ref('进阶');
const questionCount = ref(5);
const enableFollowUp = ref(true);

const answer = ref('');
const busy = ref(false);
const hintBusy = ref(false);
const loading = ref(true);
const error = ref('');

// 对话沉浸态辅助状态
const historyDrawerVisible = ref(false);
const isZenFullscreen = ref(false);
const collapsedHints = ref<Record<number, boolean>>({});

// 乐观上屏状态与折叠/收藏状态
const pendingAnswerText = ref('');
const pendingQuestionIndex = ref<number | null>(null);
const expandedSamples = ref<Record<number, boolean>>({});
const collectedMap = ref<Record<string, boolean>>({});
const collectingAll = ref(false);

// 类 Gemini 逐字流式打字机效果
const chatScrollRef = ref<HTMLElement | null>(null);
const typingQuestionKey = ref('');
const typedText = ref('');
let typingTimer: ReturnType<typeof setInterval> | null = null;

const current = computed(() => session.value?.questions.find(q => q.index === session.value?.answeredCount));
const complete = computed(() => session.value?.status === 'COMPLETED');
const progress = computed(() =>
  session.value && session.value.questionCount > 0
    ? Math.round((100 * session.value.answeredCount) / session.value.questionCount)
    : 0
);
const unfinishedLatest = computed(() => history.value.find(h => h.status === 'IN_PROGRESS'));

const draftKey = () => (session.value ? `offerpilot-interview-${session.value.id}-${session.value.answeredCount}` : '');

function readStorage(key: string) {
  try {
    return sessionStorage.getItem(key) || '';
  } catch {
    return '';
  }
}
function saveStorage(key: string, value: string) {
  try {
    sessionStorage.setItem(key, value);
  } catch {
    /* keep in memory */
  }
}
function removeStorage(key: string) {
  try {
    sessionStorage.removeItem(key);
  } catch {
    /* optional storage */
  }
}

watch(
  answer,
  value => {
    if (draftKey()) saveStorage(draftKey(), value);
  },
  { flush: 'sync' }
);

function handleGlobalKeydown(e: KeyboardEvent) {
  if (e.key === 'Escape' && isZenFullscreen.value) {
    isZenFullscreen.value = false;
  }
}

function stopTyping(fullText?: string) {
  if (typingTimer) {
    clearInterval(typingTimer);
    typingTimer = null;
  }
  if (typeof fullText === 'string') {
    typedText.value = fullText;
  }
  typingQuestionKey.value = '';
}

function triggerTypewriterForQuestion(sessionId: number, qIndex: number, text: string) {
  stopTyping();
  const key = `${sessionId}-${qIndex}`;
  typingQuestionKey.value = key;
  typedText.value = '';
  let cursor = 0;
  typingTimer = setInterval(() => {
    cursor += 2;
    if (cursor >= text.length) {
      stopTyping(text);
    } else {
      typedText.value = text.slice(0, cursor);
    }
    scrollToBottom(false);
  }, 18);
}

function scrollToBottom(smooth = true) {
  nextTick(() => {
    const el = chatScrollRef.value;
    if (!el) return;
    el.scrollTo({
      top: el.scrollHeight,
      behavior: smooth ? 'smooth' : 'auto'
    });
  });
}

function assignSession(value: Interview, animateLatest = false) {
  const prevAnswered = session.value?.answeredCount ?? -1;
  const prevId = session.value?.id ?? -1;
  session.value = value;
  answer.value = value.status === 'COMPLETED' ? '' : readStorage(draftKey());

  const activeQ = value.questions.find(q => q.index === value.answeredCount);
  if (animateLatest && activeQ && (value.id !== prevId || value.answeredCount !== prevAnswered)) {
    triggerTypewriterForQuestion(value.id, activeQ.index, activeQ.question);
  } else {
    stopTyping();
  }
  scrollToBottom(true);
}

async function refreshHistory() {
  history.value = await listInterviews();
}

async function open(id: number) {
  if (busy.value) return;
  busy.value = true;
  error.value = '';
  historyDrawerVisible.value = false;
  try {
    const loaded = await getInterview(id);
    assignSession(loaded, false);
    await router.replace({ query: { session: id } });
  } catch {
    error.value = '无法读取该场面试，请重试或从历史记录重新选择。';
  } finally {
    busy.value = false;
  }
}

async function start() {
  if (!resumeId.value || !jobId.value || busy.value) return;
  busy.value = true;
  error.value = '';
  const config = {
    resumeId: resumeId.value,
    jobId: jobId.value,
    difficulty: difficulty.value,
    questionCount: questionCount.value,
    enableFollowUp: enableFollowUp.value
  };
  const fingerprint = JSON.stringify(config);
  const previous = readStorage('offerpilot-interview-start');
  let requestId = crypto.randomUUID();
  try {
    const saved = JSON.parse(previous);
    if (saved.fingerprint === fingerprint) requestId = saved.requestId;
  } catch {
    /* new request */
  }
  saveStorage('offerpilot-interview-start', JSON.stringify({ fingerprint, requestId }));
  try {
    const created = await startInterview({ ...config, requestId });
    assignSession(created, true);
    removeStorage('offerpilot-interview-start');
    await router.replace({ query: { session: created.id } });
    await refreshHistory();
  } catch {
    error.value = session.value ? '面试已创建，历史记录刷新失败。' : '出题失败，配置已保留。请稍后重试。';
  } finally {
    busy.value = false;
  }
}

async function submit() {
  if (!session.value || !answer.value.trim() || busy.value || !current.value) return;
  const submittedText = answer.value.trim();
  const qIndex = session.value.answeredCount;
  const key = draftKey();

  busy.value = true;
  error.value = '';
  pendingAnswerText.value = submittedText;
  pendingQuestionIndex.value = qIndex;
  stopTyping(current.value.question);
  scrollToBottom(true);

  try {
    const next = await answerInterview(session.value.id, qIndex, submittedText);
    removeStorage(key);
    pendingAnswerText.value = '';
    pendingQuestionIndex.value = null;
    assignSession(next, true);
    await refreshHistory();
  } catch {
    pendingAnswerText.value = '';
    pendingQuestionIndex.value = null;
    error.value = '评估提交失败，你的回答草稿已完整保留，可直接点击重发。';
  } finally {
    busy.value = false;
  }
}

async function requestHint() {
  if (!session.value || !current.value || hintBusy.value || busy.value) return;
  if (current.value.hint) {
    collapsedHints.value[current.value.index] = !collapsedHints.value[current.value.index];
    if (!collapsedHints.value[current.value.index]) {
      scrollToBottom(true);
    }
    return;
  }
  hintBusy.value = true;
  scrollToBottom(true);
  try {
    const res = await getInterviewHint(session.value.id, current.value.index);
    current.value.hint = res.hint;
    collapsedHints.value[current.value.index] = false;
    ElMessage.success(res.cached ? '已载入本题思路提示' : '面试教练已为你生成破题思路');
    scrollToBottom(true);
  } catch {
    // 拦截器已提示
  } finally {
    hintBusy.value = false;
  }
}

function toggleHintCard(qIndex: number) {
  collapsedHints.value[qIndex] = !collapsedHints.value[qIndex];
}

function handleTextareaKeydown(e: KeyboardEvent) {
  if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
    e.preventDefault();
    submit();
  }
}

async function pauseAndSave() {
  if (session.value && draftKey() && answer.value) {
    saveStorage(draftKey(), answer.value);
  }
  stopTyping();
  isZenFullscreen.value = false;
  ElMessage.success('当前面试进度与输入草稿已安全暂存，随时可从练习记录继续对答');
  session.value = undefined;
  error.value = '';
  await router.replace({ query: {} });
  await refreshHistory();
}

async function newSession() {
  stopTyping();
  isZenFullscreen.value = false;
  historyDrawerVisible.value = false;
  session.value = undefined;
  answer.value = '';
  error.value = '';
  await router.replace({ query: {} });
}

function openHistoryItem(item: InterviewSummary) {
  historyDrawerVisible.value = false;
  if (item.status === 'COMPLETED') {
    isZenFullscreen.value = false;
    router.push({ path: '/reports', query: { report: item.id } });
  } else {
    open(item.id);
  }
}

function toggleSample(idx: number) {
  expandedSamples.value[idx] = !expandedSamples.value[idx];
}

function scoreBadgeClass(score: number) {
  if (score >= 80) return 'score-high';
  if (score >= 60) return 'score-mid';
  return 'score-low';
}

function isCollected(qIndex: number) {
  if (!session.value) return false;
  return Boolean(collectedMap.value[`${session.value.id}-${qIndex}`]);
}

async function handleCollectQuestion(qIndex: number) {
  if (!session.value) return;
  const mapKey = `${session.value.id}-${qIndex}`;
  if (collectedMap.value[mapKey]) {
    isZenFullscreen.value = false;
    router.push({ path: '/reports', query: { tab: 'bank' } });
    return;
  }
  try {
    await collectSingleQuestion(session.value.id, qIndex);
    collectedMap.value[mapKey] = true;
    ElMessage.success('已收入个人高频错题本！可在「面试报告 · 错题本」随时复盘');
  } catch {
    // 拦截器已处理
  }
}

async function handleCollectWeakBatch() {
  if (!session.value || collectingAll.value) return;
  collectingAll.value = true;
  try {
    const res = await collectSessionWeakQuestions(session.value.id, 80);
    ElMessage.success(`已将本场 ${res.totalSelected} 道重点复盘题收入错题本（新增 ${res.addedCount} 题）`);
  } catch {
    // 拦截器已处理
  } finally {
    collectingAll.value = false;
  }
}

async function initialize() {
  loading.value = true;
  error.value = '';
  try {
    const [r, j] = await Promise.all([listResumes(), listJobs(), refreshHistory()]);
    resumes.value = r as unknown as typeof resumes.value;
    jobs.value = j as unknown as typeof jobs.value;
    if (!resumeId.value && resumes.value.length > 0) resumeId.value = resumes.value[0]?.id;
    if (!jobId.value && jobs.value.length > 0) jobId.value = jobs.value[0]?.id;
    if (route.query.session && Number.isSafeInteger(Number(route.query.session))) {
      await open(Number(route.query.session));
    }
  } catch {
    error.value = '初始化失败，请检查服务连接后重试。';
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  initialize();
  window.addEventListener('keydown', handleGlobalKeydown);
});
onBeforeUnmount(() => {
  stopTyping();
  window.removeEventListener('keydown', handleGlobalKeydown);
});
</script>

<template>
  <main
    class="gemini-interview-page"
    :class="{ 'in-chat-mode': Boolean(session), 'zen-fullscreen': isZenFullscreen && Boolean(session) }"
    v-loading="loading"
  >
    <!-- 顶部品牌标题区：仅在准备配置态展示，进入对话态自动隐藏让出整屏空间 -->
    <header v-if="!session" class="studio-header">
      <div>
        <span class="ios-eyebrow">INTERVIEW STUDIO · 对话式实战舱</span>
        <h1>像与真实面试官聊天一样，从容开启技术对答</h1>
      </div>
    </header>

    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="ios-alert" role="alert" />

    <div class="studio-workspace" :class="{ 'single-stage': Boolean(session) }">
      <!-- 主舞台：准备舱 或 类 Gemini 全宽对话流 -->
      <section class="ios-glass-card main-stage" aria-label="模拟面试主对话区">
        <!-- 01. 准备面试配置态 -->
        <div v-if="!session" class="setup-container">
          <!-- 未完成面试灵动续接横幅 -->
          <div v-if="unfinishedLatest" class="resume-pill-banner" @click="open(unfinishedLatest.id)">
            <div class="pill-left">
              <span class="pulse-dot"></span>
              <span>
                检测到未完成的「<strong>{{ unfinishedLatest.jobName }}</strong>」对答（已答
                {{ unfinishedLatest.answeredCount }}/{{ unfinishedLatest.questionCount }} 题）
              </span>
            </div>
            <span class="pill-cta">继续对答 <el-icon><ArrowRight /></el-icon></span>
          </div>

          <div class="setup-hero">
            <div class="gemini-orb">✦</div>
            <div>
              <h2>定制本场 AI 面试官对答参数</h2>
              <p class="muted">基于你选定的简历快照与目标岗位要求实时出题，支持动态追问与即时破题提示。</p>
            </div>
          </div>

          <el-form label-position="top" class="setup-form" @submit.prevent="start">
            <div class="setup-grid">
              <el-form-item label="参演简历">
                <el-select v-model="resumeId" placeholder="选择一份个人简历" :disabled="busy" size="large">
                  <el-option v-for="r in resumes" :key="r.id" :label="r.title" :value="r.id" />
                </el-select>
                <router-link v-if="!resumes.length && !loading" to="/resume" class="inline-link">
                  还没有简历？去简历中心上传 →
                </router-link>
              </el-form-item>

              <el-form-item label="目标岗位">
                <el-select v-model="jobId" placeholder="选择目标岗位 JD" :disabled="busy" size="large">
                  <el-option v-for="j in jobs" :key="j.id" :label="j.jobName" :value="j.id" />
                </el-select>
                <router-link v-if="!jobs.length && !loading" to="/jobs" class="inline-link">
                  还没有岗位？去岗位中心导入 →
                </router-link>
              </el-form-item>
            </div>

            <div class="setup-grid">
              <el-form-item label="考察难度">
                <el-radio-group v-model="difficulty" :disabled="busy">
                  <el-radio-button v-for="level in ['基础', '进阶', '挑战']" :key="level" :value="level">
                    {{ level }}
                  </el-radio-button>
                </el-radio-group>
              </el-form-item>

              <el-form-item label="计划主干题量（3 ~ 8 题）">
                <el-input-number v-model="questionCount" :min="3" :max="8" :disabled="busy" />
              </el-form-item>
            </div>

            <div class="followup-card">
              <div>
                <strong>🔥 智能深挖追问模式</strong>
                <p>开启后，若回答存在原理漏洞或缺少量化细节，面试官将在对答流中自动追加至多 2 道深挖追问题</p>
              </div>
              <el-switch v-model="enableFollowUp" :disabled="busy" />
            </div>

            <div class="setup-submit-row">
              <span class="privacy-tip">🔒 对话草稿浏览器本地实时防丢，请勿在回答中输入真实隐私密码</span>
              <div class="setup-launch-group">
                <InterviewStrategyPopover :disabled="busy" placement="top" />
                <el-button
                  type="primary"
                  size="large"
                  round
                  native-type="submit"
                  class="launch-btn"
                  :disabled="!resumeId || !jobId || loading"
                  :loading="busy"
                >
                  {{ busy ? 'AI 面试官正在研读简历出题…' : '✦ 开启沉浸式文字对答' }}
                </el-button>
              </div>
            </div>
          </el-form>
        </div>

        <!-- 02. 类 Gemini 放大沉浸式对话流 -->
        <div v-else class="chat-studio">
          <!-- 单行极简紧凑顶栏：集成进度、记录抽屉、暂存、新建与全屏专注 -->
          <div class="chat-topbar">
            <div class="topbar-left">
              <span class="job-pill" :title="`简历：${session.resumeTitle}`">{{ session.jobName }}</span>
              <span class="diff-pill">{{ session.difficulty }}</span>
              <div class="topbar-progress">
                <span class="progress-text">
                  {{ complete ? '已完成' : `${Math.min(session.answeredCount + 1, session.questionCount)}/${session.questionCount} 题` }}
                </span>
                <div class="mini-progress-track">
                  <div class="mini-progress-fill" :style="{ width: `${progress}%` }"></div>
                </div>
              </div>
            </div>

            <div class="topbar-tools">
              <button
                type="button"
                class="tool-pill-btn"
                :disabled="busy"
                @click="historyDrawerVisible = true"
              >
                <el-icon><Clock /></el-icon>
                <span>记录 ({{ history.length }})</span>
              </button>
              <button
                v-if="!complete"
                type="button"
                class="tool-pill-btn"
                :disabled="busy"
                @click="pauseAndSave"
              >
                <el-icon><VideoPause /></el-icon>
                <span>暂存</span>
              </button>
              <button type="button" class="tool-pill-btn" :disabled="busy" @click="newSession">
                <el-icon><Plus /></el-icon>
                <span>新面试</span>
              </button>
              <button
                type="button"
                class="tool-pill-btn"
                :class="{ active: isZenFullscreen }"
                :title="isZenFullscreen ? '退出全屏 (Esc)' : '放大全屏专注模式'"
                @click="isZenFullscreen = !isZenFullscreen"
              >
                <el-icon><FullScreen /></el-icon>
                <span>{{ isZenFullscreen ? '退出全屏' : '专注全屏' }}</span>
              </button>
            </div>
          </div>

          <!-- 宽舒可滚动消息时间流 -->
          <div ref="chatScrollRef" class="chat-stream" aria-live="polite">
            <div class="chat-stream-inner">
              <template v-for="q in session.questions" :key="q.index">
                <!-- AI 面试官提问气泡 -->
                <div class="msg-row ai-row">
                  <div class="avatar-orb ai-orb">✦</div>
                  <div class="ai-bubble-group">
                    <div class="msg-badges">
                      <span class="q-badge">第 {{ q.index + 1 }} 题 · {{ q.category }}</span>
                      <span v-if="q.isFollowUp" class="followup-pill">🔥 针对上题深挖追问</span>
                    </div>
                    <div
                      class="bubble ai-question-bubble"
                      @click="typingQuestionKey === `${session.id}-${q.index}` && stopTyping(q.question)"
                    >
                      <p class="pre-wrap">
                        {{ typingQuestionKey === `${session.id}-${q.index}` ? typedText : q.question }}<span
                          v-if="typingQuestionKey === `${session.id}-${q.index}`"
                          class="typing-caret"
                        ></span>
                      </p>
                    </div>

                    <!-- 可一键折叠/展开的破题提示卡 -->
                    <div v-if="q.hint" class="hint-bubble-card" :class="{ collapsed: collapsedHints[q.index] }">
                      <button type="button" class="hint-head-toggle" @click="toggleHintCard(q.index)">
                        <span class="hint-head-left">
                          <el-icon><Opportunity /></el-icon>
                          <span>面试教练 · 破题切入点提示</span>
                        </span>
                        <span class="hint-toggle-text">
                          {{ collapsedHints[q.index] ? '展开' : '收起' }}
                          <el-icon><ArrowDown v-if="collapsedHints[q.index]" /><ArrowUp v-else /></el-icon>
                        </span>
                      </button>
                      <p v-show="!collapsedHints[q.index]" class="pre-wrap hint-body">{{ q.hint }}</p>
                    </div>
                  </div>
                </div>

                <!-- 求职者回答气泡（已保存答案 或 正在评估中的乐观气泡） -->
                <div
                  v-if="q.answer || (pendingQuestionIndex === q.index && pendingAnswerText)"
                  class="msg-row user-row"
                >
                  <div class="bubble user-answer-bubble">
                    <p class="pre-wrap">{{ q.answer || pendingAnswerText }}</p>
                  </div>
                </div>

                <!-- AI 面试官即时评分与折叠点评卡片 -->
                <div v-if="q.feedback" class="msg-row ai-row feedback-row">
                  <div class="avatar-orb coach-orb">评</div>
                  <div class="coach-feedback-card">
                    <div class="coach-card-top">
                      <div class="score-chip" :class="scoreBadgeClass(q.feedback.score)">
                        本轮得分 {{ q.feedback.score }} / 100
                      </div>
                      <div class="coach-card-actions">
                        <button type="button" class="pill-action-btn" @click="toggleSample(q.index)">
                          {{ expandedSamples[q.index] ? '收起参考回答' : '📖 查看参考高分回答' }}
                        </button>
                        <button
                          type="button"
                          class="pill-action-btn"
                          :class="{ collected: isCollected(q.index) }"
                          @click="handleCollectQuestion(q.index)"
                        >
                          <el-icon><StarFilled v-if="isCollected(q.index)" /><Star v-else /></el-icon>
                          {{ isCollected(q.index) ? '已收进错题本' : '收入错题本' }}
                        </button>
                      </div>
                    </div>

                    <div class="coach-points">
                      <div class="point-item good">
                        <span class="point-tag">回答亮点</span>
                        <p class="pre-wrap">{{ q.feedback.strengths }}</p>
                      </div>
                      <div class="point-item improve">
                        <span class="point-tag">改进建议</span>
                        <p class="pre-wrap">{{ q.feedback.improvements }}</p>
                      </div>
                    </div>

                    <div v-if="expandedSamples[q.index]" class="sample-answer-drawer">
                      <span class="sample-title">✨ 示范回答思路（基于你真实简历经历组织）</span>
                      <p class="pre-wrap">{{ q.feedback.sampleAnswer }}</p>
                    </div>
                  </div>
                </div>
              </template>

              <!-- Gemini 流光呼吸思考态 -->
              <div v-if="busy || hintBusy" class="msg-row ai-row">
                <div class="avatar-orb ai-orb">✦</div>
                <div class="bubble thinking-bubble">
                  <div class="gemini-dots">
                    <span></span><span></span><span></span>
                  </div>
                  <span class="thinking-label">
                    {{ hintBusy ? '正在提炼本题破题思路…' : '面试官正在评估回答并生成下一轮互动…' }}
                  </span>
                </div>
              </div>

              <!-- 完赛总结卡片 -->
              <div v-if="complete" class="completion-card">
                <div class="completion-score">
                  <span class="big-num">{{ session.averageScore }}</span>
                  <span class="unit">/ 100 综合表现</span>
                </div>
                <h3>🎉 本场对话式模拟面试已完成！</h3>
                <p>所有对答记录与评分标准已归档。你可以前往查看多维能力雷达图，或一键将薄弱题收入个人高频错题本反复强化。</p>
                <div class="completion-actions">
                  <el-button
                    type="primary"
                    round
                    size="large"
                    @click="isZenFullscreen = false; router.push({ path: '/reports', query: { report: session.id } })"
                  >
                    查看能力雷达图与复盘报告
                  </el-button>
                  <el-button round size="large" :loading="collectingAll" @click="handleCollectWeakBatch">
                    📓 一键将本场薄弱题收入错题本
                  </el-button>
                </div>
              </div>
            </div>
          </div>

          <!-- 底部一体式类 Gemini 紧凑圆角胶囊输入舱 -->
          <div v-if="!complete && current" class="gemini-composer-dock">
            <div class="composer-shell">
              <div class="composer-box" :class="{ disabled: busy }">
                <el-input
                  v-model="answer"
                  type="textarea"
                  :autosize="{ minRows: 1, maxRows: 5 }"
                  maxlength="8000"
                  :disabled="busy"
                  placeholder="输入你的回答（Enter 发送，Shift + Enter 换行）…"
                  class="composer-textarea"
                  @keydown="handleTextareaKeydown"
                />
                <div class="composer-footer-row">
                  <button
                    type="button"
                    class="inline-hint-btn"
                    :class="{ unlocked: Boolean(current.hint) }"
                    :disabled="busy || hintBusy"
                    @click="requestHint"
                  >
                    <el-icon><Opportunity /></el-icon>
                    <span>
                      {{
                        current.hint
                          ? (collapsedHints[current.index] ? '展开破题提示' : '收起破题提示')
                          : '破题提示'
                      }}
                    </span>
                  </button>

                  <div class="composer-right-ops">
                    <InterviewStrategyPopover :disabled="busy" placement="top" />
                    <button
                      type="button"
                      class="send-orb-btn"
                      :disabled="busy || !answer.trim()"
                      aria-label="发送回答"
                      @click="submit"
                    >
                      <el-icon :size="16"><Promotion /></el-icon>
                    </button>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      </section>

      <!-- 右侧常驻对答记录：仅在准备配置态展示，进入对话后收进顶栏抽屉释放 100% 宽度 -->
      <aside v-if="!session" class="ios-glass-card history-sidebar" aria-label="面试历史记录">
        <div class="sidebar-head">
          <h2>对答记录</h2>
          <span class="count-pill">{{ history.length }} 场</span>
        </div>
        <p class="muted sidebar-sub">支持随时中断并在任意时刻无缝续答</p>

        <el-empty v-if="!history.length" description="开启你的第一场 AI 面试对答" :image-size="76" />

        <div class="history-scroll">
          <button
            v-for="item in history"
            :key="item.id"
            type="button"
            class="history-card"
            :disabled="busy"
            @click="openHistoryItem(item)"
          >
            <div class="h-top">
              <strong>{{ item.jobName }}</strong>
              <span class="h-badge" :class="item.status === 'COMPLETED' ? 'done' : 'ongoing'">
                {{ item.status === 'COMPLETED' ? `${item.averageScore ?? 0}分` : '进行中' }}
              </span>
            </div>
            <span class="h-resume">{{ item.resumeTitle }}</span>
            <div class="h-foot">
              <span>{{ item.createdAt.replace('T', ' ').slice(5, 16) }}</span>
              <span class="h-cta">
                {{ item.status === 'COMPLETED' ? '复盘报告' : `继续 ${item.answeredCount}/${item.questionCount}` }} →
              </span>
            </div>
          </button>
        </div>
      </aside>
    </div>

    <!-- 对话态历史记录圆角侧滑抽屉 -->
    <el-drawer
      v-model="historyDrawerVisible"
      title="📋 对答记录"
      size="340px"
      append-to-body
      class="ios-history-drawer"
    >
      <el-empty v-if="!history.length" description="暂无练习记录" :image-size="76" />
      <div v-else class="history-scroll drawer-list">
        <button
          v-for="item in history"
          :key="item.id"
          type="button"
          class="history-card"
          :class="{ active: item.id === session?.id }"
          :disabled="busy"
          @click="openHistoryItem(item)"
        >
          <div class="h-top">
            <strong>{{ item.jobName }}</strong>
            <span class="h-badge" :class="item.status === 'COMPLETED' ? 'done' : 'ongoing'">
              {{ item.status === 'COMPLETED' ? `${item.averageScore ?? 0}分` : '进行中' }}
            </span>
          </div>
          <span class="h-resume">{{ item.resumeTitle }}</span>
          <div class="h-foot">
            <span>{{ item.createdAt.replace('T', ' ').slice(5, 16) }}</span>
            <span class="h-cta">
              {{ item.status === 'COMPLETED' ? '复盘报告' : `继续 ${item.answeredCount}/${item.questionCount}` }} →
            </span>
          </div>
        </button>
      </div>
    </el-drawer>
  </main>
</template>

<style scoped>
.gemini-interview-page {
  max-width: 1380px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
  height: calc(100vh - 88px);
  color: #0f172a;
}

/* 对话进行态放开全宽撑满主视口 */
.gemini-interview-page.in-chat-mode {
  max-width: 100%;
  gap: 8px;
}

/* 一键专注全屏模式（保留仿 iOS 大圆角浮层感） */
.gemini-interview-page.zen-fullscreen {
  position: fixed;
  inset: 12px;
  z-index: 1999;
  height: auto;
  max-width: none;
  margin: 0;
  background: transparent;
}
.gemini-interview-page.zen-fullscreen .main-stage {
  box-shadow: 0 28px 64px rgba(15, 23, 42, 0.22);
  border-color: #dbe4f0;
}

.studio-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-shrink: 0;
  padding: 2px 4px;
}
.ios-eyebrow {
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 1px;
  color: #2563eb;
}
.studio-header h1 {
  margin: 4px 0 0;
  font-size: 23px;
  font-weight: 800;
  letter-spacing: -0.3px;
}
.ios-alert {
  flex-shrink: 0;
}

.studio-workspace {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 310px;
  gap: 18px;
}
.studio-workspace.single-stage {
  grid-template-columns: minmax(0, 1fr);
}

.ios-glass-card {
  background: rgba(255, 255, 255, 0.96);
  backdrop-filter: blur(16px);
  border: 1px solid #eef2f6;
  border-radius: 26px;
  box-shadow: 0 10px 32px rgba(15, 23, 42, 0.045);
  min-width: 0;
  min-height: 0;
}

.main-stage {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

/* 准备态样式 */
.setup-container {
  padding: 28px 34px;
  overflow-y: auto;
  height: 100%;
}
.resume-pill-banner {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 12px 20px;
  margin-bottom: 22px;
  border-radius: 999px;
  background: linear-gradient(90deg, #eff6ff 0%, #eef2ff 100%);
  border: 1px solid #bfdbfe;
  color: #1e40af;
  font-size: 13.5px;
  cursor: pointer;
  transition: all 0.2s ease;
}
.resume-pill-banner:hover {
  transform: translateY(-1px);
  box-shadow: 0 6px 18px rgba(37, 99, 235, 0.12);
}
.pill-left {
  display: flex;
  align-items: center;
  gap: 10px;
}
.pulse-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #2563eb;
  box-shadow: 0 0 0 4px rgba(37, 99, 235, 0.2);
}
.pill-cta {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-weight: 700;
  white-space: nowrap;
}

.setup-hero {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 24px;
}
.gemini-orb {
  width: 50px;
  height: 50px;
  border-radius: 18px;
  background: linear-gradient(135deg, #2563eb 0%, #7c3aed 100%);
  color: #ffffff;
  font-size: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 10px 22px rgba(59, 130, 246, 0.25);
  flex-shrink: 0;
}
.setup-hero h2 {
  margin: 0 0 4px;
  font-size: 20px;
}
.muted {
  color: #64748b;
  margin: 0;
  font-size: 13.5px;
}
.setup-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
}
.inline-link {
  display: inline-block;
  margin-top: 6px;
  font-size: 12.5px;
  color: #2563eb;
  text-decoration: none;
}
.followup-card {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 18px;
  padding: 16px 20px;
  border-radius: 20px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  margin: 8px 0 22px;
}
.followup-card strong {
  display: block;
  font-size: 14.5px;
  margin-bottom: 4px;
}
.followup-card p {
  margin: 0;
  font-size: 12.5px;
  color: #64748b;
}
.setup-submit-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
}
.setup-launch-group {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.privacy-tip {
  font-size: 12.5px;
  color: #64748b;
}
.launch-btn {
  padding: 0 28px;
  font-weight: 700;
  box-shadow: 0 8px 20px rgba(37, 99, 235, 0.22);
}

/* 对话流主舱 */
.chat-studio {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: linear-gradient(180deg, #fafcff 0%, #ffffff 100%);
}
.chat-topbar {
  padding: 10px 20px;
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(12px);
  border-bottom: 1px solid #eef2f6;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
  flex-wrap: wrap;
}
.topbar-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.job-pill {
  padding: 4px 12px;
  border-radius: 999px;
  background: #eff6ff;
  color: #1d4ed8;
  font-weight: 700;
  font-size: 13px;
  white-space: nowrap;
}
.diff-pill {
  padding: 3px 10px;
  border-radius: 999px;
  background: #f1f5f9;
  color: #475569;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}
.topbar-progress {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: 4px;
}
.progress-text {
  font-size: 12.5px;
  font-weight: 600;
  color: #475569;
  white-space: nowrap;
}
.mini-progress-track {
  width: 84px;
  height: 6px;
  border-radius: 999px;
  background: #e2e8f0;
  overflow: hidden;
}
.mini-progress-fill {
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #3b82f6, #6366f1);
  transition: width 0.35s ease;
}

.topbar-tools {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.tool-pill-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 6px 13px;
  border-radius: 999px;
  border: 0.5px solid rgba(60, 60, 67, 0.12);
  background: rgba(118, 118, 128, 0.08);
  color: #1c1c1e;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  transition: transform 0.28s var(--ios-spring-bouncy), background-color 0.2s ease, color 0.2s ease;
}
.tool-pill-btn:hover:not(:disabled) {
  background: rgba(0, 122, 255, 0.12);
  color: var(--ios-blue);
}
.tool-pill-btn:active:not(:disabled) {
  transform: scale(0.93);
}
.tool-pill-btn.active {
  background: var(--ios-blue);
  border-color: var(--ios-blue);
  color: #ffffff;
}
.tool-pill-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

/* 宽舒居中对话内容流 */
.chat-stream {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 18px 24px 12px;
}
.chat-stream-inner {
  max-width: 960px;
  width: 100%;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.msg-row {
  display: flex;
  gap: 12px;
  max-width: 92%;
}
.ai-row {
  align-self: flex-start;
}
.user-row {
  align-self: flex-end;
  justify-content: flex-end;
}

.avatar-orb {
  width: 34px;
  height: 34px;
  border-radius: 13px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 14px;
  flex-shrink: 0;
  margin-top: 2px;
}
.ai-orb {
  background: linear-gradient(135deg, #2563eb 0%, #7c3aed 100%);
  color: #fff;
  box-shadow: 0 6px 14px rgba(59, 130, 246, 0.2);
}
.coach-orb {
  background: #ecfdf5;
  color: #059669;
  border: 1px solid #a7f3d0;
  font-size: 13px;
}

.ai-bubble-group {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}
.msg-badges {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.q-badge {
  font-size: 12px;
  font-weight: 700;
  color: #475569;
}
.followup-pill {
  padding: 2px 10px;
  border-radius: 999px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  color: #d97706;
  font-size: 11.5px;
  font-weight: 600;
}

.bubble {
  padding: 14px 20px;
  border-radius: 22px;
  line-height: 1.75;
  font-size: 14.5px;
}
.ai-question-bubble {
  background: #ffffff;
  border: 0.5px solid rgba(60, 60, 67, 0.12);
  border-top-left-radius: 7px;
  color: #1c1c1e;
  font-weight: 500;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.035);
  transform-origin: left top;
  animation: iosBubblePopLeft 0.38s var(--ios-spring-bouncy) both;
}
.user-answer-bubble {
  background: linear-gradient(180deg, #198bff 0%, #007aff 100%);
  color: #ffffff;
  border-bottom-right-radius: 7px;
  box-shadow: 0 8px 20px rgba(0, 122, 255, 0.2);
  transform-origin: right bottom;
  animation: iosBubblePopRight 0.36s var(--ios-spring-bouncy) both;
}

.pre-wrap {
  margin: 0;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.typing-caret {
  display: inline-block;
  width: 7px;
  height: 16px;
  margin-left: 3px;
  vertical-align: text-bottom;
  background: #2563eb;
  border-radius: 3px;
  animation: blink 0.8s infinite;
}
@keyframes blink {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.15; }
}

/* 可折叠破题提示卡片 */
.hint-bubble-card {
  background: linear-gradient(135deg, #fffdf2 0%, #fef9e2 100%);
  border: 1px solid #fde68a;
  border-radius: 18px;
  padding: 10px 15px;
  color: #92400e;
  font-size: 13.5px;
  transition: all 0.2s ease;
}
.hint-bubble-card.collapsed {
  padding: 7px 14px;
  border-radius: 999px;
  align-self: flex-start;
}
.hint-head-toggle {
  width: 100%;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  border: none;
  background: transparent;
  padding: 0;
  font: inherit;
  cursor: pointer;
  color: #b45309;
  font-weight: 700;
  font-size: 13px;
}
.hint-head-left {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.hint-toggle-text {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 12px;
  font-weight: 600;
  color: #d97706;
}
.hint-body {
  margin-top: 8px;
  line-height: 1.7;
}

/* 面试官点评卡片 */
.feedback-row {
  max-width: 96%;
}
.coach-feedback-card {
  background: rgba(248, 250, 252, 0.92);
  border: 0.5px solid rgba(60, 60, 67, 0.11);
  border-radius: 22px;
  padding: 15px 18px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  animation: iosSpringFadeUp 0.42s var(--ios-spring) both;
}
.coach-card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.score-chip {
  padding: 4px 12px;
  border-radius: 999px;
  font-size: 12.5px;
  font-weight: 700;
}
.score-high { background: #ecfdf5; color: #059669; }
.score-mid { background: #eff6ff; color: #2563eb; }
.score-low { background: #fef2f2; color: #dc2626; }

.coach-card-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.pill-action-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 12px;
  border-radius: 999px;
  border: 1px solid #cbd5e1;
  background: #ffffff;
  color: #334155;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s ease;
}
.pill-action-btn:hover {
  border-color: #3b82f6;
  color: #2563eb;
}
.pill-action-btn.collected {
  background: #ecfdf5;
  border-color: #6ee7b7;
  color: #059669;
}

.coach-points {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.point-item {
  background: #ffffff;
  border-radius: 14px;
  padding: 12px 14px;
  border: 1px solid #eef2f6;
  font-size: 13px;
  line-height: 1.65;
}
.point-tag {
  display: inline-block;
  font-size: 11.5px;
  font-weight: 700;
  margin-bottom: 5px;
}
.point-item.good .point-tag { color: #059669; }
.point-item.improve .point-tag { color: #d97706; }

.sample-answer-drawer {
  background: #eff6ff;
  border: 1px solid #dbeafe;
  border-radius: 14px;
  padding: 12px 15px;
  font-size: 13px;
  color: #1e3a8a;
  line-height: 1.7;
}
.sample-title {
  display: block;
  font-weight: 700;
  margin-bottom: 6px;
}

/* 思考态呼吸气泡 */
.thinking-bubble {
  display: flex;
  align-items: center;
  gap: 12px;
  background: #ffffff;
  border: 1px solid #e2e8f0;
  padding: 11px 18px;
}
.gemini-dots {
  display: inline-flex;
  gap: 5px;
}
.gemini-dots span {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #3b82f6;
  animation: bounceDot 1.2s infinite ease-in-out;
}
.gemini-dots span:nth-child(2) { animation-delay: 0.16s; background: #6366f1; }
.gemini-dots span:nth-child(3) { animation-delay: 0.32s; background: #8b5cf6; }
@keyframes bounceDot {
  0%, 80%, 100% { transform: scale(0.65); opacity: 0.45; }
  40% { transform: scale(1.15); opacity: 1; }
}
.thinking-label {
  font-size: 13px;
  color: #64748b;
}

/* 完赛总结卡片 */
.completion-card {
  margin-top: 8px;
  background: linear-gradient(135deg, #eff6ff 0%, #f5f3ff 100%);
  border: 1px solid #dbeafe;
  border-radius: 24px;
  padding: 22px 26px;
  text-align: center;
}
.completion-score .big-num {
  font-size: 44px;
  font-weight: 800;
  color: #2563eb;
}
.completion-score .unit {
  font-size: 14px;
  color: #64748b;
  margin-left: 6px;
}
.completion-card h3 {
  margin: 6px 0;
  font-size: 18px;
}
.completion-card p {
  margin: 0 auto 16px;
  max-width: 620px;
  color: #475569;
  font-size: 13.5px;
}
.completion-actions {
  display: flex;
  justify-content: center;
  gap: 12px;
  flex-wrap: wrap;
}

/* 底部一体式类 Gemini 紧凑圆角输入舱 */
.gemini-composer-dock {
  padding: 8px 20px 14px;
  background: linear-gradient(180deg, rgba(255, 255, 255, 0) 0%, #ffffff 30%);
  flex-shrink: 0;
}
.composer-shell {
  max-width: 960px;
  margin: 0 auto;
}
.composer-box {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 14px 8px 16px;
  background: #f8fafc;
  border: 1.5px solid #e2e8f0;
  border-radius: 24px;
  box-shadow: 0 6px 20px rgba(15, 23, 42, 0.04);
  transition: all 0.22s ease;
}
.composer-box:focus-within {
  background: #ffffff;
  border-color: #3b82f6;
  box-shadow: 0 8px 26px rgba(37, 99, 235, 0.11);
}
.composer-textarea :deep(.el-textarea__inner) {
  background: transparent !important;
  box-shadow: none !important;
  border: none !important;
  padding: 2px 2px !important;
  font-size: 14.5px;
  line-height: 1.6;
  resize: none;
}
.composer-footer-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
}
.inline-hint-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 12px;
  border-radius: 999px;
  border: 1px solid #fde68a;
  background: #fffbeb;
  color: #b45309;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s ease;
}
.inline-hint-btn:hover:not(:disabled) {
  background: #fef3c7;
}
.inline-hint-btn.unlocked {
  background: #fef9e2;
  border-color: #fcd34d;
}
.inline-hint-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.composer-right-ops {
  display: flex;
  align-items: center;
  gap: 10px;
}
.shortcut-mini {
  font-size: 11.5px;
  color: #94a3b8;
}
.send-orb-btn {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  border: none;
  background: linear-gradient(180deg, #198bff 0%, #007aff 100%);
  color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  flex-shrink: 0;
  transition: transform 0.28s var(--ios-spring-bouncy), box-shadow 0.2s ease, background-color 0.2s ease;
  box-shadow: 0 5px 14px rgba(0, 122, 255, 0.28);
}
.send-orb-btn:hover:not(:disabled) {
  transform: scale(1.07);
}
.send-orb-btn:active:not(:disabled) {
  transform: scale(0.91);
}
.send-orb-btn:disabled {
  background: #cbd5e1;
  box-shadow: none;
  cursor: not-allowed;
}

/* 右侧历史记录栏（配置态）与抽屉列表共用样式 */
.history-sidebar {
  padding: 20px 16px;
  display: flex;
  flex-direction: column;
}
.sidebar-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 0 4px;
}
.sidebar-head h2 {
  margin: 0;
  font-size: 17px;
}
.count-pill {
  padding: 2px 10px;
  border-radius: 999px;
  background: #f1f5f9;
  color: #475569;
  font-size: 12px;
  font-weight: 600;
}
.sidebar-sub {
  padding: 4px 4px 12px;
  font-size: 12.5px;
}
.history-scroll {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 2px 4px;
}
.drawer-list {
  height: 100%;
}
.history-card {
  width: 100%;
  text-align: left;
  font: inherit;
  padding: 14px 15px;
  border-radius: 18px;
  border: 1.5px solid transparent;
  background: #f8fafc;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 6px;
  transition: all 0.2s ease;
}
.history-card:hover,
.history-card.active {
  background: #eff6ff;
  border-color: #3b82f6;
  transform: translateY(-1px);
}
.h-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}
.h-top strong {
  font-size: 14px;
  color: #0f172a;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.h-badge {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 700;
  flex-shrink: 0;
}
.h-badge.done { background: #ecfdf5; color: #059669; }
.h-badge.ongoing { background: #eff6ff; color: #2563eb; }
.h-resume {
  font-size: 12px;
  color: #64748b;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.h-foot {
  display: flex;
  justify-content: space-between;
  font-size: 11.5px;
  color: #94a3b8;
}
.h-cta {
  color: #2563eb;
  font-weight: 600;
}

@media (max-width: 1024px) {
  .gemini-interview-page { height: auto; }
  .studio-workspace { grid-template-columns: 1fr; }
  .chat-studio { min-height: 680px; }
  .coach-points, .setup-grid { grid-template-columns: 1fr; }
  .shortcut-mini { display: none; }
}
</style>
