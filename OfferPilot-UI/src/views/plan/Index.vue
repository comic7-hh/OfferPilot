<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { completeTask, getPlan, listPlans } from '../../api/development';
import type { LearningPlan, LearningTask } from '../../api/development';
import '../../assets/development.css';

const route = useRoute(), router = useRouter();
const plans = ref<LearningPlan[]>([]), plan = ref<LearningPlan>();
const loading = ref(true), detailLoading = ref(false), saving = ref(false), error = ref(''), filter = ref('all');
let detailRequest = 0;
// Match the server's calendar day; ISO dates compare lexically without timezone conversion.
const today = () => new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Shanghai',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date());
const overdue = (task: LearningTask) => !task.completed && task.dueDate < today();
const percentage = computed(() => plan.value?.totalTasks ? Math.round(100*plan.value.completedTasks/plan.value.totalTasks) : 0);
const filtered = computed(() => (plan.value?.tasks || []).filter(task => filter.value==='all' || (filter.value==='pending' && !task.completed) || (filter.value==='completed' && task.completed) || (filter.value==='overdue' && overdue(task))));
const groups = computed(() => {
  const map = new Map<string, LearningTask[]>();
  for (const task of filtered.value) { if (!map.has(task.dueDate)) map.set(task.dueDate, []); map.get(task.dueDate)!.push(task); }
  return [...map].sort((a,b) => a[0].localeCompare(b[0]));
});
async function loadDetail(id: number) {
  const token = ++detailRequest; detailLoading.value = true; error.value = ''; plan.value = undefined;
  try { const value = await getPlan(id); if (token===detailRequest) { plan.value=value; filter.value='all'; } }
  catch { if (token===detailRequest) error.value='学习计划加载失败，请重新选择或重试。'; }
  finally { if (token===detailRequest) detailLoading.value=false; }
}
async function reload() {
  loading.value=true; error.value='';
  try {
    plans.value=await listPlans();
    const id=Number(route.query.plan || plans.value[0]?.id);
    if (Number.isSafeInteger(id) && id>0) await loadDetail(id);
  } catch { error.value='计划列表加载失败，请检查连接后重试。'; }
  finally { loading.value=false; }
}
watch(() => route.query.plan, value => {const id=Number(value); if(Number.isSafeInteger(id)&&id>0) loadDetail(id);});
async function toggle(task: LearningTask, done: boolean) {
  if(!plan.value || saving.value) return;
  saving.value=true; error.value='';
  const id=plan.value.id;
  const previous=task.completed;
  task.completed=done;
  try {
    const value=await completeTask(id,task.id,done);
    if(plan.value?.id===id) plan.value=value;
    plans.value=plans.value.map(p => p.id===value.id ? {...value,tasks:null} : p);
  } catch {
    task.completed=previous;
    error.value='任务状态保存失败，页面保留上次已保存状态；请重试或刷新确认。';
  }
  finally { saving.value=false; }
}
onMounted(reload);
</script>

