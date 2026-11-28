import { defineConfig, devices } from "@playwright/test";

// E2E runs its own API (port 18081, profiles local+e2e) and a production build of the storefront (port 3001),
// so it never disturbs a dev session on 8080/3000.
const PROXY_SECRET = process.env.PROXY_SECRET ?? "local-dev-proxy-secret-change-me-0123456789";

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
      env: { PORT: "18081", PROXY_SECRET },
      timeout: 240_000,
      reuseExistingServer: !process.env.CI,
    },
    {
      command: "npm run build && npx next start -p 3001",
      url: "http://localhost:3001",
      env: { API_ORIGIN: "http://localhost:18081", PROXY_SECRET, ENABLE_TEST_ROUTES: "1", NEXT_PUBLIC_PAYMENTS_MODE: "fake" },
      timeout: 300_000,
      reuseExistingServer: !process.env.CI,
    },
  ],
});
