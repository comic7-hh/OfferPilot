<script setup lang="ts">
import { ref, onMounted, computed } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Search, Refresh, MoreFilled, Key, SwitchButton } from '@element-plus/icons-vue';
import { 
  getAdminUsers, 
  updateUserRole, 
  updateUserStatus, 
  kickoutUser, 
  resetUserPassword 
} from '../../api/admin';
import type { AdminUserItem } from '../../api/admin';

const loading = ref(true);
const users = ref<AdminUserItem[]>([]);
const searchQuery = ref('');
const roleFilter = ref('ALL');

const fetchUsers = async () => {
  loading.value = true;
  try {
    const list = await getAdminUsers();
    users.value = list;
  } catch (error: any) {
    ElMessage.error(error.message || '获取用户列表失败');
  } finally {
    loading.value = false;
  }
};

onMounted(() => {
  fetchUsers();
});

// 前端快速模糊过滤
const filteredUsers = computed(() => {
  return users.value.filter(u => {
    const matchRole = roleFilter.value === 'ALL' || u.role === roleFilter.value;
    const query = searchQuery.value.trim().toLowerCase();
    if (!query) return matchRole;
    const matchAccount = (u.username && u.username.toLowerCase().includes(query)) ||
                         (u.email && u.email.toLowerCase().includes(query)) ||
                         (u.phone && u.phone.includes(query)) ||
                         (u.status && u.status.toLowerCase().includes(query)) ||
                         String(u.id).includes(query);
    return matchRole && matchAccount;
  });
});

// 统计
const adminCount = computed(() => users.value.filter(u => u.role === 'ADMIN').length);
const userCount = computed(() => users.value.filter(u => u.role === 'USER').length);
const bannedCount = computed(() => users.value.filter(u => u.status === 'BANNED').length);

const handleToggleRole = (user: AdminUserItem) => {
  if (user.id === 1) {
    ElMessage.warning('系统初始超级管理员受保护，不可更改角色');
    return;
  }

  const targetRole = user.role === 'ADMIN' ? 'USER' : 'ADMIN';
  const roleName = targetRole === 'ADMIN' ? '超级管理员' : '普通求职者';

  ElMessageBox.confirm(
    `确定要将用户「${user.username || user.email}」的角色变更为【${roleName}】吗？`,
    '权限变更确认',
    {
      confirmButtonText: '确定变更',
      cancelButtonText: '取消',
      type: 'warning',
      roundButton: true
    }
  ).then(async () => {
    try {
      await updateUserRole(user.id, targetRole);
      ElMessage.success('用户权限更新成功！');
      await fetchUsers();
    } catch (e: any) {
      ElMessage.error(e.message || '更新角色失败');
    }
  }).catch(() => {});
};

const handleToggleStatus = (user: AdminUserItem) => {
  if (user.id === 1) {
    ElMessage.warning('系统初始超级管理员受保护，不可封禁');
    return;
  }

  const isBan = user.status !== 'BANNED';
  const actionText = isBan ? '封禁' : '解封';
  const confirmMsg = isBan
    ? `确定要封禁用户「${user.username || user.email}」吗？\n封禁后该用户将立即被强制下线且无法再登录系统！`
    : `确定要解封用户「${user.username || user.email}」吗？恢复后该用户可正常登录使用。`;

  ElMessageBox.confirm(confirmMsg, `${actionText}确认`, {
    confirmButtonText: `确定${actionText}`,
    cancelButtonText: '取消',
    type: isBan ? 'error' : 'warning',
    roundButton: true
  }).then(async () => {
    try {
      await updateUserStatus(user.id, isBan ? 'BANNED' : 'ACTIVE');
      ElMessage.success(`用户已成功${actionText}！`);
      await fetchUsers();
    } catch (e: any) {
      ElMessage.error(e.message || `${actionText}失败`);
    }
  }).catch(() => {});
};

const handleKickout = (user: AdminUserItem) => {
  if (user.id === 1) {
    ElMessage.warning('系统初始超级管理员不可被强制下线');
    return;
  }

  ElMessageBox.confirm(
    `确定要强制将用户「${user.username || user.email}」踢出下线吗？该用户持有的所有登录凭证（Token）将立即失效！`,
    '强制下线确认',
    {
      confirmButtonText: '强制踢出',
      cancelButtonText: '取消',
      type: 'warning',
      roundButton: true
    }
  ).then(async () => {
    try {
      await kickoutUser(user.id);
      ElMessage.success('已强制将该用户踢出下线！');
    } catch (e: any) {
      ElMessage.error(e.message || '强制下线失败');
    }
  }).catch(() => {});
};

