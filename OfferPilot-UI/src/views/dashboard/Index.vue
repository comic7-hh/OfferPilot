<script setup lang="ts">
import { ref, onMounted, computed } from 'vue';
import { useRouter } from 'vue-router';
import { 
  Upload, 
  Connection, 
  VideoPlay, 
  ArrowRight
} from '@element-plus/icons-vue';

import { listJobs } from '../../api/jobs';
import { listResumes } from '../../api/resume';
import { listInterviews } from '../../api/interview';
import type { InterviewSummary } from '../../api/interview';
import ScoreTrendChart from '../../components/charts/ScoreTrendChart.vue';

const router = useRouter();
const loading = ref(true);

const userName = ref('求职者');
const resumesList = ref<any[]>([]);
const jobsList = ref<any[]>([]);
const interviewsList = ref<InterviewSummary[]>([]);
const latestJob = ref<any>(null);
const activeInterview = ref<InterviewSummary | null>(null);

// 动态时间问候语
const greetingText = computed(() => {
  const hour = new Date().getHours();
  if (hour < 6) return '夜深了';
  if (hour < 12) return '早上好';
  if (hour < 14) return '中午好';
  if (hour < 18) return '下午好';
  return '晚上好';
});

// 计算求职准备度指标
const resumeCompleteness = computed(() => {
  if (resumesList.value.length === 0) return 0;
  const first = resumesList.value[0];
  let parsed: any = {};
  try {
    parsed = typeof first.parsedContent === 'string' ? JSON.parse(first.parsedContent || '{}') : (first.parsedContent || {});
  } catch(e) {}
  let score = 50; // 基础简历得分
  if (parsed['姓名'] || parsed['name']) score += 10;
  if (parsed['教育背景'] || parsed['学历'] || parsed['education']) score += 15;
  if (parsed['工作经历'] || parsed['项目经历'] || parsed['projects']) score += 15;
  if (parsed['核心技能'] || parsed['技能特长'] || parsed['skills']) score += 10;
  return Math.min(score, 100);
});

const stageLabelMap: Record<string, string> = {
  PENDING: '待投递',
  APPLIED: '已投递',
  WRITTEN_TEST: '笔试/测评',
  INTERVIEWING: '面试中',
  OFFER: '已拿 Offer',
  REJECTED: '已结束'
};

const jobMatchRate = computed(() => {
  if (jobsList.value.length === 0) return 0;
  const evaluatedScores: number[] = [];
  for (const job of jobsList.value) {
    try {
      const parsed = typeof job.parsedJd === 'string' ? JSON.parse(job.parsedJd || '{}') : (job.parsedJd || {});
      if (typeof parsed['最近匹配度'] === 'number' && parsed['最近匹配度'] >= 0) {
        evaluatedScores.push(parsed['最近匹配度']);
      }
    } catch {}
  }
  if (evaluatedScores.length > 0) {
    return Math.round(evaluatedScores.reduce((a, b) => a + b, 0) / evaluatedScores.length);
  }
  // 若尚未进行 AI 深度评估，则基于简历技能栈与最新岗位核心技能的真实交集计算初始匹配分
  if (resumesList.value.length > 0 && latestJob.value?.coreSkills?.length > 0) {
    try {
      const rParsed = typeof resumesList.value[0].parsedContent === 'string'
        ? JSON.parse(resumesList.value[0].parsedContent || '{}')
        : (resumesList.value[0].parsedContent || {});
      const userSkills: string[] = Array.isArray(rParsed['技能栈']) ? rParsed['技能栈'] : [];
      const resumeText = JSON.stringify(rParsed).toLowerCase();
      const jobSkills: string[] = latestJob.value.coreSkills;
      const matched = jobSkills.filter(s =>
        resumeText.includes(String(s).toLowerCase()) ||
        userSkills.some(u => String(u).toLowerCase().includes(String(s).toLowerCase()))
      ).length;
      return Math.min(95, Math.max(45, Math.round(50 + (matched / jobSkills.length) * 45)));
    } catch {}
  }
  return 65;
});

