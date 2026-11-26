import request from '../utils/request';

export interface QuestionBankItem {
  id: number;
  sessionId: number;
  questionIndex: number;
  jobName: string;
  category: string;
  isFollowUp: boolean;
  sourceScore: number;
  question: string;
  userAnswer: string;
  improvements: string;
  sampleAnswer: string;
  userNote: string;
  mastered: boolean;
  createdAt: string;
  updatedAt: string;
}

export const listQuestionBank = (params?: { mastered?: boolean; keyword?: string }) =>
  request.get<unknown, QuestionBankItem[]>('/api/question-bank', { params });

export const collectSingleQuestion = (sessionId: number, questionIndex: number) =>
  request.post<unknown, QuestionBankItem>('/api/question-bank/collect', { sessionId, questionIndex });

export const collectSessionWeakQuestions = (sessionId: number, maxScore = 80) =>
  request.post<unknown, { addedCount: number; totalSelected: number }>('/api/question-bank/collect-session', {
    sessionId,
    maxScore
  });

export const updateQuestionBankItem = (id: number, data: { mastered?: boolean; userNote?: string }) =>
  request.patch<unknown, QuestionBankItem>(`/api/question-bank/${id}`, data);

export const deleteQuestionBankItem = (id: number) =>
  request.delete<unknown, void>(`/api/question-bank/${id}`);
