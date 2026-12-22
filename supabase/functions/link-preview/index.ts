// Link previews: reads a shared link's title, description and picture once, keeps them in
// public.link_previews, and returns them. Called by the website and the app with the
// person's own login. Each person may fetch 60 new pages an hour (claim_link_preview).
// Never fetches private or internal addresses; reads at most 300 KB; gives up after 6 s.
import { createClient } from "npm:@supabase/supabase-js@2";
import { cleanUrl, isPrivateAddress, parsePreview } from "./safety.ts";

const url = Deno.env.get("SUPABASE_URL")!;
const admin = createClient(url, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { auth: { persistSession: false } });
const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const reply = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store" } });

const KEEP_DAYS = 7;
const MAX_BYTES = 300_000;

/** Every address the name points to must be public (checked again at each redirect). */
async function safeHost(host: string): Promise<boolean> {
  if (/^[\d.]+$/.test(host) || host.startsWith("[")) return !isPrivateAddress(host);
  // If this server can't look names up at all, the checks in cleanUrl() are what we have.
  if (typeof Deno.resolveDns !== "function") return true;
  const found: string[] = [];
  let cannotCheck = false;
  for (const kind of ["A", "AAAA"] as const) {
    try { found.push(...await Deno.resolveDns(host, kind)); } catch (e) {
      const name = (e as Error)?.name ?? "";
      if (name === "PermissionDenied" || name === "NotSupported" || name === "NotCapable") cannotCheck = true;
    }
  }
  if (found.length === 0) return cannotCheck;
  return found.every((ip) => !isPrivateAddress(ip));
}

async function fetchPage(start: string): Promise<{ html: string; finalUrl: string } | null> {
  let current = start;
  const deadline = AbortSignal.timeout(6000);
  for (let hop = 0; hop < 4; hop++) {
    const clean = cleanUrl(current);
    if (!clean || !(await safeHost(new URL(clean).hostname))) return null;
    const res = await fetch(clean, {
      redirect: "manual",
      signal: deadline,
      headers: { "User-Agent": "PorchLinkPreview/1.0 (+link previews)", Accept: "text/html,application/xhtml+xml" },
    });
    if (res.status >= 300 && res.status < 400) {
      const next = res.headers.get("location");
      await res.body?.cancel();
      if (!next) return null;
      current = new URL(next, clean).toString();
      continue;
    }
    if (!res.ok || !(res.headers.get("content-type") ?? "").includes("html")) { await res.body?.cancel(); return null; }
    const reader = res.body!.getReader();
    const chunks: Uint8Array[] = [];
    let size = 0;
    while (size < MAX_BYTES) {
      const { done, value } = await reader.read();
      if (done) break;
      chunks.push(value);
      size += value.length;
    }
    await reader.cancel().catch(() => {});
    const all = new Uint8Array(size);
    let at = 0;
    for (const c of chunks) { all.set(c.subarray(0, Math.min(c.length, size - at)), at); at += c.length; if (at >= size) break; }
    return { html: new TextDecoder().decode(all), finalUrl: clean };
  }
  return null;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "not_allowed" }, 405);
  const auth = req.headers.get("Authorization") ?? "";
  if (!auth.startsWith("Bearer ")) return reply({ error: "not_allowed" }, 401);
  let body: { url?: unknown };
  try { body = await req.json(); } catch { return reply({ error: "bad_request" }, 400); }
  const link = typeof body?.url === "string" ? cleanUrl(body.url) : null;
  if (!link) return reply({ error: "bad_url" }, 400);

  // Kept recently? Then nothing is fetched.
  const { data: kept } = await admin.from("link_previews").select("*").eq("url", link).maybeSingle();
  if (kept && Date.now() - new Date(kept.fetched_at).getTime() < KEEP_DAYS * 86_400_000) return reply(kept);

  // The caller's own login decides whether they may fetch another page this hour.
  const asCaller = createClient(url, Deno.env.get("SUPABASE_ANON_KEY")!, {
    auth: { persistSession: false }, global: { headers: { Authorization: auth } },
  });
  const { data: allowed, error } = await asCaller.rpc("claim_link_preview");
  if (error) return reply({ error: "not_allowed" }, 403);
  if (!allowed) return reply(kept ?? { error: "retry_later" }, kept ? 200 : 429);

  let preview = { ok: false, title: null, description: null, image: null, site: null } as ReturnType<typeof parsePreview>;
  try {
    const page = await fetchPage(link);
    if (page) preview = parsePreview(page.html, page.finalUrl);
  } catch { /* unreachable or too slow: kept as "no card" for a while */ }
  const row = { url: link, ...preview, fetched_at: new Date().toISOString() };
  await admin.from("link_previews").upsert(row);
  return reply(row);
});
