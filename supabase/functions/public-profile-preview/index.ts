import { createClient } from "npm:@supabase/supabase-js@2";

const url = Deno.env.get("SUPABASE_URL")!;
const admin = createClient(url, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
});
const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
  "Cache-Control": "private, no-store",
  "Content-Type": "application/json; charset=utf-8",
  "X-Content-Type-Options": "nosniff",
};
const reply = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers });

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers });
  if (req.method !== "GET") return reply(405, { error: "method_not_allowed" });
  const username = new URL(req.url).searchParams.get("username") ?? "";
  if (!/^[a-z0-9][a-z0-9._-]{1,18}[a-z0-9]$/.test(username) || /[._-]{2}/.test(username)) {
    return reply(404, { error: "not_found" });
  }
  try {
    const { data, error } = await admin.rpc("get_public_profile_preview", { p_username: username })
      .abortSignal(AbortSignal.timeout(5000)).maybeSingle();
    if (error) return reply(503, { error: "unavailable" });
    if (!data) return reply(404, { error: "not_found" });
    const { display_name, avatar_url, bio } = data as { display_name: string; avatar_url: string | null; bio: string };
    let photo = null;
    if (avatar_url) {
      try {
        const avatar = new URL(avatar_url);
        if (avatar.origin === new URL(url).origin && avatar.pathname.startsWith("/storage/v1/object/public/photos/")) {
          photo = avatar.origin + avatar.pathname;
        }
      } catch { /* Ignore invalid media URLs. */ }
    }
    return reply(200, { username, display_name, avatar_url: photo, bio });
  } catch {
    return reply(503, { error: "unavailable" });
  }
});
