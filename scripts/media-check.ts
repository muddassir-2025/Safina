/**
 * End-to-end check of the Media protection API, in-process. It writes reports
 * to the configured database, so use a local or test database, never production.
 *
 * Run: node --env-file=.env.local --import tsx scripts/media-check.ts
 */
import app from "../src/app";
import { signAdminToken } from "../src/auth";
import { config } from "../src/config";
import { channelKey } from "../src/media";

let failures = 0;
function check(name: string, ok: boolean, detail?: unknown) {
  if (!ok) failures++;
  console.log(`${ok ? "  ok " : "FAIL "} ${name}`, ok ? "" : JSON.stringify(detail));
}

// What YouTube says about each video, so the check needs no network.
const owners: Record<string, [number, string, string]> = {};
globalThis.fetch = (async (url: any) => {
  const id = decodeURIComponent(String(url)).slice(-11);
  const [status, handle, name] = owners[id] ?? [404, "", ""];
  return new Response(
    JSON.stringify({ title: `Video ${id}`, author_name: name, author_url: `https://www.youtube.com/${handle}` }),
    { status }
  );
}) as typeof fetch;

let ip = 0;
async function call(method: string, path: string, body?: unknown, token?: string, headers: Record<string, string> = {}) {
  const res = await app.request(path, {
    method,
    headers: {
      "content-type": "application/json",
      "x-forwarded-for": `10.0.0.${++ip % 250}`,
      ...(token ? { authorization: `Bearer ${token}` } : {}),
      ...headers,
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  const text = await res.text();
  return { status: res.status, headers: res.headers, json: text ? JSON.parse(text) : null };
}
const device = (n: number) => `test-device-number-${n}`;
const report = (videoId: string, n: number, extra = {}) =>
  call("POST", "/media/reports", { videoId, device: device(n), ...extra });
const blocked = async (): Promise<string[]> => (await call("GET", "/media/blocked")).json.channels;

check("handle from a link", channelKey("https://www.youtube.com/@FreeCodeCamp/videos") === "@freecodecamp");
check("encoded handle", channelKey("/@%D9%82%D8%B1%D8%A2%D9%86") === "@قرآن");
check("channel id", channelKey("/channel/UC8butISFwT-Wl7EV0hUK0BQ") === "UC8butISFwT-Wl7EV0hUK0BQ");
check("nonsense refused", channelKey("/watch?v=x") === null && channelKey(5) === null);

const { token } = await signAdminToken(config().ADMIN_EMAIL);
const tag = Date.now().toString(36).slice(-7);
const bad = `@bad_${tag}`, good = `@good_${tag}`;
const video = (n: number) => `${tag}v${String(n).padStart(3, "0")}`.slice(0, 11).padEnd(11, "_");
for (let n = 0; n < 8; n++) owners[video(n)] = [200, bad.toUpperCase(), "Bad Channel"];
owners[video(20)] = [401, "", ""];

check("admin only: list", (await call("GET", "/admin/media/channels")).status === 404);
check("admin only: export", (await call("GET", "/admin/media/export")).status === 404);
check("admin only: decide", (await call("PUT", `/admin/media/channels/${bad}`, { status: "allowed" })).status === 404);
check("limit set to 5", (await call("PUT", "/admin/media/settings", { limit: 5 }, token)).json.limit === 5);
check("limit 0 refused", (await call("PUT", "/admin/media/settings", { limit: 0 }, token)).status === 400);

check("bad video id refused", (await report("nope", 1)).status === 400);
check("unknown video refused", (await report("AAAAAAAAAAA", 1, { channel: good })).status === 404);
for (let n = 0; n < 5; n++) await report(video(n), n, { channel: good, channelName: "Someone else" });
await report(video(0), 0);
let list = (await call("GET", `/admin/media/channels?status=requested&q=${bad.slice(1)}`, undefined, token)).json;
check("five reports over five videos, repeat ignored", list.items[0]?.reports === 5 && list.items[0]?.videos === 5, list);
check("YouTube's owner wins over the claimed one", list.items[0]?.key === bad && list.items[0]?.name === "Bad Channel", list);
check("five is not more than five", !(await blocked()).includes(bad));
await report(video(0), 9);
check("the sixth report hides it", (await blocked()).includes(bad));
await call("PUT", "/admin/media/settings", { limit: 10 }, token);
check("a higher limit shows it again", !(await blocked()).includes(bad));
await call("PUT", "/admin/media/settings", { limit: 5 }, token);

const videos = (await call("GET", `/admin/media/channels/${bad}/videos`, undefined, token)).json.items;
check("videos listed, most reported first", videos.length === 5 && videos[0].videoId === video(0) && videos[0].reports === 2, videos);

await call("PUT", `/admin/media/channels/${bad}`, { status: "allowed" }, token);
for (let n = 1; n < 8; n++) await report(video(n), 50 + n);
check("rejected stays visible despite new reports", !(await blocked()).includes(bad));
check("no reason without a block", (await call("PUT", `/admin/media/channels/${bad}`, { reason: "x" }, token)).status === 409);
await call("PUT", `/admin/media/channels/${bad}`, { status: "blocked" }, token);
check("approved is hidden", (await blocked()).includes(bad));
check("reason added later", (await call("PUT", `/admin/media/channels/${bad}`, { reason: "Immodest videos" }, token)).status === 200);

const claimed = await report(video(20), 1, { channel: `https://m.youtube.com/${good}`, channelName: "Good" });
check("falls back to the claimed channel when YouTube won't say", claimed.status === 200);
const data = (await call("GET", "/admin/media/export", undefined, token)).json;
const row = data.channels.find((c: any) => c.channel === bad);
check("export has status, reason and videos", row?.status === "blocked" && row.reason === "Immodest videos" && row.videos.length === 8 && row.hiddenForEveryone, row);
check("export has no reporter ids", !JSON.stringify(data).includes("reporter\""));
const first = await call("GET", "/media/blocked");
const again = await call("GET", "/media/blocked", undefined, undefined, { "if-none-match": first.headers.get("etag")! });
check("unchanged list answers 304", again.status === 304, again.status);
check("public list is only keys", JSON.stringify(Object.keys(first.json)) === '["channels"]');

console.log(failures ? `${failures} FAILED` : "All good");
process.exit(failures ? 1 : 0);
