import request from '../utils/request';

export interface InterviewSummary {
  id: number;
  resumeTitle: string;
  jobName: string;
  difficulty: string;
  status: 'IN_PROGRESS' | 'COMPLETED';
  questionCount: number;
  answeredCount: number;
  createdAt: string;
  averageScore?: number;
}

export interface InterviewQuestion {
  index: number;
  question: string;
  category: string;
  rubric?: string;
  answer?: string;
  hint?: string;
  isFollowUp?: boolean;
  parentIndex?: number;
  feedback?: {
    score: number;
    strengths: string;
    improvements: string;
    sampleAnswer: string;
  };
}

export interface Interview extends InterviewSummary {
  questions: InterviewQuestion[];
  averageScore?: number;
}

export interface InterviewSetup {
  resumeId: number;
  jobId: number;
  difficulty: string;
  questionCount: number;
  requestId: string;
  enableFollowUp?: boolean;
}

export interface InterviewHintResult {
  questionIndex: number;
  hint: string;
  cached: boolean;
}

export const listInterviews = () => request.get<unknown, InterviewSummary[]>('/api/interviews');
export const getInterview = (id: number) => request.get<unknown, Interview>(`/api/interviews/${id}`);
export const startInterview = (input: InterviewSetup) => request.post<unknown, Interview>('/api/interviews', input);
export const answerInterview = (id: number, questionIndex: number, answer: string) =>
  request.post<unknown, Interview>(`/api/interviews/${id}/answers`, { questionIndex, answer });
export const getInterviewHint = (id: number, questionIndex: number) =>
  request.post<unknown, InterviewHintResult>(`/api/interviews/${id}/hint`, { questionIndex });
