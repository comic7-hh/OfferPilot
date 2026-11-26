<script setup lang="ts">
import { ref, onMounted, reactive } from 'vue';
import { ElMessage } from 'element-plus';
import { Search, Refresh, View, DocumentCopy, CircleCheck, CircleClose } from '@element-plus/icons-vue';
import { getAdminAuditLogs, getAdminAuditModules } from '../../api/admin';
import type { AuditLogItem } from '../../api/admin';

const loading = ref(false);
const logs = ref<AuditLogItem[]>([]);
const total = ref(0);
const modulesList = ref<string[]>([]);

const query = reactive({
  page: 1,
  pageSize: 10,
  module: '',
  status: '',
  operatorEmail: '',
  startTime: '',
  endTime: ''
});

const dateRange = ref<[Date, Date] | null>(null);

// 详情抽屉
const detailVisible = ref(false);
const selectedLog = ref<AuditLogItem | null>(null);

const fetchModules = async () => {
  try {
    const list = await getAdminAuditModules();
    modulesList.value = list;
  } catch (e) {
    // 降级兜底模块
    modulesList.value = ['AI策略中心', '用户权限治理', '系统监控与运维', '敏感数据访问'];
  }
};

const fetchLogs = async () => {
  loading.value = true;
  try {
    if (dateRange.value && dateRange.value.length === 2) {
      const start = dateRange.value[0];
      const end = dateRange.value[1];
      query.startTime = `${start.getFullYear()}-${String(start.getMonth() + 1).padStart(2, '0')}-${String(start.getDate()).padStart(2, '0')} 00:00:00`;
      query.endTime = `${end.getFullYear()}-${String(end.getMonth() + 1).padStart(2, '0')}-${String(end.getDate()).padStart(2, '0')} 23:59:59`;
    } else {
      query.startTime = '';
      query.endTime = '';
    }

    const res = await getAdminAuditLogs({
      page: query.page,
      pageSize: query.pageSize,
      module: query.module || undefined,
      status: query.status || undefined,
      operatorEmail: query.operatorEmail ? query.operatorEmail.trim() : undefined,
      startTime: query.startTime || undefined,
      endTime: query.endTime || undefined
    });

    logs.value = res.records || [];
    total.value = res.total || 0;
  } catch (error: any) {
    ElMessage.error(error.message || '获取审计日志失败');
  } finally {
    loading.value = false;
  }
};

const handleSearch = () => {
  query.page = 1;
  fetchLogs();
};

const handleReset = () => {
  query.page = 1;
  query.module = '';
  query.status = '';
  query.operatorEmail = '';
  dateRange.value = null;
  fetchLogs();
};

const handlePageChange = (newPage: number) => {
  query.page = newPage;
  fetchLogs();
};

const handleSizeChange = (newSize: number) => {
  query.pageSize = newSize;
  query.page = 1;
  fetchLogs();
};

const openDetail = (row: AuditLogItem) => {
  selectedLog.value = row;
  detailVisible.value = true;
};

const copyParams = () => {
  if (!selectedLog.value || !selectedLog.value.params) return;
  navigator.clipboard.writeText(selectedLog.value.params).then(() => {
    ElMessage.success('请求参数已复制至剪贴板');
  }).catch(() => {
    ElMessage.warning('复制失败，请手动选取');
  });
};

onMounted(() => {
  fetchModules();
  fetchLogs();
});
</script>

