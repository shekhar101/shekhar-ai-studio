# Deploying to Render with GitHub Actions

The Render Blueprint (`render.yaml`) defines the API, static frontend, and PostgreSQL database. GitHub Actions builds both applications and triggers Render only after both builds succeed.

1. Push this repository to GitHub on the `main` branch.
2. In Render, create a Blueprint and select the repository. Provide your Google AI API key when prompted. The Blueprint generates a JWT secret and connects the API to its PostgreSQL database.
3. In Render's settings for `shekhar-ai-studio-api` and `shekhar-ai-studio-web`, create a Deploy Hook for each service.
4. In the GitHub repository, add Actions secrets named `RENDER_API_DEPLOY_HOOK_URL` and `RENDER_WEB_DEPLOY_HOOK_URL` with their corresponding hook URLs.
5. Push to `main` or run the **Build and deploy to Render** workflow manually on `main`.

The Blueprint uses the default Render URLs `https://shekhar-ai-studio-api.onrender.com` and `https://shekhar-ai-studio-web.onrender.com`. If you rename either service or use a custom domain, update `VITE_API_BASE_URL` on `shekhar-ai-studio-web` and `APP_CORS_ALLOWED_ORIGINS` on `shekhar-ai-studio-api` to match. If your default branch is not `main`, update the workflow trigger accordingly.

The free Render web-service and database plans are intended for evaluation and may have sleep, storage, or database-retention limits. Choose paid plans in `render.yaml` if the application needs persistent production availability or data.
