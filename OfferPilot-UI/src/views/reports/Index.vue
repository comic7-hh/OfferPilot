<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Star, StarFilled, Delete, Check, View, Hide, Download } from '@element-plus/icons-vue';
import { createPlan, getReport, listReports } from '../../api/development';
import type { InterviewReport, ReportSummary } from '../../api/development';
import {
  collectSessionWeakQuestions,
  collectSingleQuestion,
  deleteQuestionBankItem,
  listQuestionBank,
  updateQuestionBankItem,
  type QuestionBankItem
} from '../../api/questionBank';
import RadarChart from '../../components/charts/RadarChart.vue';
import ScoreTrendChart from '../../components/charts/ScoreTrendChart.vue';
import '../../assets/development.css';

const route = useRoute();
const router = useRouter();

const activeTab = ref<'reports' | 'bank'>(route.query.tab === 'bank' ? 'bank' : 'reports');

// 场次复盘报告状态
const reports = ref<ReportSummary[]>([]);
const report = ref<InterviewReport>();
const search = ref('');
const loading = ref(true);
const detailLoading = ref(false);
const generating = ref(false);
const collectingSession = ref(false);
const error = ref('');
const duration = ref(14);
const startDate = ref('');
let detailRequest = 0;

// 个人高频错题本状态
const bankLoading = ref(false);
const bankItems = ref<QuestionBankItem[]>([]);
const bankFilter = ref<'ALL' | 'TODO' | 'MASTERED'>('ALL');
const bankKeyword = ref('');
const maskSampleMode = ref(false);
const revealedIds = ref<Record<number, boolean>>({});
const noteDrafts = ref<Record<number, string>>({});
const savingNoteId = ref<number | null>(null);

const filtered = computed(() =>
  reports.value.filter(r => `${r.jobName} ${r.resumeTitle}`.toLowerCase().includes(search.value.toLowerCase()))
);
const average = computed(() =>
  reports.value.length ? Math.round(reports.value.reduce((sum, r) => sum + r.averageScore, 0) / reports.value.length) : '—'
);
const best = computed(() =>
  reports.value.length ? Math.max(...reports.value.map(r => r.averageScore)) : '—'
);
const focus = computed(
  () =>
    report.value?.questions
      .filter(q => report.value!.focusQuestions.includes(q.index))
      .sort((a, b) => a.feedback!.score - b.feedback!.score) || []
);

// 成长趋势折线图数据（按时间正序取最近 10 场）
const trendPoints = computed(() =>
  [...reports.value]
    .slice(0, 10)
    .reverse()
    .map(r => ({
      id: r.id,
      label: r.jobName,
      dateText: r.completedAt ? r.completedAt.slice(5, 10) : `#${r.id}`,
      score: r.averageScore
    }))
);

// 已收藏题目的索引映射（用于当前报告内标记收藏态）
const collectedSet = computed(() => {
  const set = new Set<string>();
  for (const item of bankItems.value) {
    set.add(`${item.sessionId}-${item.questionIndex}`);
  }
  return set;
});

const unmasteredCount = computed(() => bankItems.value.filter(i => !i.mastered).length);

const filteredBankItems = computed(() => {
  return bankItems.value.filter(item => {
    if (bankFilter.value === 'TODO' && item.mastered) return false;
    if (bankFilter.value === 'MASTERED' && !item.mastered) return false;
    if (!bankKeyword.value.trim()) return true;
    const kw = bankKeyword.value.trim().toLowerCase();
    return `${item.jobName} ${item.category} ${item.question} ${item.userNote}`.toLowerCase().includes(kw);
  });
});

function date(value: string) {
  return value ? value.replace('T', ' ').slice(0, 16) : '';
}

async function loadBank() {
  bankLoading.value = true;
  try {
    const list = await listQuestionBank();
    bankItems.value = list;
    for (const item of list) {
      noteDrafts.value[item.id] = item.userNote || '';
    }
  } catch {
    // 拦截器已统一提示
  } finally {
    bankLoading.value = false;
  }
}

