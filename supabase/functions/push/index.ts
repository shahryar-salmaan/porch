// Porch push notifications (Supabase Edge Function).
//
// Supabase calls this through two Database Webhooks (see ANDROID.md):
//   - INSERT on public.notifications  -> friend requests, comments, reactions, mentions, account news
//   - INSERT on public.messages       -> direct and group messages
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

async function accessToken(): Promise<string> {
  if (cachedToken && cachedToken.expires > Date.now() + 60_000) return cachedToken.token;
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
async function sendTo(token: string, data: Record<string, string>, collapseKey?: string, ttlSeconds = 86400) {
  const sa = serviceAccount();
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
    method: "POST",
    headers: { authorization: `Bearer ${await accessToken()}`, "content-type": "application/json" },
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
    console.error(`push failed ${res.status}: ${text.slice(0, 300)}`);
  }
}

// ------------------------------------------------------------------ who gets it

/** Phones of the account that owns this profile, if its push settings allow this kind. */
async function phonesFor(profileId: string, kind: string): Promise<string[]> {
  const { data: prefs, error: prefsError } = await db.from("notification_prefs").select("*").eq("profile_id", profileId).maybeSingle();
  if (prefsError) throw prefsError;
  if (prefs) {
    if (prefs.push_enabled === false) { console.log(`skipped ${kind}: push is off for this person`); return []; }
    const column: Record<string, string> = {
      friend_request: "friend_requests", friend_accept: "friend_requests", mention: "mentions",
      comment: "comments", comment_reply: "comments", comment_reaction: "reactions", message_reaction: "reactions", like: "reactions", repost: "reactions", follow: "follows", follow_request: "follows", follow_accept: "follows",
      message: "messages", group_message: "group_messages",
    };
    if (prefs[column[kind] ?? "account"] === false) { console.log(`skipped ${kind}: turned off in settings`); return []; }
  }
  const { data: owner, error: ownerError } = await db.from("profile_owners").select("owner_id").eq("profile_id", profileId).maybeSingle();
  if (ownerError) console.error("couldn't read profile owner:", ownerError.message);
  if (!owner) { console.log(`skipped ${kind}: no account for this profile (page or bot?)`); return []; }
  const { data: settings, error: settingsError } = await db.from("account_settings")
    .select("active_profile").eq("owner_id", owner.owner_id).maybeSingle();
  if (settingsError) throw settingsError;
  if (settings?.active_profile && settings.active_profile !== profileId) return [];
  const { data: bans } = await db.from("banned_accounts").select("until").eq("owner_id", owner.owner_id);
  if ((bans ?? []).some((b: Row) => !b.until || new Date(b.until as string) > new Date())) { console.log(`skipped ${kind}: account is banned`); return []; }
  const { data: devices, error: devicesError } = await db.from("push_devices").select("token").eq("owner_id", owner.owner_id);
  if (devicesError) console.error("couldn't read push_devices (was migration 003 run?):", devicesError.message);
  const phones = (devices ?? []).map((d: Row) => d.token as string);
  console.log(`${kind}: ${phones.length} phone(s) registered for this person`);
  return phones;
}

async function profile(id: string) {
  const { data, error } = await db.from("profiles").select("id, username, display_name, avatar_url, is_bot").eq("id", id).maybeSingle();
  if (error) console.error("couldn't read a profile (run migration 004?):", error.message);
  return data as { id: string; username: string; display_name: string; avatar_url: string | null; is_bot: boolean } | null;
}

const short = (s: string, n = 140) => (s.length > n ? s.slice(0, n - 1) + "…" : s);

// A reply to a note: "Replied to your note: 🤩" (the note itself is left out).
function noteReply(body: string): string | null {
  const g = /^Replied to your note: \u201c[\s\S]*?\u201d\n([\s\S]+)$/.exec(body) ?? /^Re your note "[\s\S]*?": ([\s\S]+)$/.exec(body);
  return g ? short("Replied to your note: " + g[1]) : null;
}

// ------------------------------------------------------------------ events

