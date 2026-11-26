<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Promotion, Opportunity, Star, StarFilled, VideoPause, Plus, ArrowRight } from '@element-plus/icons-vue';
import { listJobs } from '../../api/jobs';
import { listResumes } from '../../api/resume';
import { answerInterview, getInterview, getInterviewHint, listInterviews, startInterview } from '../../api/interview';
import type { Interview, InterviewSummary } from '../../api/interview';
import { collectSessionWeakQuestions, collectSingleQuestion } from '../../api/questionBank';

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
  try {
    const loaded = await getInterview(id);
    assignSession(loaded, false);
    await router.replace({ query: { session: id } });
  } catch {
    error.value = '无法读取该场面试，请重试或从右侧记录重新选择。';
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
    ElMessage.info('本题破题提示已在上方气泡中解锁');
    scrollToBottom(true);
    return;
  }
  hintBusy.value = true;
  scrollToBottom(true);
  try {
    const res = await getInterviewHint(session.value.id, current.value.index);
    current.value.hint = res.hint;
    ElMessage.success(res.cached ? '已载入本题思路提示' : '面试教练已为你生成破题思路');
    scrollToBottom(true);
  } catch {
    // 拦截器已提示
  } finally {
    hintBusy.value = false;
  }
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
  ElMessage.success('当前面试进度与输入草稿已安全暂存，随时可从练习记录继续对答');
  session.value = undefined;
  error.value = '';
  await router.replace({ query: {} });
  await refreshHistory();
}

async function newSession() {
  stopTyping();
  session.value = undefined;
  answer.value = '';
  error.value = '';
  await router.replace({ query: {} });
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

onMounted(initialize);
onBeforeUnmount(() => stopTyping());
</script>

<template>
  <main class="gemini-interview-page" v-loading="loading">
    <!-- 顶部品牌标题区 -->
    <header class="studio-header">
      <div>
        <span class="ios-eyebrow">INTERVIEW STUDIO · 对话式实战舱</span>
        <h1>像与真实面试官聊天一样，从容开启技术对答</h1>
      </div>
      <div v-if="session" class="header-actions">
        <el-button v-if="!complete" :icon="VideoPause" round :disabled="busy" @click="pauseAndSave">
          暂存稍后继续
        </el-button>
        <el-button :icon="Plus" round :disabled="busy" @click="newSession">开启新面试</el-button>
      </div>
    </header>

    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="ios-alert" role="alert" />

    <div class="studio-workspace">
      <!-- 主舞台：准备舱 或 类 Gemini 对话流 -->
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
              <el-form-item label="考察难度（iOS 分段选择）">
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
          </el-form>
        </div>

        <!-- 02. 类 Gemini 沉浸式对话流 -->
        <div v-else class="chat-studio">
          <!-- 顶部胶囊状态顶栏 -->
          <div class="chat-topbar">
            <div class="topbar-meta">
              <span class="job-pill">{{ session.jobName }}</span>
              <span class="sub-meta">{{ session.resumeTitle }} · {{ session.difficulty }}难度</span>
            </div>
            <div class="topbar-progress">
              <span class="progress-text">
                {{ complete ? '对答已圆满结束' : `第 ${Math.min(session.answeredCount + 1, session.questionCount)} / ${session.questionCount} 题` }}
              </span>
              <div class="mini-progress-track">
                <div class="mini-progress-fill" :style="{ width: `${progress}%` }"></div>
              </div>
            </div>
          </div>

          <!-- 可滚动消息时间流 -->
          <div ref="chatScrollRef" class="chat-stream" aria-live="polite">
            <div class="stream-intro-pill">
              ✦ OfferPilot AI 面试官已连接 · 请用自然、有条理的文字与面试官展开交流
            </div>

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

                  <!-- 单题思路提示卡片（如已解锁） -->
                  <div v-if="q.hint" class="hint-bubble-card">
                    <div class="hint-head">
                      <el-icon><Opportunity /></el-icon>
                      <span>面试教练 · 破题切入点提示</span>
                    </div>
                    <p class="pre-wrap">{{ q.hint }}</p>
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
              <div class="avatar-orb ai-orb pulsing">✦</div>
              <div class="bubble thinking-bubble">
                <div class="gemini-dots">
                  <span></span><span></span><span></span>
                </div>
                <span class="thinking-label">
                  {{ hintBusy ? '面试教练正在提炼本题破题思路…' : '面试官正在评估你的回答并准备下一轮互动…' }}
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
                  @click="router.push({ path: '/reports', query: { report: session.id } })"
                >
                  查看能力雷达图与复盘报告
                </el-button>
                <el-button round size="large" :loading="collectingAll" @click="handleCollectWeakBatch">
                  📓 一键将本场薄弱题收入错题本
                </el-button>
              </div>
            </div>
          </div>

          <!-- 底部悬浮类 Gemini 圆角输入舱 -->
          <div v-if="!complete && current" class="gemini-composer-dock">
            <div class="composer-quick-bar">
              <button
                type="button"
                class="hint-pill-btn"
                :disabled="busy || hintBusy"
                @click="requestHint"
              >
                <el-icon><Opportunity /></el-icon>
                <span>{{ current.hint ? '已解锁破题提示' : '卡壳了？获取思路提示 (Hint)' }}</span>
              </button>
              <span class="composer-shortcut">草稿自动暂存 · Enter 发送 / Shift + Enter 换行</span>
            </div>

            <div class="composer-box" :class="{ disabled: busy }">
              <el-input
                v-model="answer"
                type="textarea"
                :autosize="{ minRows: 2, maxRows: 6 }"
                maxlength="8000"
                :disabled="busy"
                placeholder="像真实面试聊天一样输入你的回答（推荐按 背景 → 方案 → 关键技术细节 → 量化结果 展开）…"
                class="composer-textarea"
                @keydown="handleTextareaKeydown"
              />
              <button
                type="button"
                class="send-orb-btn"
                :disabled="busy || !answer.trim()"
                aria-label="发送回答"
                @click="submit"
              >
                <el-icon :size="18"><Promotion /></el-icon>
              </button>
            </div>
          </div>
        </div>
      </section>

      <!-- 右侧：iOS 圆角历史对话列表 -->
      <aside class="ios-glass-card history-sidebar" aria-label="面试历史记录">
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
            :class="{ active: item.id === session?.id }"
            :disabled="busy"
            @click="item.status === 'COMPLETED' ? router.push({ path: '/reports', query: { report: item.id } }) : open(item.id)"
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
  </main>
</template>

<style scoped>
.gemini-interview-page {
  max-width: 1360px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 18px;
  height: calc(100vh - 104px);
  color: #0f172a;
}

.studio-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-shrink: 0;
}
.ios-eyebrow {
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 1px;
  color: #2563eb;
}
.studio-header h1 {
  margin: 4px 0 0;
  font-size: 24px;
  font-weight: 800;
  letter-spacing: -0.3px;
}
.header-actions {
  display: flex;
  gap: 10px;
}
.ios-alert {
  flex-shrink: 0;
}

