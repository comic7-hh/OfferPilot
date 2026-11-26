<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { listJobs } from '../../api/jobs';
import { listResumes } from '../../api/resume';
import { answerInterview, getInterview, listInterviews, startInterview } from '../../api/interview';
import type { Interview, InterviewSummary } from '../../api/interview';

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
const loading = ref(true);
const error = ref('');
const current = computed(() => session.value?.questions.find(q => q.index === session.value?.answeredCount));
const answered = computed(() => session.value?.questions.filter(q => q.feedback) || []);
const complete = computed(() => session.value?.status === 'COMPLETED');
const progress = computed(() => session.value ? Math.round(100 * session.value.answeredCount / session.value.questionCount) : 0);
const draftKey = () => session.value ? `offerpilot-interview-${session.value.id}-${session.value.answeredCount}` : '';
// Tab-scoped draft; storage can be unavailable in private browser configurations.
function readStorage(key: string) { try { return sessionStorage.getItem(key) || ''; } catch { return ''; } }
function saveStorage(key: string, value: string) { try { sessionStorage.setItem(key, value); } catch { /* keep in memory */ } }
function removeStorage(key: string) { try { sessionStorage.removeItem(key); } catch { /* optional storage */ } }
watch(answer, value => { if (draftKey()) saveStorage(draftKey(), value); }, { flush: 'sync' });
function assignSession(value: Interview) {
  session.value = value;
  answer.value = complete.value ? '' : readStorage(draftKey());
}
async function refreshHistory() { history.value = await listInterviews(); }
async function open(id: number) {
  if (busy.value) return;
  busy.value = true; error.value = '';
  try { assignSession(await getInterview(id)); await router.replace({ query: { session: id } }); }
  catch { error.value = '无法读取面试，请重试或从历史记录重新选择。'; }
  finally { busy.value = false; }
}
async function start() {
  if (!resumeId.value || !jobId.value || busy.value) return;
  busy.value = true; error.value = '';
  const config = { resumeId: resumeId.value, jobId: jobId.value, difficulty: difficulty.value, questionCount: questionCount.value, enableFollowUp: enableFollowUp.value };
  const fingerprint = JSON.stringify(config);
  const previous = readStorage('offerpilot-interview-start');
  let requestId = crypto.randomUUID();
  try { const saved = JSON.parse(previous); if (saved.fingerprint === fingerprint) requestId = saved.requestId; } catch { /* new request */ }
  saveStorage('offerpilot-interview-start', JSON.stringify({ fingerprint, requestId }));
  try {
    assignSession(await startInterview({ ...config, requestId }));
    removeStorage('offerpilot-interview-start');
    await router.replace({ query: { session: session.value!.id } });
    await refreshHistory();
  } catch { error.value = session.value ? '面试已创建，历史记录刷新失败。' : '出题失败，配置已保留。请稍后重试；首次出题通常需要几十秒。'; }
  finally { busy.value = false; }
}
async function submit() {
  if (!session.value || !answer.value.trim() || busy.value) return;
  busy.value = true; error.value = '';
  const key = draftKey();
  try {
    const next = await answerInterview(session.value.id, session.value.answeredCount, answer.value);
    removeStorage(key); assignSession(next);
    await refreshHistory();
  } catch { error.value = '提交或刷新失败，未提交草稿仍保留。可重试提交，或重新载入已保存进度。'; }
  finally { busy.value = false; }
}
async function newSession() {
  session.value = undefined; answer.value = ''; error.value = '';
  await router.replace({ query: {} });
}
async function initialize() {
  loading.value = true; error.value = '';
  try {
    const [r, j] = await Promise.all([listResumes(), listJobs(), refreshHistory()]);
    resumes.value = r as unknown as typeof resumes.value;
    jobs.value = j as unknown as typeof jobs.value;
    if (route.query.session && Number.isSafeInteger(Number(route.query.session))) await open(Number(route.query.session));
  } catch { error.value = '初始化失败，请检查服务连接后重试。'; }
  finally { loading.value = false; }
}
onMounted(initialize);
</script>