const interviewScore = computed(() => {
  const completed = interviewsList.value.filter(i => i.status === 'COMPLETED' && i.averageScore != null);
  if (completed.length === 0) return 0;
  const total = completed.reduce((acc, cur) => acc + (cur.averageScore || 0), 0);
  return Math.round(total / completed.length);
});

const dashboardTrendPoints = computed(() =>
  interviewsList.value
    .filter(i => i.status === 'COMPLETED' && typeof i.averageScore === 'number')
    .slice(0, 8)
    .reverse()
    .map(i => ({
      id: i.id,
      label: i.jobName || '模拟面试',
      dateText: i.createdAt ? i.createdAt.slice(5, 10) : `#${i.id}`,
      score: i.averageScore || 0
    }))
);

// 总进度
const overallProgress = computed(() => {
  if (resumesList.value.length === 0 && jobsList.value.length === 0 && interviewsList.value.length === 0) {
    return 10;
  }
  const rPart = resumeCompleteness.value * 0.35;
  const jPart = jobMatchRate.value * 0.25;
  const iPart = (interviewScore.value > 0 ? interviewScore.value : (interviewsList.value.length > 0 ? 50 : 20)) * 0.40;
  return Math.min(Math.round(rPart + jPart + iPart), 100);
});

// 行动指南 (真实绑定后端数据状态)
const todos = computed(() => [
  { 
    id: 1, 
    text: '上传一份简历', 
    done: resumesList.value.length > 0,
    route: '/resume?upload=true',
    tip: resumesList.value.length > 0 ? '已上传，点击可更新或查看' : '尚未上传，点击立即上传'
  },
  { 
    id: 2, 
    text: '导入目标岗位 JD', 
    done: jobsList.value.length > 0,
    route: '/jobs?import=true',
    tip: jobsList.value.length > 0 ? '已导入，点击查看更多目标岗位' : '尚未导入，点击立即粘贴解析 JD'
  },
  { 
    id: 3, 
    text: '完成一次模拟面试', 
    done: interviewsList.value.some(i => i.status === 'COMPLETED'),
    route: '/interview',
    tip: interviewsList.value.some(i => i.status === 'COMPLETED') ? '已完成实战，点击开启新一轮演练' : '尚未完成，点击开启首次模拟面试'
  }
]);

// 聚合真实活动时间线
const timelineActivities = computed(() => {
  const list: { id: string; title: string; time: string; type: string; route: string; color: string }[] = [];

  // 面试动态
  interviewsList.value.slice(0, 2).forEach(item => {
    const isDone = item.status === 'COMPLETED';
    list.push({
      id: `intv-${item.id}`,
      title: isDone 
        ? `完成了「${item.jobName || '模拟岗位'}」模拟面试，得分 ${item.averageScore || 0} 分` 
        : `发起了「${item.jobName || '模拟岗位'}」模拟面试 (进行中)`,
      time: item.createdAt ? item.createdAt.replace('T', ' ').slice(5, 16) : '最近',
      type: 'interview',
      route: `/interview?session=${item.id}`,
      color: isDone ? '#10b981' : '#3b82f6'
    });
  });

  // 岗位动态
  jobsList.value.slice(0, 2).forEach(item => {
    list.push({
      id: `job-${item.id}`,
      title: `导入并分析了岗位「${item.jobName}」`,
      time: item.createdAt ? item.createdAt.replace('T', ' ').slice(5, 16) : '最近',
      type: 'job',
      route: `/jobs?id=${item.id}`,
      color: '#8b5cf6'
    });
  });

  // 简历动态
  resumesList.value.slice(0, 2).forEach(item => {
    list.push({
      id: `res-${item.id}`,
      title: `上传并解析了简历「${item.title}」`,
      time: item.createTime ? item.createTime.slice(5, 16) : '最近',
      type: 'resume',
      route: `/resume?id=${item.id}`,
      color: '#f59e0b'
    });
  });

  if (list.length === 0) {
    list.push({
      id: 'welcome',
      title: '欢迎注册 OfferPilot 智能求职助手！',
      time: '开启旅程',
      type: 'user',
      route: '/resume?upload=true',
      color: '#3b82f6'
    });
  }

  return list.slice(0, 4);
});

