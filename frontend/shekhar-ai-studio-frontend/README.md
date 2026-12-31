# Shekhar AI Studio Frontend

A modern React + TypeScript + Tailwind CSS v4 frontend for the Shekhar AI Studio document intelligence platform.

## Getting Started

```bash
cd frontend/shekhar-ai-studio-frontend
npm install
npm run dev        # http://localhost:3000
npm run build      # production build → dist/
```

The dev server proxies `/api` → `http://localhost:8081` automatically.

Authentication is disabled by default for local use. This runs the app as a
shared guest account, so do not expose it publicly in this mode. To enable the
existing login and registration flow, set `VITE_AUTH_ENABLED=true` for the
frontend and `AUTH_ENABLED=true` for the backend.
