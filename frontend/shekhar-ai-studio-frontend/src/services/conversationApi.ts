import api from './api';
import type { ApiResponse, Conversation, ConversationMessage } from '../types';

export const conversationApi = {
  list: async (): Promise<Conversation[]> => {
    const { data } = await api.get<ApiResponse<Conversation[]>>('/conversations');
    return data.data;
  },

  getMessages: async (conversationId: string): Promise<ConversationMessage[]> => {
    const { data } = await api.get<ApiResponse<ConversationMessage[]>>(
      `/conversations/${encodeURIComponent(conversationId)}/messages`
    );
    return data.data;
  },

  saveConversation: async (conversation: Conversation): Promise<Conversation> => {
    const { data } = await api.patch<ApiResponse<Conversation>>(
      `/conversations/${encodeURIComponent(conversation.id)}`,
      { title: conversation.title }
    );
    return data.data;
  },

  remove: async (conversationId: string): Promise<void> => {
    await api.delete(`/conversations/${encodeURIComponent(conversationId)}`);
  },
};
