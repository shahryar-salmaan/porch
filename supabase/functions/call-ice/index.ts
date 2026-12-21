// Optional coturn-compatible credentials for a signed-in participant in an active audio call.
import { createClient } from "npm:@supabase/supabase-js@2";

const headers = {
  "access-control-allow-origin": "*",
  "access-control-allow-headers": "authorization, apikey, content-type, x-client-info",
  "access-control-allow-methods": "POST, OPTIONS",
  "cache-control": "no-store",
  "content-type": "application/json",
};

function urls(name: string, scheme: RegExp) {
  return (Deno.env.get(name) ?? "").split(",").map(value => value.trim()).filter(value => scheme.test(value));
}

Deno.serve(async request => {
  if (request.method === "OPTIONS") return new Response(null, { headers });
  if (request.method !== "POST") return new Response(null, { status: 405, headers });
  const authorization = request.headers.get("authorization");
  if (!authorization?.startsWith("Bearer ")) return new Response(null, { status: 401, headers });
  try {
    const { callId } = await request.json();
    if (typeof callId !== "string" || !/^[0-9a-f-]{36}$/i.test(callId)) return new Response(null, { status: 400, headers });
    const client = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!, {
      auth: { persistSession: false, autoRefreshToken: false },
      global: { headers: { Authorization: authorization } },
    });
    // PostgREST uses the caller's verified JWT and Porch's active profile to guard the room.
    const { data, error } = await client.rpc("audio_call_state", { p_call: callId });
    if (error || data?.id !== callId || data.state !== "joined" || !data.peers?.some((p: { state: string }) => p.state === "joined")) return new Response(null, { status: 403, headers });

    const stun = urls("PORCH_CALL_STUN_URLS", /^stuns?:[^\s]+$/i);
    const turn = urls("PORCH_CALL_TURN_URLS", /^turns?:[^\s]+$/i);
    const secret = Deno.env.get("PORCH_CALL_TURN_SECRET");
    const relayOnly = Deno.env.get("PORCH_CALL_RELAY_ONLY") === "true";
    if ((turn.length > 0 && !secret) || (relayOnly && !turn.length)) return new Response(null, { status: 503, headers });

    const iceServers: { urls: string[]; username?: string; credential?: string }[] = [];
    if (stun.length && !relayOnly) iceServers.push({ urls: stun });
    if (turn.length && secret) {
      // Standard TURN REST credentials. Outlast the one-hour room cap so allocation refresh can finish.
      const encoder = new TextEncoder();
      const key = await crypto.subtle.importKey("raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-1" }, false, ["sign"]);
      // The same participant gets the same TURN identity for the life of this room.
      const alias = await crypto.subtle.sign("HMAC", key, encoder.encode(`porch-turn:${data.id}:${data.profile_id}`));
      const expires = Math.floor(Date.parse(data.room_expires_at) / 1000) + 300;
      const username = `${expires}:${Array.from(new Uint8Array(alias), b => b.toString(16).padStart(2, "0")).join("")}`;
      const signature = await crypto.subtle.sign("HMAC", key, encoder.encode(username));
      const credential = btoa(String.fromCharCode(...new Uint8Array(signature)));
      iceServers.push({ urls: turn, username, credential });
    }
    return new Response(JSON.stringify({ iceServers, relayOnly }), { headers });
  } catch {
    return new Response(null, { status: 503, headers });
  }
});
