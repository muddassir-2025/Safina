// Temporary local server for emulator testing only. Deleted after verification.
import { existsSync } from "node:fs";
import bcrypt from "bcryptjs";

if (existsSync(".env.local")) process.loadEnvFile(".env.local");
process.env.ADMIN_EMAIL = "admin@safina.test";
process.env.ADMIN_PASSWORD_HASH = bcrypt.hashSync("TestAdmin123!", 4);
process.env.ADMIN_JWT_SECRET = "local-test-admin-secret-0123456789abcdef0123456789abcdef";
process.env.PORT = "8080";

const { serve } = await import("@hono/node-server");
const { default: app } = await import("../src/app.js");
serve({ fetch: app.fetch, port: 8080 }, (info) => {
  console.log(`Local test API on http://localhost:${info.port}`);
});
