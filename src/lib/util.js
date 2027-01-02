import { withChanges } from './changedChats.js';
import { limitStopped } from './limits.js';
import { files, publicUrl } from './files.js';
import { supabase } from '../supabase.js';
import { translate } from './i18n.jsx';

// Shrinks a photo before upload so free storage lasts much longer.
// square: crop the middle to a square first (profile and group pictures are shown round).
export async function shrinkImage(file, maxSize = 1280, quality = 0.82, square = false) {
  const url = URL.createObjectURL(file);
  try {
    const img = await new Promise((resolve, reject) => {
      const i = new Image();
      i.onload = () => resolve(i);
      i.onerror = () => reject(new Error(translate('err_bad_photo')));
      i.src = url;
    });
    const side = Math.min(img.width, img.height);
    const sw = square ? side : img.width;
    const sh = square ? side : img.height;
    const sx = (img.width - sw) / 2;
    // tall photos: keep a little more of the top, where faces usually are
    const sy = square ? Math.max(0, (img.height - sh) * 0.3) : 0;
    const scale = Math.min(1, maxSize / Math.max(sw, sh));
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(sw * scale);
    canvas.height = Math.round(sh * scale);
    canvas.getContext('2d').drawImage(img, sx, sy, sw, sh, 0, 0, canvas.width, canvas.height);
    return await new Promise((resolve, reject) =>
      canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('Could not process photo.'))), 'image/jpeg', quality),
    );
  } finally {
    URL.revokeObjectURL(url);
  }
}

// Uploads a photo into the person's own folder and returns its public address.
// Photos go in a folder named after the profile (never the account), so a
// photo's address can't link an alternative profile to the main one.
export async function uploadPhoto(profileId, file, maxSize, { square = false, chatId } = {}) {
  // Animated GIFs are uploaded as they are so they keep moving (up to 5 MB).
  const animated = file.type === 'image/gif';
  if (animated && file.size > 5 * 1024 * 1024) throw new Error(translate('gifTooBig'));
  const blob = animated ? file : await shrinkImage(file, maxSize, 0.82, square);
  const ext = animated ? 'gif' : 'jpg';
  const bucket = chatId ? "chat-media" : "photos";
  const path = `${profileId}/${chatId ? chatId + "/" : ""}${Date.now()}-${Math.random().toString(36).slice(2, 8)}.${ext}`;
  await files.upload(bucket, path, blob, animated ? 'image/gif' : 'image/jpeg');
  if (chatId) return 'chat-media/' + path;
  return publicUrl('photos', path);
}

/** Removes your own uploaded photos (public ones) for good. Stickers are shared, so they stay. */
export async function deletePhotos(profileId, urls) {
  const paths = urls.filter(Boolean).filter((url) => !url.includes('/stickers/')).map((url) => url.split('/photos/')[1]).filter(Boolean)
    .map((p) => decodeURIComponent(p.split('?')[0])).filter((p) => p.startsWith(`${profileId}/`));
  if (!paths.length) return;
  await files.remove('photos', paths).catch(() => {});
}

// Fetches badges for a list of people: { [id]: ['founder', ...] }
export async function fetchBadges(ids) {
  const unique = [...new Set(ids)].filter(Boolean);
  if (unique.length === 0) return {};
  const { data } = await supabase.from('profile_badges').select('id, badges').in('id', unique);
  const map = {};
  for (const row of data || []) map[row.id] = row.badges || [];
  return map;
}

// Every badge that exists (name, meaning, icon), loaded once per visit.
// Staff can add new ones; see BadgeManager in StaffTools.jsx.
let badgeCatalog = null;
export function loadBadgeCatalog(fresh = false) {
  if (!badgeCatalog || fresh) {
    badgeCatalog = supabase.from('badges').select('key, name, description, icon, automatic').order('created_at')
      .then(({ data, error }) => {
        if (error) { badgeCatalog = null; return {}; } // before database update 006
        return Object.fromEntries((data || []).map((b) => [b.key, b]));
      });
  }
  return badgeCatalog;
}

// Friend ids (accepted only) and pending requests for the signed-in person.
export async function fetchFriendships(myId) {
  const { data, error } = await supabase
    .from('friendships')
    .select('requester, addressee, status')
    .or(`requester.eq.${myId},addressee.eq.${myId}`);
  if (error) return { error };
  const friends = new Set();
  const incoming = [];
  const outgoing = new Set();
  for (const f of data || []) {
    const other = f.requester === myId ? f.addressee : f.requester;
    if (f.status === 'accepted') friends.add(other);
    else if (f.addressee === myId) incoming.push(f.requester);
    else outgoing.add(other);
  }
  return { friends, incoming, outgoing };
}

