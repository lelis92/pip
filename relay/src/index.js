// Pip relay. Both sides call out to it; it passes on sealed envelopes and holds them until collected.
// It never has a key: it sees that something passed, when, and how big it was.
import { DurableObject, WorkerEntrypoint } from "cloudflare:workers";
import { page } from "./page.js";

const MAX_BODY = 700_000, MAX_ROOM = 24_000_000, MAX_ITEMS = 600, KEEP_MS = 14 * 864e5, IDLE_MS = 90 * 864e5, PAIR_MS = 20 * 6e4;
const json = (o, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json", "cache-control": "no-store" } });
const sha = async s => [...new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s)))].map(b => b.toString(16).padStart(2, "0")).join("");
const same = (a, b) => { if (a.length !== b.length) return false; let d = 0; for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i); return d === 0; };

export default {
  async fetch(req, env) {
    const u = new URL(req.url), m = u.pathname.match(/^\/v1\/([a-z0-9]{32})(?:\/(put|pull))?$/);
    if (m) {
      if (env.LIMIT) { const { success } = await env.LIMIT.limit({ key: req.headers.get("cf-connecting-ip") || "local" }); if (!success) return json({ error: "slow down" }, 429); }
      return env.ROOM.get(env.ROOM.idFromName(m[1])).fetch(req);
    }
    if (u.pathname === "/p" || u.pathname === "/") return new Response(page(!!env.ASSETS && (await env.ASSETS.fetch(new Request(u.origin + "/pip.apk", { method: "HEAD" }))).ok), { headers: { "content-type": "text/html; charset=utf-8", "referrer-policy": "no-referrer", "x-frame-options": "DENY", "cache-control": "no-store", "content-security-policy": "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'" } });
    if (u.pathname === "/health") return json({ ok: true, push: !!env.FCM_KEY });
    return env.ASSETS ? env.ASSETS.fetch(req) : json({ error: "not found" }, 404);
  },
};

/**
 * A side door for another Worker of the same owner (a service binding to entrypoint "Wake"); it has no public address.
 * It can only send the fixed, wordless hint "wake" to one phone, so the Firebase key stays here alone.
 */
export class Wake extends WorkerEntrypoint {
  async fetch(req) {
    if (req.method !== "POST" || !this.env.FCM_KEY) return json({ error: "no" }, 503);
    const { token: to } = await req.json().catch(() => ({}));
    if (typeof to !== "string" || !to || to.length > 4096) return json({ error: "bad" }, 400);
    try {
      const k = JSON.parse(this.env.FCM_KEY), at = await token(k);
      const r = await fetch(`https://fcm.googleapis.com/v1/projects/${k.project_id}/messages:send`, { method: "POST", signal: AbortSignal.timeout(10000), headers: { authorization: `Bearer ${at}`, "content-type": "application/json" }, body: JSON.stringify({ message: { token: to, data: { type: "wake" }, android: { priority: "HIGH", ttl: "300s" } } }) });
      await r.body?.cancel(); return json({ ok: r.ok }, r.ok ? 200 : r.status === 404 ? 404 : 502);
    } catch { return json({ error: "push" }, 502); }
  }
}