async function loadDetail(id: number) {
  const token = ++detailRequest;
  detailLoading.value = true;
  error.value = '';
  report.value = undefined;
  try {
    const value = await getReport(id);
    if (token === detailRequest) report.value = value;
  } catch {
    if (token === detailRequest) error.value = '报告加载失败，请重新选择或重试。只有完成的面试可以生成报告。';
  } finally {
    if (token === detailRequest) detailLoading.value = false;
  }
}

async function reload() {
  loading.value = true;
  error.value = '';
  try {
    const [repList] = await Promise.all([listReports(), loadBank()]);
    reports.value = repList;
    const id = Number(route.query.report || reports.value[0]?.id);
    if (Number.isSafeInteger(id) && id > 0) await loadDetail(id);
  } catch {
    error.value = '报告列表加载失败，请检查连接后重试。';
  } finally {
    loading.value = false;
  }
}

watch(
  () => route.query.report,
  value => {
    const id = Number(value);
    if (Number.isSafeInteger(id) && id > 0) {
      activeTab.value = 'reports';
      loadDetail(id);
    }
  }
);

watch(
  () => route.query.tab,
  tab => {
    if (tab === 'bank') activeTab.value = 'bank';
  }
);

function selectTrendReport(id: number) {
  activeTab.value = 'reports';
  router.push({ query: { report: id } });
}

async function handleCollectSingle(questionIndex: number) {
  if (!report.value) return;
  const key = `${report.value.id}-${questionIndex}`;
  if (collectedSet.value.has(key)) {
    activeTab.value = 'bank';
    return;
  }
  try {
    await collectSingleQuestion(report.value.id, questionIndex);
    ElMessage.success('已收入个人高频错题本');
    await loadBank();
  } catch {
    // 拦截器处理
  }
}

async function handleCollectWeakFromReport() {
  if (!report.value || collectingSession.value) return;
  collectingSession.value = true;
  try {
    const res = await collectSessionWeakQuestions(report.value.id, 80);
    ElMessage.success(`已收录本场 ${res.totalSelected} 道薄弱题到错题本（新增 ${res.addedCount} 题）`);
    await loadBank();
  } catch {
    // 拦截器处理
  } finally {
    collectingSession.value = false;
  }
}

async function toggleMastered(item: QuestionBankItem) {
  try {
    const updated = await updateQuestionBankItem(item.id, { mastered: !item.mastered });
    item.mastered = updated.mastered;
    ElMessage.success(updated.mastered ? '🎉 已标记为「已掌握」' : '已移回「待攻克」队列');
  } catch {
    // 拦截器处理
  }
}

async function saveNote(item: QuestionBankItem) {
  savingNoteId.value = item.id;
  try {
    const note = noteDrafts.value[item.id] ?? '';
    const updated = await updateQuestionBankItem(item.id, { userNote: note });
    item.userNote = updated.userNote;
    ElMessage.success('复盘背诵要点已保存');
  } catch {
    // 拦截器处理
  } finally {
    savingNoteId.value = null;
  }
}

function removeBankItem(item: QuestionBankItem) {
  ElMessageBox.confirm('确定从个人错题本中移除这道题吗？', '移除确认', {
    confirmButtonText: '移除',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      await deleteQuestionBankItem(item.id);
      bankItems.value = bankItems.value.filter(i => i.id !== item.id);
      ElMessage.success('已移除');
    })
    .catch(() => {});
}

function toggleReveal(id: number) {
  revealedIds.value[id] = !revealedIds.value[id];
}

async function generate() {
  if (!report.value || generating.value) return;
  generating.value = true;
  error.value = '';
  try {
    const plan = await createPlan(report.value.id, duration.value, startDate.value || undefined);
    await router.push({ path: '/plan', query: { plan: plan.id } });
  } catch (e) {
    error.value = e instanceof Error ? e.message : '生成计划失败，请重试。';
  } finally {
    generating.value = false;
  }
}