// 数据拉取与聚合
onMounted(async () => {
  loading.value = true;
  try {
    const [resumes, jobs, interviews] = await Promise.allSettled([
      listResumes(),
      listJobs(),
      listInterviews()
    ]);

    // 1. 处理简历数据
    if (resumes.status === 'fulfilled' && Array.isArray(resumes.value)) {
      resumesList.value = resumes.value;
      if (resumes.value.length > 0) {
        let parsed: any = {};
        try {
          parsed = typeof resumes.value[0].parsedContent === 'string' 
            ? JSON.parse(resumes.value[0].parsedContent || '{}') 
            : resumes.value[0].parsedContent;
        } catch(e) {}
        if (parsed && parsed['姓名']) {
          const nameStr = parsed['姓名'];
          userName.value = (nameStr.length > 0 ? nameStr.charAt(0) : '') + '同学';
        } else {
          userName.value = localStorage.getItem('userEmail')?.split('@')[0] || '同学';
        }
      }
    }

    // 2. 处理岗位数据
    if (jobs.status === 'fulfilled' && Array.isArray(jobs.value)) {
      jobsList.value = jobs.value;
      if (jobs.value.length > 0) {
        const first = jobs.value[0];
        let parsed: any = {};
        try { parsed = JSON.parse(first.parsedJd || '{}'); } catch(e) {}
        latestJob.value = {
          id: first.id,
          jobName: parsed['岗位名称'] || first.jobName,
          coreSkills: parsed['核心技能'] || [],
          applicationStatus: first.applicationStatus || 'PENDING',
          matchScore: typeof parsed['最近匹配度'] === 'number' ? parsed['最近匹配度'] : null
        };
      }
    }

    // 3. 处理面试会话数据
    if (interviews.status === 'fulfilled' && Array.isArray(interviews.value)) {
      interviewsList.value = interviews.value;
      // 优先选出进行中的面试
      const inProgress = interviews.value.find(i => i.status === 'IN_PROGRESS');
      if (inProgress) {
        activeInterview.value = inProgress;
      } else if (interviews.value.length > 0) {
        activeInterview.value = interviews.value[0];
      }
    }
  } catch (e) {
    console.error('工作台数据加载异常', e);
  } finally {
    loading.value = false;
  }
});

// 丝滑导航方法
const navigateTo = (path: string) => {
  router.push(path);
};

const handleResumeClick = () => {
  router.push('/resume');
};

const handleJobClick = () => {
  router.push('/jobs');
};

const handleInterviewClick = () => {
  router.push('/interview');
};

const handleContinueInterview = () => {
  if (activeInterview.value) {
    router.push(activeInterview.value.status === 'COMPLETED'
      ? { path: '/reports', query: { report: activeInterview.value.id } }
      : { path: '/interview', query: { session: activeInterview.value.id } });
  } else {
    router.push('/interview');
  }
};
</script>

