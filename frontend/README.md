# Frontend

The interface uses React, JavaScript, and Vite. Its HTML entry pages are in `src/`; React components and shared styles are in `main/`.

## Run locally

```powershell
cd "C:\Users\Windows\Downloads\DACN\item_exchange_system\frontend"
npm install
npm run dev
```

Open the URL printed by Vite, normally `http://localhost:5173/src/index.html`. Vite proxies `/api` requests to `http://localhost:8080`, so the backend should be running there during local development.

## Build

```powershell
npm run build
npm run preview
```

To connect directly to a backend at another address (for example, in production), set `VITE_API_BASE_URL` before building the frontend and allow the deployed frontend's origin through backend CORS.
