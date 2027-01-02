import { create } from 'zustand';
import { persist, createJSONStorage } from 'zustand/middleware';
import type { UserDto } from '../types';
import { authApi } from '../services/authApi';
import { useDocumentStore } from './documentStore';
import { useConversationStore } from './conversationStore';
import { authEnabled, guestUser } from '../config/auth';
import {
  getGuestSessionId,
  isGuestSessionActive,
  resetGuestSessionId,
  setGuestSessionActive,
} from '../services/guestSession';

interface AuthState {
  user: UserDto | null;
  token: string | null;
  isGuest: boolean;
  isLoading: boolean;
  login: (username: string, password: string) => Promise<void>;
  register: (username: string, email: string, password: string) => Promise<UserDto>;
  continueAsGuest: () => void;
  logout: () => void;
}

export const useAuthStore = create<AuthState>()(
  persist(
    (set) => ({
      user: guestUser,
      token: null,
      isGuest: !authEnabled || isGuestSessionActive(),
      isLoading: false,

      login: async (username: string, password: string) => {
        set({ isLoading: true });
        try {
          const response = await authApi.login({ username, password });
          setGuestSessionActive(false);
          resetGuestSessionId();
          set({
            user: response.user,
            token: response.accessToken,
            isGuest: false,
            isLoading: false,
          });
        } catch (error) {
          set({ isLoading: false });
          throw error;
        }
      },

      register: async (username: string, email: string, password: string) => {
        set({ isLoading: true });
        try {
          const userDto = await authApi.register({ username, email, password });
          set({ isLoading: false });
          return userDto;
        } catch (error) {
          set({ isLoading: false });
          throw error;
        }
      },

      continueAsGuest: () => {
        getGuestSessionId();
        setGuestSessionActive(true);
        useDocumentStore.getState().reset();
        useConversationStore.getState().reset();
        set({ user: guestUser, token: null, isGuest: true, isLoading: false });
      },

      logout: () => {
        // Also clear any shekhar-ai-studio:* keys in localStorage
        try {
          const keysToRemove: string[] = [];
          for (let i = 0; i < localStorage.length; i++) {
            const key = localStorage.key(i);
            if (key && (key.startsWith('shekhar-ai-studio:') || key.startsWith('shekhar-ai-studio-chats-') || key.startsWith('shekhar-ai-studio-pref-'))) {
              keysToRemove.push(key);
            }
          }
          keysToRemove.forEach((k) => localStorage.removeItem(k));
        } catch (e) {
          console.error('Error clearing localStorage on logout', e);
        }

        // Reset stores
        resetGuestSessionId();
        setGuestSessionActive(!authEnabled);
        useDocumentStore.getState().reset();
        useConversationStore.getState().reset();

        set({
          user: guestUser,
          token: null,
          isGuest: !authEnabled,
          isLoading: false,
        });
      },
    }),
    {
      name: 'shekhar-ai-studio-auth-v2',
      storage: createJSONStorage(() => localStorage),
      partialize: (state) => authEnabled && state.token
        ? ({ user: state.user, token: state.token, isGuest: false })
        : ({}),
      merge: (persistedState, currentState) => {
        if (!authEnabled || persistedState === null || typeof persistedState !== 'object') {
          return currentState;
        }
        const persisted = persistedState as Partial<AuthState>;
        if (!persisted.token || !persisted.user) {
          return currentState;
        }
        return Object.assign({}, currentState, persisted, { isGuest: false });
      },
    }
  )
);