<template>
  <main class="growth-page" v-loading="loading">
    <header class="growth-header"><div><span class="eyebrow">GROWTH ROADMAP · 学习计划</span><h1>把薄弱点，变成每天的一小步</h1><p class="muted">从面试反馈出发，复盘、练习、复测，让进步有迹可循。</p></div>
      <el-button type="primary" @click="router.push('/reports')">从面试报告生成计划</el-button></header>
    <div v-if="error" class="error-row" role="alert"><el-alert :title="error" type="error" :closable="false" show-icon/><el-button :disabled="saving" @click="reload">重试</el-button></div>
    <el-empty v-if="!loading && !plans.length && !plan && !error" description="还没有学习计划，先从一份已完成的面试报告开始"><el-button type="primary" @click="router.push('/reports')">查看面试报告</el-button></el-empty>
    <div v-else class="growth-grid">
      <aside class="growth-panel" aria-label="学习计划列表"><h2>我的计划</h2><p class="muted">最近 50 份 · 进度自动保存</p>
        <div class="growth-list"><button v-for="p in plans" :key="p.id" class="growth-record" :class="{selected:p.id===plan?.id}" :disabled="saving" @click="router.push({query:{plan:p.id}})">
          <strong>{{ p.title }}</strong><span>{{ p.startDate }} 开始 · {{ p.durationDays }} 天</span><span>{{ p.status==='COMPLETED' ? '已完成' : '进行中' }} · {{ p.completedTasks }}/{{ p.totalTasks }} 项</span><span v-if="p.overdueTasks">{{ p.overdueTasks }} 项待补做</span>
        </button></div>
      </aside>
      <div class="growth-content" v-loading="detailLoading">
        <template v-if="plan">
          <section class="growth-panel"><div class="section-head"><h2>{{ plan.title }}</h2><el-tag :type="plan.status==='COMPLETED'?'success':'primary'">{{ plan.status==='COMPLETED'?'全部完成':'进行中' }}</el-tag></div>
            <p class="muted">{{ plan.startDate }} 开始 · {{ plan.durationDays }} 天 · 按原题得分安排，每题三轮练习</p>
            <el-progress :percentage="percentage" :stroke-width="10"/>
            <p>{{ plan.completedTasks }} / {{ plan.totalTasks }} 项已完成<span v-if="plan.overdueTasks"> · {{ plan.overdueTasks }} 项已过计划日期，可继续补做</span></p>
            <div class="growth-actions"><el-button @click="router.push({path:'/reports',query:{report:plan.sessionId}})">查看来源报告</el-button><el-button v-if="plan.status==='COMPLETED'" type="primary" @click="router.push('/interview')">再来一场面试，检验提升</el-button></div>
          </section>
          <section class="growth-panel"><div class="section-head"><h2>每日行动</h2><el-select v-model="filter" aria-label="筛选学习任务" style="width:160px"><el-option label="全部任务" value="all"/><el-option label="待完成" value="pending"/><el-option label="已完成" value="completed"/><el-option label="已过期未完成" value="overdue"/></el-select></div>
            <p class="notice">任务根据原有 AI 反馈整理，不额外调用模型。勾选表示自我验收完成；原面试得分保持不变。日期按北京时间显示。</p>
            <el-empty v-if="!filtered.length" description="当前筛选下没有任务" :image-size="70"/>
            <section v-for="[day,items] in groups" :key="day" class="task-day"><h3>{{ day }}</h3>
              <article v-for="task in items" :key="task.id" class="task-card" :class="{done:task.completed}">
                <el-checkbox :model-value="task.completed" :disabled="saving" :aria-label="`${task.completed?'取消完成':'完成'}任务：${task.title}，原第${task.questionIndex+1}题`" @change="toggle(task, Boolean($event))"><span class="task-title">{{ task.title }}</span></el-checkbox>
                <div class="task-meta"><el-tag size="small" :type="task.sourceScore<60?'warning':'info'">原第 {{ task.questionIndex+1 }} 题 · {{ task.sourceScore }} 分</el-tag><span v-if="task.completed">已完成</span><span v-else-if="overdue(task)">待补做</span><span v-else>待完成</span></div>
                <el-collapse><el-collapse-item :name="task.id" title="查看练习要求"><p class="pre-wrap">{{ task.instructions }}</p></el-collapse-item></el-collapse>
              </article>
            </section>
          </section>
        </template>
      </div>
    </div>
  </main>
</template>

<style scoped>
.task-day{margin-top:24px}.task-day>h3{font-size:14px;color:var(--growth-muted)}.task-card{border:.5px solid rgba(60,60,67,.1);background:rgba(255,255,255,.9);border-radius:18px;padding:16px 18px;margin-top:12px;box-shadow:0 3px 12px rgba(0,0,0,.025);transition:transform .3s var(--ios-spring-bouncy),border-color .2s ease,background-color .2s ease}.task-card:hover{border-color:rgba(0,122,255,.32);transform:translateY(-1.5px)}.task-card.done{background:rgba(118,118,128,.05)}.task-card.done .task-title{text-decoration:line-through;color:var(--growth-muted)}.task-meta{display:flex;align-items:center;gap:14px;margin:8px 0 12px;font-size:12px;color:var(--growth-muted)}.task-title{white-space:normal;overflow-wrap:anywhere;font-weight:600;color:var(--growth-ink)}.task-card :deep(.el-checkbox){height:auto;min-height:44px;max-width:100%;align-items:flex-start}.task-card :deep(.el-checkbox__input){margin-top:4px}.task-card :deep(.el-checkbox__label){white-space:normal}.task-card :deep(.el-collapse-item__header){min-height:44px}
</style>