<template>
  <main class="interview-page" v-loading="loading">
    <header class="page-header">
      <div><span class="eyebrow">INTERVIEW STUDIO · 文字练习</span><h1>把下一次面试，变成有准备的对话</h1>
        <p>围绕目标岗位与真实经历练习，用具体反馈找到下一步提升方向。</p></div>
      <el-button v-if="session" :disabled="busy" @click="newSession">新建面试</el-button>
    </header>
    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" class="error" role="alert" />
    <el-button v-if="error && !session" :disabled="busy" @click="initialize">重新加载页面数据</el-button>
    <div class="workspace">
      <section class="panel main-panel" aria-label="面试练习">
        <template v-if="!session">
          <span class="eyebrow">01 / 准备面试</span><h2>选择本次练习的方向</h2>
          <p class="muted">基于所选简历的最新版本与岗位内容出题。创建后保留快照，不受后续编辑影响。</p>
          <el-form label-position="top" @submit.prevent="start">
            <el-form-item label="面试简历">
              <el-select v-model="resumeId" placeholder="选择一份简历" :disabled="busy" aria-label="面试简历">
                <el-option v-for="r in resumes" :key="r.id" :label="r.title" :value="r.id" />
              </el-select>
              <router-link v-if="!resumes.length && !loading" to="/resume">还没有简历，去简历中心添加</router-link>
            </el-form-item>
            <el-form-item label="目标岗位">
              <el-select v-model="jobId" placeholder="选择目标岗位" :disabled="busy" aria-label="目标岗位">
                <el-option v-for="j in jobs" :key="j.id" :label="j.jobName" :value="j.id" />
              </el-select>
              <router-link v-if="!jobs.length && !loading" to="/jobs">还没有岗位，去岗位中心导入</router-link>
            </el-form-item>
            <div class="form-row">
              <el-form-item label="面试难度"><el-select v-model="difficulty" :disabled="busy" aria-label="面试难度">
                <el-option v-for="level in ['基础', '进阶', '挑战']" :key="level" :label="level" :value="level" />
              </el-select></el-form-item>
              <el-form-item label="题目数量"><el-input-number v-model="questionCount" :min="3" :max="8" :disabled="busy" aria-label="题目数量" /></el-form-item>
            </div>
            <el-form-item label="智能深挖追问">
              <div style="display:flex;align-items:center;gap:12px;">
                <el-switch v-model="enableFollowUp" :disabled="busy" />
                <span class="muted" style="font-size:13px;">当回答存在原理漏洞或细节缺失时，面试官将自动追加至多 2 道深挖追问题</span>
              </div>
            </el-form-item>
            <p class="privacy">开始后，所选简历与岗位文本会发送至项目配置的 AI 服务用于出题。请勿在回答中填写密码、联系方式等敏感内容。</p>
            <el-button type="primary" size="large" native-type="submit" :disabled="!resumeId || !jobId || loading" :loading="busy">{{ busy ? '正在准备题目…' : '开始模拟面试' }}</el-button>
          </el-form>
        </template>
        <template v-else>
          <div class="session-heading"><div><span class="eyebrow">{{ complete ? '03 / 面试复盘' : '02 / 逐题练习' }}</span><h2>{{ session.jobName }}</h2></div>
            <el-tag>{{ session.difficulty }}</el-tag></div>
          <p class="muted">{{ session.resumeTitle }}</p>
          <div class="progress-label"><span>{{ complete ? '全部完成' : '已保存进度' }}</span><span>{{ session.answeredCount }} / {{ session.questionCount }} 题</span></div>
          <el-progress :percentage="progress" :show-text="false" :stroke-width="8" />
          <div v-if="complete" class="report" aria-live="polite">
            <span class="score">{{ session.averageScore }}<small> / 100</small></span><h3>本次练习已完成</h3>
            <p>综合分为各题得分的算术平均。展开下方反馈，优先改进低分题，再用自己的项目经历重新组织回答。</p>
            <p class="muted">AI 评分仅供练习参考，不代表真实招聘结果。</p>
            <el-button type="primary" @click="router.push({path:'/reports',query:{report:session.id}})">查看完整报告与学习计划</el-button>
          </div>
          <div v-if="current" class="question-block">
            <div style="display:flex;align-items:center;gap:10px;flex-wrap:wrap;">
              <span class="eyebrow">第 {{ current.index + 1 }} 题 · {{ current.category }}</span>
              <el-tag v-if="current.isFollowUp" size="small" type="warning" effect="dark" round>🔥 面试官追问（针对上题回答深挖）</el-tag>
            </div>
            <h3 class="question-text">{{ current.question }}</h3>
            <label for="interview-answer">你的回答</label>
            <el-input id="interview-answer" v-model="answer" type="textarea" :rows="8" maxlength="8000" show-word-limit :disabled="busy" placeholder="可以按背景、任务、行动、结果组织回答。遇到不熟悉的问题，也可以说明你的分析思路。" />
            <div class="answer-actions"><span class="muted" aria-live="polite">{{ busy ? 'AI 正在评估，请稍候…' : '草稿仅在当前浏览器标签页暂存' }}</span>
              <el-button type="primary" :loading="busy" :disabled="!answer.trim()" @click="submit">提交回答并获得反馈</el-button></div>
          </div>
          <el-button v-if="error" :disabled="busy" @click="open(session.id)">重新载入已保存进度</el-button>
          <section v-if="answered.length" class="feedback-section" aria-label="已答题反馈">
            <h3>{{ complete ? '逐题复盘与改进建议' : '已完成题目的反馈' }}</h3>
            <el-collapse :model-value="[session.answeredCount - 1]">
              <el-collapse-item v-for="q in answered" :key="q.index" :name="q.index">
                <template #title><span class="feedback-title">第 {{ q.index + 1 }} 题 · {{ q.category }} <el-tag v-if="q.isFollowUp" size="small" type="warning" effect="plain" round>追问</el-tag> <strong>{{ q.feedback!.score }} 分</strong></span></template>
                <p class="pre-wrap">{{ q.question }}</p><h4>我的回答</h4><p class="pre-wrap muted">{{ q.answer }}</p>
                <h4>做得好的地方</h4><p class="pre-wrap">{{ q.feedback!.strengths }}</p>
                <h4>可以改进的地方</h4><p class="pre-wrap">{{ q.feedback!.improvements }}</p>
                <h4>参考回答</h4><p class="pre-wrap">{{ q.feedback!.sampleAnswer }}</p>
              </el-collapse-item>
            </el-collapse>
          </section>
        </template>
      </section>
      <aside class="panel history-panel" aria-label="面试历史">
        <h2>练习记录</h2><p class="muted">最近 50 次 · 可继续作答或查看复盘</p>
        <el-empty v-if="!history.length" description="从第一场练习开始" :image-size="80" />
        <button v-for="item in history" :key="item.id" class="history-item" :class="{ selected: item.id === session?.id }" :disabled="busy" @click="item.status === 'COMPLETED' ? router.push({path:'/reports',query:{report:item.id}}) : open(item.id)">
          <strong>{{ item.jobName }}</strong><span>{{ item.resumeTitle }}</span>
          <span>{{ item.createdAt.replace('T', ' ').slice(0, 16) }}</span>
          <span class="history-status">{{ item.status === 'COMPLETED' ? '查看复盘' : '继续面试' }} · {{ item.answeredCount }}/{{ item.questionCount }} 题</span>
        </button>
      </aside>
    </div>
  </main>
