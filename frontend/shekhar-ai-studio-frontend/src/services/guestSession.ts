const GUEST_SESSION_STORAGE_KEY = 'shekhar-ai-studio:guest-session';

export const getGuestSessionId = (): string => {
  let sessionId = sessionStorage.getItem(GUEST_SESSION_STORAGE_KEY);
  if (!sessionId) {
    sessionId = crypto.randomUUID();
    sessionStorage.setItem(GUEST_SESSION_STORAGE_KEY, sessionId);
  }
  return sessionId;
};

export const resetGuestSessionId = (): void => {
  sessionStorage.removeItem(GUEST_SESSION_STORAGE_KEY);
};
