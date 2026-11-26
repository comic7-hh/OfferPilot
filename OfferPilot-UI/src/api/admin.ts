import request from '../utils/request';

export interface OverviewStats {
  totalUsers: number;
  totalJobs: number;
  totalResumes: number;
  customResumes: number;
  totalInterviews: number;
  completedInterviews: number;
  aiCallsEstimate: number;
  activities: {
    id: string;
    type: 'INTERVIEW' | 'RESUME' | 'USER';
    title: string;
    time: string;
  }[];
}

export interface AdminUserItem {
  id: number;
  username: string;
  email: string;
  phone: string;
  role: 'ADMIN' | 'USER';
  status: 'ACTIVE' | 'BANNED';
  createdAt: string;
  updatedAt: string;
}

export const getAdminOverviewStats = (): Promise<OverviewStats> => {
  return request.get('/api/admin/overview/stats');
};

export const getAdminUsers = (): Promise<AdminUserItem[]> => {
  return request.get('/api/admin/users');
};

export const updateUserRole = (id: number, role: 'ADMIN' | 'USER'): Promise<string> => {
  return request.put(`/api/admin/users/${id}/role`, { role });
};

export const updateUserStatus = (id: number, status: 'ACTIVE' | 'BANNED'): Promise<string> => {
  return request.put(`/api/admin/users/${id}/status`, { status });
};

export const kickoutUser = (id: number): Promise<string> => {
  return request.post(`/api/admin/users/${id}/kickout`);
};

export const resetUserPassword = (id: number, password?: string): Promise<string> => {
  return request.post(`/api/admin/users/${id}/reset-password`, password ? { password } : {});
};

export interface PromptConfig {
  interviewGeneratePrompt: string;
  interviewEvaluatePrompt: string;
  resumeRevisionPrompt: string;
  jobParsePrompt: string;
  temperature: number;
}

export const getAdminPrompts = (): Promise<PromptConfig> => {
  return request.get('/api/admin/prompts');
};

export const updateAdminPrompts = (data: Partial<PromptConfig>): Promise<string> => {
  return request.put('/api/admin/prompts', data);
};

export const resetAdminPrompts = (): Promise<string> => {
  return request.post('/api/admin/prompts/reset');
};

export interface AuditLogItem {
  id: number;
  operatorId: number | null;
  operatorEmail: string | null;
  operatorRole: string | null;
  module: string;
  action: string;
  description: string;
  ipAddress: string | null;
  status: 'SUCCESS' | 'FAIL';
  errorMsg: string | null;
  executionTime: number | null;
  params: string | null;
  createdAt: string;
}

export interface AuditLogPageResult {
  records: AuditLogItem[];
  total: number;
  page: number;
  pageSize: number;
  pages: number;
}

export interface AuditLogQuery {
  page?: number;
  pageSize?: number;
  module?: string;
  action?: string;
  operatorEmail?: string;
  status?: string;
  startTime?: string;
  endTime?: string;
}

export const getAdminAuditLogs = (params: AuditLogQuery): Promise<AuditLogPageResult> => {
  return request.get('/api/admin/logs', { params });
};

export const getAdminAuditModules = (): Promise<string[]> => {
  return request.get('/api/admin/logs/modules');
};

export interface AiUsageTrendPoint {
  date: string;
  fullDate: string;
  calls: number;
  tokens: number;
  cost: number;
}

export interface OfficialBalanceInfo {
  available: boolean;
  currency?: string;
  totalBalance?: string;
  toppedUpBalance?: string;
  grantedBalance?: string;
  msg?: string;
}

export interface AiUsageOverview {
  todayCalls: number;
  todayTokens: number;
  todayCost: number;
  totalCalls: number;
  totalTokens: number;
  totalCost: number;
  dailyTokenQuota: number;
  userDailyCallLimit: number;
  costPerKTokens: number;
  quotaUsagePercent: number;
  quotaStatus: 'HEALTHY' | 'WARNING' | 'EXCEEDED';
  trend: AiUsageTrendPoint[];
  officialBalance?: OfficialBalanceInfo;
}

export interface AiQuotaConfig {
  dailyTokenQuota?: number;
  userDailyCallLimit?: number;
  costPerKTokens?: number;
}

export const getAdminAiUsage = (): Promise<AiUsageOverview> => {
  return request.get('/api/admin/ai/usage');
};

export const updateAdminAiQuota = (data: AiQuotaConfig): Promise<string> => {
  return request.put('/api/admin/ai/quota', data);
};

export const resetAdminAiUsage = (): Promise<string> => {
  return request.post('/api/admin/ai/usage/reset');
};

export const seedAdminAiUsage = (calls: number = 17, tokens: number = 19498): Promise<string> => {
  return request.post('/api/admin/ai/usage/seed', { calls, tokens });
};