function download() {
  if (!report.value) return;
  const r = report.value;
  const lines = [
    `# ${r.jobName} · 面试报告`,
    `简历：${r.resumeTitle}`,
    `难度：${r.difficulty}`,
    `综合得分：${r.averageScore}/100`,
    r.scoreMethod
  ];
  for (const q of r.questions)
    lines.push(
      `\n## 第 ${q.index + 1} 题 · ${q.category} · ${q.feedback!.score} 分`,
      q.question,
      ...(q.rubric ? ['\n考察要点与评分标准', q.rubric] : []),
      '\n我的回答',
      q.answer || '',
      '\n优点',
      q.feedback!.strengths,
      '\n改进建议',
      q.feedback!.improvements,
      '\n参考回答',
      q.feedback!.sampleAnswer
    );
  const url = URL.createObjectURL(new Blob([lines.join('\n\n')], { type: 'text/markdown;charset=utf-8' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = `面试报告-${r.id}.md`;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

onMounted(reload);
</script>

<template>
  <main class="growth-page" v-loading="loading">
    <!-- 顶部标题与 iOS 分段胶囊导航 -->
    <header class="growth-header">
      <div>
        <span class="eyebrow">INTERVIEW INSIGHTS · 复盘与沉淀</span>
        <h1>让每一次对答，沉淀为可量化的成长力</h1>
      </div>
      <div class="header-right-controls">
        <div class="ios-segmented">
          <button
            type="button"
            class="seg-btn"
            :class="{ active: activeTab === 'reports' }"
            @click="activeTab = 'reports'"
          >
            📊 场次复盘报告
          </button>
          <button
            type="button"
            class="seg-btn"
            :class="{ active: activeTab === 'bank' }"
            @click="activeTab = 'bank'"
          >
            📓 个人高频错题本
            <span v-if="unmasteredCount > 0" class="seg-badge">{{ unmasteredCount }}</span>
          </button>
        </div>
        <el-button type="primary" round @click="router.push('/interview')">开启新面试</el-button>
      </div>
    </header>

    <div v-if="error" class="error-row" role="alert">
      <el-alert :title="error" type="error" :closable="false" show-icon />
      <el-button round @click="reload">重试</el-button>
    </div>

    <!-- ==================== TAB 1: 场次复盘报告 ==================== -->
    <template v-if="activeTab === 'reports'">
      <div class="growth-metrics" aria-label="最近报告统计">
        <div class="growth-panel">
          <span class="label">已完成模拟面试</span>
          <strong class="value">{{ reports.length }} <small class="unit-sm">场</small></strong>
        </div>
        <div class="growth-panel">
          <span class="label">历史平均得分</span>
          <strong class="value">{{ average }}</strong>
        </div>
        <div class="growth-panel">
          <span class="label">最高实战得分</span>
          <strong class="value">{{ best }}</strong>
        </div>
        <div class="growth-panel">
          <span class="label">错题本待攻克</span>
          <strong class="value" style="cursor:pointer;" @click="activeTab = 'bank'">
            {{ unmasteredCount }} <small class="unit-sm">题 →</small>
          </strong>
        </div>
      </div>

      <!-- 历次得分成长趋势折线图 -->
      <section v-if="reports.length > 0" class="growth-panel trend-banner-panel">
        <div class="section-head" style="margin-bottom: 10px;">
          <div>
            <h2>📈 历次模拟面试得分成长曲线</h2>
            <p class="muted" style="margin: 2px 0 0; font-size: 13px;">点击任意场次圆点可直接切换查看该场详细复盘报告</p>
          </div>
        </div>
        <ScoreTrendChart :points="trendPoints" :active-id="report?.id" @select="selectTrendReport" />
      </section>

      <el-empty v-if="!loading && !reports.length && !report && !error" description="完成一场模拟面试后，这里将生成能力雷达图与复盘报告">
        <el-button type="primary" round @click="router.push('/interview')">去模拟面试</el-button>
      </el-empty>

      <div v-else class="growth-grid">
        <aside class="growth-panel" aria-label="报告列表">
          <h2>我的报告</h2>
          <el-input v-model="search" clearable placeholder="搜索岗位或简历" aria-label="搜索报告" />
          <div class="growth-list">
            <button
              v-for="r in filtered"
              :key="r.id"
              class="growth-record"
              :class="{ selected: r.id === report?.id }"
              :disabled="generating"
              @click="router.push({ query: { report: r.id } })"
            >
              <strong>{{ r.jobName }}</strong>
              <span>{{ r.resumeTitle }}</span>
              <span>{{ date(r.completedAt) }} · {{ r.difficulty }}</span>
              <span>综合得分 {{ r.averageScore }} / 100 · {{ r.questionCount }} 题</span>
            </button>
            <p v-if="!filtered.length" class="muted">没有匹配的报告</p>
          </div>
        </aside>

        <div class="growth-content" v-loading="detailLoading">
          <template v-if="report">
            <section class="growth-panel">
              <div class="section-head">
                <div>
                  <h2>{{ report.jobName }}</h2>
                  <p class="muted" style="margin: 4px 0 0;">
                    {{ report.resumeTitle }} · {{ report.difficulty }} · 共 {{ report.questionCount }} 题
                  </p>
                </div>
                <div class="growth-actions">
                  <el-button round :loading="collectingSession" @click="handleCollectWeakFromReport">
                    📓 一键收录本场薄弱题
                  </el-button>
                  <el-button :icon="Download" round @click="download">导出报告</el-button>
                </div>
              </div>

              <div class="radar-overview-grid">
                <div class="radar-left">
                  <div class="report-score">
                    <strong>{{ report.averageScore }}</strong>
                    <span>/ 100 · 综合得分</span>
                  </div>
                  <p class="notice">{{ report.scoreMethod }}</p>
                  <div v-for="c in report.categories" :key="c.name" class="category">
                    <div>
                      <span>{{ c.name }} · {{ c.questionCount }} 题</span>
                      <strong>{{ c.score }} 分</strong>
                    </div>
                    <el-progress :percentage="c.score" :show-text="false" :stroke-width="9" />
                  </div>
                </div>
                <div class="radar-right">
                  <span class="radar-caption">多维考察能力雷达图</span>
                  <RadarChart :items="report.categories" :average-score="report.averageScore" />
                </div>
              </div>
            </section>

            <section class="growth-panel">
              <h2>优先复盘</h2>
              <p class="muted">按本场得分从低到高，选取最多 3 道题作为优先攻克重点。</p>
              <article v-for="q in focus" :key="q.index" class="focus-item">
                <div class="focus-head">
                  <h3>第 {{ q.index + 1 }} 题 · {{ q.category }} · {{ q.feedback!.score }} 分</h3>
                  <el-button
                    size="small"
                    round
                    :type="collectedSet.has(`${report.id}-${q.index}`) ? 'success' : 'primary'"
                    plain
                    @click="handleCollectSingle(q.index)"
                  >
                    {{ collectedSet.has(`${report.id}-${q.index}`) ? '✓ 已在错题本' : '+ 收入错题本' }}
                  </el-button>
                </div>
                <p class="pre-wrap">{{ q.feedback!.improvements }}</p>
              </article>
            </section>

            <section class="growth-panel">
              <h2>逐题反馈与评分标准</h2>
              <el-collapse>
                <el-collapse-item v-for="q in report.questions" :key="q.index" :name="q.index">
                  <template #title>
                    <div class="collapse-title-row">
                      <span>
                        第 {{ q.index + 1 }} 题{{ q.isFollowUp ? ' [追问]' : '' }} · {{ q.category }} ·
                        <strong style="color:#2563eb;">{{ q.feedback!.score }} 分</strong>
                      </span>
                      <el-button
                        size="small"
                        round
                        plain
                        :icon="collectedSet.has(`${report.id}-${q.index}`) ? StarFilled : Star"
                        :type="collectedSet.has(`${report.id}-${q.index}`) ? 'success' : 'default'"
                        @click.stop="handleCollectSingle(q.index)"
                      >
                        {{ collectedSet.has(`${report.id}-${q.index}`) ? '已收藏' : '收入错题本' }}
                      </el-button>
                    </div>
                  </template>
                  <h3 class="pre-wrap">{{ q.question }}</h3>
                  <template v-if="q.rubric">
                    <h4>考察要点与评分依据</h4>
                    <p class="pre-wrap notice">{{ q.rubric }}</p>
                  </template>
                  <h4>我的回答</h4>
                  <p class="pre-wrap muted">{{ q.answer }}</p>
                  <h4>做得好的地方</h4>
                  <p class="pre-wrap">{{ q.feedback!.strengths }}</p>
                  <h4>改进建议</h4>
                  <p class="pre-wrap">{{ q.feedback!.improvements }}</p>
                  <h4>参考回答</h4>
                  <p class="pre-wrap">{{ q.feedback!.sampleAnswer }}</p>
                </el-collapse-item>
              </el-collapse>
            </section>

            <section class="growth-panel">
              <h2>把反馈变成学习计划</h2>
              <p class="muted">依据本场逐题建议安排复盘、专项练习和表达复测，低分题优先。同一报告再次生成会打开已有计划。</p>
              <el-form label-position="top">
                <div class="plan-setup">
                  <el-form-item label="计划周期">
                    <el-select v-model="duration" aria-label="计划周期" :disabled="generating">
                      <el-option v-for="d in [7, 14, 30]" :key="d" :label="`${d} 天`" :value="d" />
                    </el-select>
                  </el-form-item>
                  <el-form-item label="开始日期（可选）">
                    <el-date-picker
                      v-model="startDate"
                      type="date"
                      value-format="YYYY-MM-DD"
                      placeholder="默认今天"
                      aria-label="开始日期"
                      :disabled="generating"
                    />
                  </el-form-item>
                </div>
              </el-form>
              <el-button type="primary" round :loading="generating" @click="generate">生成或查看学习计划</el-button>
            </section>
          </template>
        </div>
      </div>
    </template>

    <!-- ==================== TAB 2: 个人高频错题本 ==================== -->
    <section v-else class="question-bank-section" v-loading="bankLoading">
      <div class="growth-panel bank-toolbar-panel">
        <div class="bank-filters">
          <el-radio-group v-model="bankFilter">
            <el-radio-button value="ALL">全部 ({{ bankItems.length }})</el-radio-button>
            <el-radio-button value="TODO">待攻克 ({{ unmasteredCount }})</el-radio-button>
            <el-radio-button value="MASTERED">已掌握 ({{ bankItems.length - unmasteredCount }})</el-radio-button>
          </el-radio-group>

          <el-input
            v-model="bankKeyword"
            clearable
            placeholder="搜索岗位、考察点、题目或笔记…"
            style="width: 280px;"
          />
        </div>

        <div class="mask-switch-box">
          <el-icon><Hide v-if="maskSampleMode" /><View v-else /></el-icon>
          <span>自测遮挡参考答案</span>
          <el-switch v-model="maskSampleMode" />
        </div>
      </div>

      <el-empty
        v-if="!bankLoading && !filteredBankItems.length"
        description="错题本暂无匹配题目 · 可在模拟面试或复盘报告中点击「收入错题本」沉淀薄弱题"
      >
        <el-button v-if="reports.length" type="primary" round @click="activeTab = 'reports'">
          从历史报告中挑选错题
        </el-button>
      </el-empty>

      <div v-else class="bank-cards-grid">
        <article
          v-for="item in filteredBankItems"
          :key="item.id"
          class="growth-panel bank-card"
          :class="{ mastered: item.mastered }"
        >
          <div class="bank-card-head">
            <div class="bank-tags">
              <span class="job-chip">{{ item.jobName }}</span>
              <span class="cat-chip">{{ item.category }}</span>
              <span v-if="item.isFollowUp" class="follow-chip">🔥 深挖追问</span>
              <span class="score-pill">原得分 {{ item.sourceScore }} 分</span>
            </div>

            <div class="bank-head-actions">
              <el-button
                size="small"
                round
                :type="item.mastered ? 'success' : 'primary'"
                :plain="!item.mastered"
                :icon="Check"
                @click="toggleMastered(item)"
              >
                {{ item.mastered ? '已掌握' : '标记掌握' }}
              </el-button>
              <el-button
                size="small"
                circle
                type="danger"
                plain
                :icon="Delete"
                aria-label="移除错题"
                @click="removeBankItem(item)"
              />
            </div>
          </div>

          <h3 class="bank-question pre-wrap">{{ item.question }}</h3>

          <div class="bank-compare-row">
            <div class="compare-box">
              <span class="box-label">我的当时回答</span>
              <p class="pre-wrap muted">{{ item.userAnswer || '—' }}</p>
            </div>
            <div class="compare-box warn">
              <span class="box-label">AI 指出的改进点</span>
              <p class="pre-wrap">{{ item.improvements || '—' }}</p>
            </div>
          </div>

          <!-- 参考高分回答（支持自测遮挡模式） -->
          <div class="sample-box">
            <div class="sample-head">
              <span class="box-label primary">✨ 参考高分回答思路</span>
              <el-button
                v-if="maskSampleMode"
                size="small"
                text
                type="primary"
                @click="toggleReveal(item.id)"
              >
                {{ revealedIds[item.id] ? '重新遮挡' : '👁 先默背一遍，点击揭晓答案' }}
              </el-button>
            </div>
            <p
              class="pre-wrap sample-content"
              :class="{ blurred: maskSampleMode && !revealedIds[item.id] }"
              @click="maskSampleMode && !revealedIds[item.id] && toggleReveal(item.id)"
            >
              {{ item.sampleAnswer }}
            </p>
          </div>

          <!-- 个人背诵要点笔记 -->
          <div class="note-editor-row">
            <el-input
              v-model="noteDrafts[item.id]"
              type="textarea"
              :autosize="{ minRows: 1, maxRows: 4 }"
              maxlength="2000"
              placeholder="📝 写下你结合自己项目经历提炼的背诵关键词或复盘心得…"
            />
            <el-button
              round
              size="small"
              type="primary"
              plain
              :loading="savingNoteId === item.id"
              @click="saveNote(item)"
            >
              保存笔记
            </el-button>
          </div>
        </article>
      </div>
    </section>
  </main>
</template>

<style scoped>
.header-right-controls {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.ios-segmented {
  display: inline-flex;
  background: var(--ios-fill-tertiary);
  padding: 3.5px;
  border-radius: 999px;
  gap: 3px;
}
.seg-btn {
  border: none;
  background: transparent;
  padding: 7px 17px;
  border-radius: 999px;
  font-size: 13.5px;
  font-weight: 600;
  color: rgba(60, 60, 67, 0.76);
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  transition: transform 0.25s var(--ios-spring-bouncy), background-color 0.22s var(--ios-spring), color 0.2s ease, box-shadow 0.22s var(--ios-spring);
}
.seg-btn:active {
  transform: scale(0.95);
}
.seg-btn.active {
  background: #ffffff;
  color: #000000;
  box-shadow: 0 3px 8px rgba(0, 0, 0, 0.12), 0 1px 2px rgba(0, 0, 0, 0.04);
}
.seg-badge {
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--ios-red);
  color: #ffffff;
  font-size: 11px;
  font-weight: 700;
}

.growth-metrics {
  grid-template-columns: repeat(4, minmax(0, 1fr)) !important;
}
.unit-sm {
  font-size: 14px;
  font-weight: 500;
  color: #64748b;
}
.trend-banner-panel {
  margin-bottom: 22px;
}

.radar-overview-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.2fr) minmax(240px, 0.8fr);
  gap: 24px;
  align-items: center;
  margin-top: 12px;
}
.radar-right {
  background: #f8fafc;
  border: 1px solid #eef2f6;
  border-radius: 20px;
  padding: 16px;
  display: flex;
  flex-direction: column;
  align-items: center;
}
.radar-caption {
  font-size: 12.5px;
  font-weight: 700;
  color: #475569;
  margin-bottom: 6px;
}

.report-score {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin: 8px 0 14px;
}
.report-score strong {
  font-size: 50px;
  color: var(--growth-accent);
}
.report-score span {
  color: var(--growth-muted);
}
.category {
  margin: 14px 0;
}
.category > div:first-child {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  font-size: 13.5px;
  margin-bottom: 8px;
}
.focus-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-bottom: 6px;
}
.focus-head h3 {
  margin: 0 !important;
  font-size: 15px;
}
.collapse-title-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
  padding-right: 12px;
  gap: 10px;
}
.plan-setup {
  display: flex;
  gap: 24px;
  flex-wrap: wrap;
}
.plan-setup .el-select {
  width: 150px;
}

