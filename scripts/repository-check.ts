/**
 * End-to-end check of the Public Repository API, in-process. It writes to the
 * configured database, so use a local or test database, never production.
 *
 * Run: node --env-file=.env.local --import tsx scripts/repository-check.ts
 */
import app from "../src/app";
import { signAdminToken, signReviewerToken, signSafinaUserToken } from "../src/auth";
import { config } from "../src/config";

let failures = 0;
function check(name: string, ok: boolean, detail?: unknown) {
  if (!ok) failures++;
  console.log(`${ok ? "  ok " : "FAIL "} ${name}`, ok ? "" : JSON.stringify(detail));
}
let ip = 0;
async function call(method: string, path: string, token?: string, body?: unknown) {
  const res = await app.request(path, {
    method,
    headers: {
      "content-type": "application/json",
      "x-forwarded-for": `10.1.0.${++ip % 250}`,
      ...(token ? { authorization: `Bearer ${token}` } : {}),
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  const text = await res.text();
  return { status: res.status, text, json: text ? JSON.parse(text) : null };
}

const tag = Date.now().toString(36).slice(-6);
const mail = (name: string) => `${name}-${tag}@example.com`;
const user = async (name: string) => (await signSafinaUserToken(`repo-${name}-${tag}`, mail(name), true)).token;
const author = await user("author");
const reader = await user("reader");
const silent = await user("silent");
const { token: admin } = await signAdminToken(config().ADMIN_EMAIL);
const { token: reviewer } = await signReviewerToken(mail("reviewer"));
const docs = "/repository/documents";
const file = (title: string, category: string, content = `# ${title}\n\nBody of ${title} 100%`) => ({
  title,
  category,
  content,
});

check("publish needs sign-in", (await call("POST", docs, undefined, file("A", "B"))).status === 401);
check("publish needs Google", (await call("POST", docs, reviewer, file("A", "B"))).json.code === "GOOGLE_REQUIRED");
check("publish needs a channel", (await call("POST", docs, author, file("A", "B"))).json.code === "CHANNEL_REQUIRED");
await call("PUT", "/profile/channel", author, { channelName: `author_${tag}` });
await call("PUT", "/profile/channel", reader, { channelName: `reader_${tag}` });
const namer = await user("namer");
const rename = async (channelName: string) => {
  const free = await call("GET", `/profile/channel/available?name=${encodeURIComponent(channelName)}`, namer);
  const set = await call("PUT", "/profile/channel", namer, { channelName });
  return free.json.available && set.status === 200 ? set.json.profile.channelName : set.status;
};
for (const name of [`Umm Yusuf ${tag}`, `نور القرآن ${tag}`, `M. Ali-Khan's ${tag}`, `हिन्दी ${tag}`]) {
  check(`channel name "${name}"`, (await rename(name)) === name);
}
check("extra spaces are tidied", (await rename(`  Two   Words ${tag} `)) === `Two Words ${tag}`);
for (const name of ["", "a", "...", "a/b", "a\u202eb", "<b>hi</b>", "x".repeat(31)]) {
  check(`channel name refused: ${JSON.stringify(name)}`, (await rename(name)) === 400);
}
check("taken in other letter case", (await rename(`AUTHOR_${tag}`)) === 409);
const spaced = encodeURIComponent(`Two Words ${tag}`);
check("spaced channel can be followed", (await call("PUT", `/repository/channels/${spaced}/follow`, reader)).status === 200);
await call("DELETE", `/repository/channels/${spaced}/follow`, reader);
check("title required", (await call("POST", docs, author, file("  ", "B"))).status === 400);
check("category required", (await call("POST", docs, author, file("A", ""))).status === 400);
check("content required", (await call("POST", docs, author, file("A", "B", " \n "))).status === 400);
check("size limit", (await call("POST", docs, author, file("A", "B", "x".repeat(210_000)))).status === 400);

const first = await call("POST", docs, author, file("Patience", `Zeal ${tag}`));
check("published", first.status === 201 && first.json.document?.own === true, first.text);
if (first.status !== 201) process.exit(1);
const id = first.json.document.id;
const resent = { ...file("Again", `Zeal ${tag}`), id: crypto.randomUUID() };
await call("POST", docs, author, resent);
check("sending twice publishes once", (await call("POST", docs, author, resent)).json.document.id === resent.id);
check("someone else's id is refused", (await call("POST", docs, reader, resent)).status === 409);
await call("DELETE", `${docs}/${resent.id}`, author);
const second = await call("POST", docs, author, file("Gratitude", `zeal ${tag}`));
check("category joins the existing one", second.json.document.category === `Zeal ${tag}`, second.text);
await call("POST", docs, reader, file("Charity", `Alms ${tag}`));

const all = await call("GET", `${docs}?q=${tag}`);
const groups = all.json.items.map((d: any) => d.category);
check("grouped by category", groups.join() === [`Alms ${tag}`, `Zeal ${tag}`, `Zeal ${tag}`].join(), groups);
check("list has no content, ids or emails", !/"content"|@example|repo-author|ownerId/.test(all.text), all.text);
const inContent = await call("GET", `${docs}?q=${encodeURIComponent("Body of Patience")}`);
check("search in content", inContent.json.items.some((d: any) => d.id === id), inContent.text);
check("search takes % literally", (await call("GET", `${docs}?q=${encodeURIComponent("%zz%")}`)).json.items.length === 0);
const open = await call("GET", `${docs}/${id}`);
check("read without sign-in", open.json.document.content.includes("Body of Patience") && !open.json.document.own, open.text);
check("a bad id is not found", (await call("GET", `${docs}/nope`)).status === 404);
const names = (await call("GET", "/repository/categories")).json.items;
check("categories", names.includes(`Zeal ${tag}`) && names.includes(`Alms ${tag}`), names);

check("heart needs sign-in", (await call("PUT", `${docs}/${id}/heart`)).status === 401);
await call("PUT", `${docs}/${id}/heart`, reader);
const twice = await call("PUT", `${docs}/${id}/heart`, reader);
check("one heart each", twice.json.document.hearts === 1 && twice.json.document.hearted, twice.text);
const other = (await call("GET", `${docs}/${id}`, silent)).json.document;
check("others see the count only", other.hearts === 1 && !other.hearted, other);
check("heart taken back", (await call("DELETE", `${docs}/${id}/heart`, reader)).json.document.hearts === 0);

await call("PUT", `${docs}/${id}/bookmark`, reader);
const saved = await call("GET", `${docs}?saved=true`, reader);
check("bookmarks list", saved.json.items.length === 1 && saved.json.items[0].saved, saved.text);
check("bookmarks search", (await call("GET", `${docs}?saved=true&q=charity`, reader)).json.items.length === 0);
check("bookmarks need sign-in", (await call("GET", `${docs}?saved=true`)).status === 401);

const channels = (token?: string, q = "") => call("GET", `/repository/channels?q=${q}`, token);
const follows = async () => (await channels(reader)).json.items.filter((c: any) => !c.own);
check("follows nobody at first", (await follows()).length === 0);
check("own channel listed", (await channels(reader)).json.items[0]?.own === true);
check("signed out follows nobody", (await channels()).json.items.length === 0);
const found = await channels(reader, `AUTHOR_${tag}`);
check("channel search finds new ones", found.json.items[0]?.files === 2 && !found.json.items[0].following, found.text);
check("can't follow yourself", (await call("PUT", `/repository/channels/author_${tag}/follow`, author)).status === 400);
await call("PUT", `/repository/channels/author_${tag}/follow`, reader);
const followed = await follows();
check("followed channel listed", followed.length === 1 && followed[0].name === `author_${tag}` && followed[0].followers === 1, followed);
check("channel files", (await call("GET", `${docs}?channel=author_${tag}`)).json.items.length === 2);
check("a channel's name doesn't match its own files", (await call("GET", `${docs}?channel=author_${tag}&q=author_${tag}`)).json.items.length === 0);

check("only the author edits", (await call("PUT", `${docs}/${id}`, reader, file("X", "Y"))).status === 404);
check("only the author deletes", (await call("DELETE", `${docs}/${id}`, reader)).status === 404);
const edited = await call("PUT", `${docs}/${id}`, author, file("Patience 2", `Zeal ${tag}`));
check("author edits", edited.json.document?.title === "Patience 2", edited.text);

const report = (token: string | undefined, reason?: string) => call("POST", `${docs}/${id}/report`, token, { reason });
check("report needs Google", (await report(reviewer, "bad")).status === 403);
check("report needs a reason", (await report(reader)).status === 400);
check("own file can't be reported", (await report(author, "x")).status === 400);
await report(reader, "Spam");
await report(reader, "Wrong");
await report(silent, "Spam");
for (const [who, token] of [["anyone", undefined], ["a user", reader]] as const) {
  check(`reports hidden from ${who}`, (await call("GET", "/admin/repository/reports", token)).status === 404);
  check(`reporters hidden from ${who}`, (await call("GET", `/admin/repository/documents/${id}`, token)).status === 404);
  check(`admin delete hidden from ${who}`, (await call("DELETE", `/admin/repository/documents/${id}`, token)).status === 404);
}
const reports = await call("GET", `/admin/repository/reports?q=${mail("author")}`, admin);
check("one row, two reports", reports.json.items?.length === 1 && reports.json.items[0].reports === 2, reports.text);
const detail = (await call("GET", `/admin/repository/documents/${id}`, admin)).json;
check("author's email", detail.author.email === mail("author") && detail.author.blocked === false, detail);
const who = detail.reporters.map((r: any) => `${r.name} ${r.email} ${r.reason}`).sort().join();
check("who reported", who === [`null ${mail("silent")} Spam`, `reader_${tag} ${mail("reader")} Wrong`].sort().join(), who);

const block = (blocked: boolean) => call("POST", `/admin/users/${detail.author.userId}/block`, admin, { blocked });
await block(true);
check("blocked author's files disappear", (await call("GET", `${docs}/${id}`)).status === 404);
check("and leave bookmarks", (await call("GET", `${docs}?saved=true`, reader)).json.items.length === 0);
check("and channels", (await follows()).length === 0);
check("blocked author can't publish", (await call("POST", docs, author, file("A", "B"))).json.code === "BLOCKED");
check("admin still opens the file", (await call("GET", `/admin/repository/documents/${id}`, admin)).json.author?.blocked === true);
check("blocked list", (await call("GET", `/admin/repository/reports?q=${tag}`, admin)).json.blocked[0]?.email === mail("author"));
await block(false);
check("unblocked", (await call("GET", `${docs}/${id}`)).status === 200);

await call("DELETE", `/admin/repository/documents/${id}/reports`, admin);
check("reports dismissed", (await call("GET", `/admin/repository/reports?q=${tag}`, admin)).json.items.length === 0);
check("file kept", (await call("GET", `${docs}/${id}`)).status === 200);
await report(reader, "Spam");
check("admin deletes", (await call("DELETE", `/admin/repository/documents/${id}`, admin)).status === 200);
check("deleted for everyone", (await call("GET", `${docs}/${id}`)).status === 404);
check("its reports are gone", (await call("GET", `/admin/repository/reports?q=${tag}`, admin)).json.items.length === 0);
check("author deletes", (await call("DELETE", `${docs}/${second.json.document.id}`, author)).status === 200);

const silentName = `silent_${tag}`;
await call("PUT", "/profile/channel", silent, { channelName: silentName });
for (let n = 0; n < 52; n++) await call("POST", docs, silent, file(`Page ${n}`, `Many ${tag}`));
const one = (await call("GET", `${docs}?channel=${silentName}`)).json;
const two = (await call("GET", `${docs}?channel=${silentName}&page=2`)).json;
check("pages", one.items.length === 50 && one.hasMore && two.items.length === 2 && !two.hasMore, [one.items.length, two.items.length]);
check("no file twice", new Set([...one.items, ...two.items].map((d: any) => d.id)).size === 52);

console.log(failures ? `\n${failures} failed` : "\nAll repository checks passed");
process.exit(failures ? 1 : 0);