const handleResetPassword = (user: AdminUserItem) => {
  if (user.id === 1) {
    ElMessage.warning('系统初始超级管理员密码请在安全终端或控制台重置');
    return;
  }

  ElMessageBox.prompt(
    `请输入用户「${user.username || user.email}」的新密码（留空则默认重置为 123456）：`,
    '重置用户密码',
    {
      confirmButtonText: '确认重置',
      cancelButtonText: '取消',
      inputPlaceholder: '留空默认 123456',
      roundButton: true
    }
  ).then(async ({ value }) => {
    const newPwd = value ? value.trim() : '123456';
    try {
      await resetUserPassword(user.id, newPwd);
      ElMessage.success('密码已成功重置！该用户的旧登录会话已同步清退。');
    } catch (e: any) {
      ElMessage.error(e.message || '重置密码失败');
    }
  }).catch(() => {});
};
</script>

<template>
  <div class="admin-users-page" v-loading="loading">
    <!-- 顶部标题 -->
    <div class="page-header">
      <div>
        <div class="header-badge">
          <span class="badge-dot"></span>
          <span>ADMIN ACCESS · 用户治理与风控</span>
        </div>
        <h1>全站用户与权限管理</h1>
        <p class="subtitle">管理系统已注册的求职者与管理员账号，支持权限调配、账号封禁与会话管控</p>
      </div>
      <div class="header-stats-wrap">
        <div class="mini-pill">
          <span>总账号:</span><strong>{{ users.length }}</strong>
        </div>
        <div class="mini-pill">
          <span>管理员:</span><strong class="text-orange">{{ adminCount }}</strong>
        </div>
        <div class="mini-pill">
          <span>求职者:</span><strong class="text-blue">{{ userCount }}</strong>
        </div>
        <div class="mini-pill" v-if="bannedCount > 0">
          <span>已封禁:</span><strong class="text-danger">{{ bannedCount }}</strong>
        </div>
      </div>
    </div>

    <!-- 检索与工具栏 (iOS 胶囊栏) -->
    <div class="toolbar-card">
      <div class="search-box">
        <el-input 
          v-model="searchQuery" 
          placeholder="搜索用户名、邮箱、手机号或用户 ID..." 
          :prefix-icon="Search" 
          clearable 
          class="ios-input"
        />
      </div>

      <div class="filter-actions">
        <el-radio-group v-model="roleFilter" size="default" class="ios-radio-group">
          <el-radio-button label="ALL">全部 ({{ users.length }})</el-radio-button>
          <el-radio-button label="USER">求职者 ({{ userCount }})</el-radio-button>
          <el-radio-button label="ADMIN">管理员 ({{ adminCount }})</el-radio-button>
        </el-radio-group>

        <el-button :icon="Refresh" round @click="fetchUsers" class="refresh-btn">
          刷新
        </el-button>
      </div>
    </div>

    <!-- 用户表格卡片 (iOS 圆角风格) -->
    <div class="table-card">
      <el-table 
        :data="filteredUsers" 
        style="width: 100%" 
        class="ios-table"
        empty-text="没有匹配的用户记录"
      >
        <el-table-column label="ID" width="80" align="center">
          <template #default="{ row }">
            <span class="id-tag">#{{ row.id }}</span>
          </template>
        </el-table-column>

        <el-table-column label="用户画像" min-width="190">
          <template #default="{ row }">
            <div class="user-profile-cell">
              <el-avatar 
                :size="36" 
                :src="row.role === 'ADMIN' ? 'https://cube.elemecdn.com/0/88/03b0d39583f48206768a7534e55bcpng.png' : 'https://cube.elemecdn.com/3/7c/3ea6beec64369c2642b92c6726f1epng.png'" 
                class="user-avatar"
              />
              <div class="user-meta">
                <span class="user-name">{{ row.username || '未设置用户名' }}</span>
                <span class="user-sub">{{ row.email || '未绑定邮箱' }}</span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="联系方式" min-width="130">
          <template #default="{ row }">
            <span class="phone-text">{{ row.phone || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="当前角色" width="130" align="center">
          <template #default="{ row }">
            <el-tag 
              v-if="row.role === 'ADMIN'" 
              type="warning" 
              effect="light" 
              round 
              class="role-tag"
            >
              👑 超级管理员
            </el-tag>
            <el-tag 
              v-else 
              type="primary" 
              effect="light" 
              round 
              class="role-tag"
            >
              💼 求职者
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="账号状态" width="120" align="center">
          <template #default="{ row }">
            <el-tag 
              v-if="row.status === 'BANNED'" 
              type="danger" 
              effect="dark" 
              round 
              class="status-tag"
            >
              🚫 已封禁
            </el-tag>
            <el-tag 
              v-else 
              type="success" 
              effect="light" 
              round 
              class="status-tag"
            >
              🟢 正常
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="注册时间" min-width="160">
          <template #default="{ row }">
            <span class="time-text">{{ row.createdAt || '-' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="280" align="center" fixed="right">
          <template #default="{ row }">
            <template v-if="row.id === 1">
              <el-tooltip content="系统根管理员账号受到底层硬保护" placement="top">
                <el-button size="small" type="info" text disabled round>底座保护</el-button>
              </el-tooltip>
            </template>
            <template v-else>
              <div class="actions-cell">
                <!-- 角色切换 -->
                <el-button 
                  v-if="row.role === 'ADMIN'"
                  size="small" 
                  type="info" 
                  plain 
                  round 
                  @click="handleToggleRole(row)"
                >
                  降为求职者
                </el-button>
                <el-button 
                  v-else
                  size="small" 
                  type="primary" 
                  plain 
                  round 
                  @click="handleToggleRole(row)"
                >
                  设为管理员
                </el-button>

                <!-- 封禁/解封 -->
                <el-button 
                  v-if="row.status === 'BANNED'"
                  size="small" 
                  type="success" 
                  plain 
                  round 
                  @click="handleToggleStatus(row)"
                >
                  解封
                </el-button>
                <el-button 
                  v-else
                  size="small" 
                  type="danger" 
                  plain 
                  round 
                  @click="handleToggleStatus(row)"
                >
                  封禁
                </el-button>

                <!-- 更多敏感操作下拉 -->
                <el-dropdown trigger="click">
                  <el-button size="small" circle class="more-btn">
                    <el-icon><MoreFilled /></el-icon>
                  </el-button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item :icon="SwitchButton" @click="handleKickout(row)">
                        强制踢出下线
                      </el-dropdown-item>
                      <el-dropdown-item :icon="Key" @click="handleResetPassword(row)">
                        重置登录密码
                      </el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </div>
            </template>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<style scoped>
.admin-users-page {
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
  background: rgba(16, 185, 129, 0.08);
  color: #059669;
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
  background: #059669;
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

.header-stats-wrap {
  display: flex;
  gap: 10px;
}

.mini-pill {
  background: #ffffff;
  padding: 6px 14px;
  border-radius: 9999px;
  border: 1px solid rgba(0, 0, 0, 0.06);
  font-size: 13px;
  color: #64748b;
  display: flex;
  align-items: center;
  gap: 6px;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.02);
}

.mini-pill strong {
  color: #0f172a;
}
.text-orange { color: #f97316 !important; }
.text-blue { color: #3b82f6 !important; }
.text-danger { color: #ef4444 !important; }

/* 搜索过滤栏 */
.toolbar-card {
  background: #ffffff;
  border-radius: 18px;
  padding: 14px 20px;
  border: 1px solid rgba(0, 0, 0, 0.05);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.02);
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 18px;
  gap: 16px;
}

.search-box {
  flex: 1;
  max-width: 450px;
}

.ios-input :deep(.el-input__wrapper) {
  border-radius: 9999px;
  background: #f8fafc;
  box-shadow: none;
  border: 1px solid rgba(0, 0, 0, 0.06);
  padding: 4px 14px;
}
.ios-input :deep(.el-input__wrapper.is-focus) {
  border-color: #3b82f6;
  background: #ffffff;
}

.filter-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.ios-radio-group :deep(.el-radio-button__inner) {
  border-radius: 9999px;
  margin: 0 2px;
  border: none;
  background: #f1f5f9;
  color: #64748b;
  font-size: 13px;
  padding: 8px 16px;
}
.ios-radio-group :deep(.el-radio-button__original-radio:checked + .el-radio-button__inner) {
  background: #0f172a;
  color: #ffffff;
  box-shadow: none;
}

.refresh-btn {
  border: 1px solid rgba(0, 0, 0, 0.08);
}

/* 表格卡片 */
.table-card {
  background: #ffffff;
  border-radius: 20px;
  padding: 16px 20px;
  border: 1px solid rgba(0, 0, 0, 0.05);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.03);
  overflow: hidden;
}

.ios-table {
  --el-table-header-bg-color: #f8fafc;
  --el-table-border-color: #f1f5f9;
}

.ios-table :deep(th.el-table__cell) {
  font-weight: 600;
  color: #475569;
  font-size: 13px;
  padding: 12px 0;
}

.ios-table :deep(td.el-table__cell) {
  padding: 14px 0;
}

.id-tag {
  color: #94a3b8;
  font-family: monospace;
  font-weight: 600;
  font-size: 13px;
}

.user-profile-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}

.user-avatar {
  background: #f1f5f9;
  border: 1px solid rgba(0, 0, 0, 0.05);
}

.user-meta {
  display: flex;
  flex-direction: column;
}

.user-name {
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
}

.user-sub {
  font-size: 12px;
  color: #94a3b8;
}

.phone-text {
  font-size: 13px;
  color: #475569;
}

.role-tag {
  font-weight: 600;
  font-size: 12px;
  padding: 2px 10px;
}

.time-text {
  font-size: 13px;
  color: #64748b;
}

.status-tag {
  font-weight: 600;
  font-size: 12px;
  padding: 2px 10px;
}

.actions-cell {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.more-btn {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  color: #64748b;
}
.more-btn:hover {
  background: #f1f5f9;
  color: #0f172a;
}

@media (max-width: 900px) {
  .toolbar-card {
    flex-direction: column;
    align-items: stretch;
  }
  .search-box {
    max-width: 100%;
  }
}
</style>