// Turns any error into words a person can understand. Database and server
// details are never shown; they are logged to the developer console instead.
const errorRules = [
  [/mini_app_full/, 'err_mini_full'],
  [/undo_done/, 'err_undo_done'],
  [/undo_changed/, 'err_undo_changed'],
  [/undo_old/, 'err_undo_old'],
  [/undo_over/, 'err_undo_over'],
  [/undo_gone/, 'err_undo_gone'],
  [/undo_no/, 'err_undo_no'],
  [/problem_enough/, 'err_problem_enough'],
  [/bad_problem/, 'err_bad_problem'],
  [/too_long_for_you/, 'err_too_long'],
  [/link_stopped/, 'err_link_stopped'],
  [/invite_gone/, 'err_invite_gone'],
  [/bots_by_admins/, 'err_bots_by_admins'],
  [/call_cant/, 'err_call_cant'],
  [/call_off/, 'err_call_off'],
  [/^call_way$/, 'err_call_way'],
  [/^account_same$/, 'err_account_same'],
  [/^account_expired$/, 'err_account_expired'],
  [/^account_not_kept$/, 'err_account_not_kept'],
  [/read_only_view|read-only transaction/i, 'err_read_only'],
  [/view_as_ended/i, 'err_view_ended'],
  [/view_as_private/i, 'err_view_private'],
  [/too many new Porch accounts from this network|one new Porch account is allowed per network address every 24 hours/i, 'err_signup_ip_limit'],
  [/^57014$|^53300$|^PGRST00[0-3]$|statement timeout|connection pool|upstream|gateway time-?out/i, 'err_busy'],
  [/Failed to fetch|NetworkError|Load failed|network/i, 'err_network'],
  [/Invalid login credentials/i, 'err_login'],
  [/Email not confirmed/i, 'err_email_unconfirmed'],
  [/User already registered|already been registered/i, 'err_already_registered'],
  [/Password should be|weak.?password/i, 'err_weak_password'],
  [/song_bad/, 'err_song'],
  [/music_off/, 'err_musicOff'],
  [/file_video_(limit|room|off)|video_bad/, 'err_video'],
  [/file_too_big/, 'err_file_big'],
  [/file_day_limit/, 'err_file_limit'],
  [/file_no_room/, 'err_file_room'],
  [/file_gone/, 'err_file_gone'],
  [/file_not_allowed|file_bad_type/, 'err_file_refused'],
  [/too_many_pinned_messages/i, 'err_too_many_pins'],
  [/quest_collected/i, 'err_quest_collected'],
  [/quest_not_yet/i, 'err_quest_not_yet'],
  [/quest_over/i, 'err_quest_over'],
  [/quest_many/i, 'err_quest_many'],
  [/gift_off/i, 'err_gift_off'],
  [/broadcast_too_soon/i, 'adm_bcTooSoon'],
  [/not_enough_coins/i, 'err_not_enough_coins'],
  [/coins_own_post/i, 'err_coins_own_post'],
  [/poll_ended/i, 'err_poll_ended'],
  [/poll_gone/i, 'err_poll_gone'],
  [/poll_no_edit/i, 'err_poll_no_edit'],
  [/poll_groups_only/i, 'err_poll_groups_only'],
  [/poll_bad/i, 'err_poll_bad'],
  [/welcome_taken/i, 'err_welcome_taken'],
  [/shop_gone/i, 'err_shop_gone'],
  [/shop_price_changed/i, 'err_shop_price_changed'],
  [/shop_friends_only/i, 'err_shop_friends_only'],
  [/shop_has_it/i, 'err_shop_has_it'],
  [/shop_not_yours/i, 'err_shop_not_yours'],
  [/coins_cant_send/i, 'err_coins_cant_send'],
  [/coins_note_closed/i, 'err_coins_note_closed'],
  [/coins_friends_only/i, 'err_coins_friends_only'],
  [/bad_amount/i, 'err_bad_amount'],
  [/rate limit|too many requests|over_email_send_rate_limit|rate_limited/i, 'err_rate_limited'],
  [/username_length/i, 'err_username_length'],
  [/username_reserved/i, 'err_name_reserved'],
  [/username_too_soon/i, 'err_username_soon'],
  [/name_too_soon/i, 'err_name_soon'],
  [/bad_word/i, 'err_bad_word'],
  [/username_taken|err_taken|duplicate key value.*username/i, 'err_taken'],
  [/bad_username/i, 'err_bad_username'],
  [/Database error saving new user/i, 'err_signup'],
  [/appeal_words/i, 'err_appeal_words'],
  [/appeal_sent/i, 'err_appeal_sent'],
  [/appeal_over/i, 'err_appeal_over'],
  [/appeal_own/i, 'appeal_notYou'],
  [/appeal_done/i, 'err_appeal_done'],
  [/reason_needed/i, 'err_reason_needed'],
  [/account_banned|banned/i, 'err_banned'],
  [/use_id_badge/i, 'err_use_id_badge'],
  [/link_required/i, 'err_link_required'],
  [/id_needed/i, 'err_id_needed'],
  [/owner_only/i, 'err_owner_only'],
  [/badge_id_waiting/i, 'err_badge_waiting'],
  [/badge_people_only/i, 'err_badge_people'],
  [/badge_needs_role/i, 'err_badge_role'],
  [/badge_on_another/i, 'err_badge_other'],
  [/team_needs_tick/i, 'err_team_tick'],
  [/team_gone/i, 'err_team_gone'],
  [/id_not_opened|id_not_deleted/i, 'err_id_open_first'],
  [/already_verified/i, 'err_already_verified'],
  [/verification.*pending|\bpending\b/i, 'err_verify_pending'],
  [/too_soon/i, 'err_too_soon'],
  [/note_required/i, 'err_note_required'],
  [/bad_link/i, 'err_bad_link'],
  [/not_group_admin/i, 'err_not_group_admin'],
  [/protected_creator/i, 'err_protected_creator'],
  [/needs_creator/i, 'err_needs_creator'],
  [/hand_over_first/i, 'err_hand_over_first'],
  [/last_group_admin/i, 'err_last_group_admin'],
  [/self_role|cannot change your own/i, 'err_self_role'],
  [/not_allowed|row-level security|permission denied|42501/i, 'err_not_allowed'],
  [/JWT expired|invalid JWT|refresh_token/i, 'err_session'],
];

