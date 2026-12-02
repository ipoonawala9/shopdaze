import { defineConfig, devices } from "@playwright/test";

// E2E runs its own API (port 18081, profiles local+e2e) and a production build of the storefront (port 3001),
// so it never disturbs a dev session on 8080/3000.
const PROXY_SECRET = process.env.PROXY_SECRET ?? "local-dev-proxy-secret-change-me-0123456789";

// The secret console path and the key that encrypts authenticator secrets, both fixed for tests only.
const ADMIN_PATH = "e2e-admin-0123456789abcdef";
const ADMIN_TOTP_KEY = "ZTJlLWFkbWluLXRvdHAta2V5LTAxMjM0NTY3ODlhYmM=";

export default defineConfig({
  testDir: "./e2e",
  timeout: 45_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  workers: 1,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [["github"], ["html", { open: "never" }]] : "list",
  use: { baseURL: "http://localhost:3001", trace: "retain-on-failure" },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
  webServer: [
    {
      command: "mvn -q -f ../backend/pom.xml spring-boot:run -Dspring-boot.run.profiles=local,e2e",
      url: "http://localhost:18081/api/health",
      // A reused API (reuseExistingServer) must already have been started with these admin variables.
      // FRONTEND_URL points the API's cache-refresh calls at this run's storefront. Cloudinary's e2e values are in application-e2e.yml.
      env: { PORT: "18081", PROXY_SECRET, ADMIN_PATH, ADMIN_TOTP_KEY, FRONTEND_URL: "http://localhost:3001" },
      timeout: 240_000,
      reuseExistingServer: !process.env.CI,
    },
    {
      command: "npm run build && npx next start -p 3001",
      url: "http://localhost:3001",
      env: { API_ORIGIN: "http://localhost:18081", PROXY_SECRET, ADMIN_PATH, ENABLE_TEST_ROUTES: "1", NEXT_PUBLIC_PAYMENTS_MODE: "fake" },
      timeout: 300_000,
      reuseExistingServer: !process.env.CI,
    },
  ],
});
