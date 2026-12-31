import type { UserDto } from '../types';

export const authEnabled = import.meta.env.VITE_AUTH_ENABLED === 'true';

export const guestUser: UserDto = {
  id: 'guest',
  username: 'Guest',
  email: 'guest@local.invalid',
  role: 'USER',
};
