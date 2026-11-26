<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { createPlan, getReport, listReports } from '../../api/development';
import type { InterviewReport, ReportSummary } from '../../api/development';
import '../../assets/development.css';

const route = useRoute(), router = useRouter();
const reports = ref<ReportSummary[]>([]), report = ref<InterviewReport>();
const search = ref(''), loading = ref(true), detailLoading = ref(false), generating = ref(false), error = ref('');
const duration = ref(14), startDate = ref('');
let detailRequest = 0;
const filtered = computed(() => reports.value.filter(r => `${r.jobName} ${r.resumeTitle}`.toLowerCase().includes(search.value.toLowerCase())));
const average = computed(() => reports.value.length ? Math.round(reports.value.reduce((sum, r) => sum + r.averageScore, 0) / reports.value.length) : '—');
const best = computed(() => reports.value.length ? Math.max(...reports.value.map(r => r.averageScore)) : '—');
const focus = computed(() => report.value?.questions.filter(q => report.value!.focusQuestions.includes(q.index)).sort((a,b) => a.feedback!.score - b.feedback!.score) || []);
function date(value: string) { return value.replace('T', ' ').slice(0,16); }
async function loadDetail(id: number) {
  const token = ++detailRequest; detailLoading.value = true; error.value = ''; report.value = undefined;
  try { const value = await getReport(id); if (token === detailRequest) report.value = value; }
  catch { if (token === detailRequest) error.value = '报告加载失败，请重新选择或重试。只有完成的面试可以生成报告。'; }
  finally { if (token === detailRequest) detailLoading.value = false; }
}
async function reload() {
  loading.value = true; error.value = '';
  try {
    reports.value = await listReports();
    const id = Number(route.query.report || reports.value[0]?.id);
    if (Number.isSafeInteger(id) && id > 0) await loadDetail(id);
  } catch { error.value = '报告列表加载失败，请检查连接后重试。'; }
  finally { loading.value = false; }
}
watch(() => route.query.report, value => { const id = Number(value); if (Number.isSafeInteger(id) && id > 0) loadDetail(id); });
async function generate() {
  if (!report.value || generating.value) return;
  generating.value = true; error.value = '';
  try { const plan = await createPlan(report.value.id, duration.value, startDate.value || undefined); await router.push({ path:'/plan', query:{ plan:plan.id } }); }
  catch (e) { error.value = e instanceof Error ? e.message : '生成计划失败，请重试。'; }
  finally { generating.value = false; }
}
function download() {
  if (!report.value) return;
  const r = report.value;
  const lines = [`# ${r.jobName} · 面试报告`, `简历：${r.resumeTitle}`, `难度：${r.difficulty}`, `综合得分：${r.averageScore}/100`, r.scoreMethod];
  for (const q of r.questions) lines.push(`\n## 第 ${q.index+1} 题 · ${q.category} · ${q.feedback!.score} 分`, q.question,
    ...(q.rubric ? ['\n考察要点与评分标准', q.rubric] : []),
    '\n我的回答', q.answer || '', '\n优点', q.feedback!.strengths, '\n改进建议', q.feedback!.improvements, '\n参考回答', q.feedback!.sampleAnswer);
  const url = URL.createObjectURL(new Blob([lines.join('\n\n')], {type:'text/markdown;charset=utf-8'}));
  const a = document.createElement('a'); a.href = url; a.download = `面试报告-${r.id}.md`; a.click(); setTimeout(() => URL.revokeObjectURL(url), 1000);
}
onMounted(reload);
</script>