</template>

<style scoped>
.interview-page{--ink:#0f172a;--muted:#64748b;--line:#eef2f6;--accent:#2563eb;color:var(--ink);max-width:1320px;margin:auto;padding:4px 4px 32px}
.page-header,.session-heading,.progress-label,.answer-actions{display:flex;align-items:center;justify-content:space-between;gap:16px}.page-header{margin-bottom:24px}.eyebrow{font-size:12px;font-weight:700;letter-spacing:1px;color:var(--accent)}h1{font-size:27px;line-height:1.4;margin:8px 0}h2{font-size:21px;margin:10px 0}h3{font-size:18px}p{line-height:1.75}.page-header p,.muted{color:var(--muted)}.workspace{display:grid;grid-template-columns:minmax(0,1fr) 310px;gap:22px;align-items:start}.panel{background:#fff;border:1px solid var(--line);border-radius:22px;padding:28px;min-width:0;box-shadow:0 8px 28px rgba(15,23,42,.035)}.main-panel{min-height:520px}.history-panel{padding:22px}.history-panel h2{font-size:18px;margin-top:0}.history-panel>p{font-size:13px}.form-row{display:grid;grid-template-columns:1fr 1fr;gap:20px}.el-select{width:100%}.privacy{padding:14px 16px;background:#f1f5fb;border-radius:14px;font-size:13px;color:var(--muted);margin-bottom:18px}.progress-label{font-size:13px;margin:24px 0 10px}.question-block{margin-top:28px;background:#f8fafc;padding:22px;border-radius:18px;border:1px solid #eef2f6}.question-text,.pre-wrap{white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.8}.question-block label{display:block;font-weight:600;margin:18px 0 10px}.answer-actions{margin-top:16px;flex-wrap:wrap}.answer-actions span{font-size:12px}.feedback-section{margin-top:28px;border-top:1px solid var(--line);padding-top:18px}.feedback-title{display:flex;align-items:center;gap:10px;flex-wrap:wrap;text-align:left}.feedback-title strong{color:var(--accent)}.report{background:linear-gradient(135deg,#eff6ff 0%,#f8fafc 100%);border:1px solid #dbeafe;border-radius:18px;padding:24px;margin-top:24px}.score{font-size:44px;font-weight:800;color:var(--accent)}.score small{font-size:16px;font-weight:400}.history-item{display:flex;flex-direction:column;gap:7px;width:100%;padding:16px;margin-top:12px;text-align:left;font:inherit;background:#f8fafc;border:1.5px solid transparent;border-radius:16px;cursor:pointer;overflow-wrap:anywhere;color:var(--ink);transition:all .2s ease}.history-item span{font-size:12px;color:var(--muted)}.history-item .history-status{color:var(--accent);font-weight:600}.history-item:hover,.history-item.selected{border-color:#3b82f6;background:#eff6ff;transform:translateY(-1px);box-shadow:0 6px 16px rgba(59,130,246,.1)}.history-item:focus-visible{outline:2px solid var(--accent);outline-offset:3px}.history-item:disabled{opacity:.6;cursor:wait}.error{margin-bottom:16px}a{color:var(--accent);text-decoration:none;font-weight:500}a:hover{text-decoration:underline}
@media(max-width:1000px){.workspace{grid-template-columns:1fr}.history-panel{max-height:420px;overflow:auto}}@media(max-width:600px){.panel{padding:18px}.page-header{align-items:flex-start;flex-direction:column}h1{font-size:23px}.form-row{grid-template-columns:1fr;gap:0}.answer-actions .el-button{width:100%}.interview-page{padding:0}.session-heading{align-items:flex-start}}
</style>