<template>
  <div class="admin-logs-page" v-loading="loading">
    <!-- 顶部标题栏 -->
    <div class="page-header">
      <div class="header-left">
        <h2 class="title">📜 全局系统审计日志</h2>
        <p class="subtitle">实时监控与审计全平台敏感操作轨迹，确保系统安全合规与抗抵赖</p>
      </div>
      <div class="header-actions">
        <el-button class="ios-btn-action" round :icon="Refresh" @click="fetchLogs">刷新日志</el-button>
      </div>
    </div>

    <!-- 顶部检索与筛选卡片 -->
    <div class="filter-card">
      <el-form :inline="true" class="filter-form">
        <el-form-item label="所属业务模块">
          <el-select v-model="query.module" placeholder="全部模块" clearable style="width: 170px;">
            <el-option label="全部模块" value="" />
            <el-option v-for="m in modulesList" :key="m" :label="m" :value="m" />
          </el-select>
        </el-form-item>

        <el-form-item label="执行状态">
          <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px;">
            <el-option label="全部状态" value="" />
            <el-option label="成功 (SUCCESS)" value="SUCCESS" />
            <el-option label="失败 (FAIL)" value="FAIL" />
          </el-select>
        </el-form-item>

        <el-form-item label="操作人">
          <el-input 
            v-model="query.operatorEmail" 
            placeholder="搜索账号 / 邮箱" 
            clearable 
            :prefix-icon="Search"
            style="width: 200px;" 
            @keyup.enter="handleSearch"
          />
        </el-form-item>

        <el-form-item label="时间范围">
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 250px;"
          />
        </el-form-item>

        <el-form-item class="form-btns">
          <el-button type="primary" round class="ios-btn-primary" @click="handleSearch">查询</el-button>
          <el-button round class="ios-btn-default" @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- 数据表格卡片 -->
    <div class="table-card">
      <el-table :data="logs" style="width: 100%" class="ios-table" empty-text="暂无审计日志记录">
        <el-table-column prop="id" label="ID" width="75" align="center" />
        
        <el-table-column prop="createdAt" label="操作时间" width="175" sortable>
          <template #default="{ row }">
            <span class="time-text">{{ row.createdAt }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="module" label="所属模块" width="145">
          <template #default="{ row }">
            <el-tag round effect="plain" class="module-tag">{{ row.module }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column prop="description" label="操作描述" min-width="190">
          <template #default="{ row }">
            <span class="desc-text">{{ row.description }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="operatorEmail" label="操作人" min-width="190">
          <template #default="{ row }">
            <div class="operator-cell">
              <span class="op-email">{{ row.operatorEmail || '系统' }}</span>
              <el-tag 
                v-if="row.operatorRole === 'ADMIN'" 
                size="small" 
                type="warning" 
                effect="dark" 
                round 
                class="role-badge"
              >
                管理员
              </el-tag>
              <el-tag 
                v-else-if="row.operatorRole === 'USER'" 
                size="small" 
                type="info" 
                effect="plain" 
                round 
                class="role-badge"
              >
                求职者
              </el-tag>
              <el-tag 
                v-else 
                size="small" 
                type="info" 
                effect="plain" 
                round 
                class="role-badge"
              >
                系统
              </el-tag>
            </div>
          </template>
        </el-table-column>

        <el-table-column prop="ipAddress" label="客户端 IP" width="135">
          <template #default="{ row }">
            <span class="ip-text">{{ row.ipAddress || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="executionTime" label="耗时" width="95" align="center">
          <template #default="{ row }">
            <span class="time-cost" :class="{ 'cost-slow': (row.executionTime || 0) > 1000 }">
              {{ row.executionTime != null ? row.executionTime + 'ms' : '-' }}
            </span>
          </template>
        </el-table-column>

        <el-table-column prop="status" label="状态" width="105" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.status === 'SUCCESS'" type="success" effect="light" round class="status-tag">
              <el-icon><CircleCheck /></el-icon> 成功
            </el-tag>
            <el-tag v-else type="danger" effect="light" round class="status-tag">
              <el-icon><CircleClose /></el-icon> 异常
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="详情" width="100" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" class="detail-btn" :icon="View" @click="openDetail(row)">
              详情
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- 分页栏 -->
      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          :total="total"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </div>

    <!-- 详情抽屉 (iOS 磨砂卡片质感) -->
    <el-drawer
      v-model="detailVisible"
      title="📜 审计日志详细轨迹"
      direction="rtl"
      size="520px"
      custom-class="ios-drawer"
    >
      <div v-if="selectedLog" class="detail-content">
        <div class="detail-section">
          <div class="section-title">核心元数据</div>
          <div class="info-grid">
            <div class="info-row">
              <span class="info-label">日志编号：</span>
              <span class="info-val">#{{ selectedLog.id }}</span>
            </div>
            <div class="info-row">
              <span class="info-label">触发时间：</span>
              <span class="info-val">{{ selectedLog.createdAt }}</span>
            </div>
            <div class="info-row">
              <span class="info-label">所属模块：</span>
              <span class="info-val"><el-tag size="small" round>{{ selectedLog.module }}</el-tag></span>
            </div>
            <div class="info-row">
              <span class="info-label">操作行为：</span>
              <span class="info-val font-mono">{{ selectedLog.action }}</span>
            </div>
            <div class="info-row">
              <span class="info-label">操作描述：</span>
              <span class="info-val font-bold">{{ selectedLog.description }}</span>
            </div>
            <div class="info-row">
              <span class="info-label">执行状态：</span>
              <span class="info-val">
                <el-tag v-if="selectedLog.status === 'SUCCESS'" type="success" size="small" round>执行成功</el-tag>
                <el-tag v-else type="danger" size="small" round>执行失败</el-tag>
              </span>
            </div>
            <div class="info-row">
              <span class="info-label">接口耗时：</span>
              <span class="info-val">{{ selectedLog.executionTime != null ? selectedLog.executionTime + ' ms' : '-' }}</span>
            </div>
          </div>
        </div>

        <div class="detail-section">
          <div class="section-title">操作人与环境上下文</div>
          <div class="info-grid">
            <div class="info-row">
              <span class="info-label">操作人邮箱：</span>
              <span class="info-val">{{ selectedLog.operatorEmail || '系统' }}</span>
            </div>
            <div class="info-row">
              <span class="info-label">操作人角色：</span>
              <span class="info-val">{{ selectedLog.operatorRole }}</span>
            </div>
            <div class="info-row">
              <span class="info-label">客户端 IP：</span>
              <span class="info-val font-mono">{{ selectedLog.ipAddress || '-' }}</span>
            </div>
          </div>
        </div>

        <div v-if="selectedLog.errorMsg" class="detail-section">
          <div class="section-title text-danger">异常抛出信息</div>
          <div class="error-box">
            {{ selectedLog.errorMsg }}
          </div>
        </div>

        <div class="detail-section">
          <div class="section-title header-with-btn">
            <span>请求入参快照 (自动脱敏)</span>
            <el-button link type="primary" size="small" :icon="DocumentCopy" @click="copyParams">
              复制入参
            </el-button>
          </div>
          <div class="code-box">
            <pre>{{ selectedLog.params || '（无入参数据）' }}</pre>
          </div>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.admin-logs-page {
  padding: 24px;
  background-color: #f6f8fa;
  min-height: calc(100vh - 64px);
}

.page-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

.title {
  font-size: 24px;
  font-weight: 700;
  color: #1d1d1f;
  margin: 0 0 6px 0;
  letter-spacing: -0.5px;
}

.subtitle {
  font-size: 14px;
  color: #86868b;
  margin: 0;
}

.ios-btn-action {
  background: rgba(255, 255, 255, 0.85);
  backdrop-filter: blur(20px);
  border: 1px solid rgba(0, 0, 0, 0.08);
  color: #1d1d1f;
  font-weight: 500;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
  transition: all 0.2s ease;
}

.ios-btn-action:hover {
  background: #ffffff;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
  transform: translateY(-1px);
}

/* 过滤卡片 */
.filter-card {
  background: rgba(255, 255, 255, 0.88);
  backdrop-filter: blur(20px);
  border-radius: 18px;
  padding: 18px 24px 4px 24px;
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.04);
  border: 1px solid rgba(255, 255, 255, 0.6);
  margin-bottom: 20px;
}

.filter-form :deep(.el-form-item) {
  margin-bottom: 14px;
  margin-right: 20px;
}

.ios-btn-primary {
  background: #0071e3;
  border-color: #0071e3;
  padding: 8px 20px;
  font-weight: 500;
}

.ios-btn-default {
  background: #f5f5f7;
  border-color: #e5e5ea;
  color: #1d1d1f;
  padding: 8px 20px;
}

/* 表格卡片 */
.table-card {
  background: rgba(255, 255, 255, 0.88);
  backdrop-filter: blur(20px);
  border-radius: 20px;
  padding: 20px;
  box-shadow: 0 4px 24px rgba(0, 0, 0, 0.04);
  border: 1px solid rgba(255, 255, 255, 0.6);
}

.ios-table {
  border-radius: 12px;
  overflow: hidden;
}

.time-text {
  font-size: 13px;
  color: #48484a;
  font-variant-numeric: tabular-nums;
}

.module-tag {
  background: #f0f4f8;
  border-color: #d8e2ec;
  color: #2c3e50;
  font-weight: 500;
}

.desc-text {
  font-weight: 500;
  color: #1c1c1e;
}

.operator-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.op-email {
  font-size: 13px;
  color: #1d1d1f;
}

.role-badge {
  font-size: 11px;
  height: 20px;
  padding: 0 8px;
}

.ip-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  color: #636366;
}

.time-cost {
  font-size: 12px;
  color: #34c759;
  font-weight: 600;
}

.cost-slow {
  color: #ff9500;
}

.status-tag {
  font-weight: 600;
  font-size: 12px;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.detail-btn {
  font-weight: 600;
  color: #0071e3;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 20px;
  padding-top: 12px;
}

/* 抽屉样式 */
.detail-content {
  padding: 0 8px;
}

.detail-section {
  margin-bottom: 24px;
  background: #f9f9fb;
  border-radius: 14px;
  padding: 16px;
  border: 1px solid #ededf0;
}

.section-title {
  font-size: 14px;
  font-weight: 600;
  color: #1d1d1f;
  margin-bottom: 12px;
}

.header-with-btn {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.info-grid {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.info-row {
  display: flex;
  align-items: center;
  font-size: 13px;
}

.info-label {
  width: 95px;
  color: #86868b;
  flex-shrink: 0;
}

.info-val {
  color: #1d1d1f;
  word-break: break-all;
}

.font-mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}

.font-bold {
  font-weight: 600;
}

.error-box {
  background: #fff2f2;
  border: 1px solid #ffd1d1;
  border-radius: 10px;
  padding: 12px;
  color: #d32f2f;
  font-size: 13px;
  line-height: 1.5;
  word-break: break-all;
}

.text-danger {
  color: #ff3b30;
}

.code-box {
  background: #1c1c1e;
  color: #30d158;
  border-radius: 10px;
  padding: 12px;
  max-height: 300px;
  overflow: auto;
}

.code-box pre {
  margin: 0;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
