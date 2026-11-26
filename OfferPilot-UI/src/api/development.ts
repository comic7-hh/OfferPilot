import request from '../utils/request';
import type { Interview } from './interview';

export interface ReportSummary {
  id: number; jobName: string; resumeTitle: string; difficulty: string; questionCount: number;
  averageScore: number; createdAt: string; completedAt: string;
}
export interface InterviewReport extends Interview {
  categories: { name: string; questionCount: number; score: number }[];
  focusQuestions: number[]; scoreMethod: string;
}
export interface LearningTask {
  id: number; planId: number; questionIndex: number; category: string; sourceScore: number;
  title: string; instructions: string; dueDate: string; sortOrder: number; completed: boolean; completedAt: string | null;
}
export interface LearningPlan {
  id: number; sessionId: number; title: string; startDate: string; durationDays: number; createdAt: string;
  totalTasks: number; completedTasks: number; overdueTasks: number; status: 'IN_PROGRESS' | 'COMPLETED';
  tasks: LearningTask[] | null;
}
export const listReports = () => request.get<unknown, ReportSummary[]>('/api/reports');
export const getReport = (id: number) => request.get<unknown, InterviewReport>(`/api/reports/${id}`);
export const listPlans = () => request.get<unknown, LearningPlan[]>('/api/learning-plans');
export const getPlan = (id: number) => request.get<unknown, LearningPlan>(`/api/learning-plans/${id}`);
export const createPlan = (sessionId: number, durationDays: number, startDate?: string) =>
  request.post<unknown, LearningPlan>('/api/learning-plans', { sessionId, durationDays, startDate });
export const completeTask = (planId: number, taskId: number, completed: boolean) =>
  request.put<unknown, LearningPlan>(`/api/learning-plans/${planId}/tasks/${taskId}`, { completed });