<template>
  <div class="dashboard-container" v-loading="loading">
    <!-- 欢迎与快捷操作 (Banner) -->
    <div class="welcome-banner glass-card">
      <div class="banner-content">
        <h2 class="greeting">{{ greetingText }}，{{ userName }} 👋</h2>
        <p class="subtitle" v-if="latestJob">
          正在为目标「<strong>{{ latestJob.jobName }}</strong>」全力备战，今天也要继续保持节奏！
        </p>
        <p class="subtitle" v-else>
          还没有设定目标岗位，先导入一份岗位 JD，开启智能求职全流程吧！
        </p>
        <div class="action-group">
          <el-button 
            type="primary" 
            size="large" 
            class="action-btn" 
            :icon="Upload" 
            round 
            @click="navigateTo('/resume?upload=true')"
          >
            上传简历
          </el-button>
          <el-button 
            type="default" 
            size="large" 
            class="action-btn outline-btn" 
            :icon="VideoPlay" 
            round 
            @click="navigateTo('/interview')"
          >
            开始面试
          </el-button>
          <el-button 
            type="default" 
            size="large" 
            class="action-btn outline-btn" 
            :icon="Connection" 
            round 
            @click="navigateTo('/jobs?import=true')"
          >
            导入岗位 JD
          </el-button>
        </div>
      </div>
      <div class="banner-illustration">
        <div class="circle c1"></div>
        <div class="circle c2"></div>
      </div>
    </div>

    <el-row :gutter="24" class="dashboard-grid">
      <!-- 左列：主线任务 65% -->
      <el-col :span="16">
        
        <!-- 求职准备度 (全点击可丝滑跳转) -->
        <div class="panel-card interactive-panel">
          <div class="panel-header">
            <div class="header-with-badge">
              <h3>求职准备度</h3>
              <span class="status-tag" :class="overallProgress >= 80 ? 'status-excellent' : (overallProgress >= 60 ? 'status-good' : 'status-pending')">
                {{ overallProgress >= 80 ? '状态优秀' : (overallProgress >= 60 ? '准备良好' : '加速准备中') }}
              </span>
            </div>
            <span class="click-hint">点击各指标直达完善</span>
          </div>

          <div class="progress-section">
            <div class="main-progress" @click="handleJobClick">
              <div class="progress-info-row">
                <span class="progress-label">总备战进度</span>
                <span class="progress-percent">{{ overallProgress }}%</span>
              </div>
              <el-progress 
                :percentage="overallProgress" 
                :stroke-width="12" 
                :color="overallProgress >= 80 ? '#10b981' : '#3b82f6'" 
                :show-text="false"
                class="animated-progress" 
              />
            </div>

            <div class="sub-metrics">
              <!-- 简历完整度 -->
              <div class="metric clickable-metric" @click="handleResumeClick" title="点击前往简历中心">
                <span class="label">简历完整度</span>
                <span class="value" :class="{'text-placeholder': resumeCompleteness === 0}">
                  {{ resumeCompleteness > 0 ? `${resumeCompleteness}%` : '未上传' }}
                </span>
                <span class="metric-action">去完善 <el-icon><ArrowRight/></el-icon></span>
              </div>

              <el-divider direction="vertical" class="metric-divider" />

              <!-- 岗位匹配度 -->
              <div class="metric clickable-metric" @click="handleJobClick" title="点击前往目标岗位中心">
                <span class="label">岗位匹配度</span>
                <span class="value" :class="{'text-placeholder': jobMatchRate === 0}">
                  {{ jobMatchRate > 0 ? `${jobMatchRate}%` : '未导入' }}
                </span>
                <span class="metric-action">去分析 <el-icon><ArrowRight/></el-icon></span>
              </div>

              <el-divider direction="vertical" class="metric-divider" />

              <!-- 面试能力评估 -->
              <div class="metric clickable-metric" @click="handleInterviewClick" title="点击前往模拟面试练习">
                <span class="label">面试能力评估</span>
                <span class="value" :class="{'text-placeholder': interviewScore === 0}">
                  {{ interviewScore > 0 ? `${interviewScore}分` : '待实战' }}
                </span>
                <span class="metric-action">去模拟 <el-icon><ArrowRight/></el-icon></span>
              </div>
            </div>
          </div>
        </div>

        <el-row :gutter="20">
          <!-- 最近目标岗位 -->
          <el-col :span="12">
            <div class="panel-card info-card hover-up">
              <div class="panel-header mini">
                <h3>最近目标岗位</h3>
                <el-link :underline="false" type="primary" @click="handleJobClick" class="view-all-link">
                  查看全部 <el-icon><ArrowRight/></el-icon>
                </el-link>
              </div>

              <div class="job-info clickable-content" v-if="latestJob" @click="handleJobClick">
                <div style="display:flex; align-items:center; justify-content:space-between; gap:8px;">
                  <h4 class="job-title-text" style="margin:0;">{{ latestJob.jobName }}</h4>
                  <el-tag size="small" :type="latestJob.applicationStatus === 'OFFER' ? 'success' : (latestJob.applicationStatus === 'REJECTED' ? 'info' : 'primary')" effect="light" round>
                    {{ stageLabelMap[latestJob.applicationStatus] || '待投递' }}
                  </el-tag>
                </div>
                <div class="match-score" style="margin-top:8px;">
                  综合匹配度 <strong class="score-text">{{ latestJob.matchScore != null ? `${latestJob.matchScore}%` : (jobMatchRate > 0 ? `${jobMatchRate}%` : '待评估') }}</strong>
                </div>
                <div class="gap-analysis">
                  <p class="gap-title">核心技能要求：</p>
                  <div class="tags">
                    <el-tag 
                      v-for="(skill, i) in latestJob.coreSkills.slice(0, 3)" 
                      :key="i" 
                      type="danger" 
                      effect="light" 
                      round 
                      size="small"
                    >
                      {{ skill }}
                    </el-tag>
                    <el-tag v-if="latestJob.coreSkills.length > 3" type="info" effect="light" round size="small">
                      +{{ latestJob.coreSkills.length - 3 }}
                    </el-tag>
                    <span v-if="latestJob.coreSkills.length === 0" class="empty-tag-tip">点击前往岗位中心查看画像</span>
                  </div>
                </div>
                <div class="card-actions">
                  <el-button type="primary" plain size="small" round @click.stop="handleJobClick">
                    前往岗位中心
                  </el-button>
                </div>
              </div>

              <div class="job-info empty-state" v-else>
                <div class="empty-tip">暂未导入任何目标岗位</div>
                <div class="card-actions">
                  <el-button type="primary" round size="small" @click="navigateTo('/jobs?import=true')">
                    立即导入岗位 JD
                  </el-button>
                </div>
              </div>
            </div>
          </el-col>
          
          <!-- 继续上次练习 -->
          <el-col :span="12">
            <div class="panel-card info-card hover-up">
              <div class="panel-header mini">
                <h3>继续上次练习</h3>
                <el-link :underline="false" type="primary" @click="handleInterviewClick" class="view-all-link">
                  练习记录 <el-icon><ArrowRight/></el-icon>
                </el-link>
              </div>

              <div class="interview-card-content" v-if="activeInterview">
                <div class="interview-info clickable-content" @click="handleContinueInterview">
                  <div class="icon-wrap">
                    <el-icon><VideoPlay/></el-icon>
                  </div>
                  <div class="details">
                    <h4>{{ activeInterview.jobName || '全真模拟面试' }}</h4>
                    <p v-if="activeInterview.status === 'IN_PROGRESS'">
                      进行中 · 已完成 {{ activeInterview.answeredCount }}/{{ activeInterview.questionCount }} 题
                    </p>
                    <p v-else>
                      已完成 · 得分 {{ activeInterview.averageScore || 0 }} 分
                    </p>
                  </div>
                </div>
                <div class="card-actions full-width">
                  <el-button 
                    type="primary" 
                    size="default" 
                    class="w-100 continue-btn" 
                    round 
                    @click="handleContinueInterview"
                  >
                    {{ activeInterview.status === 'IN_PROGRESS' ? '继续上次面试' : '回顾本次面试报告' }}
                  </el-button>
                </div>
              </div>

              <div class="interview-card-content empty-state" v-else>
                <div class="empty-interview-box">
                  <div class="icon-wrap-empty"><el-icon><VideoPlay/></el-icon></div>
                  <div class="empty-tip">尚未开始模拟面试训练</div>
                </div>
                <div class="card-actions full-width">
                  <el-button type="primary" size="default" class="w-100" round @click="handleInterviewClick">
                    开启首次模拟面试
                  </el-button>
                </div>
              </div>
            </div>
          </el-col>
        </el-row>

        <!-- 模拟面试成长曲线与错题本快捷入口 -->
        <div class="panel-card hover-up">
          <div class="panel-header mini">
            <div class="header-with-badge">
              <h3>📈 模拟面试得分成长曲线</h3>
            </div>
            <div style="display:flex;align-items:center;gap:12px;">
              <el-button size="small" round plain type="primary" @click="navigateTo('/reports?tab=bank')">
                📓 个人高频错题本
              </el-button>
              <el-link :underline="false" type="primary" @click="navigateTo('/reports')" class="view-all-link">
                复盘中心 <el-icon><ArrowRight/></el-icon>
              </el-link>
            </div>
          </div>
          <ScoreTrendChart
            :points="dashboardTrendPoints"
            @select="(id) => router.push({ path: '/reports', query: { report: id } })"
          />
        </div>

      </el-col>

      <!-- 右列：行动指南与动态 35% -->
      <el-col :span="8">
        
        <!-- 行动指南 (真实状态绑定与丝滑直达) -->
        <div class="panel-card">
          <div class="panel-header">
            <h3>行动指南</h3>
            <span class="guide-count">
              {{ todos.filter(t => t.done).length }}/{{ todos.length }} 已就绪
            </span>
          </div>

          <div class="todo-list">
            <div 
              v-for="item in todos" 
              :key="item.id" 
              class="todo-item clickable-todo" 
              :class="{'is-done': item.done}"
              @click="navigateTo(item.route)"
              :title="item.tip"
            >
              <div class="todo-left">
                <el-checkbox :model-value="item.done" disabled class="custom-todo-check" />
                <span class="todo-text">{{ item.text }}</span>
              </div>
              <div class="todo-right">
                <span class="todo-btn-text">{{ item.done ? '查看' : '去完成' }}</span>
                <el-icon class="arrow-icon"><ArrowRight/></el-icon>
              </div>
            </div>
          </div>
        </div>

        <!-- 最近动态 (真实业务时间线与精准跳转) -->
        <div class="panel-card">
          <div class="panel-header">
            <h3>最近动态</h3>
          </div>

          <div class="timeline-wrap">
            <el-timeline>
              <el-timeline-item 
                v-for="act in timelineActivities" 
                :key="act.id"
                :timestamp="act.time" 
                :color="act.color"
                size="normal"
              >
                <div class="timeline-entry" @click="navigateTo(act.route)">
                  <span class="timeline-title">{{ act.title }}</span>
                  <el-icon class="timeline-arrow"><ArrowRight/></el-icon>
                </div>
              </el-timeline-item>
            </el-timeline>
          </div>
        </div>

      </el-col>
    </el-row>
  </div>