.studio-workspace {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 310px;
  gap: 20px;
}

.ios-glass-card {
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: blur(16px);
  border: 1px solid #eef2f6;
  border-radius: 26px;
  box-shadow: 0 10px 32px rgba(15, 23, 42, 0.04);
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
  padding: 30px 36px;
  overflow-y: auto;
  height: 100%;
}
.resume-pill-banner {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 12px 20px;
  margin-bottom: 24px;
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
  margin-bottom: 26px;
}
.gemini-orb {
  width: 52px;
  height: 52px;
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
  padding: 18px 22px;
  border-radius: 20px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  margin: 8px 0 24px;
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
  background: linear-gradient(180deg, #f8fafd 0%, #ffffff 100%);
}
.chat-topbar {
  padding: 14px 24px;
  background: rgba(255, 255, 255, 0.88);
  backdrop-filter: blur(12px);
  border-bottom: 1px solid #eef2f6;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-shrink: 0;
}
.topbar-meta {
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
.sub-meta {
  font-size: 12.5px;
  color: #64748b;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.topbar-progress {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}
.progress-text {
  font-size: 12.5px;
  font-weight: 600;
  color: #334155;
}
.mini-progress-track {
  width: 110px;
  height: 8px;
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

.chat-stream {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 22px 28px 18px;
  display: flex;
  flex-direction: column;
  gap: 20px;
}
.stream-intro-pill {
  align-self: center;
  padding: 6px 16px;
  border-radius: 999px;
  background: #f1f5f9;
  color: #64748b;
  font-size: 12px;
}

.msg-row {
  display: flex;
  gap: 12px;
  max-width: 88%;
}
.ai-row {
  align-self: flex-start;
}
.user-row {
  align-self: flex-end;
  justify-content: flex-end;
}

.avatar-orb {
  width: 36px;
  height: 36px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 15px;
  flex-shrink: 0;
  margin-top: 2px;
}
.ai-orb {
  background: linear-gradient(135deg, #2563eb 0%, #7c3aed 100%);
  color: #fff;
  box-shadow: 0 6px 14px rgba(59, 130, 246, 0.22);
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
  padding: 15px 20px;
  border-radius: 22px;
  line-height: 1.75;
  font-size: 14.5px;
}
.ai-question-bubble {
  background: #ffffff;
  border: 1px solid #e2e8f0;
  border-top-left-radius: 8px;
  color: #0f172a;
  font-weight: 500;
  box-shadow: 0 4px 16px rgba(15, 23, 42, 0.03);
}
.user-answer-bubble {
  background: linear-gradient(135deg, #2563eb 0%, #3b82f6 100%);
  color: #ffffff;
  border-bottom-right-radius: 8px;
  box-shadow: 0 8px 20px rgba(37, 99, 235, 0.18);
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

/* 思路提示气泡卡 */
.hint-bubble-card {
  background: linear-gradient(135deg, #fffbeb 0%, #fef3c7 100%);
  border: 1px solid #fde68a;
  border-radius: 18px;
  padding: 12px 16px;
  color: #92400e;
  font-size: 13.5px;
}
.hint-head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-weight: 700;
  margin-bottom: 6px;
  color: #b45309;
}

/* 面试官点评卡片 */
.feedback-row {
  max-width: 92%;
}
.coach-feedback-card {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 20px;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 12px;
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
  padding: 12px 18px;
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
  padding: 24px 28px;
  text-align: center;
}
.completion-score .big-num {
  font-size: 46px;
  font-weight: 800;
  color: #2563eb;
}
.completion-score .unit {
  font-size: 14px;
  color: #64748b;
  margin-left: 6px;
}
.completion-card h3 {
  margin: 8px 0;
  font-size: 19px;
}
.completion-card p {
  margin: 0 auto 18px;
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

/* 底部类 Gemini 圆角胶囊输入舱 */
.gemini-composer-dock {
  padding: 10px 22px 18px;
  background: linear-gradient(180deg, rgba(255, 255, 255, 0) 0%, #ffffff 28%);
  flex-shrink: 0;
}
.composer-quick-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
  padding: 0 6px;
}
.hint-pill-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 14px;
  border-radius: 999px;
  border: 1px solid #fde68a;
  background: #fffbeb;
  color: #b45309;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s ease;
}
.hint-pill-btn:hover:not(:disabled) {
  background: #fef3c7;
  transform: translateY(-1px);
}
.hint-pill-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.composer-shortcut {
  font-size: 12px;
  color: #94a3b8;
}

.composer-box {
  display: flex;
  align-items: flex-end;
  gap: 10px;
  padding: 10px 12px 10px 16px;
  background: #f8fafc;
  border: 1.5px solid #e2e8f0;
  border-radius: 26px;
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.05);
  transition: all 0.22s ease;
}
.composer-box:focus-within {
  background: #ffffff;
  border-color: #3b82f6;
  box-shadow: 0 10px 28px rgba(37, 99, 235, 0.12);
}
.composer-textarea :deep(.el-textarea__inner) {
  background: transparent !important;
  box-shadow: none !important;
  border: none !important;
  padding: 4px 2px !important;
  font-size: 14.5px;
  line-height: 1.65;
  resize: none;
}
.send-orb-btn {
  width: 42px;
  height: 42px;
  border-radius: 50%;
  border: none;
  background: linear-gradient(135deg, #2563eb 0%, #4f46e5 100%);
  color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  flex-shrink: 0;
  transition: all 0.2s ease;
  box-shadow: 0 6px 14px rgba(37, 99, 235, 0.25);
}
.send-orb-btn:hover:not(:disabled) {
  transform: scale(1.05);
}
.send-orb-btn:disabled {
  background: #cbd5e1;
  box-shadow: none;
  cursor: not-allowed;
}

/* 右侧历史记录栏 */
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
  .chat-studio { min-height: 620px; }
  .coach-points, .setup-grid { grid-template-columns: 1fr; }
}
</style>
