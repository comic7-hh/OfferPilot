<script setup lang="ts">
import { ref, onMounted } from 'vue';
import { ElMessage } from 'element-plus';
import request from '../../utils/request';

const loading = ref(true);
const saving = ref(false);
const persona = ref('STANDARD');
const temperature = ref(0.7);

// 按名称字数从少到多排列
const personas = [
  { code: 'MENTOR', name: '温和引导型', icon: '🌱', desc: '学长/HR 风格，循序渐进启发提问，点评侧重亮点与鼓励，适合热身练习。' },
  { code: 'STANDARD', name: '标准技术型', icon: '💻', desc: '一线研发主管，客观均衡覆盖基础、项目细节与场景设计，对标大厂一/二面。' },
  { code: 'STRESS', name: '高压深挖型', icon: '🔥', desc: '资深架构师压力面，直击底层原理、高并发边界与故障排查，评分严苛。' },
  { code: 'DIRECTOR', name: '业务全局型', icon: '🧭', desc: '技术总监终面官，侧重架构权衡、业务价值落地与复杂问题拆解。' }
];

const fetchStrategy = async () => {
  loading.value = true;
  try {
    const res: any = await request.get('/api/ai/my-strategy');
    persona.value = res.persona || 'STANDARD';
    temperature.value = typeof res.temperature === 'number' ? res.temperature : 0.7;
  } finally {
    loading.value = false;
  }
};

const handleSave = async () => {
  saving.value = true;
  try {
    await request.post('/api/ai/my-strategy', { persona: persona.value, temperature: temperature.value });
    ElMessage.success('已保存，下次面试与 AI 分析即刻生效');
  } finally {
    saving.value = false;
  }
};

const handleReset = async () => {
  await request.post('/api/ai/my-strategy/reset');
  await fetchStrategy();
  ElMessage.success('已恢复默认设置');
};

onMounted(fetchStrategy);
</script>

<template>
  <div class="strategy-page" v-loading="loading">
    <div class="page-head">
      <div>
        <h2>✨ AI 策略与人设配置</h2>
        <p>选择你的专属面试官风格，并调节模型推理温度</p>
      </div>
      <div class="head-actions">
        <el-button round @click="handleReset">恢复默认</el-button>
        <el-button type="primary" round :loading="saving" @click="handleSave">保存生效</el-button>
      </div>
    </div>

    <div class="card">
      <h3>🎭 面试官人设</h3>
      <div class="persona-grid">
        <div
          v-for="p in personas"
          :key="p.code"
          class="persona-card"
          :class="{ active: persona === p.code }"
          @click="persona = p.code"
        >
          <div class="p-icon">{{ p.icon }}</div>
          <div class="p-name">{{ p.name }}</div>
          <div class="p-desc">{{ p.desc }}</div>
        </div>
      </div>
    </div>

    <div class="card">
      <h3>🌡️ 模型推理温度</h3>
      <p class="hint">数值越低回答越严谨稳定，越高越发散有创意（推荐 0.5 - 0.7）。</p>
      <el-slider v-model="temperature" :min="0.1" :max="1.0" :step="0.05" show-input />
    </div>
  </div>
</template>

<style scoped>
.strategy-page { max-width: 960px; margin: 0 auto; display: flex; flex-direction: column; gap: 20px; }
.page-head { display: flex; justify-content: space-between; align-items: flex-end; }
.page-head h2 { margin: 0 0 6px; color: #0f172a; }
.page-head p { margin: 0; color: #64748b; font-size: 14px; }
.head-actions { display: flex; gap: 10px; }
.card { background: rgba(255, 255, 255, 0.86); backdrop-filter: saturate(180%) blur(22px); border-radius: 24px; padding: 24px; border: 0.5px solid rgba(255, 255, 255, 0.88); box-shadow: var(--ios-shadow-card); animation: iosSpringFadeUp 0.44s var(--ios-spring) both; }
.card h3 { margin: 0 0 16px; font-size: 17px; color: #1c1c1e; }
.hint { margin: -8px 0 16px; font-size: 13px; color: rgba(60, 60, 67, 0.65); }
.persona-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 14px; }
.persona-card { border: 1.5px solid transparent; border-radius: 20px; padding: 18px; cursor: pointer; transition: transform 0.32s var(--ios-spring-bouncy), background-color 0.2s ease, border-color 0.2s ease, box-shadow 0.25s var(--ios-spring); background: rgba(118, 118, 128, 0.07); }
.persona-card:hover { background: rgba(118, 118, 128, 0.11); transform: translateY(-3px); }
.persona-card.active { border-color: var(--ios-blue); background: rgba(0, 122, 255, 0.09); box-shadow: 0 8px 22px rgba(0, 122, 255, 0.14); transform: translateY(-2px); }
.p-icon { font-size: 26px; margin-bottom: 8px; }
.p-name { font-weight: 700; color: #0f172a; margin-bottom: 6px; }
.p-desc { font-size: 12.5px; color: #64748b; line-height: 1.6; }
@media (max-width: 900px) { .persona-grid { grid-template-columns: repeat(2, 1fr); } }
</style>
