const GUEST_SESSION_STORAGE_KEY = 'shekhar-ai-studio:guest-session';
const GUEST_MODE_STORAGE_KEY = 'shekhar-ai-studio:guest-mode';

export const isGuestSessionActive = (): boolean =>
  typeof sessionStorage !== 'undefined'
  && (
    sessionStorage.getItem(GUEST_MODE_STORAGE_KEY) === 'true'
    || sessionStorage.getItem(GUEST_SESSION_STORAGE_KEY) !== null
  );

export const setGuestSessionActive = (active: boolean): void => {
  if (typeof sessionStorage === 'undefined') return;
  if (active) {
    sessionStorage.setItem(GUEST_MODE_STORAGE_KEY, 'true');
  } else {
    sessionStorage.removeItem(GUEST_MODE_STORAGE_KEY);
  }
};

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
