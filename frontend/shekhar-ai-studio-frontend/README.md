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

Authentication is enabled by default, with account login, registration, and
guest access. Guest workspaces are isolated by browser session and kept in
server memory only; they expire after 30 minutes of inactivity or when the
server restarts. To disable account login and run guest-only, set
`VITE_AUTH_ENABLED=false` for the frontend and `AUTH_ENABLED=false` for the
backend.
