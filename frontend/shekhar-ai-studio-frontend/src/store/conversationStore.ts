import { create } from 'zustand';
import type { Conversation, ConversationMessage } from '../types';
import { conversationApi } from '../services/conversationApi';
import { useAuthStore } from './authStore';
import toast from 'react-hot-toast';

interface ConversationState {
  conversations: Conversation[];
  activeConversationId: string;
  chatResetKey: number;
  messages: Record<string, ConversationMessage[]>;
  streamingMode: boolean;
  webSearchEnabled: boolean;
  isLoadingChats: boolean;

  setStreamingMode: (mode: boolean) => void;
  setWebSearchEnabled: (enabled: boolean) => void;
  loadChats: () => Promise<void>;
  selectChat: (id: string) => Promise<void>;
  newChat: () => void;
  deleteChat: (id: string) => Promise<void>;
  renameChat: (id: string, newTitle: string) => Promise<void>;
  appendMessage: (
    conversationId: string,
    message: ConversationMessage,
    customTitle?: string
  ) => Promise<void>;
  updateLastMessageContent: (conversationId: string, messageId: string, content: string, isStreaming?: boolean) => void;
  updateMessageMetadata: (
    conversationId: string,
    messageId: string,
    updates: Partial<ConversationMessage>
  ) => Promise<void>;
  getActiveMessages: () => ConversationMessage[];
  reset: () => void;
}

const getUserId = () => useAuthStore.getState().user?.id || 'anonymous';
const getPrefKey = (userId: string) => `shekhar-ai-studio:${userId}:streamingMode`;

const initialConversationId = crypto.randomUUID();

export const useConversationStore = create<ConversationState>((set, get) => ({
  conversations: [],
  activeConversationId: initialConversationId,
  chatResetKey: 0,
  messages: {},
  streamingMode: true,
  webSearchEnabled: false,
  isLoadingChats: false,

  setStreamingMode: (mode: boolean) => {
    const userId = getUserId();
    localStorage.setItem(getPrefKey(userId), JSON.stringify(mode));
    set({ streamingMode: mode });
  },
  setWebSearchEnabled: (enabled: boolean) => set({ webSearchEnabled: enabled }),

  loadChats: async () => {
    const userId = getUserId();
    set({ isLoadingChats: true });
    try {
      // Load streaming preference
      const savedMode = localStorage.getItem(getPrefKey(userId));
      if (savedMode !== null) {
        set({ streamingMode: JSON.parse(savedMode) });
      }

      const chats = await conversationApi.list();
      set({ conversations: chats });

      // If active conversation has no messages and chats exist, optionally we can keep or load
      const currentActiveId = get().activeConversationId;
      if (chats.length > 0 && (!currentActiveId || currentActiveId === initialConversationId)) {
        const firstChat = chats[0];
        set({ activeConversationId: firstChat.id });
        const msgs = await conversationApi.getMessages(firstChat.id);
        set((state) => ({
          messages: { ...state.messages, [firstChat.id]: msgs },
        }));
      }
    } catch (err) {
      console.error('Failed to load chats', err);
      toast.error('Failed to load chat history');
    } finally {
      set({ isLoadingChats: false });
    }
  },

  selectChat: async (id: string) => {
    set({ activeConversationId: id });
    const existingMsgs = get().messages[id];
    if (!existingMsgs) {
      const msgs = await conversationApi.getMessages(id);
      set((state) => ({
        messages: { ...state.messages, [id]: msgs },
      }));
    }
  },

  newChat: () => {
    const newId = crypto.randomUUID();
    set((state) => ({
      activeConversationId: newId,
      messages: { ...state.messages, [newId]: [] },
      chatResetKey: state.chatResetKey + 1,
    }));
  },

  deleteChat: async (id: string) => {
    await conversationApi.remove(id);

    set((state) => {
      const nextConversations = state.conversations.filter((c) => c.id !== id);
      const nextMessages = { ...state.messages };
      delete nextMessages[id];

      let nextActiveId = state.activeConversationId;
      if (state.activeConversationId === id) {
        if (nextConversations.length > 0) {
          nextActiveId = nextConversations[0].id;
        } else {
          nextActiveId = crypto.randomUUID();
          nextMessages[nextActiveId] = [];
        }
      }

      return {
        conversations: nextConversations,
        messages: nextMessages,
        activeConversationId: nextActiveId,
      };
    });
  },

  renameChat: async (id: string, newTitle: string) => {
    const trimmed = newTitle.trim();
    if (!trimmed) return;
    const chat = get().conversations.find((c) => c.id === id);
    if (!chat) return;

    const updatedChat = { ...chat, title: trimmed, updatedAt: new Date().toISOString() };
    await conversationApi.saveConversation(updatedChat);
    set((state) => ({
      conversations: state.conversations.map((c) => (c.id === id ? updatedChat : c)),
    }));
  },

  appendMessage: async (conversationId: string, message: ConversationMessage, customTitle?: string) => {
    const currentMsgs = get().messages[conversationId] || [];
    const updatedMsgs = [...currentMsgs, message];

    // Determine if conversation exists or is new
    const now = new Date().toISOString();
    const existingChat = get().conversations.find((c) => c.id === conversationId);
    let updatedChat: Conversation;

    if (!existingChat) {
      const rawTitle = customTitle || message.content || 'New Chat';
      const title = rawTitle.slice(0, 45) + (rawTitle.length > 45 ? '…' : '');
      updatedChat = {
        id: conversationId,
        title: title.trim() || 'New Chat',
        createdAt: now,
        updatedAt: now,
      };
    } else {
      updatedChat = {
        ...existingChat,
        updatedAt: now,
      };
    }

    set((state) => {
      const otherChats = state.conversations.filter((c) => c.id !== conversationId);
      return {
        conversations: [updatedChat, ...otherChats],
        messages: {
          ...state.messages,
          [conversationId]: updatedMsgs,
        },
      };
    });

  },

  updateLastMessageContent: (conversationId: string, messageId: string, content: string, isStreaming = true) => {
    set((state) => {
      const chatMsgs = state.messages[conversationId] || [];
      const updated = chatMsgs.map((m) => (m.id === messageId ? { ...m, content, isStreaming } : m));
      return {
        messages: {
          ...state.messages,
          [conversationId]: updated,
        },
      };
    });
  },

  updateMessageMetadata: async (conversationId: string, messageId: string, updates: Partial<ConversationMessage>) => {
    set((state) => {
      const chatMsgs = state.messages[conversationId] || [];
      const updatedList = chatMsgs.map((m) => (m.id === messageId ? { ...m, ...updates } : m));
      return {
        messages: {
          ...state.messages,
          [conversationId]: updatedList,
        },
      };
    });
  },

  getActiveMessages: () => {
    const activeId = get().activeConversationId;
    return get().messages[activeId] || [];
  },

  reset: () => {
    const newId = crypto.randomUUID();
    set({
      conversations: [],
      activeConversationId: newId,
      messages: { [newId]: [] },
      isLoadingChats: false,
    });
  },
}));
