import { policy } from './policy.mjs';

const headers = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
  'Cache-Control': 'no-store',
};
const reply = (data: unknown, status = 200) => Response.json(data, { status, headers });

Deno.serve(async req => {
  if (req.method === 'OPTIONS') return new Response(null, { headers });
  if (req.method !== 'POST') return reply({}, 405);
  const auth = req.headers.get('Authorization');
  if (!auth?.startsWith('Bearer ')) return reply({}, 401);
  const url = Deno.env.get('SUPABASE_URL')!;
  const ref = new URL(url).hostname.split('.')[0];
  const token = Deno.env.get('PORCH_AUTH_CONFIG_TOKEN');
  async function authorize(action: string) {
    const r = await fetch(url + '/rest/v1/rpc/owner_signup_policy_request', {
      method: 'POST', redirect: 'error', signal: AbortSignal.timeout(8000),
      headers: { apikey: Deno.env.get('SUPABASE_ANON_KEY')!, Authorization: auth!, 'Content-Type': 'application/json' },
      body: JSON.stringify({ p_action: action }),
    });
    return r.ok && await r.json() === true;
  }
  async function request(body?: Record<string, unknown>) {
    if (!token) throw Error('setup');
    const r = await fetch('https://api.supabase.com/v1/projects/' + ref + '/config/auth', {
      method: body ? 'PATCH' : 'GET', redirect: 'error', signal: AbortSignal.timeout(8000),
      headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
      body: body ? JSON.stringify(body) : undefined,
    });
    if (!r.ok) throw Error('unavailable');
    if (body) { await r.body?.cancel(); return; }
    return await r.json();
  }
  try {
    const { action } = await req.json();
    return reply(await policy(action, authorize, request));
  } catch (e) {
    if (e instanceof Error && e.message === 'denied') return reply({}, 403);
    return reply({}, 503);
  }
});