async function ignoredProfiles(chatId: string): Promise<Set<string> | null> {
  const { data, error } = await db.from("ignored_chats").select("profile_id").eq("chat_id", chatId);
  // A rolling release can still have the previous schema. For other errors, skip the push.
  if (error?.code === "42P01" || error?.code === "PGRST205") return new Set();
  if (error) { console.error("couldn't check ignored chats:", error.code); return null; }
  return new Set((data ?? []).map(row => row.profile_id as string));
}

async function onMessage(m: Row) {
  if (m.deleted_at || !m.sender_id) return;
  const expiry = typeof m.expires_at === "string" ? Date.parse(m.expires_at) : null;
  if (expiry !== null && (!Number.isFinite(expiry) || expiry <= Date.now())) return;
  const [{ data: chat, error: chatError }, sender, { data: members, error: membersError }, ignored] = await Promise.all([
    db.from("chats").select("id, kind, name, avatar_url").eq("id", m.chat_id).maybeSingle(),
    profile(m.sender_id as string),
    db.from("chat_members").select("profile_id, muted_until, request_state").eq("chat_id", m.chat_id),
    ignoredProfiles(String(m.chat_id)),
  ]);
  if (chatError || membersError) console.error("couldn't read the chat (run migration 004?):", (chatError ?? membersError)!.message);
  if (!chat || !sender) { console.log("skipped message: chat or sender not found"); return; }
  const kind = chat.kind === "group" ? "group_message" : "message";
  const mentioned = new Set<string>();
  if (chat.kind === "group" && String(m.body ?? "").includes("@")) {
    const { data } = await db.from("mentions").select("mentioned").eq("message_id",m.id);
    for (const row of data ?? []) mentioned.add(row.mentioned);
  }
  for (const member of members ?? []) {
    const to = member.profile_id as string;
    if (to === m.sender_id || member.request_state !== "open" || !ignored || ignored.has(to)) continue;
    // Muted chats stay quiet until the mute ends ("infinity" = until turned back on).
    const mutedUntil = member.muted_until as string | null;
    if (!mentioned.has(to) && mutedUntil && (mutedUntil === "infinity" || new Date(mutedUntil).getTime() > Date.now())) {
      console.log("skipped message: chat muted");
      continue;
    }
    // Blocked people never reach each other.
    const { data: blocked, error: blockError } = await db.from("blocks").select("blocker")
      .or(`and(blocker.eq.${to},blocked.eq.${m.sender_id}),and(blocker.eq.${m.sender_id},blocked.eq.${to})`).limit(1);
    if (blockError || blocked?.length) { console.log("skipped message: blocked"); continue; }
    const phones = await phonesFor(to, mentioned.has(to) ? "mention" : kind);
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
        ?? (short(String(m.body ?? "")) || (m.audio_url ? "Sent a voice message" : m.image_url ? (/\.gif$/i.test(m.image_url.split(/[?#]/, 1)[0]) ? "Sent a GIF" : "Sent a photo") : "")),
      event: m.kind === "system" ? "1" : "",
    };
    const ttl = expiry === null ? 86400 : Math.min(86400, Math.floor((expiry - Date.now()) / 1000));
    if (ttl > 0) await Promise.all(phones.map((t) => sendTo(t, data, undefined, ttl)));
  }
}

const words: Record<string, string> = {
  like: "liked your post",
  comment: "commented on your post",
  comment_reply: "replied to your comment",
  message_reaction: "reacted to your message",
  comment_reaction: "reacted to your comment",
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
};

const reactionGlyphs: Record<string, string> = { like: "❤️", love: "❤️", haha: "😆", wow: "😮", sad: "😢", angry: "😡" };

async function onNotification(n: Row) {
  // Mentions inside chats already arrive as message notifications.
  if (n.kind === "mention" && n.chat_id) { console.log("skipped chat mention (sent as a message)"); return; }
  const kind = String(n.kind);
  if (kind === "message_reaction" && n.chat_id) {
    const ignored = await ignoredProfiles(String(n.chat_id));
    if (!ignored || ignored.has(String(n.user_id))) return;
  }
  const phones = await phonesFor(n.user_id as string, kind);
  if (!phones.length) return;
  const actor = await profile(n.actor_id as string);
  let title = "Porch";
  let text = "";
  let broadcastLink = "";
  if (kind === "broadcast") {
    // A message from the Porch team to everyone: show its own title and text.
    const { data: b } = await db.from("broadcasts").select("title, body").eq("id", n.broadcast_id).maybeSingle();
    if (!b) return;
    title = short(String(b.title), 80);
    text = short(String(b.body), 200);
    broadcastLink = "notifications";
  } else if (kind === "notice") {
    // A private message from the Porch team to this person (for example "We removed your post").
    const { data: b } = await db.from("notices").select("title, body").eq("id", n.notice_id).maybeSingle();
    if (!b) return;
    title = short(String(b.title), 80);
    text = short(String(b.body), 200);
    broadcastLink = "notifications";
  } else if (kind === "verified") text = "Your profile is now verified.";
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
  if (n.post_id && (kind === "comment" || kind === "mention")) {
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
    actor_avatar: kind === "notice" ? "" : actor?.avatar_url ?? "",
    recipient_id: String(n.user_id),
  };
  await Promise.all(phones.map((t) => sendTo(t, data, kind === "like" ? `like-${n.post_id}` : undefined)));
}

// ------------------------------------------------------------------ entry

async function onAudioInvite(record: Row) {
  if (record.state !== "invited" || typeof record.profile_id !== "string" || typeof record.call_id !== "string") return;
  const to = record.profile_id;
  const callId = record.call_id;
  const { data: invite, error } = await db.from("audio_call_members")
    .select("expires_at, state, invited_by, from_chat").match({ call_id: callId, profile_id: to }).maybeSingle();
  if (error || invite?.state !== "invited") return;
  const ttl = Math.floor((Date.parse(invite.expires_at) - Date.now()) / 1000);
  if (!Number.isFinite(ttl) || ttl <= 0) return;
  const { data: room } = await db.from("audio_calls").select("chat_id, ended_at").eq("id", callId).maybeSingle();
  if (!room || room.ended_at) return;
  const [ignored, { data: member, error: memberError }, { data: blocks, error: blockError }, { data: chat }] = await Promise.all([
    ignoredProfiles(room.chat_id),
    db.from("chat_members").select("muted_until").match({ chat_id: room.chat_id, profile_id: to }).maybeSingle(),
    db.from("blocks").select("blocker")
      .or(`and(blocker.eq.${to},blocked.eq.${invite.invited_by}),and(blocker.eq.${invite.invited_by},blocked.eq.${to})`).limit(1),
    db.from("chats").select("kind").eq("id", room.chat_id).maybeSingle(),
  ]);
  if (!ignored || ignored.has(to) || memberError || blockError || blocks?.length
    || member?.muted_until === "infinity" || Date.parse(member?.muted_until ?? "") > Date.now()) return;
  const phones = await phonesFor(to, invite.from_chat && chat?.kind === "group" ? "group_message" : "message");
  await Promise.all(phones.map(token => sendTo(token, {
    type: "audio_call", call_id: callId, recipient_id: to, expires_at: invite.expires_at,
  }, undefined, ttl)));
}

Deno.serve(async (req) => {
  const secret = Deno.env.get("PUSH_WEBHOOK_SECRET");
  if (!secret || req.headers.get("x-webhook-secret") !== secret) return new Response("forbidden", { status: 403 });
  if (req.method !== "POST") return new Response("use POST", { status: 405 });
  try {
    const payload = await req.json();
    if (payload.type !== "INSERT" || !payload.record) return new Response("ignored");
    if (payload.table === "messages") await onMessage(payload.record);
    else if (payload.table === "notifications") await onNotification(payload.record);
    else if (payload.table === "audio_call_members") await onAudioInvite(payload.record);
    return new Response("ok");
  } catch (e) {
    console.error("push error", e instanceof Error ? e.message : e);
    return new Response("error", { status: 500 });
  }
});
