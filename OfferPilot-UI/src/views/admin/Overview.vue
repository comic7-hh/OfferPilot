<script setup lang="ts">
import { ref, onMounted, computed } from 'vue';
import { ElMessage } from 'element-plus';
import { Refresh, User, Document, Aim, Cpu, CircleCheck } from '@element-plus/icons-vue';
import { getAdminOverviewStats } from '../../api/admin';
import type { OverviewStats } from '../../api/admin';

const loading = ref(true);
const stats = ref<OverviewStats>({
  totalUsers: 0,
  totalJobs: 0,
  totalResumes: 0,
  customResumes: 0,
  totalInterviews: 0,
  completedInterviews: 0,
  aiCallsEstimate: 0,
  activities: []
});

const fetchStats = async () => {
  loading.value = true;
  try {
    const res = await getAdminOverviewStats();
    stats.value = res;
  } catch (error: any) {
    ElMessage.error(error.message || '获取监控数据失败');
  } finally {
    loading.value = false;
  }
};

onMounted(() => {
  fetchStats();
});

// 计算面试完成率
const completionRate = computed(() => {
  if (!stats.value.totalInterviews) return 0;
  return Math.round((stats.value.completedInterviews / stats.value.totalInterviews) * 100);
});

// 计算定制简历占比
const customResumeRate = computed(() => {
  if (!stats.value.totalResumes) return 0;
  return Math.round((stats.value.customResumes / stats.value.totalResumes) * 100);
});
</script>

