import request from '../utils/request';

/** 解析岗位 JD（支持纯文本、岗位链接或图片） */
export function parseJob(data: { jdText?: string; jobUrl?: string; jobName?: string; file?: File }) {
  const formData = new FormData();
  if (data.jdText) formData.append('jdText', data.jdText);
  if (data.jobUrl) formData.append('jobUrl', data.jobUrl);
  if (data.jobName) formData.append('jobName', data.jobName);
  if (data.file) formData.append('file', data.file);
  return request.post('/api/jobs/parse', formData, {
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}

/** 提交解析好的岗位到数据库 */
export function addJob(jobInfo: any) {
  return request.post('/api/jobs/add', jobInfo);
}

/** 获取用户已保存的岗位列表 */
export function listJobs() {
  return request.get('/api/jobs/list');
}

/** 删除岗位 */
export function deleteJob(id: number) {
  return request.post('/api/jobs/delete', { id });
}

/** 更新岗位投递阶段状态 */
export function updateJobStatus(id: number, applicationStatus: string) {
  return request.put(`/api/jobs/${id}/status`, { applicationStatus });
}

/** 生成修改建议 */
export function generateRevisions(resumeId: number, jobId: number) {
  return request.post('/api/resume-revisions/generate', { resumeId, jobId });
}

/** 采纳修改 */
export interface RevisionApplyResult {
  mode: 'VERSION' | 'BRANCH';
  resumeId: number;
  title: string;
  versionNum: number;
}

export function applyRevisions(resumeId: number, jobId: number, appliedJson: string) {
  return request.post('/api/resume-revisions/apply', { resumeId, jobId, appliedJson });
}
