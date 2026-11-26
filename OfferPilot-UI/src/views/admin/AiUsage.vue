<script setup lang="ts">
import { ref, onMounted, computed } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { 
  Refresh, 
  Setting, 
  Delete, 
  TrendCharts, 
  Coin, 
  Cpu, 
  Odometer, 
  WarningFilled, 
  CircleCheckFilled,
  Connection
} from '@element-plus/icons-vue';
import { 
  getAdminAiUsage, 
  updateAdminAiQuota, 
  resetAdminAiUsage,
  seedAdminAiUsage
} from '../../api/admin';
import type { AiUsageOverview, AiQuotaConfig } from '../../api/admin';

const loading = ref(true);
const usageData = ref<AiUsageOverview>({
  todayCalls: 0,
  todayTokens: 0,
  todayCost: 0,
  totalCalls: 0,
  totalTokens: 0,
  totalCost: 0,
  dailyTokenQuota: 1000000,
  userDailyCallLimit: 1,
  costPerKTokens: 0.002,
  quotaUsagePercent: 0,
  quotaStatus: 'HEALTHY',
  trend: []
});

const drawerVisible = ref(false);
const savingQuota = ref(false);
const quotaForm = ref<AiQuotaConfig>({
  dailyTokenQuota: 1000000,
  userDailyCallLimit: 1,
  costPerKTokens: 0.002
});

const fetchUsage = async () => {
  loading.value = true;
  try {
    const res = await getAdminAiUsage();
    usageData.value = res;
    quotaForm.value = {
      dailyTokenQuota: res.dailyTokenQuota,
      userDailyCallLimit: res.userDailyCallLimit,
      costPerKTokens: res.costPerKTokens
    };
  } catch (error: any) {
    ElMessage.error(error.message || '获取 AI 用量大盘失败');
  } finally {
    loading.value = false;
  }
};

onMounted(() => {
  fetchUsage();
});

const openDrawer = () => {
  quotaForm.value = {
    dailyTokenQuota: usageData.value.dailyTokenQuota,
    userDailyCallLimit: usageData.value.userDailyCallLimit,
    costPerKTokens: usageData.value.costPerKTokens
  };
  drawerVisible.value = true;
};

const handleSaveQuota = async () => {
  if (!quotaForm.value.dailyTokenQuota || quotaForm.value.dailyTokenQuota <= 0) {
    ElMessage.warning('每日 Token 预算必须大于 0');
    return;
  }
  if (quotaForm.value.userDailyCallLimit === undefined || quotaForm.value.userDailyCallLimit < 0) {
    ElMessage.warning('单人每日免费体验限额不能小于 0');
    return;
  }
  savingQuota.value = true;
  try {
    await updateAdminAiQuota(quotaForm.value);
    ElMessage.success('配额与成本配置更新成功！');
    drawerVisible.value = false;
    await fetchUsage();
  } catch (error: any) {
    ElMessage.error(error.message || '更新配额失败');
  } finally {
    savingQuota.value = false;
  }
};

const handleResetUsage = () => {
  ElMessageBox.confirm(
    '警告：重置将清空 Redis 中记录的全站今日及累计 AI 用量计数器（包含 Token 数与调用次数）。此操作不可撤销，确定执行重置吗？',
    '危险操作：重置 AI 用量统计',
    {
      confirmButtonText: '确定清空重置',
      cancelButtonText: '取消',
      type: 'warning',
      roundButton: true
    }
  ).then(async () => {
    try {
      await resetAdminAiUsage();
      ElMessage.success('AI 用量计数已重置！');
      await fetchUsage();
    } catch (e: any) {
      ElMessage.error(e.message || '重置失败');
    }
  }).catch(() => {});
};

const syncingSeed = ref(false);
const handleSyncSeed = async () => {
  syncingSeed.value = true;
  try {
    await seedAdminAiUsage(17, 19498);
    ElMessage.success('已将今日初始用量基线成功对齐（17 次调用，19,498 Tokens）！');
    await fetchUsage();
  } catch (e: any) {
    ElMessage.error(e.message || '对齐用量失败');
  } finally {
    syncingSeed.value = false;
  }
};