/** The name in use of whoever has, or had, this username (159), or null. */
export async function nameNow(username) {
  const { data } = await supabase.rpc('people_by_username', { p_names: [username] });
  return data?.[0]?.username || null;
}

export function friendlyError(err) {
  if (!err) return '';
  const msg = String(err?.message || err?.error_description || err);
  if (msg === 'call_off' && err?.hint === 'dnd') return translate('err_call_dnd');
  const limit = limitStopped(msg);
  if (limit) return limit;
  if (err?.code === '23505') return translate('err_duplicate');
  if (err?.code === '23514' || err?.code === '22001') return translate('err_invalid');
  for (const [re, key] of errorRules) if (re.test(msg) || re.test(String(err?.code || ''))) return translate(key);
  // Our own app errors (not from the database) are already plain words.
  if (err instanceof Error && !err.code && !/[_{}]|\bsql\b|relation|column|function|violat/i.test(msg) && msg.length < 160) return msg;
  return translate('err_generic');
}

// The chat list and the unread number need the same answer after each change: ask once.
let sharedChats = null;
let hadChats = null; // { owner, chats, marks }: only what changed since is sent (database update 133)
export function forgetChats() { sharedChats = null; hadChats = null; } // signed out
async function askChats(owner) {
  const had = hadChats?.owner === owner ? hadChats : { chats: [], marks: {} };
  const { data, error } = await supabase.rpc('my_chats_since', { p_have: had.marks });
  if (error?.code === 'PGRST202') return supabase.rpc('my_chats');
  if (error) return { data: null, error };
  hadChats = { owner, ...withChanges(had, data || {}) };
  return { data: hadChats.chats, error: null };
}
export function loadMyChats(key) {
  if (sharedChats?.key === key && Date.now() - sharedChats.at < 3000) return sharedChats.answer;
  const answer = askChats(key.split(':')[0]);
  sharedChats = { key, at: Date.now(), answer };
  answer.then(({ error }) => { if (error && sharedChats?.answer === answer) sharedChats = null; });
  return answer;
}