/* 个人错题本样式 */
.question-bank-section {
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.bank-toolbar-panel {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  padding: 16px 22px;
}
.bank-filters {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.mask-switch-box {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #475569;
  background: #f8fafc;
  padding: 6px 14px;
  border-radius: 999px;
  border: 1px solid #e2e8f0;
}

.bank-cards-grid {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.bank-card {
  display: flex;
  flex-direction: column;
  gap: 14px;
  transition: all 0.22s ease;
}
.bank-card.mastered {
  background: #fcfefd;
  border-color: #d1fae5;
}
.bank-card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.bank-tags {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.job-chip {
  padding: 4px 12px;
  border-radius: 999px;
  background: #eff6ff;
  color: #1d4ed8;
  font-size: 12px;
  font-weight: 700;
}
.cat-chip {
  padding: 3px 10px;
  border-radius: 999px;
  background: #f1f5f9;
  color: #475569;
  font-size: 12px;
  font-weight: 600;
}
.follow-chip {
  padding: 3px 10px;
  border-radius: 999px;
  background: #fffbeb;
  color: #d97706;
  font-size: 12px;
  font-weight: 600;
}
.score-pill {
  font-size: 12px;
  color: #64748b;
  font-weight: 600;
}
.bank-head-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
.bank-question {
  margin: 0;
  font-size: 16px;
  color: #0f172a;
}

.bank-compare-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.compare-box {
  background: #f8fafc;
  border: 1px solid #eef2f6;
  border-radius: 16px;
  padding: 12px 15px;
  font-size: 13px;
}
.compare-box.warn {
  background: #fffdf7;
  border-color: #fef3c7;
}
.box-label {
  display: inline-block;
  font-size: 12px;
  font-weight: 700;
  color: #475569;
  margin-bottom: 6px;
}
.box-label.primary {
  color: #1d4ed8;
}

.sample-box {
  background: #eff6ff;
  border: 1px solid #dbeafe;
  border-radius: 16px;
  padding: 14px 16px;
  font-size: 13.5px;
}
.sample-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 4px;
}
.sample-content {
  margin: 0;
  color: #1e3a8a;
  transition: filter 0.25s ease;
}
.sample-content.blurred {
  filter: blur(6px);
  user-select: none;
  cursor: pointer;
}

.note-editor-row {
  display: flex;
  align-items: flex-end;
  gap: 10px;
}

@media (max-width: 900px) {
  .growth-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)) !important; }
  .radar-overview-grid, .bank-compare-row { grid-template-columns: 1fr; }
}
</style>