</template>

<style scoped>
.dashboard-container {
  display: flex;
  flex-direction: column;
  gap: 24px;
  max-width: 1240px;
  margin: 0 auto;
}

/* 面板通用样式 (iOS Home Screen Widgets 质感) */
.panel-card {
  background: rgba(255, 255, 255, 0.86);
  backdrop-filter: saturate(180%) blur(22px);
  -webkit-backdrop-filter: saturate(180%) blur(22px);
  border-radius: 24px;
  padding: 24px;
  box-shadow: var(--ios-shadow-card);
  margin-bottom: 22px;
  transition: transform 0.36s var(--ios-spring-bouncy), box-shadow 0.3s var(--ios-spring), background-color 0.2s ease;
  border: 0.5px solid rgba(255, 255, 255, 0.88);
}

.panel-card.hover-up:hover {
  transform: translateY(-4px) scale(1.006);
  box-shadow: var(--ios-shadow-hover);
  background: rgba(255, 255, 255, 0.95);
}

.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}
.header-with-badge {
  display: flex;
  align-items: center;
  gap: 10px;
}
.panel-header h3 {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
}
.panel-header.mini h3 {
  font-size: 16px;
}
.click-hint {
  font-size: 12px;
  color: #94a3b8;
}

/* Banner 区 (Apple 冰川流体光感卡片) */
.welcome-banner {
  background: linear-gradient(135deg, #d8ecff 0%, #e7f1ff 50%, #ede8ff 100%);
  border: 0.5px solid rgba(255, 255, 255, 0.92);
  border-radius: 26px;
  padding: 32px 40px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  position: relative;
  overflow: hidden;
  box-shadow: 0 12px 34px rgba(0, 122, 255, 0.09), 0 1px 3px rgba(0, 0, 0, 0.03);
  animation: iosSpringFadeUp 0.48s var(--ios-spring) both;
}

.banner-content {
  position: relative;
  z-index: 2;
}

.greeting {
  font-size: 28px;
  font-weight: 800;
  color: #0f172a;
  margin: 0 0 8px 0;
  letter-spacing: -0.5px;
}

.subtitle {
  font-size: 15px;
  color: #475569;
  margin: 0 0 24px 0;
}
.subtitle strong {
  color: #1e40af;
}

.action-group {
  display: flex;
  gap: 16px;
}

.action-btn {
  font-weight: 600;
  padding: 0 24px;
  border: none;
  transition: transform 0.2s, box-shadow 0.2s;
}
.action-btn:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 16px rgba(59, 130, 246, 0.2);
}
.outline-btn {
  background: rgba(255, 255, 255, 0.75);
  color: #2563eb;
  border: 1px solid rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(10px);
}
.outline-btn:hover {
  background: #ffffff;
}

