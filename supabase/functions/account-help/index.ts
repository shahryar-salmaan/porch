// Porch account help (Supabase Edge Function).
//
// The owner presses "Reset password" for someone who forgot theirs. This
// function:
//   1. asks the database, with the owner's own login, to check the owner role
//      and the written reason, log it, notify the person and flag the account
//      (staff_password_reset_target, migration 028). Anyone else gets "not allowed";
//   2. sets a temporary password with the server-only admin key;
//   3. returns that password once, so the owner can pass it on.
// The app then asks the person to choose a new password.
//
// Needs no secrets of its own: SUPABASE_URL, SUPABASE_ANON_KEY and
// SUPABASE_SERVICE_ROLE_KEY are provided by Supabase. The service-role key never leaves the server.

import { createClient } from "npm:@supabase/supabase-js@2";

const url = Deno.env.get("SUPABASE_URL")!;
const admin = createClient(url, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, { auth: { persistSession: false } });

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function reply(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
}

// Easy to read out over the phone: no 0/O, 1/l/I.
function tempPassword(): string {
  const letters = "abcdefghjkmnpqrstuvwxyz";
  const digits = "23456789";
  const pick = (set: string, n: number) => {
    const bytes = crypto.getRandomValues(new Uint8Array(n));
    return [...bytes].map((b) => set[b % set.length]).join("");
  };
  return `${pick(letters, 4)}-${pick(digits, 4)}-${pick(letters, 4)}`;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "not_allowed" }, 405);
  const auth = req.headers.get("Authorization") ?? "";
  if (!auth.startsWith("Bearer ")) return reply({ error: "not_allowed" }, 401);

  let body: { profile_id?: string; reason?: string };
  try { body = await req.json(); } catch { return reply({ error: "bad_request" }, 400); }
  if (!body.profile_id || typeof body.profile_id !== "string") return reply({ error: "bad_request" }, 400);

  // The database checks the caller is the owner, using the caller's own login.
  const asCaller = createClient(url, Deno.env.get("SUPABASE_ANON_KEY")!, {
    auth: { persistSession: false },
    global: { headers: { Authorization: auth } },
  });
  const { data: account, error } = await asCaller.rpc("staff_password_reset_target", {
    p_profile: body.profile_id, p_reason: body.reason ?? "",
  });
  if (error || !account) {
    const code = /reason_required/.test(error?.message ?? "") ? "reason_required"
      : /not_found/.test(error?.message ?? "") ? "not_found" : "not_allowed";
    return reply({ error: code }, code === "not_allowed" ? 403 : 400);
  }

  const password = tempPassword();
  const { error: setErr } = await admin.auth.admin.updateUserById(account as string, { password });
  if (setErr) {
    console.error("password reset failed", setErr.message);
    return reply({ error: "failed" }, 500);
  }
  return reply({ password });
});