// 预设配置模板
const applyPreset = (preset: 'byok' | 'standard' | 'strict' | 'relaxed') => {
  if (preset === 'byok') {
    quotaForm.value.dailyTokenQuota = 500000;
    quotaForm.value.userDailyCallLimit = 1;
    quotaForm.value.costPerKTokens = 0.002;
  } else if (preset === 'standard') {
    quotaForm.value.dailyTokenQuota = 1000000;
    quotaForm.value.userDailyCallLimit = 50;
    quotaForm.value.costPerKTokens = 0.002;
  } else if (preset === 'strict') {
    quotaForm.value.dailyTokenQuota = 300000;
    quotaForm.value.userDailyCallLimit = 5;
    quotaForm.value.costPerKTokens = 0.002;
  } else if (preset === 'relaxed') {
    quotaForm.value.dailyTokenQuota = 3000000;
    quotaForm.value.userDailyCallLimit = 150;
    quotaForm.value.costPerKTokens = 0.002;
  }
};

// 辅助计算趋势柱状图最高高度比例
const maxTrendTokens = computed(() => {
  if (!usageData.value.trend || usageData.value.trend.length === 0) return 1000;
  const maxVal = Math.max(...usageData.value.trend.map(t => t.tokens));
  return maxVal > 0 ? maxVal : 1000;
});
</script>

