import axios from 'axios';
import type {
  ApiResponse,
  AdminWorkspaceActivityDto,
  ChatModelOptions,
  ChatRequestDto,
  DocumentMetadataDto,
  DocumentResponseDto,
  SearchRequestDto,
  SearchResultDto,
} from '../types';
import { useAuthStore } from '../store/authStore';
import { authEnabled } from '../config/auth';
import { getGuestSessionId } from './guestSession';

const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/$/, '');

const api = axios.create({
  baseURL: API_BASE_URL,
  headers: {
    'Content-Type': 'application/json',
  },
});

// Attach JWT token to every request from the Zustand auth store
api.interceptors.request.use(
  (config) => {
    const token = useAuthStore.getState().token;
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    const { isGuest } = useAuthStore.getState();
    if (!authEnabled || isGuest) {
      config.headers['X-Guest-Session'] = getGuestSessionId();
    }
    return config;
  },
  (error) => Promise.reject(error)
);

// Catch 401 Unauthorized responses, log out, and redirect to /login
api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (authEnabled && error.response && error.response.status === 401) {
      useAuthStore.getState().logout();
      if (window.location.pathname !== '/login' && window.location.pathname !== '/register') {
        window.location.href = '/login';
      }
    }
    return Promise.reject(error);
  }
);

// Document APIs
export const documentApi = {
  upload: async (
    file: File,
    onProgress?: (pct: number) => void,
    signal?: AbortSignal
  ): Promise<ApiResponse<DocumentResponseDto>> => {
    const formData = new FormData();
    formData.append('file', file);
    const { data } = await api.post<ApiResponse<DocumentResponseDto>>('/documents/upload', formData, {
      headers: { 'Content-Type': 'multipart/form-data' },
      signal,
      onUploadProgress: (e) => {
        if (e.total && onProgress) {
          onProgress(Math.round((e.loaded / e.total) * 100));
        }
      },
    });
    return data;
  },

  uploadMultiple: async (files: File[], onProgress?: (pct: number) => void): Promise<ApiResponse<DocumentResponseDto[]>> => {
    const formData = new FormData();
    files.forEach((f) => formData.append('files', f));
    const { data } = await api.post<ApiResponse<DocumentResponseDto[]>>('/documents/upload-multiple', formData, {
      headers: { 'Content-Type': 'multipart/form-data' },
      onUploadProgress: (e) => {
        if (e.total && onProgress) {
          onProgress(Math.round((e.loaded / e.total) * 100));
        }
      },
    });
    return data;
  },

  // Logged-in user's own documents
  getMine: async (): Promise<ApiResponse<DocumentMetadataDto[]>> => {
    const { data } = await api.get<ApiResponse<DocumentMetadataDto[]>>('/documents/user');
    return data;
  },

  // Admin-only all documents
  getAll: async (): Promise<ApiResponse<DocumentMetadataDto[]>> => {
    const { data } = await api.get<ApiResponse<DocumentMetadataDto[]>>('/documents');
    return data;
  },

  getById: async (id: string): Promise<ApiResponse<DocumentMetadataDto>> => {
    const { data } = await api.get<ApiResponse<DocumentMetadataDto>>(`/documents/${id}`);
    return data;
  },

  delete: async (id: string): Promise<ApiResponse<void>> => {
    const { data } = await api.delete<ApiResponse<void>>(`/documents/${id}`);
    return data;
  },

  cancel: async (id: string): Promise<ApiResponse<void>> => {
    const { data } = await api.post<ApiResponse<void>>(`/documents/${id}/cancel`);
    return data;
  },

  cancelGuestProcessing: async (): Promise<ApiResponse<void>> => {
    const { data } = await api.post<ApiResponse<void>>('/documents/cancel-guest-processing');
    return data;
  },

  cancelGuestProcessingOnUnload: (): void => {
    void fetch(`${API_BASE_URL}/documents/cancel-guest-processing`, {
      method: 'POST',
      headers: { 'X-Guest-Session': getGuestSessionId() },
      keepalive: true,
    }).then((response) => {
      if (!response.ok) {
        console.error(`Could not cancel guest indexing on page unload: ${response.status}`);
      }
    }).catch((error: unknown) => {
      console.error('Could not send guest indexing cancellation on page unload', error);
    });
  },
};

// Chat APIs
export const chatApi = {
  getModels: async (): Promise<ApiResponse<ChatModelOptions>> => {
    const { data } = await api.get<ApiResponse<ChatModelOptions>>('/chat/models');
    return data;
  },

  searchSimilarity: async (request: SearchRequestDto): Promise<ApiResponse<SearchResultDto>> => {
    const { data } = await api.post<ApiResponse<SearchResultDto>>('/chat/search/similarity', request);
    return data;
  },

  // Helper for raw fetch streaming with auth header
  stream: async (request: ChatRequestDto, signal?: AbortSignal): Promise<Response> => {
    const token = useAuthStore.getState().token;
    const headers: Record<string, string> = {
      'Content-Type': 'application/json',
    };
    if (token) {
      headers['Authorization'] = `Bearer ${token}`;
    }
    const { isGuest } = useAuthStore.getState();
    if (!authEnabled || isGuest) {
      headers['X-Guest-Session'] = getGuestSessionId();
    }

    const response = await fetch(`${API_BASE_URL}/chat/stream`, {
      method: 'POST',
      headers,
      body: JSON.stringify(request),
      signal,
    });

    if (authEnabled && response.status === 401) {
      useAuthStore.getState().logout();
      if (window.location.pathname !== '/login' && window.location.pathname !== '/register') {
        window.location.href = '/login';
      }
    }

    return response;
  },

  streamImages: async (
    question: string,
    files: File[],
    conversationId: string,
    timeZone: string,
    model: string,
    signal?: AbortSignal
  ): Promise<Response> => {
    const token = useAuthStore.getState().token;
    const headers: Record<string, string> = {};
    if (token) {
      headers['Authorization'] = `Bearer ${token}`;
    }
    const { isGuest } = useAuthStore.getState();
    if (!authEnabled || isGuest) {
      headers['X-Guest-Session'] = getGuestSessionId();
    }

    const formData = new FormData();
    formData.append('question', question);
    formData.append('conversationId', conversationId);
    formData.append('timeZone', timeZone);
    formData.append('model', model);
    files.forEach((file) => formData.append('files', file));

    const response = await fetch(`${API_BASE_URL}/chat/stream-images`, {
      method: 'POST',
      headers,
      body: formData,
      signal,
    });

    if (authEnabled && response.status === 401) {
      useAuthStore.getState().logout();
      window.location.href = '/login';
    }
    return response;
  },
};

export default api;

export interface MetricMeasurement {
  statistic: string;
  value: number;
}

export interface RuntimeMetric {
  name: string;
  description: string | null;
  tags: Record<string, string>;
  measurements: MetricMeasurement[];
}

export interface MetricsSnapshot {
  collectedAt: string;
  metrics: RuntimeMetric[];
}

export const metricsApi = {
  getSnapshot: async (): Promise<ApiResponse<MetricsSnapshot>> => {
    const { data } = await api.get<ApiResponse<MetricsSnapshot>>('/metrics');
    return data;
  },
};

export const adminApi = {
  getWorkspaceActivity: async (): Promise<ApiResponse<AdminWorkspaceActivityDto>> => {
    const { data } = await api.get<ApiResponse<AdminWorkspaceActivityDto>>('/admin/workspace-activity');
    return data;
  },
};