<template>
  <main class="growth-page" v-loading="loading">
    <header class="growth-header"><div><span class="eyebrow">INTERVIEW INSIGHTS · 面试报告</span><h1>让每一次回答，都成为进步的线索</h1><p class="muted">从已完成的面试中复盘表现，把改进建议变成下一步行动。</p></div>
      <el-button type="primary" @click="router.push('/interview')">开始新的面试</el-button></header>
    <div v-if="error" class="error-row" role="alert"><el-alert :title="error" type="error" :closable="false" show-icon/><el-button @click="reload">重试</el-button></div>
    <div class="growth-metrics" aria-label="最近报告统计">
      <div class="growth-panel"><span class="label">已完成面试 · 最近 100 场</span><strong class="value">{{ reports.length }}</strong></div>
      <div class="growth-panel"><span class="label">平均得分</span><strong class="value">{{ average }}</strong></div>
      <div class="growth-panel"><span class="label">最高得分</span><strong class="value">{{ best }}</strong></div>
    </div>
    <el-empty v-if="!loading && !reports.length && !report && !error" description="完成一场面试后，这里会生成你的报告"><el-button type="primary" @click="router.push('/interview')">去模拟面试</el-button></el-empty>
    <div v-else class="growth-grid">
      <aside class="growth-panel" aria-label="报告列表"><h2>我的报告</h2><el-input v-model="search" clearable placeholder="搜索岗位或简历" aria-label="搜索报告"/>
        <div class="growth-list"><button v-for="r in filtered" :key="r.id" class="growth-record" :class="{selected:r.id===report?.id}" :disabled="generating" @click="router.push({query:{report:r.id}})">
          <strong>{{ r.jobName }}</strong><span>{{ r.resumeTitle }}</span><span>{{ date(r.completedAt) }} · {{ r.difficulty }}</span><span>综合得分 {{ r.averageScore }} / 100 · {{ r.questionCount }} 题</span>
        </button><p v-if="!filtered.length" class="muted">没有匹配的报告</p></div>
      </aside>
      <div class="growth-content" v-loading="detailLoading">
        <template v-if="report">
          <section class="growth-panel"><div class="section-head"><h2>{{ report.jobName }}</h2><el-button @click="download">导出报告</el-button></div>
            <p class="muted">{{ report.resumeTitle }} · {{ report.difficulty }} · {{ report.questionCount }} 题</p>
            <div class="report-score"><strong>{{ report.averageScore }}</strong><span>/ 100 · 综合得分</span></div>
            <p class="notice">{{ report.scoreMethod }}</p>
            <h3>考察方向表现</h3><div v-for="c in report.categories" :key="c.name" class="category"><div><span>{{ c.name }} · {{ c.questionCount }} 题</span><strong>{{ c.score }} 分</strong></div><el-progress :percentage="c.score" :show-text="false" :stroke-width="9"/></div>
          </section>
          <section class="growth-panel"><h2>优先复盘</h2><p class="muted">按本场得分从低到高，选取最多 3 道题作为练习重点。</p>
            <article v-for="q in focus" :key="q.index" class="focus-item"><h3>第 {{ q.index+1 }} 题 · {{ q.category }} · {{ q.feedback!.score }} 分</h3><p class="pre-wrap">{{ q.feedback!.improvements }}</p></article>
          </section>
          <section class="growth-panel"><h2>逐题反馈</h2><el-collapse><el-collapse-item v-for="q in report.questions" :key="q.index" :name="q.index" :title="`第 ${q.index+1} 题${q.isFollowUp ? ' [追问]' : ''} · ${q.category} · ${q.feedback!.score} 分`">
            <h3 class="pre-wrap">{{ q.question }}</h3><template v-if="q.rubric"><h4>考察要点与评分依据</h4><p class="pre-wrap notice">{{ q.rubric }}</p></template><h4>我的回答</h4><p class="pre-wrap muted">{{ q.answer }}</p><h4>做得好的地方</h4><p class="pre-wrap">{{ q.feedback!.strengths }}</p><h4>改进建议</h4><p class="pre-wrap">{{ q.feedback!.improvements }}</p><h4>参考回答</h4><p class="pre-wrap">{{ q.feedback!.sampleAnswer }}</p>
          </el-collapse-item></el-collapse></section>
          <section class="growth-panel"><h2>把反馈变成学习计划</h2><p class="muted">依据本场逐题建议安排复盘、专项练习和表达复测，低分题优先。同一报告再次生成会打开已有计划。</p>
            <el-form label-position="top"><div class="plan-setup"><el-form-item label="计划周期"><el-select v-model="duration" aria-label="计划周期" :disabled="generating"><el-option v-for="d in [7,14,30]" :key="d" :label="`${d} 天`" :value="d"/></el-select></el-form-item>
              <el-form-item label="开始日期（可选）"><el-date-picker v-model="startDate" type="date" value-format="YYYY-MM-DD" placeholder="默认今天" aria-label="开始日期" :disabled="generating"/></el-form-item></div></el-form>
            <el-button type="primary" :loading="generating" @click="generate">生成或查看学习计划</el-button>
          </section>
        </template>
      </div>
    </div>
  </main>
</template>

<style scoped>
.report-score{display:flex;align-items:baseline;gap:12px;margin:20px 0}.report-score strong{font-size:52px;color:var(--growth-accent)}.report-score span{color:var(--growth-muted)}.category{margin:18px 0}.category>div:first-child{display:flex;justify-content:space-between;gap:12px;font-size:14px;margin-bottom:10px}.focus-item{border-left:3px solid #b8cff5;padding-left:16px;margin-top:22px}.focus-item h3{font-size:15px}.plan-setup{display:flex;gap:24px;flex-wrap:wrap}.plan-setup .el-select{width:150px}
</style>
