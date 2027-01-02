// Porch push notifications (Supabase Edge Function).
//
// Supabase calls this through two Database Webhooks (see ANDROID.md):
//   - INSERT on public.notifications  -> friend requests, comments, reactions, mentions, account news
//   - INSERT on public.messages       -> direct and group messages
// and, since migration 140 (which makes this one itself), a third:
//   - INSERT and UPDATE on public.calls -> the phone rings, and stops ringing
// and since 144 a fourth, for housekeeping:
//   - INSERT on public.files_to_delete -> pictures of ended stories are deleted from storage
// It looks up the phones of the people concerned and sends a Firebase (FCM)
// "data" message; the Android app decides how to show it (chat heads, reply, etc).
//
// Secrets it needs (supabase secrets set ...):
//   PUSH_WEBHOOK_SECRET    any long random text; the webhooks send it in the "x-webhook-secret" header
//   FCM_SERVICE_ACCOUNT    the Firebase service-account JSON (one line)
// SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY are provided by Supabase automatically.
// The service-role key never leaves the server.

import { createClient } from "npm:@supabase/supabase-js@2";

const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});

type Row = Record<string, unknown>;

// ------------------------------------------------------------------ Firebase

let cachedToken: { token: string; expires: number } | null = null;

function b64url(data: ArrayBuffer | string): string {
  const bytes = typeof data === "string" ? new TextEncoder().encode(data) : new Uint8Array(data);
  let s = "";
  bytes.forEach((b) => (s += String.fromCharCode(b)));
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function serviceAccount() {
  const raw = Deno.env.get("FCM_SERVICE_ACCOUNT");
  if (!raw) throw new Error("FCM_SERVICE_ACCOUNT is not set");
  return JSON.parse(raw) as { client_email: string; private_key: string; project_id: string };
}

let refreshing: Promise<string> | null = null;
async function accessToken(): Promise<string> {
  if (cachedToken && cachedToken.expires > Date.now() + 60_000) return cachedToken.token;
  return refreshing ??= refreshToken().finally(() => { refreshing = null; });
}

async function refreshToken(): Promise<string> {
  const sa = serviceAccount();
  const now = Math.floor(Date.now() / 1000);
  const header = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = b64url(JSON.stringify({
    iss: sa.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  }));
  const pem = sa.private_key.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(`${header}.${claims}`));
  const res = await fetch("https://oauth2.googleapis.com/token", {
    signal: AbortSignal.timeout(10000),
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${header}.${claims}.${b64url(sig)}`,
    }),
  });
  if (!res.ok) throw new Error(`Google sign-in failed: ${res.status}`);
  const j = await res.json();
  cachedToken = { token: j.access_token, expires: Date.now() + j.expires_in * 1000 };
  return cachedToken.token;
}

/** Sends one data message. Removes the phone's address if Firebase says it's no longer valid. */
async function sendTo(token: string, data: Record<string, string>, collapseKey?: string, ttlSeconds = 86400, expiry: number | null = null) {
  if (expiry !== null && expiry <= Date.now()) return;
  const bearer = await accessToken();
  if (expiry !== null) {
    ttlSeconds = Math.min(ttlSeconds, Math.floor((expiry - Date.now()) / 1000));
    if (ttlSeconds <= 0) return;
  }
  const sa = serviceAccount();
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
    method: "POST",
    signal: AbortSignal.timeout(10000),
    headers: { authorization: `Bearer ${bearer}`, "content-type": "application/json" },
    body: JSON.stringify({
      message: {
        token,
        data,
        android: { priority: "HIGH", ttl: `${ttlSeconds}s`, ...(collapseKey ? { collapse_key: collapseKey } : {}) },
      },
    }),
  });
  if (res.ok) { console.log("sent to one phone"); return; }
  const text = await res.text();
  if (res.status === 404 || text.includes("UNREGISTERED") || (res.status === 400 && text.includes("registration token"))) {
    await db.from("push_devices").delete().eq("token", token);
    console.log("removed an invalid push address");
  } else {
    console.error(`push failed ${res.status}`);
  }
}

// ------------------------------------------------------------------ who gets it

type Prefs = Record<string, unknown> | null;
type Actor = { id: string; username: string; display_name: string; avatar_url: string | null } | null;

const prefColumn: Record<string, string> = {
  friend_request: "friend_requests", friend_accept: "friend_requests", mention: "mentions",
  comment: "comments", comment_reply: "comments", comment_reaction: "reactions", message_reaction: "reactions", story_reaction: "reactions", like: "reactions", repost: "reactions", follow: "follows", follow_request: "follows", follow_accept: "follows",
  message: "messages", group_message: "group_messages",
};

/** Do this person's notification settings allow this kind? */
function allowed(prefs: Prefs, kind: string): boolean {
  if (!prefs) return true;
  if (prefs.push_enabled === false) { console.log(`skipped ${kind}: push is off for this person`); return false; }
  if (prefs[prefColumn[kind] ?? "account"] === false) { console.log(`skipped ${kind}: turned off in settings`); return false; }
  return true;
}

/** Everything the database knows about it, in one request (migration 125). */
async function facts<T>(name: string, args: Row): Promise<T | null> {
  const { data, error } = await db.rpc(name, args);
  if (error) throw new Error(`${name}: ${error.code}`);
  return data as T | null;
}

const segments = new Intl.Segmenter(undefined, { granularity: "grapheme" });
// What somebody wrote, for "Rafi commented on your post" (database update 185). Null before that update, when there are
// no words, or when one of them is a word this person muted.
async function commentWords(n: Row): Promise<string | null> {
  const { data } = await db.rpc("push_comment_words", { p_user: n.user_id, p_actor: n.actor_id, p_post: n.post_id, p_at: n.created_at });
  return typeof data === "string" && data.trim() ? data.trim() : null;
}

function short(s: string, n = 140) {
  if (s.length <= n) return s;
  let end = 0;
  for (const { index, segment } of segments.segment(s)) {
    if (index + segment.length >= n) break;
    end = index + segment.length;
  }
  return s.slice(0, end) + "…";
}

// A reply to a note: "Replied to your note: 🤩" (the note itself is left out).
function noteReply(body: string): string | null {
  const g = /^Replied to your note: \u201c[\s\S]*?\u201d\n([\s\S]+)$/.exec(body) ?? /^Re your note "[\s\S]*?": ([\s\S]+)$/.exec(body);
  return g ? short("Replied to your note: " + g[1]) : null;
}

// ------------------------------------------------------------------ events

async function onMessage(m: Row) {
  if (m.deleted_at || !m.sender_id) return;
  // the line a call leaves: only a missed one is news
  if (m.call && (m.call as Row).result !== "missed") return;
  const expiry = typeof m.expires_at === "string" ? Date.parse(m.expires_at) : null;
  if (expiry !== null && (!Number.isFinite(expiry) || expiry <= Date.now())) return;
  // Who it should reach is decided by the database: not the writer, muted or ignored chats, blocked people,
  // chats not accepted yet, or accounts that are banned or using another profile.
  const found = await facts<{
    chat: { id: string; kind: string; name: string | null; avatar_url: string | null };
    sender: Actor;
    people: { id: string; mentioned: boolean; prefs: Prefs; phones: string[] }[];
  }>("push_message_facts", { p_message: m.id });
  if (!found?.sender) { console.log("skipped message: chat or sender not found"); return; }
  const { chat, sender } = found;
  const kind = chat.kind === "group" ? "group_message" : "message";
  const jobs: Array<() => Promise<void>> = [];
  for (const person of found.people) {
    if (!allowed(person.prefs, person.mentioned ? "mention" : kind)) continue;
    const to = person.id;
    const phones = person.phones;
    const data = {
      type: "message",
      message_id: String(m.id),
      chat_id: String(chat.id),
      chat_kind: chat.kind,
      chat_name: chat.name ?? "",
      chat_avatar: chat.avatar_url ?? "",
      sender_id: sender.id,
      sender_name: sender.display_name,
      sender_avatar: sender.avatar_url ?? "",
      recipient_id: to,
      // A message that is only a link to a Porch post is a shared post (the Send button).
      body: expiry !== null ? "Sent a disappearing message" : /^https?:\/\/\S+\/#\/p\/\d+$/.test(String(m.body ?? "").trim())
        ? "Sent a post"
        : noteReply(String(m.body ?? ""))
        ?? (short(String(m.body ?? "").replace(/\s*\[game:[0-9a-f-]{36}\]/g, "")) || (m.audio_url ? "Sent a voice message" : m.image_url ? (/\.gif$/i.test(m.image_url.split(/[?#]/, 1)[0]) ? "Sent a GIF" : "Sent a photo") : "")),
      event: m.kind === "system" ? "1" : "",
    };
    for (const phone of phones) jobs.push(() => sendTo(phone, data, undefined, 86400, expiry));
  }
  let next = 0;
  async function deliver() {
    while (next < jobs.length) {
      try { await jobs[next++](); }
      catch { console.error("phone delivery failed"); }
    }
  }
  await Promise.all(Array.from({ length: Math.min(4, jobs.length) }, deliver));
}

/** Rings the phones of the person who is called, and tells them when to stop. Short-lived: a late ring is worse than none. */
async function onCall(c: Row, before: Row | null) {
  if (before && before.state === c.state) return;
  const ringing = c.state === "ringing";
  const left = ringing ? 40 - Math.floor((Date.now() - Date.parse(String(c.created_at))) / 1000) : 60;
  if (left <= 0) return;
  const found = await facts<{ prefs: Prefs; phones: string[] | null; caller: Actor }>("push_call_facts", { p_call: c.id });
  if (!found?.phones?.length || !found.caller) return;
  if (found.prefs?.push_enabled === false || found.prefs?.calls === false) return;
  const data = {
    type: "call",
    call_id: String(c.id),
    chat_id: String(c.chat_id),
    state: String(c.state),
    device: String(c.device ?? ""),
    started: String(Date.parse(String(c.created_at))),
    sender_id: found.caller.id,
    sender_name: found.caller.display_name,
    sender_avatar: found.caller.avatar_url ?? "",
    recipient_id: String(c.callee),
  };
  await Promise.all(found.phones.map((t) => sendTo(t, data, undefined, left)));
}

const words: Record<string, string> = {
  like: "liked your post",
  comment: "commented on your post",
  comment_reply: "replied to your comment",
  message_reaction: "reacted to your message",
  comment_reaction: "reacted to your comment",
  story_reaction: "reacted to your story",
  repost: "shared your post",
  friend_request: "sent you a friend request",
  friend_accept: "accepted your friend request",
  mention: "mentioned you",
  follow: "started following you",
  follow_request: "asked to follow you",
  follow_accept: "accepted your follow request",
  relationship: "updated a relationship with you",
  group_approved: "approved your request to join a group",
  page_admin: "added you as a page admin",
  team_invite: "says you're on its team. Show its logo beside your name?",
};

const reactionGlyphs: Record<string, string> = { like: "❤️", love: "❤️", haha: "😆", wow: "😮", sad: "😢", angry: "😡" };

async function onNotification(n: Row) {
  // Mentions inside chats already arrive as message notifications.
  if (n.kind === "mention" && n.chat_id) { console.log("skipped chat mention (sent as a message)"); return; }
  const kind = String(n.kind);
  const person = await facts<{ prefs: Prefs; phones: string[]; actor: Actor }>("push_person_facts", {
    p_profile: n.user_id, p_actor: n.actor_id ?? null,
    p_chat: kind === "message_reaction" ? n.chat_id ?? null : null, // not from a chat they ignore
  });
  if (!person?.phones.length || !allowed(person.prefs, kind)) return;
  const { phones, actor } = person;
  let title = "Porch";
  let text = "";
  let broadcastLink = "";
  if (kind === "broadcast") {
    // A message from the Porch team to everyone: show its own title and text.
    const { data: b } = await db.from("broadcasts").select("title, body, link").eq("id", n.broadcast_id).maybeSingle();
    if (!b) return;
    title = short(String(b.title), 80);
    text = short(String(b.body), 200);
    // a gift to everybody (update 190) opens where it is claimed
    broadcastLink = b.link === "https://porch.bd/#/coins" ? "apps/coins" : "notifications";
  } else if (kind === "notice") {
    // A private message from the Porch team to this person (for example "We removed your post").
    const { data: b } = await db.from("notices").select("title, body").eq("id", n.notice_id).maybeSingle();
    if (!b) return;
    title = short(String(b.title), 80);
    text = short(String(b.body), 200);
    broadcastLink = "notifications";
  } else if (kind === "verified") text = "Your verification was approved. Your tick now shows beside your name.";
  else if (kind === "verify_declined") text = "Your verification request was declined. Open Settings to see why.";
  else { title = actor?.display_name ?? "Someone"; text = `${title} ${words[kind] ?? "sent you a notification"}`; }
  if (kind === "like" && n.post_id) {
    // say which reaction: "Sam reacted 😂 to your post" (❤️ stays "loved your post")
    const { data: l } = await db.from("likes").select("kind").eq("post_id", n.post_id).eq("user_id", n.actor_id).maybeSingle();
    const r = String(l?.kind ?? "");
    if (r === "like" || r === "love") text = `${title} loved your post`;
    else if (r) text = `${title} reacted ${reactionGlyphs[r] ?? r} to your post`;
  }
  if (typeof n.reaction === "string" && n.reaction && (kind === "comment_reaction" || kind === "message_reaction")) {
    const target = kind === "comment_reaction" ? "comment" : "message";
    text = `${title} reacted ${reactionGlyphs[n.reaction] ?? n.reaction} to your ${target}`;
  }
  if (kind === "story_reaction" && typeof n.reaction === "string") {
    text = n.reaction === "💖" ? `💖 ${title} super hearted your story`
      : n.reaction === "❤️" ? `${title} liked your story` : `${title} reacted ${n.reaction} to your story`;
  }
  const said = n.post_id && ["comment", "comment_reply", "mention"].includes(kind) ? await commentWords(n) : null;
  if (said) text += `: “${short(said, 120)}”`;
  else if (n.post_id && (kind === "comment" || kind === "mention")) {
    const { data: post } = await db.from("posts").select("body").eq("id", n.post_id).maybeSingle();
    if (post?.body) text += `: “${short(post.body, 80)}”`;
  }
  const link = n.chat_id ? `c/${n.chat_id}` : broadcastLink ? broadcastLink
    : n.post_id ? `p/${n.post_id}`
    : kind === "friend_request" ? "friends"
    : (kind === "friend_accept" || kind === "follow") && actor ? `u/${actor.username}`
    : "notifications";
  const data = {
    type: "notification",
    notification_id: String(n.id),
    kind,
    title,
    text,
    link,
    // the answer to a verification request comes from Porch, not from a person
    actor_avatar: kind === "notice" || kind === "verified" || kind === "verify_declined" ? "" : actor?.avatar_url ?? "",
    recipient_id: String(n.user_id),
  };
  await Promise.all(phones.map((t) => sendTo(t, data, kind === "like" ? `like-${n.post_id}` : undefined)));
}

// ------------------------------------------------------------------ entry

/** Pictures of stories that ended (migration 144): deleted from storage. When it fails the line stays, and the hourly job asks again. */
async function onFiles(r: Row) {
  const all = (Array.isArray(r.names) ? r.names : []).filter((n): n is string => typeof n === "string");
  // files of a chat somebody had with themselves (197) say their bucket in front
  for (const [bucket, before] of [["photos", ""], ["chat-media", "chat-media/"]]) {
    const names = all.filter((n) => n.startsWith(before)).map((n) => n.slice(before.length)).filter((n) => /^[0-9a-f-]{36}\/[\w./-]+$/.test(n));
    if (!names.length) continue;
    const { error } = await db.storage.from(bucket).remove(names);
    if (error) throw new Error("couldn't delete a picture");
  }
  await db.from("files_to_delete").delete().eq("id", r.id);
}

Deno.serve(async (req) => {
  const secret = Deno.env.get("PUSH_WEBHOOK_SECRET");
  if (!secret || req.headers.get("x-webhook-secret") !== secret) return new Response("forbidden", { status: 403 });
  if (req.method !== "POST") return new Response("use POST", { status: 405 });
  try {
    const payload = await req.json();
    if (payload.table === "calls" && payload.record) { await onCall(payload.record, payload.old_record ?? null); return new Response("ok"); }
    if (payload.type !== "INSERT" || !payload.record) return new Response("ignored");
    if (payload.table === "messages") await onMessage(payload.record);
    else if (payload.table === "notifications") await onNotification(payload.record);
    else if (payload.table === "files_to_delete") await onFiles(payload.record);
    return new Response("ok");
  } catch {
    console.error("push error");
    return new Response("error", { status: 500 });
  }
});
