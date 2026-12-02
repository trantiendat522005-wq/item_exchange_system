import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import { resolve } from "node:path";
import { fileURLToPath } from "node:url";

const pages = ["index", "category", "product", "account", "post-item", "matches", "exchange-confirmation", "messages", "profile", "admin"];
const projectRoot = fileURLToPath(new URL(".", import.meta.url));

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      "/api": {
        target: "http://localhost:8080",
        changeOrigin: true
      },
      "/ws": {
        target: "ws://localhost:8080",
        ws: true
      },
      "/uploads": {
        target: "http://localhost:8080",
        changeOrigin: true
      }
    }
  },
  build: {
    rollupOptions: {
      input: Object.fromEntries(
        [
          ["home", resolve(projectRoot, "index.html")],
          ...pages.map((page) => [page, resolve(projectRoot, `src/${page}.html`)])
        ]
      )
    }
  }
});
