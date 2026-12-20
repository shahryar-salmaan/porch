// Owner-assisted recovery. Never log or persist the recovery credential.
import { createClient } from "npm:@supabase/supabase-js@2";

const url = Deno.env.get("SUPABASE_URL")!;
const admin = createClient(url, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { auth: { persistSession: false } });

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function reply(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, "Cache-Control": "no-store", "Content-Type": "application/json" } });
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "not_allowed" }, 405);
  const auth = req.headers.get("Authorization") ?? "";
  if (!auth.startsWith("Bearer ")) return reply({ error: "not_allowed" }, 401);

  let body: { profile_id?: string; reason?: string };
  try { body = await req.json(); } catch { return reply({ error: "bad_request" }, 400); }
  if (!body || typeof body.profile_id !== "string" || typeof body.reason !== "string") return reply({ error: "bad_request" }, 400);

  // The database checks the caller is the owner, using the caller's own login.
  const asCaller = createClient(url, Deno.env.get("SUPABASE_ANON_KEY")!, {
    auth: { persistSession: false },
    global: { headers: { Authorization: auth } },
  });
  try {
    const { data: account, error } = await asCaller.rpc("staff_password_reset_target", {
      p_profile: body.profile_id, p_reason: body.reason ?? "",
    });
    if (error || !account) {
      if (error?.message === "too_frequent") return reply({ error: "retry_later" }, 429);
      return reply({ error: "not_allowed" }, 403);
    }
    const { data, error: lookupError } = await admin.auth.admin.getUserById(account);
    const user = data?.user;
    if (lookupError || !user?.email || !user.email_confirmed_at) return reply({ error: "unavailable" }, 400);
    const result = await admin.auth.admin.generateLink({ type: "recovery", email: user.email });
    const code = result.data?.properties?.email_otp;
    if (result.error || !code || result.data.user.id !== account) return reply({ error: "failed" }, 502);
    return reply({ code });
  } catch {
    return reply({ error: "failed" }, 502);
  }
});