<template>
  <div class="admin-overview-page" v-loading="loading">
    <!-- 顶部标题 -->
    <div class="page-header">
      <div>
        <div class="header-badge">
          <span class="badge-dot"></span>
          <span>ADMIN DASHBOARD · 系统监控</span>
        </div>
        <h1>运营态势与 AI 算力监控</h1>
        <p class="subtitle">实时掌握平台用户增长、岗位入库、简历定制转化与 AI 智能体调用概况</p>
      </div>
      <el-button :icon="Refresh" round :loading="loading" @click="fetchStats" class="refresh-btn">
        刷新数据
      </el-button>
    </div>

    <!-- 核心指标卡片矩阵 (iOS Widget 风格) -->
    <div class="stats-grid">
      <!-- 注册用户 -->
      <div class="stat-card card-blue">
        <div class="card-glow glow-blue"></div>
        <div class="stat-header">
          <span class="stat-title">全站注册用户</span>
          <div class="icon-bubble icon-blue">
            <el-icon><User /></el-icon>
          </div>
        </div>
        <div class="stat-value">{{ stats.totalUsers }}</div>
        <div class="stat-footer">
          <span class="trend-text">求职者与管理员总数</span>
        </div>
      </div>

      <!-- 目标岗位 -->
      <div class="stat-card card-orange">
        <div class="card-glow glow-orange"></div>
        <div class="stat-header">
          <span class="stat-title">解析目标岗位</span>
          <div class="icon-bubble icon-orange">
            <el-icon><Aim /></el-icon>
          </div>
        </div>
        <div class="stat-value">{{ stats.totalJobs }}</div>
        <div class="stat-footer">
          <span class="trend-text">JD 文本与截图入库</span>
        </div>
      </div>

      <!-- 简历与定制 -->
      <div class="stat-card card-green">
        <div class="card-glow glow-green"></div>
        <div class="stat-header">
          <span class="stat-title">求职简历总库</span>
          <div class="icon-bubble icon-green">
            <el-icon><Document /></el-icon>
          </div>
        </div>
        <div class="stat-value">
          {{ stats.totalResumes }}
          <span class="stat-sub">份</span>
        </div>
        <div class="stat-footer">
          <span class="tag-badge">岗位定制 {{ stats.customResumes }} 份 ({{ customResumeRate }}%)</span>
        </div>
      </div>

      <!-- AI 调用估算 -->
      <div class="stat-card card-purple">
        <div class="card-glow glow-purple"></div>
        <div class="stat-header">
          <span class="stat-title">AI 智能交互调用</span>
          <div class="icon-bubble icon-purple">
            <el-icon><Cpu /></el-icon>
          </div>
        </div>
        <div class="stat-value">
          {{ stats.aiCallsEstimate }}
          <span class="stat-sub">次</span>
        </div>
        <div class="stat-footer">
          <span class="trend-text">含匹配优化与面试出题</span>
        </div>
      </div>
    </div>

    <!-- 中部双分析面板 -->
    <div class="analytics-row">
      <!-- AI 算力与场景分布 -->
      <div class="ios-panel">
        <div class="panel-header">
          <div class="panel-title-wrap">
            <span class="panel-icon">⚡</span>
            <h3>AI 核心业务场景调用</h3>
          </div>
          <span class="panel-tip">全流程智能化服务</span>
        </div>
        
        <div class="distribution-list">
          <div class="dist-item">
            <div class="dist-info">
              <span class="dist-name">JD 智能拆解与画像提取</span>
              <span class="dist-count">{{ stats.totalJobs }} 次</span>
            </div>
            <el-progress 
              :percentage="stats.aiCallsEstimate ? Math.min(100, Math.round((stats.totalJobs / stats.aiCallsEstimate) * 100)) : 0" 
              color="#3b82f6" 
              :stroke-width="8" 
              :show-text="false"
            />
          </div>

          <div class="dist-item">
            <div class="dist-info">
              <span class="dist-name">岗位定制化简历诊断与修改</span>
              <span class="dist-count">{{ stats.customResumes * 2 }} 次</span>
            </div>
            <el-progress 
              :percentage="stats.aiCallsEstimate ? Math.min(100, Math.round(((stats.customResumes * 2) / stats.aiCallsEstimate) * 100)) : 0" 
              color="#10b981" 
              :stroke-width="8" 
              :show-text="false"
            />
          </div>

          <div class="dist-item">
            <div class="dist-info">
              <span class="dist-name">模拟面试动态出题与实时复盘</span>
              <span class="dist-count">{{ stats.totalInterviews * 4 }} 次</span>
            </div>
            <el-progress 
              :percentage="stats.aiCallsEstimate ? Math.min(100, Math.round(((stats.totalInterviews * 4) / stats.aiCallsEstimate) * 100)) : 0" 
              color="#8b5cf6" 
              :stroke-width="8" 
              :show-text="false"
            />
          </div>
        </div>
      </div>

      <!-- 模拟面试转化与质效 -->
      <div class="ios-panel">
        <div class="panel-header">
          <div class="panel-title-wrap">
            <span class="panel-icon">🎯</span>
            <h3>模拟面试实战转化</h3>
          </div>
          <span class="panel-tip">累计 {{ stats.totalInterviews }} 场练习</span>
        </div>

        <div class="interview-stats-box">
          <div class="circle-progress-wrap">
            <el-progress 
              type="dashboard" 
              :percentage="completionRate" 
              :color="[
                { color: '#f56c6c', percentage: 20 },
                { color: '#e6a23c', percentage: 40 },
                { color: '#5cb87a', percentage: 60 },
                { color: '#10b981', percentage: 80 }
              ]"
              :width="130"
            >
              <template #default="{ percentage }">
                <span class="progress-percent">{{ percentage }}%</span>
                <span class="progress-label">完成率</span>
              </template>
            </el-progress>
          </div>
          
          <div class="interview-meta-details">
            <div class="meta-row">
              <span class="meta-dot dot-green"></span>
              <span class="meta-title">已完成面试并出具复盘报告：</span>
              <strong>{{ stats.completedInterviews }} 场</strong>
            </div>
            <div class="meta-row">
              <span class="meta-dot dot-gray"></span>
              <span class="meta-title">进行中或草稿暂存场次：</span>
              <strong>{{ Math.max(0, stats.totalInterviews - stats.completedInterviews) }} 场</strong>
            </div>
            <p class="meta-note">💡 说明：求职者在模拟面试中完整作答所有题目并获取最终总结即计入完成场次。</p>
          </div>
        </div>
      </div>
    </div>

    <!-- 底部：全站实时动态流水 -->
    <div class="ios-panel bottom-panel">
      <div class="panel-header">
        <div class="panel-title-wrap">
          <span class="panel-icon">⏱️</span>
          <h3>全站近期求职动态流水</h3>
        </div>
        <span class="panel-tip">最近产生的数据交互</span>
      </div>

      <div v-if="stats.activities.length === 0" class="empty-state">
        暂无近期业务动态记录
      </div>
      <div v-else class="activity-timeline">
        <div v-for="act in stats.activities" :key="act.id" class="activity-item">
          <div class="activity-badge" :class="'badge-' + act.type.toLowerCase()">
            <el-icon v-if="act.type === 'USER'"><User /></el-icon>
            <el-icon v-else-if="act.type === 'RESUME'"><Document /></el-icon>
            <el-icon v-else><CircleCheck /></el-icon>
          </div>
          <div class="activity-content">
            <span class="activity-title">{{ act.title }}</span>
            <span class="activity-time">{{ act.time }}</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.admin-overview-page {
  padding: 8px 12px 30px;
}

.page-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  margin-bottom: 24px;
}

.header-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  background: rgba(59, 130, 246, 0.08);
  color: #2563eb;
  padding: 4px 10px;
  border-radius: 9999px;
  font-size: 12px;
  font-weight: 600;
  margin-bottom: 8px;
}

.badge-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #2563eb;
}

.page-header h1 {
  font-size: 26px;
  font-weight: 700;
  color: #0f172a;
  margin: 0 0 6px;
  letter-spacing: -0.02em;
}