<template>
  <div class="ai-usage-page" v-loading="loading">
    <!-- 顶部标题与操作栏 -->
    <div class="page-header">
      <div>
        <div class="header-badge">
          <span class="badge-dot"></span>
          <span>ADMIN ACCESS · 成本与风控</span>
        </div>
        <h1>AI Token 用量与成本监控大盘</h1>
        <p class="subtitle">实时监控全站大模型吞吐量、单人限额与日预算预警，保障大模型调用成本可控</p>
      </div>

      <div class="header-actions">
        <el-button round :icon="Refresh" @click="fetchUsage" class="ios-btn">
          刷新大盘
        </el-button>
        <el-button type="primary" round :icon="Setting" @click="openDrawer" class="ios-btn-primary">
          配置额度与成本
        </el-button>
        <el-button type="danger" plain round :icon="Delete" @click="handleResetUsage" class="ios-btn">
          重置用量
        </el-button>
      </div>
    </div>

    <!-- DeepSeek 官方直连云端账户卡片 -->
    <div class="official-account-banner">
      <div class="account-left">
        <div class="brand-badge">
          <span class="brand-logo">⚡</span>
          <span class="brand-title">DeepSeek 开放平台 · 官方账户实时直连</span>
          <el-tag v-if="usageData.officialBalance?.available" size="small" type="success" effect="dark" round class="pulse-tag">
            ● 官方 API 正常在线
          </el-tag>
          <el-tag v-else size="small" type="danger" effect="plain" round>
            ○ 账户余额预警 / 未就绪
          </el-tag>
        </div>
        <div class="account-balances">
          <div class="balance-item">
            <span class="balance-label">充值真实现金余额</span>
            <span class="balance-val text-green">¥ {{ usageData.officialBalance?.totalBalance || '0.00' }} <small>CNY</small></span>
          </div>
          <div class="balance-divider"></div>
          <div class="balance-item">
            <span class="balance-label">充值可用余额</span>
            <span class="balance-sub-val">¥ {{ usageData.officialBalance?.toppedUpBalance || '0.00' }}</span>
          </div>
          <div class="balance-divider"></div>
          <div class="balance-item">
            <span class="balance-label">赠送额度余额</span>
            <span class="balance-sub-val">¥ {{ usageData.officialBalance?.grantedBalance || '0.00' }}</span>
          </div>
        </div>
      </div>
      <div class="account-right">
        <div class="api-notice">
          <el-icon><Connection /></el-icon>
          <span>数据直连 DeepSeek 官方账务端点 (/user/balance)</span>
        </div>
        <el-button 
          size="small" 
          round 
          :loading="syncingSeed"
          @click="handleSyncSeed" 
          class="sync-seed-btn"
        >
          对齐今日官方已消耗 (17次/19,498 Tokens)
        </el-button>
      </div>
    </div>

    <!-- 预算健康指示条 (Alert Banner) -->
    <div 
      class="budget-alert-card" 
      :class="{
        'alert-healthy': usageData.quotaStatus === 'HEALTHY',
        'alert-warning': usageData.quotaStatus === 'WARNING',
        'alert-exceeded': usageData.quotaStatus === 'EXCEEDED'
      }"
    >
      <div class="alert-content">
        <div class="alert-icon">
          <el-icon v-if="usageData.quotaStatus === 'HEALTHY'"><CircleCheckFilled /></el-icon>
          <el-icon v-else-if="usageData.quotaStatus === 'WARNING'"><WarningFilled /></el-icon>
          <el-icon v-else><WarningFilled /></el-icon>
        </div>
        <div class="alert-text">
          <div class="alert-title">
            <span v-if="usageData.quotaStatus === 'HEALTHY'">日预算健康度良好</span>
            <span v-else-if="usageData.quotaStatus === 'WARNING'">日预算已达高位预警线</span>
            <span v-else>当日 Token 预算已熔断超限</span>
            <span class="usage-pill">{{ usageData.quotaUsagePercent }}% 已使用</span>
          </div>
          <div class="alert-desc">
            今日已消耗 <strong>{{ usageData.todayTokens.toLocaleString() }}</strong> Tokens / 预算上限 {{ usageData.dailyTokenQuota.toLocaleString() }} Tokens。
            单用户每日频次上限为 <strong>{{ usageData.userDailyCallLimit }}</strong> 次。
          </div>
        </div>
      </div>
      <div class="progress-wrap">
        <el-progress 
          :percentage="Math.min(usageData.quotaUsagePercent, 100)" 
          :status="usageData.quotaStatus === 'EXCEEDED' ? 'exception' : (usageData.quotaStatus === 'WARNING' ? 'warning' : 'success')"
          :stroke-width="10"
          :show-text="false"
        />
      </div>
    </div>

    <!-- 四大核心 KPI 卡片 (iOS 毛玻璃圆角) -->
    <div class="kpi-grid">
      <!-- 今日调用 -->
      <div class="kpi-card">
        <div class="kpi-header">
          <span class="kpi-title">今日调用频次</span>
          <div class="kpi-icon-badge badge-blue">
            <el-icon><Cpu /></el-icon>
          </div>
        </div>
        <div class="kpi-value-wrap">
          <div class="kpi-value">{{ usageData.todayCalls.toLocaleString() }}<span class="kpi-unit">次</span></div>
          <div class="kpi-sub">历史全站累计 {{ usageData.totalCalls.toLocaleString() }} 次</div>
        </div>
      </div>

      <!-- 今日 Tokens -->
      <div class="kpi-card">
        <div class="kpi-header">
          <span class="kpi-title">今日 Token 吞吐</span>
          <div class="kpi-icon-badge badge-purple">
            <el-icon><TrendCharts /></el-icon>
          </div>
        </div>
        <div class="kpi-value-wrap">
          <div class="kpi-value">{{ usageData.todayTokens.toLocaleString() }}<span class="kpi-unit">Tokens</span></div>
          <div class="kpi-sub">历史全站累计 {{ usageData.totalTokens.toLocaleString() }} Tokens</div>
        </div>
      </div>

      <!-- 今日支出 -->
      <div class="kpi-card">
        <div class="kpi-header">
          <span class="kpi-title">今日成本支出</span>
          <div class="kpi-icon-badge badge-green">
            <el-icon><Coin /></el-icon>
          </div>
        </div>
        <div class="kpi-value-wrap">
          <div class="kpi-value">¥ {{ usageData.todayCost.toFixed(4) }}</div>
          <div class="kpi-sub">累计支出折算 ¥ {{ usageData.totalCost.toFixed(4) }}</div>
        </div>
      </div>

      <!-- 单人限额与日预算 -->
      <div class="kpi-card">
        <div class="kpi-header">
          <span class="kpi-title">单人日频次阈值</span>
          <div class="kpi-icon-badge badge-orange">
            <el-icon><Odometer /></el-icon>
          </div>
        </div>
        <div class="kpi-value-wrap">
          <div class="kpi-value">{{ usageData.userDailyCallLimit }}<span class="kpi-unit">次/人·日</span></div>
          <div class="kpi-sub">单价 ¥{{ usageData.costPerKTokens }}/1k tokens</div>
        </div>
      </div>
    </div>

    <!-- 近 7 天用量趋势与明细 -->
    <div class="section-layout">
      <!-- 趋势柱状图 -->
      <div class="chart-card">
        <div class="card-head">
          <div class="head-title">
            <span>📊 近 7 天 AI Token 消耗走势</span>
            <span class="head-sub">按日聚合 Token 流量柱形对比</span>
          </div>
        </div>

        <div class="chart-container" v-if="usageData.trend && usageData.trend.length > 0">
          <div class="bar-chart-flex">
            <div 
              v-for="item in usageData.trend" 
              :key="item.fullDate" 
              class="bar-column"
            >
              <div class="bar-val-tip">
                <span class="tip-tokens">{{ item.tokens > 1000 ? (item.tokens / 1000).toFixed(1) + 'k' : item.tokens }}</span>
              </div>
              <div class="bar-track">
                <div 
                  class="bar-fill" 
                  :style="{ height: `${Math.max((item.tokens / maxTrendTokens) * 100, 6)}%` }"
                  :class="{ 'bar-fill-today': item.fullDate === usageData.trend[usageData.trend.length - 1].fullDate }"
                ></div>
              </div>
              <div class="bar-date-label">{{ item.date }}</div>
              <div class="bar-call-label">{{ item.calls }} 次</div>
            </div>
          </div>
        </div>
        <div v-else class="empty-chart">
          暂无近 7 天调用历史
        </div>
      </div>

      <!-- 明细表格 -->
      <div class="table-card">
        <div class="card-head">
          <div class="head-title">
            <span>📜 近 7 天明细账单</span>
            <span class="head-sub">每日调用次数与费用折算明细</span>
          </div>
        </div>

        <el-table 
          :data="[...usageData.trend].reverse()" 
          style="width: 100%" 
          class="ios-table"
          empty-text="暂无明细数据"
        >
          <el-table-column label="日期" min-width="120">
            <template #default="{ row }">
              <span class="table-date">{{ row.fullDate }}</span>
            </template>
          </el-table-column>
          <el-table-column label="调用频次" width="100" align="center">
            <template #default="{ row }">
              <el-tag size="small" effect="plain" round>{{ row.calls }} 次</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="Token 吞吐" min-width="130" align="right">
            <template #default="{ row }">
              <span class="table-token">{{ row.tokens.toLocaleString() }}</span>
            </template>
          </el-table-column>
          <el-table-column label="估算费用" min-width="120" align="right">
            <template #default="{ row }">
              <span class="table-cost">¥ {{ row.cost.toFixed(4) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <!-- 配置抽屉 (Drawer) -->
    <el-drawer
      v-model="drawerVisible"
      title="⚙️ AI 额度配额与成本管控配置"
      size="440px"
      direction="rtl"
      custom-class="ios-drawer"
    >
      <div class="drawer-body">
        <div class="preset-section">
          <div class="preset-label">快捷应用模板：</div>
          <div class="preset-buttons">
            <el-button size="small" type="primary" plain round @click="applyPreset('byok')">BYOK 体验 (1次/日)</el-button>
            <el-button size="small" round @click="applyPreset('standard')">标准模板</el-button>
            <el-button size="small" round @click="applyPreset('strict')">严格风控</el-button>
            <el-button size="small" round @click="applyPreset('relaxed')">宽松模式</el-button>
          </div>
        </div>

        <el-form label-position="top" class="drawer-form">
          <el-form-item label="系统每日全局 Token 预算上限 (Tokens)">
            <el-input-number 
              v-model="quotaForm.dailyTokenQuota" 
              :min="10000" 
              :max="100000000" 
              :step="100000"
              style="width: 100%;"
            />
            <div class="form-tip">当前设置折合约 {{ ((quotaForm.dailyTokenQuota || 0) / 10000).toFixed(0) }} 万 Tokens/天。当日全站超过此限额时触发警报。</div>
          </el-form-item>

          <el-form-item label="未绑定 Key 用户每日免费体验阈值 (次/人·日)">
            <el-input-number 
              v-model="quotaForm.userDailyCallLimit" 
              :min="0" 
              :max="1000" 
              :step="1"
              style="width: 100%;"
            />
            <div class="form-tip">未导入个人 API Key 的用户每日可免费调用平台公共密钥的次数（默认 1 次/日；设为 0 则强制要求自带 Key）。已导入个人 Key 的用户不受此限制。</div>
          </el-form-item>

          <el-form-item label="每千 Token 估算单价 (元 / 1k tokens)">
            <el-input-number 
              v-model="quotaForm.costPerKTokens" 
              :min="0.0001" 
              :max="1" 
              :step="0.0005"
              :precision="4"
              style="width: 100%;"
            />
            <div class="form-tip">用于在监控大盘中将 Token 吞吐量折算为人民币支出，例如 GPT-4o-mini 或 DeepSeek 常见单价约 0.002 元/千Token。</div>
          </el-form-item>
        </el-form>

        <div class="drawer-footer">
          <el-button round @click="drawerVisible = false">取消</el-button>
          <el-button type="primary" round :loading="savingQuota" @click="handleSaveQuota">
            保存配置
          </el-button>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.ai-usage-page {
  padding: 8px 12px 30px;
}

/* 页面顶部 Header */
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

.header-actions {
  display: flex;
  gap: 10px;
}

.ios-btn {
  border: 1px solid rgba(0, 0, 0, 0.08);
  background: #ffffff;
  font-weight: 500;
}

.ios-btn-primary {
  background: #2563eb;
  border: none;
  font-weight: 500;
}

/* DeepSeek 官方直连账户卡片 */
.official-account-banner {
  background: linear-gradient(135deg, #0f172a 0%, #1e293b 100%);
  border-radius: 20px;
  padding: 20px 24px;
  margin-bottom: 20px;
  color: #ffffff;
  display: flex;
  justify-content: space-between;
  align-items: center;
  box-shadow: 0 10px 25px -5px rgba(15, 23, 42, 0.2);
  position: relative;
  overflow: hidden;
}

.official-account-banner::before {
  content: '';
  position: absolute;
  top: -50px;
  right: -50px;
  width: 150px;
  height: 150px;
  background: radial-gradient(circle, rgba(59, 130, 246, 0.25) 0%, transparent 70%);
  border-radius: 50%;
  pointer-events: none;
}

.brand-badge {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.brand-logo {
  font-size: 18px;
}

.brand-title {
  font-size: 14px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: #f1f5f9;
}

.pulse-tag {
  background: rgba(34, 197, 94, 0.2) !important;
  border: 1px solid rgba(34, 197, 94, 0.4) !important;
  color: #4ade80 !important;
  font-weight: 600;
  font-size: 11px;
}

.account-balances {
  display: flex;
  align-items: center;
  gap: 24px;
}

.balance-item {
  display: flex;
  flex-direction: column;
}

.balance-label {
  font-size: 12px;
  color: #94a3b8;
  margin-bottom: 4px;
}

.balance-val {
  font-size: 24px;
  font-weight: 800;
  font-family: monospace;
  letter-spacing: -0.02em;
}

.text-green {
  color: #34d399 !important;
}

.balance-val small {
  font-size: 12px;
  font-weight: 600;
  color: #94a3b8;
}

.balance-sub-val {
  font-size: 16px;
  font-weight: 700;
  color: #f8fafc;
  font-family: monospace;
}

.balance-divider {
  width: 1px;
  height: 32px;
  background: rgba(255, 255, 255, 0.1);
}

.account-right {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 12px;
}

.api-notice {
  font-size: 12px;
  color: #94a3b8;
  display: flex;
  align-items: center;
  gap: 6px;
}

.sync-seed-btn {
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.2);
  color: #e2e8f0;
  transition: all 0.2s;
}
.sync-seed-btn:hover {
  background: rgba(255, 255, 255, 0.2);
  color: #ffffff;
}

/* 预算预警横幅 */
.budget-alert-card {
  border-radius: 18px;
  padding: 16px 20px;
  margin-bottom: 24px;
  border: 1px solid rgba(0, 0, 0, 0.05);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.02);
  transition: all 0.3s;
}

.alert-healthy {
  background: #f0fdf4;
  border-color: #bbf7d0;
}
.alert-healthy .alert-icon { color: #16a34a; }
.alert-healthy .usage-pill { background: #dcfce7; color: #15803d; }

.alert-warning {
  background: #fffbeb;
  border-color: #fde68a;
}
.alert-warning .alert-icon { color: #d97706; }
.alert-warning .usage-pill { background: #fef3c7; color: #b45309; }

.alert-exceeded {
  background: #fef2f2;
  border-color: #fecaca;
}
.alert-exceeded .alert-icon { color: #dc2626; }
.alert-exceeded .usage-pill { background: #fee2e2; color: #b91c1c; }

.alert-content {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 12px;
}

.alert-icon {
  font-size: 26px;
  display: flex;
  align-items: center;
}

.alert-text {
  flex: 1;
}

.alert-title {
  font-size: 15px;
  font-weight: 700;
  color: #0f172a;
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 4px;
}

.usage-pill {
  font-size: 12px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 9999px;
}

.alert-desc {
  font-size: 13px;
  color: #475569;
}
.alert-desc strong {
  color: #0f172a;
}

.progress-wrap {
  width: 100%;
}

/* 四大 KPI 卡片网格 */
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 18px;
  margin-bottom: 24px;
}

.kpi-card {
  background: #ffffff;
  border-radius: 20px;
  padding: 20px;
  border: 1px solid rgba(0, 0, 0, 0.05);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.02);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}

.kpi-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 14px;
}

.kpi-title {
  font-size: 13px;
  font-weight: 600;
  color: #64748b;
}

.kpi-icon-badge {
  width: 36px;
  height: 36px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
}

.badge-blue { background: #eff6ff; color: #2563eb; }
.badge-purple { background: #faf5ff; color: #9333ea; }
.badge-green { background: #f0fdf4; color: #16a34a; }
.badge-orange { background: #fff7ed; color: #ea580c; }

.kpi-value-wrap {
  display: flex;
  flex-direction: column;
}

.kpi-value {
  font-size: 26px;
  font-weight: 700;
  color: #0f172a;
  letter-spacing: -0.02em;
  margin-bottom: 4px;
}

.kpi-unit {
  font-size: 13px;
  font-weight: 500;
  color: #94a3b8;
  margin-left: 4px;
}

.kpi-sub {
  font-size: 12px;
  color: #94a3b8;
}

/* 走势与明细排版 */
.section-layout {
  display: grid;
  grid-template-columns: 3fr 2fr;
  gap: 20px;
}

.chart-card, .table-card {
  background: #ffffff;
  border-radius: 20px;
  padding: 20px;
  border: 1px solid rgba(0, 0, 0, 0.05);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.02);
}

.card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

.head-title {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.head-title span:first-child {
  font-size: 15px;
  font-weight: 700;
  color: #0f172a;
}
.head-sub {
  font-size: 12px;
  color: #94a3b8;
}

/* 柱状图容器 */
.chart-container {
  height: 260px;
  display: flex;
  align-items: flex-end;
  padding: 10px 0;
}

.bar-chart-flex {
  width: 100%;
  height: 100%;
  display: flex;
  justify-content: space-around;
  align-items: flex-end;
  gap: 12px;
}

.bar-column {
  flex: 1;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-end;
  position: relative;
}

.bar-val-tip {
  font-size: 11px;
  color: #64748b;
  margin-bottom: 6px;
  font-weight: 600;
}

.bar-track {
  width: 28px;
  height: 180px;
  background: #f1f5f9;
  border-radius: 8px;
  display: flex;
  align-items: flex-end;
  overflow: hidden;
}

.bar-fill {
  width: 100%;
  background: linear-gradient(180deg, #60a5fa 0%, #3b82f6 100%);
  border-radius: 8px;
  transition: height 0.6s cubic-bezier(0.4, 0, 0.2, 1);
}

.bar-fill-today {
  background: linear-gradient(180deg, #38bdf8 0%, #0284c7 100%);
}

.bar-date-label {
  margin-top: 8px;
  font-size: 12px;
  color: #64748b;
  font-weight: 500;
}

.bar-call-label {
  font-size: 11px;
  color: #94a3b8;
}

.empty-chart {
  height: 220px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #94a3b8;
  font-size: 13px;
}

/* 明细表格样式 */
.ios-table {
  --el-table-header-bg-color: #f8fafc;
  --el-table-border-color: #f1f5f9;
}
.ios-table :deep(th.el-table__cell) {
  font-weight: 600;
  color: #475569;
  font-size: 12px;
}
.table-date {
  font-family: monospace;
  font-size: 12px;
  color: #334155;
  font-weight: 500;
}
.table-token {
  font-family: monospace;
  font-size: 12px;
  color: #2563eb;
  font-weight: 600;
}
.table-cost {
  font-family: monospace;
  font-size: 12px;
  color: #16a34a;
  font-weight: 600;
}

/* 抽屉样式 */
.drawer-body {
  padding: 0 4px;
}
.preset-section {
  background: #f8fafc;
  padding: 12px 14px;
  border-radius: 12px;
  margin-bottom: 20px;
}
.preset-label {
  font-size: 12px;
  color: #64748b;
  margin-bottom: 8px;
}
.preset-buttons {
  display: flex;
  gap: 8px;
}
.form-tip {
  font-size: 12px;
  color: #94a3b8;
  line-height: 1.4;
  margin-top: 4px;
}
.drawer-footer {
  margin-top: 32px;
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

@media (max-width: 1024px) {
  .kpi-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .section-layout {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 640px) {
  .page-header {
    flex-direction: column;
    align-items: stretch;
    gap: 14px;
  }
  .kpi-grid {
    grid-template-columns: 1fr;
  }
}
</style>