export class Room extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env); this.sql = ctx.storage.sql;
    this.ready = this.sql.exec("SELECT 1 FROM sqlite_master WHERE name='kv'").toArray().length > 0;
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }
  /** Tables exist only once an agent has opened the room, so a stranger's guess leaves nothing behind. */
  init() {
    this.sql.exec("CREATE TABLE IF NOT EXISTS q(n INTEGER PRIMARY KEY AUTOINCREMENT, dst TEXT, id TEXT, c TEXT, at INTEGER, UNIQUE(dst,id)); CREATE TABLE IF NOT EXISTS kv(k TEXT PRIMARY KEY, v TEXT)"); this.ready = true;
  }
  get(k) { if (this.ready) return this.sql.exec("SELECT v FROM kv WHERE k=?", k).toArray()[0]?.v; }
  set(k, v) { this.sql.exec("INSERT INTO kv VALUES(?,?) ON CONFLICT(k) DO UPDATE SET v=excluded.v", k, String(v)); }

  /** The agent opens the room and says which token the phone will show. Tokens are kept only as hashes. */
  async admit(req) {
    const role = new URL(req.url).searchParams.get("role"), tok = (req.headers.get("authorization") || "").replace(/^Bearer /, "");
    if (!["agent", "phone"].includes(role) || tok.length < 32 || tok.length > 128) return null;
    const h = await sha(tok), have = this.get(role);
    if (!have) {
      const peer = req.headers.get("x-pip-peer") || "";
      if (role !== "agent" || !/^[0-9a-f]{64}$/.test(peer)) return null;
      this.init(); this.set("agent", h); this.set("phone", peer); if (req.headers.get("x-pip-short")) this.set("short", 1); this.set("born", Date.now());
    } else if (!same(have, h)) return null;
    const last = +(this.get("used") || 0);
    if (Date.now() - last > 36e5 || !(await this.ctx.storage.getAlarm())) { this.set("used", Date.now()); await this.ctx.storage.setAlarm(Date.now() + (this.get("short") ? PAIR_MS : 864e5)); }
    return role;
  }
  async fetch(req) {
    const role = await this.admit(req); if (!role) return json({ error: "no" }, 403);
    const act = new URL(req.url).pathname.split("/")[3];
    if (act === "put") { const m = await req.json().catch(() => null); return json(await this.put(role, m)); }
    if (act === "pull") { const a = +(new URL(req.url).searchParams.get("ack") || 0); if (a) this.ack(role, a); return json({ items: this.waiting(role, 40) }); }
    if (req.headers.get("upgrade") !== "websocket") return json({ error: "websocket only" }, 426);
    const [client, server] = Object.values(new WebSocketPair());
    for (const w of this.ctx.getWebSockets(role)) try { w.close(4001, "replaced"); } catch {}
    this.ctx.acceptWebSocket(server, [role]); server.serializeAttachment({ role, fg: false });
    const other = role === "agent" ? "phone" : "agent";
    server.send(JSON.stringify({ t: "peer", on: this.live(other).length > 0, seen: +(this.get("seen_" + other) || 0) }));
    for (const m of this.waiting(role, 200)) server.send(JSON.stringify({ t: "msg", ...m }));
    this.tell(other, { t: "peer", on: true });
    return new Response(null, { status: 101, webSocket: client });
  }
  live(role) { return this.ctx.getWebSockets(role).filter(w => w.readyState === 1); }
  tell(role, o) { const s = JSON.stringify(o); let n = 0; for (const w of this.live(role)) try { w.send(s); n++; } catch {} return n; }
  waiting(role, k) { return this.sql.exec("SELECT n,id,c FROM q WHERE dst=? ORDER BY n LIMIT ?", role, k).toArray(); }
  ack(role, n) { this.sql.exec("DELETE FROM q WHERE dst=? AND n<=?", role, n); }

  async put(role, m) {
    if (!m || typeof m.c !== "string" || typeof m.id !== "string" || m.id.length > 64 || m.c.length > MAX_BODY) return { t: "no", id: m?.id, why: "bad" };
    const dst = role === "agent" ? "phone" : "agent", use = this.sql.exec("SELECT count(*) k, coalesce(sum(length(c)),0) b FROM q WHERE dst=?", dst).one();
    if (use.k >= MAX_ITEMS || use.b + m.c.length > MAX_ROOM) return { t: "no", id: m.id, why: "full" };
    const row = this.sql.exec("INSERT OR IGNORE INTO q(dst,id,c,at) VALUES(?,?,?,?) RETURNING n", dst, m.id, m.c, Date.now()).toArray()[0];
    if (row) {
      this.tell(dst, { t: "msg", n: row.n, id: m.id, c: m.c });
      if (m.p && dst === "phone") this.ctx.waitUntil(this.wake(row.n, m.id, m.c));
    }
    return { t: "ok", id: m.id };
  }
  async webSocketMessage(ws, raw) {
    if (typeof raw !== "string" || raw.length > MAX_BODY + 400) return ws.close(1009, "too big");
    if (!this.ready) return; let m; try { m = JSON.parse(raw); } catch { return; }
    const { role } = ws.deserializeAttachment(), other = role === "agent" ? "phone" : "agent";
    if (m.t === "put") ws.send(JSON.stringify(await this.put(role, m)));
    else if (m.t === "ack") this.ack(role, +m.n || 0);
    else if (m.t === "live" && typeof m.c === "string") this.tell(other, { t: "live", c: m.c });
    else if (m.t === "fg") ws.serializeAttachment({ role, fg: !!m.on });
    else if (m.t === "fcm" && role === "phone" && typeof m.token === "string" && m.token.length < 400) this.set("fcm", m.token);
    else if (m.t === "close") { this.tell(other, { t: "gone" }); await this.wipe(); }
  }
  webSocketClose(ws) { this.left(ws); }
  webSocketError(ws) { this.left(ws); }
  left(ws) { const { role } = ws.deserializeAttachment() || {}; if (!role || !this.ready || this.live(role).filter(w => w !== ws).length) return; this.set("seen_" + role, Date.now()); this.tell(role === "agent" ? "phone" : "agent", { t: "peer", on: false, seen: Date.now() }); }
  async wipe() { this.ready = false; for (const w of this.ctx.getWebSockets()) try { w.close(4004, "closed"); } catch {} await this.ctx.storage.deleteAlarm(); await this.ctx.storage.deleteAll(); }
  async alarm() {
    if (!this.ready) return;
    const now = Date.now(); if (this.get("short") || (now - +(this.get("used") || 0) > IDLE_MS && !this.ctx.getWebSockets().length)) return this.wipe();
    this.sql.exec("DELETE FROM q WHERE at<?", now - KEEP_MS); if (this.ctx.getWebSockets().length) this.set("used", now); await this.ctx.storage.setAlarm(now + 864e5);
  }

  /** An open app needs no push. But a phone that lost its line still looks open for a while, so what is not collected soon is pushed after all. */
  async wake(n, id, c) {
    if (this.live("phone").some(w => w.deserializeAttachment()?.fg)) { await new Promise(r => setTimeout(r, 5000)); if (!this.ready || !this.sql.exec("SELECT 1 FROM q WHERE n=?", n).toArray().length) return; }
    for (const wait of [1000, 4000, 0]) { if (await this.push(n, id, c) || !wait) return; await new Promise(r => setTimeout(r, wait)); }
  }

  // ---- waking the phone. The envelope travels sealed; if it is too big the phone comes and gets it.
  async push(n, id, c) {
    const to = this.get("fcm"); if (!to || !this.env.FCM_KEY) return true;
    try {
      const k = JSON.parse(this.env.FCM_KEY), at = await token(k), data = { n: String(n), id }; if (c.length < 3000) data.c = c;
      const r = await fetch(`https://fcm.googleapis.com/v1/projects/${k.project_id}/messages:send`, { method: "POST", headers: { authorization: `Bearer ${at}`, "content-type": "application/json" }, body: JSON.stringify({ message: { token: to, data, android: { priority: "HIGH", ttl: "86400s" } } }) });
      if (r.status === 404) this.sql.exec("DELETE FROM kv WHERE k='fcm'"); else if (!r.ok) console.log("push", r.status);
      return r.status !== 429 && r.status < 500;          // anything else is worth another try
    } catch (e) { console.log("push failed", e.name); return false; }
  }
}

let cached = { at: 0, v: "" };
async function token(k) {
  if (Date.now() < cached.at) return cached.v;
  const b = o => btoa(typeof o === "string" ? o : JSON.stringify(o)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, ""), now = Math.floor(Date.now() / 1000);
  const head = b({ alg: "RS256", typ: "JWT" }) + "." + b({ iss: k.client_email, scope: "https://www.googleapis.com/auth/firebase.messaging", aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600 });
  const der = Uint8Array.from(atob(k.private_key.replace(/-----[^-]+-----|\s/g, "")), c => c.charCodeAt(0));
  const key = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const sig = b(String.fromCharCode(...new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(head)))));
  const r = await fetch("https://oauth2.googleapis.com/token", { method: "POST", headers: { "content-type": "application/x-www-form-urlencoded" }, body: `grant_type=${encodeURIComponent("urn:ietf:params:oauth:grant-type:jwt-bearer")}&assertion=${head}.${sig}` });
  if (!r.ok) throw new Error("token " + r.status);
  const j = await r.json(); cached = { at: Date.now() + (j.expires_in - 120) * 1000, v: j.access_token }; return cached.v;
}
