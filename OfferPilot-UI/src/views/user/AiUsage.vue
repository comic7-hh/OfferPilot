<script setup lang="ts">
import { ref, onMounted, computed } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import request from '../../utils/request';
import { userAiConfig, hasCustomApiKey, openAiConfigModal } from '../../utils/aiConfig';

interface TrendItem { date: string; fullDate: string; calls: number; tokens: number }
const loading = ref(true);
const data = ref<{ todayCalls: number; todayTokens: number; totalCalls: number; totalTokens: number; trend: TrendItem[] }>({
  todayCalls: 0, todayTokens: 0, totalCalls: 0, totalTokens: 0, trend: []
});

const fetchUsage = async () => {
  loading.value = true;
  try {
    data.value = await request.get('/api/ai/my-usage') as any;
  } finally {
    loading.value = false;
  }
};

const maxTokens = computed(() => {
  const m = Math.max(0, ...data.value.trend.map(t => t.tokens));
  return m > 0 ? m : 1;
});

const handleReset = () => {
  ElMessageBox.confirm('确定清空你的个人 API Token 用量统计吗？', '提示', { type: 'warning' })
    .then(async () => {
      await request.post('/api/ai/my-usage/reset');
      ElMessage.success('已清空');
      await fetchUsage();
    }).catch(() => {});
};

onMounted(fetchUsage);
</script>

<template>
  <div class="usage-page" v-loading="loading">
    <div class="page-head">
      <div>
        <h2>📊 AI 用量与成本监控</h2>
        <p>仅统计你导入的个人 API Key 所产生的 Token 用量（平台免费体验次数不计入）</p>
      </div>
      <div class="head-actions">
        <el-button round @click="fetchUsage">刷新</el-button>
        <el-button round type="danger" plain @click="handleReset">清空统计</el-button>
      </div>
    </div>

    <div class="key-banner" :class="hasCustomApiKey ? 'on' : 'off'">
      <span v-if="hasCustomApiKey">当前 API：{{ userAiConfig.model }}（{{ userAiConfig.apiUrl }}）</span>
      <span v-else>尚未导入个人 API Key，导入后这里才会产生用量数据</span>
      <el-button size="small" round @click="openAiConfigModal">{{ hasCustomApiKey ? '管理密钥' : '去导入' }}</el-button>
    </div>

    <div class="kpi-grid">
      <div class="kpi"><span>今日调用</span><strong>{{ data.todayCalls }}</strong><small>次</small></div>
      <div class="kpi"><span>今日 Token</span><strong>{{ data.todayTokens.toLocaleString() }}</strong><small>Tokens</small></div>
      <div class="kpi"><span>累计调用</span><strong>{{ data.totalCalls }}</strong><small>次</small></div>
      <div class="kpi"><span>累计 Token</span><strong>{{ data.totalTokens.toLocaleString() }}</strong><small>Tokens</small></div>
    </div>

    <div class="grid2">
      <div class="card">
        <h3>近 7 天 Token 走势</h3>
        <div class="bars">
          <div v-for="t in data.trend" :key="t.fullDate" class="bar-col">
            <span class="bar-val">{{ t.tokens }}</span>
            <div class="bar-track"><div class="bar-fill" :style="{ height: Math.max(t.tokens / maxTokens * 100, 4) + '%' }"></div></div>
            <span class="bar-date">{{ t.date }}</span>
          </div>
        </div>
      </div>
      <div class="card">
        <h3>近 7 天明细</h3>
        <el-table :data="[...data.trend].reverse()" size="small" empty-text="暂无数据">
          <el-table-column prop="fullDate" label="日期" />
          <el-table-column prop="calls" label="调用次数" align="center" />
          <el-table-column prop="tokens" label="Token" align="right" />
        </el-table>
      </div>
    </div>
  </div>
</template>

<style scoped>
.usage-page { max-width: 1100px; margin: 0 auto; display: flex; flex-direction: column; gap: 20px; }
.page-head { display: flex; justify-content: space-between; align-items: flex-end; }
.page-head h2 { margin: 0 0 6px; color: #0f172a; }
.page-head p { margin: 0; color: #64748b; font-size: 14px; }
.head-actions { display: flex; gap: 10px; }
.key-banner { display: flex; justify-content: space-between; align-items: center; padding: 12px 18px; border-radius: 14px; font-size: 13px; }
.key-banner.on { background: #ecfdf5; color: #065f46; border: 1px solid #a7f3d0; }
.key-banner.off { background: #fff7ed; color: #9a3412; border: 1px solid #fed7aa; }
.kpi-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 16px; }
.kpi { background: rgba(255, 255, 255, 0.86); backdrop-filter: saturate(180%) blur(20px); border-radius: 22px; padding: 20px; border: 0.5px solid rgba(255, 255, 255, 0.88); box-shadow: var(--ios-shadow-card); display: flex; flex-direction: column; gap: 4px; transition: transform 0.3s var(--ios-spring-bouncy); }
.kpi:hover { transform: translateY(-3px); }
.kpi span { font-size: 13px; color: rgba(60, 60, 67, 0.65); }
.kpi strong { font-size: 27px; color: #1c1c1e; letter-spacing: -0.02em; }
.kpi small { color: #8e8e93; }
.grid2 { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
.card { background: rgba(255, 255, 255, 0.86); backdrop-filter: saturate(180%) blur(20px); border-radius: 24px; padding: 22px; border: 0.5px solid rgba(255, 255, 255, 0.88); box-shadow: var(--ios-shadow-card); animation: iosSpringFadeUp 0.46s var(--ios-spring) both; }
.card h3 { margin: 0 0 14px; font-size: 16px; color: #1c1c1e; }
.bars { display: flex; gap: 12px; height: 200px; align-items: flex-end; }
.bar-col { flex: 1; display: flex; flex-direction: column; align-items: center; height: 100%; gap: 5px; }
.bar-track { flex: 1; width: 100%; display: flex; align-items: flex-end; background: rgba(118, 118, 128, 0.08); border-radius: 10px; overflow: hidden; }
.bar-fill { width: 100%; background: linear-gradient(180deg, #4da2ff, #007aff); border-radius: 10px 10px 0 0; transform-origin: bottom; animation: iosBarGrow 0.6s var(--ios-spring) both; }
@keyframes iosBarGrow { from { transform: scaleY(0.05); opacity: 0.4; } to { transform: scaleY(1); opacity: 1; } }
.bar-val { font-size: 11px; color: #64748b; }
.bar-date { font-size: 11px; color: #94a3b8; }
@media (max-width: 900px) { .kpi-grid { grid-template-columns: repeat(2, 1fr); } .grid2 { grid-template-columns: 1fr; } }
</style>