.banner-illustration {
  position: absolute;
  right: 0;
  top: 0;
  height: 100%;
  width: 400px;
  z-index: 1;
}

.circle {
  position: absolute;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.48);
  animation: bannerOrbFloat 9s ease-in-out infinite alternate;
}
.c1 {
  width: 210px; height: 210px;
  right: -45px; top: -50px;
}
.c2 {
  width: 300px; height: 300px;
  right: 140px; bottom: -110px;
  background: rgba(255, 255, 255, 0.28);
  animation-delay: -4s;
}
@keyframes bannerOrbFloat {
  0% { transform: translate(0, 0) scale(1); }
  100% { transform: translate(-14px, 10px) scale(1.06); }
}

/* 进度与准备度区 */
.status-tag {
  padding: 3px 12px;
  border-radius: 20px;
  font-size: 12px;
  font-weight: 600;
}
.status-excellent {
  background: #ecfdf5;
  color: #10b981;
}
.status-good {
  background: #eff6ff;
  color: #3b82f6;
}
.status-pending {
  background: #fff7ed;
  color: #f97316;
}

.main-progress {
  margin-bottom: 24px;
  cursor: pointer;
  padding: 8px 10px;
  border-radius: 12px;
  transition: background 0.2s;
}
.main-progress:hover {
  background: #f8fafc;
}

