import { create } from 'zustand';
import type { DocumentMetadataDto } from '../types';
import { documentApi } from '../services/api';
import toast from 'react-hot-toast';
import axios from 'axios';

interface DocumentState {
  documents: DocumentMetadataDto[];
  selectedDocumentId: string | null;
  isLoadingDocuments: boolean;
  activeTab: 'chat' | 'search' | 'chunks' | 'metrics';
  isSidebarOpen: boolean;
  sidebarTab: 'documents' | 'chats';

  setSelectedDocumentId: (id: string | null) => void;
  setActiveTab: (tab: 'chat' | 'search' | 'chunks' | 'metrics') => void;
  setIsSidebarOpen: (v: boolean) => void;
  toggleSidebar: () => void;
  setSidebarTab: (tab: 'documents' | 'chats') => void;
  fetchDocuments: (silent?: boolean) => Promise<void>;
  deleteDocument: (id: string) => Promise<void>;
  cancelDocument: (id: string) => Promise<void>;
  reset: () => void;
}

const initialState = {
  documents: [] as DocumentMetadataDto[],
  selectedDocumentId: null as string | null,
  isLoadingDocuments: false,
  activeTab: 'chat' as const,
  isSidebarOpen: true,
  sidebarTab: 'documents' as const,
};

export const useDocumentStore = create<DocumentState>((set) => ({
  ...initialState,

  setSelectedDocumentId: (id: string | null) => set({ selectedDocumentId: id }),
  setActiveTab: (tab: 'chat' | 'search' | 'chunks') => set({ activeTab: tab }),
  setIsSidebarOpen: (v: boolean) => set({ isSidebarOpen: v }),
  toggleSidebar: () => set((state) => ({ isSidebarOpen: !state.isSidebarOpen })),
  setSidebarTab: (tab: 'documents' | 'chats') => set({ sidebarTab: tab }),

  fetchDocuments: async (silent = false) => {
    if (!silent) set({ isLoadingDocuments: true });
    try {
      const resp = await documentApi.getMine();
      if (resp.success) {
        set({ documents: resp.data });
      }
    } catch (err) {
      console.error('Failed to fetch user documents', err);
    } finally {
      if (!silent) set({ isLoadingDocuments: false });
    }
  },

  deleteDocument: async (id: string) => {
    try {
      await documentApi.delete(id);
      set((state) => ({
        documents: state.documents.filter((d) => d.id !== id),
        selectedDocumentId: state.selectedDocumentId === id ? null : state.selectedDocumentId,
      }));
      toast.success('Document deleted successfully');
    } catch (error: unknown) {
      const message = axios.isAxiosError<{ message?: string }>(error)
        ? error.response?.data?.message
        : undefined;
      toast.error(message ?? 'Failed to delete document');
    }
  },

  cancelDocument: async (id: string) => {
    try {
      await documentApi.cancel(id);
      set((state) => ({
        documents: state.documents.map((document) => document.id === id
          ? { ...document, status: 'CANCELLED', progress: 0, errorMessage: 'Indexing cancelled by user.' }
          : document),
      }));
      toast.success('Document indexing stopped');
    } catch (error: unknown) {
      const message = axios.isAxiosError<{ message?: string }>(error)
        ? error.response?.data?.message
        : undefined;
      toast.error(message ?? 'Failed to stop document indexing');
    }
  },

  reset: () => {
    set({
      ...initialState,
    });
  },
}));
