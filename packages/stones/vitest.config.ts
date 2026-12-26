import { defineConfig } from "vitest/config"

export default defineConfig({
  // Worker threads for the web config's reason: a thread never outlives its parent.
  test: { setupFiles: ["scripts/load-fields.ts"], pool: "threads", environment: "node", include: ["src/**/*.test.ts", "scripts/**/*.test.ts"] },
})