.progress-info-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}

.progress-label {
  font-size: 14px;
  font-weight: 600;
  color: #334155;
}
.progress-percent {
  font-size: 16px;
  font-weight: 800;
  color: #2563eb;
  font-family: monospace;
}

:deep(.el-progress-bar__outer) {
  border-radius: 100px;
  background-color: #f1f5f9;
}
:deep(.el-progress-bar__inner) {
  border-radius: 100px;
}

.sub-metrics {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #f8fafc;
  padding: 16px 20px;
  border-radius: 14px;
}

.metric {
  display: flex;
  flex-direction: column;
  align-items: center;
  flex: 1;
}

.clickable-metric {
  cursor: pointer;
  padding: 6px 12px;
  border-radius: 10px;
  transition: all 0.2s;
}
.clickable-metric:hover {
  background: #ffffff;
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.04);
}
.clickable-metric:hover .metric-action {
  opacity: 1;
  color: #2563eb;
}

.metric .label {
  font-size: 12px;
  color: #64748b;
  margin-bottom: 4px;
}
.metric .value {
  font-size: 20px;
  font-weight: 800;
  color: #0f172a;
}
.text-placeholder {
  color: #94a3b8 !important;
  font-size: 15px !important;
  font-weight: 600 !important;
}

.metric-action {
  font-size: 11px;
  color: #94a3b8;
  display: flex;
  align-items: center;
  gap: 2px;
  margin-top: 4px;
  opacity: 0.6;
  transition: all 0.2s;
}

.metric-divider {
  height: 36px;
  border-color: #e2e8f0;
}

