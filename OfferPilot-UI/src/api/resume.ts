import request from '../utils/request';

export interface ResumeVersionItem {
  id: number;
  versionNum: number;
  parsedContent: string;
  createTime: string;
}

/** 上传简历并 AI 解析 */
export function uploadResume(file: File) {
  const formData = new FormData();
  formData.append('file', file);
  return request.post('/api/resumes/upload', formData, {
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}

export function listResumes() {
  return request.get('/api/resumes/list');
}

export function listResumeVersions(id: number) {
  return request.get<unknown, ResumeVersionItem[]>(`/api/resumes/${id}/versions`);
}

export function rollbackResumeVersion(id: number, versionNum: number) {
  return request.post(`/api/resumes/${id}/rollback`, { versionNum });
}

export function deleteResume(id: number) {
  return request.post('/api/resumes/delete', { id });
}