.subtitle {
  color: #64748b;
  font-size: 14px;
  margin: 0;
}

.refresh-btn {
  background: #ffffff;
  border: 1px solid rgba(0, 0, 0, 0.08);
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
  font-weight: 500;
}

/* 4卡片网格 */
.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
  margin-bottom: 24px;
}

.stat-card {
  position: relative;
  background: #ffffff;
  border-radius: 20px;
  padding: 20px 22px;
  border: 1px solid rgba(0, 0, 0, 0.05);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.03);
  overflow: hidden;
  transition: all 0.25s ease;
}

.stat-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 30px rgba(0, 0, 0, 0.06);
}

.card-glow {
  position: absolute;
  top: -20px;
  right: -20px;
  width: 80px;
  height: 80px;
  border-radius: 50%;
  filter: blur(30px);
  opacity: 0.25;
  pointer-events: none;
}
.glow-blue { background: #3b82f6; }
.glow-orange { background: #f97316; }
.glow-green { background: #10b981; }
.glow-purple { background: #8b5cf6; }

.stat-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.stat-title {
  font-size: 14px;
  font-weight: 500;
  color: #64748b;
}

.icon-bubble {
  width: 38px;
  height: 38px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
}
.icon-blue { background: rgba(59, 130, 246, 0.1); color: #2563eb; }
.icon-orange { background: rgba(249, 115, 22, 0.1); color: #ea580c; }
.icon-green { background: rgba(16, 185, 129, 0.1); color: #059669; }
.icon-purple { background: rgba(139, 92, 246, 0.1); color: #7c3aed; }

.stat-value {
  font-size: 32px;
  font-weight: 800;
  color: #0f172a;
  letter-spacing: -0.03em;
  margin-bottom: 8px;
}

.stat-sub {
  font-size: 14px;
  font-weight: 500;
  color: #94a3b8;
  margin-left: 2px;
}

.stat-footer {
  font-size: 12px;
  color: #94a3b8;
}

.tag-badge {
  background: rgba(16, 185, 129, 0.1);
  color: #059669;
  padding: 2px 8px;
  border-radius: 9999px;
  font-weight: 600;
  font-size: 11px;
}

/* iOS 面板 */
.analytics-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  margin-bottom: 24px;
}

.ios-panel {
  background: #ffffff;
  border-radius: 20px;
  padding: 22px 24px;
  border: 1px solid rgba(0, 0, 0, 0.05);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.03);
}

.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
  padding-bottom: 12px;
  border-bottom: 1px solid rgba(0, 0, 0, 0.04);
}

.panel-title-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
}

.panel-icon {
  font-size: 18px;
}

.panel-header h3 {
  font-size: 16px;
  font-weight: 600;
  color: #0f172a;
  margin: 0;
}

.panel-tip {
  font-size: 12px;
  color: #94a3b8;
}

.distribution-list {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.dist-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.dist-info {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  color: #334155;
  font-weight: 500;
}

.dist-count {
  color: #64748b;
  font-size: 12px;
}

.interview-stats-box {
  display: flex;
  align-items: center;
  gap: 24px;
}

.circle-progress-wrap {
  flex-shrink: 0;
}

.progress-percent {
  font-size: 20px;
  font-weight: 700;
  color: #0f172a;
  display: block;
}

.progress-label {
  font-size: 11px;
  color: #94a3b8;
  display: block;
}

.interview-meta-details {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.meta-row {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: #334155;
}

.meta-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}
.dot-green { background: #10b981; }
.dot-gray { background: #cbd5e1; }

.meta-note {
  font-size: 12px;
  color: #94a3b8;
  margin: 6px 0 0;
  line-height: 1.5;
}

/* 底部动态 */
.bottom-panel {
  margin-top: 0;
}

.empty-state {
  text-align: center;
  color: #94a3b8;
  padding: 30px 0;
  font-size: 14px;
}

.activity-timeline {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.activity-item {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 10px 14px;
  border-radius: 12px;
  background: #f8fafc;
  transition: background 0.2s;
}

.activity-item:hover {
  background: #f1f5f9;
}

.activity-badge {
  width: 32px;
  height: 32px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  flex-shrink: 0;
}
.badge-user { background: rgba(59, 130, 246, 0.12); color: #2563eb; }
.badge-resume { background: rgba(16, 185, 129, 0.12); color: #059669; }
.badge-interview { background: rgba(139, 92, 246, 0.12); color: #7c3aed; }

.activity-content {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
}

.activity-title {
  font-size: 13px;
  font-weight: 500;
  color: #1e293b;
}

.activity-time {
  font-size: 12px;
  color: #94a3b8;
}

@media (max-width: 1100px) {
  .stats-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .analytics-row {
    grid-template-columns: 1fr;
  }
}
</style>