/* 目标岗位卡片 */
.info-card {
  height: 250px; 
  display: flex;
  flex-direction: column;
}

.clickable-content {
  cursor: pointer;
}

.view-all-link {
  font-size: 13px;
  display: flex;
  align-items: center;
  gap: 2px;
}

.job-title-text {
  margin: 0 0 8px 0;
  font-size: 17px;
  font-weight: 700;
  color: #0f172a;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.match-score {
  font-size: 13px;
  color: #64748b;
  margin-bottom: 12px;
}
.score-text {
  color: #2563eb;
  font-size: 15px;
}

.gap-title {
  font-size: 12px;
  color: #94a3b8;
  margin: 0 0 6px 0;
}
.tags {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}
.empty-tag-tip {
  font-size: 12px;
  color: #94a3b8;
}

.card-actions {
  margin-top: auto;
  display: flex;
  gap: 12px;
}
.full-width {
  width: 100%;
}
.w-100 {
  width: 100%;
}

.empty-state {
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  height: 100%;
  gap: 16px;
}
.empty-tip {
  font-size: 14px;
  color: #94a3b8;
}

/* 继续练习卡片 */
.interview-card-content {
  display: flex;
  flex-direction: column;
  height: 100%;
  justify-content: space-between;
}

.interview-info {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 10px;
  border-radius: 12px;
  transition: background 0.2s;
}
.interview-info:hover {
  background: #f8fafc;
}

.icon-wrap {
  width: 46px;
  height: 46px;
  background: #eff6ff;
  color: #2563eb;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
  flex-shrink: 0;
}
.icon-wrap-empty {
  width: 46px;
  height: 46px;
  background: #f1f5f9;
  color: #94a3b8;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
  margin: 0 auto 10px;
}
.details h4 {
  margin: 0 0 4px 0;
  font-size: 15px;
  font-weight: 700;
  color: #0f172a;
}
.details p {
  margin: 0;
  font-size: 12px;
  color: #64748b;
}

.continue-btn {
  font-weight: 600;
}

/* 待办事项 */
.guide-count {
  font-size: 12px;
  color: #2563eb;
  background: #eff6ff;
  padding: 2px 10px;
  border-radius: 9999px;
  font-weight: 600;
}

.todo-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.todo-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  background: #f8fafc;
  border-radius: 12px;
  border: 1px solid #f1f5f9;
  cursor: pointer;
  transition: all 0.2s cubic-bezier(0.4, 0, 0.2, 1);
}
.todo-item:hover {
  background: #f1f5f9;
  border-color: #e2e8f0;
  transform: translateX(3px);
}
.todo-left {
  display: flex;
  align-items: center;
  gap: 12px;
}
.todo-text {
  font-size: 14px;
  font-weight: 500;
  color: #334155;
  transition: all 0.3s;
}
.todo-item.is-done .todo-text {
  color: #94a3b8;
  text-decoration: line-through;
}
.todo-right {
  display: flex;
  align-items: center;
  gap: 4px;
  color: #94a3b8;
  font-size: 12px;
  transition: all 0.2s;
}
.todo-item:hover .todo-right {
  color: #2563eb;
}
.arrow-icon {
  font-size: 13px;
}

/* 时间轴 */
.timeline-wrap {
  margin-top: 10px;
  padding-left: 4px;
}
.timeline-entry {
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 4px 8px;
  border-radius: 8px;
  transition: background 0.2s;
}
.timeline-entry:hover {
  background: #f8fafc;
}
.timeline-entry:hover .timeline-arrow {
  opacity: 1;
  transform: translateX(2px);
}
.timeline-title {
  font-size: 13px;
  color: #475569;
  line-height: 1.5;
}
.timeline-arrow {
  font-size: 12px;
  color: #94a3b8;
  opacity: 0;
  transition: all 0.2s;
}
:deep(.el-timeline-item__content) {
  margin-bottom: 8px;
}
:deep(.el-timeline-item__timestamp) {
  font-size: 12px;
  color: #94a3b8;
}
</style>
