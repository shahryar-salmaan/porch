// A pretend Porch server with made-up people, for trying the finished app (run.sh). Nothing real is ever asked or changed.
// node server.mjs <port> <folder with srv.key and srv.pem> : everything the app asks is written to <folder>/requests.log
import { createHash } from 'node:crypto';
import { appendFileSync, existsSync, readFileSync } from 'node:fs';
import { createServer } from 'node:https';
import { crc32, deflateSync } from 'node:zlib';

const [port, dir] = process.argv.slice(2);
const id = (n) => `${String(n).repeat(8)}-${String(n).repeat(4)}-4${String(n).repeat(3)}-8${String(n).repeat(3)}-${String(n).repeat(12)}`;
const ago = (minutes) => new Date(Date.now() - minutes * 60_000).toISOString().replace('Z', '+00:00');
const SAID = ago(18); // one comment and its notification: saved in one step, so the very same time
const ACCOUNT = id('a');
const SECOND = id('b');   // another account, for "Add another account"
const CHAT = id('c');
const GROUP = id('d');
// a game found by Quick match, and one with a friend; the Coin match asked for in the first
const FOUND = id('f'); const WITH_FRIEND = id('7'); let coins = {};

// a plain picture, so nothing has to be kept as a file
const part = (type, data) => {
  const body = Buffer.concat([Buffer.from(type), data]);
  const n = (v) => { const b = Buffer.alloc(4); b.writeUInt32BE(v >>> 0); return b; };
  return Buffer.concat([n(data.length), body, n(crc32(body))]);
};
const head = Buffer.alloc(13); head.writeUInt32BE(300, 0); head.writeUInt32BE(200, 4); head[8] = 8; head[9] = 2;
const PICTURE = Buffer.concat([Buffer.from('89504e470d0a1a0a', 'hex'), part('IHDR', head),
  part('IDAT', deflateSync(Buffer.concat(Array.from({ length: 200 }, (_, y) => Buffer.concat([Buffer.from([0]), Buffer.alloc(900, 60 + (y >> 1))]))))), part('IEND', Buffer.alloc(0))]);

// two seconds of a test picture, made with ffmpeg
const VIDEO = readFileSync(new URL('./tiny.mp4', import.meta.url));
// a minute, for the post: a slow test phone must still find it playing when it presses again
const MINUTE = readFileSync(new URL('./minute.mp4', import.meta.url));

const photo = (host, n) => `https://${host}/storage/v1/object/public/photos/${n}.png`;
const people = (host) => [['salma', 'Salma Khatun'], ['nadia', 'Nadia Rahman', 'person'], ['tanvir', 'Tanvir Ahmed', 'creator'], ['arif', 'আরিফ হোসেন']]
  .map(([username, display_name, verified = null], i) => ({ id: id(i + 1), username, display_name, verified, avatar_url: i < 3 ? photo(host, `p${i}`) : null, cover_url: null, bio: 'Tea first, talk later.',
    created_at: ago(300_000), is_bot: false, is_page: false, discoverable: true, status: 'auto', activity: '' }));

function answer(name, { host, one, eq, signIn, account, body }) {
  const who = people(host);
  const [me, nadia, tanvir, arif] = who;
  const cheers = [nadia, tanvir, me].map((p, i) => ({ comment_id: 1, profile_id: p.id, emoji: ['love', 'haha', 'love'][i] }));
  const fresh = { ...nadia, avatar_url: null, created_at: ago(5) };   // the second account was made just now: the first minutes are shown
  const list = (rows) => (one ? rows[0] ?? null : rows);
  const post = (n, a, body, more = {}) => ({ id: n, body, audience: 'public', created_at: ago(n * 40), author_id: a.id, author_username: a.username, author_name: a.display_name, author_avatar: a.avatar_url,
    author_verified: a.verified, like_count: 0, comment_count: 0, repost_count: 0, ranked_at: ago(0), ...more });
  const posts = [
    post(1, nadia, 'Rain on the roof, cha on the stove. 😁 @tanvir #cha', { image_url: photo(host, 's1'), additional_image_urls: [photo(host, 's2'), photo(host, 's3')], like_count: 48, comment_count: 2, my_reaction: 'love', liked_by_me: true, top_reactions: ['love', '🩷'],
      peek: { id: 2, author_id: tanvir.id, username: 'tanvir', name: 'Tanvir Ahmed', text: 'Keep a cup for me' } }),
    post(5, nadia, 'The whole lane came out', { image_url: photo(host, 's7'), video: { name: `${nadia.id}/1.mp4`, seconds: 60, w: 160, h: 120, until: ago(-100_000) } }),
    post(2, tanvir, 'Which biscuit survives the longest in hot tea?', { poll: { options: ['Toast biscuit', 'Nankhatai'], counts: [4, 1], mine: 0, total: 5, multi: false, ends_at: ago(-900) }, ask: true }),
    post(3, arif, 'আজ বিকেলে ছাদে আড্ডা 🙂‍↕️', { image_url: photo(host, 's4'), feeling: 'happy', location: 'Dhaka', again: true, quote_of: 2 }),
    post(4, me, 'Old windows, again.', { again: true, gift_coins: 5 }),
  ];
  const message = (n, a, body, more = {}) => ({ id: n, chat_id: CHAT, sender_id: a.id, body, kind: 'text', created_at: ago(60 - n * 3), additional_image_urls: [], ...more });
  const messages = [
    message(1, nadia, 'Are you coming to the roof?'), message(2, me, '🙂‍↕️'), message(3, nadia, 'Good', { reply_to: 2 }),
    message(4, nadia, '', { image_url: `chat-media/${nadia.id}/${CHAT}/1.jpg` }), message(5, me, '', { audio_url: `chat-media/${me.id}/${CHAT}/2.m4a`, audio_ms: 4000, audio_wave: '0123456789abcdef'.repeat(3) }),
    message(6, nadia, 'https://porch-alpha.vercel.app/#/u/tanvir'), message(7, me, 'Bring the blue umbrella', { edited_at: ago(30), forwarded: true }),
  ];
  const chat = (n, more) => ({ id: n, unread: 0, last_message_at: ago(5), last_kind: 'text', request_state: 'open', member_count: 2, cleared_id: 0, last_read_id: 7, ...more });
  const chats = [
    chat(CHAT, { kind: 'direct', other_id: nadia.id, other_name: nadia.display_name, other_username: nadia.username, other_avatar: nadia.avatar_url, other_verified: nadia.verified, last_body: 'Bring the blue umbrella', last_sender: me.id, last_seen: true }),
    chat(GROUP, { kind: 'group', name: 'Roof people', last_body: 'Tanvir is late again ✔️', last_sender: tanvir.id, last_sender_name: tanvir.display_name, member_count: 4, unread: 2 }),
  ];
  switch (name) {
    case 'user': return signIn;
    case 'my_profile_bundle': {
      const profile = account === SECOND ? fresh : me;
      return { owned: [{ is_main: true, profile }], pages: [], active: profile.id };
    }
    case 'profile_owners': return [{ is_main: true, profile: account === SECOND ? fresh : me }];
    case 'account_settings': return list([{ active_profile: (account === SECOND ? nadia : me).id }]);
    case 'is_banned': return false;
    case 'my_limits': return [];
    case 'my_staff': case 'my_ban': case 'im_here': return null;
    case 'feed_posts_with_photos': case 'feed_posts': case 'tag_posts': case 'saved_posts': return body.p_post ? posts.filter((p) => p.id === body.p_post) : posts;
    case 'posts': return list(eq('id') ? posts.filter((p) => String(p.id) === eq('id')) : posts);
    case 'comments': return [1, 2].filter((n) => !eq('created_at') || (n === 2 && eq('created_at').includes(SAID))).map((n) => ({ id: n, post_id: 1, author_id: who[n].id, author: who[n], body: n === 1 ? 'The light in this one!' : 'Save me some cha 🙏', parent_id: n === 2 ? 1 : null, created_at: n === 2 ? SAID : ago(19), like_count: n, comment_reactions: n === 1 ? cheers : [] }));
    case 'comment_reactions': return cheers;
    case 'story_tray': return [nadia, tanvir].map((p, i) => ({ id: i + 1, profile_id: p.id, image_url: i ? null : photo(host, 's5'), text_body: i ? 'Exam done.' : null, bg: '#5b2161', audience: 'everyone', created_at: ago(60), expires_at: ago(-900), author: p }));
    case 'my_chats_since': return { rows: chats, marks: {}, gone: [] };
    case 'my_chats': case 'chat_inbox': return chats;
    case 'chats': return list([eq('id') === GROUP ? { id: GROUP, kind: 'group', name: 'Roof people' } : { id: CHAT, kind: 'direct', theme: 'ocean' }]);
    case 'chat_members': return list((eq('chat_id') === GROUP ? who : [me, nadia]).map((p) => ({ chat_id: eq('chat_id') || CHAT, profile_id: p.id, role: 'member', request_state: 'open', last_read_id: 7, last_delivered_id: 7, cleared_id: 0, profile: p })));
    case 'messages': return list([...messages].reverse());
    case 'message_reactions': return [{ message_id: 3, profile_id: me.id, emoji: '✔️' }, { message_id: 1, profile_id: nadia.id, emoji: 'love' }];
    case 'message_pins': return [{ message_id: 1, pinned_at: ago(10), message: messages[0] }];
    case 'profiles': return list(who.filter((p) => (!eq('id') || eq('id').includes(p.id)) && (!eq('username') || p.username === eq('username'))));
    case 'friendships': return [{ id: 1, requester: nadia.id, addressee: me.id, status: 'accepted', created_at: ago(9000) }];
    case 'people_to_start': return [tanvir, arif].map((p) => ({ ...p, is_private: false, reason: 'posts', reason_name: null, mutual_count: 0 }));
    case 'follow_counts': return { followers: 184, following: account === SECOND ? 0 : 92, friends: 37, requested: false };
    case 'can_see_private': case 'can_reach': return true;
    case 'profile_about': return [{ profile_id: eq('id') || nadia.id, current_city: 'Dhaka', hobbies: ['Tea'], links: [], languages: [], places: [] }];
    case 'notifications': return [['like', { post_id: 1, reaction: 'love' }], ['comment', { post_id: 1, created_at: SAID }], ['follow', {}], ['broadcast', { broadcast: { title: 'Porch has a new look', body: 'Same house.' } }]]
      .map(([kind, more], i) => ({ id: i + 1, kind, created_at: ago(i * 100 + 5), read: i > 1, actor: who[1 + (i % 3)], ...more }));
    case 'my_shop_light': return { balance: 120, welcome: true, wears: { frame: 'sunrise' }, items: [['sunrise', 'frame', 'Sunrise', 'ring', ['#FFB03A', '#FF4F7B']], ['aurora', 'frame', 'Aurora', 'ring-spin', ['#3DF5B0', '#4C7DFF']],
      ['hat', 'frame', 'Paper hat', 'art', ['#D62839'], [{ d: 'M20 30 L50 2 L80 30 Z', f: '#D62839', m: 'sway', p: 0.2, q: [50, 30] }]], ['petals', 'effect', 'Petals', 'petals', ['#FF8CC6', '#FFD1E8']]]
      .map(([i, kind, title, style, colors, art = null]) => ({ id: i, kind, name: title, price: 60, style, colors, art, art_key: art && i, pack: 'Porch', on_sale: true, owned: i === 'sunrise' })) };
    case 'profile_preview': return { can_see: true, about: { profile_id: me.id, current_city: 'Dhaka', hobbies: ['Tea'], links: [], languages: [], places: [] }, friends_list: false, follows_list: true, status: false, message: false, highlights: [] };
    case 'profile_preview_posts': return { pinned: null, posts: [post(4, me, 'Old windows, again.', { image_url: photo(host, 's6'), like_count: 3 })], reposts: [] };
    case 'my_video_room': return { allowed: true, post_days: 90, chat_days: 30, posts_left: 3, chats_left: 10, seconds: 60 };
    case 'browser_sync_get': return { on: true };
    case 'game_find': case 'coin_find': return FOUND;
    case 'coin_match_info': return { most: 1000000000, left: 5, balance: 120 };
    case 'coin_match': coins = { coins: body.p_amount || 0, coins_state: body.p_amount ? 'asked' : null, coins_by: me.id }; return null;
    case 'game_matches': return list([FOUND, WITH_FRIEND].filter((g) => !eq('id') || eq('id') === g).map((g) => ({ id: g, kind: g === FOUND ? 'tictactoe' : 'four', x_id: me.id, o_id: nadia.id, x: me, o: nadia,
      board: '.'.repeat(g === FOUND ? 9 : 42), turn: 'x', status: 'playing', moves: 0, updated_at: ago(0), hidden_by: [], history: '', quick: g === FOUND, ...(g === FOUND ? { said: { by: nadia.id, say: 'good_luck', at: ago(0) }, ...coins } : {}) })));
    case 'start_direct_chat': case 'direct_chat': return CHAT;
    case 'start_call': return CALL;
    case 'answer_call': return true;
    case 'my_ringing_call': return { id: RINGING, chat_id: CHAT, ago: 1, person: { id: nadia.id, display_name: nadia.display_name, avatar_url: nadia.avatar_url } };
    case 'my_coins': return { balance: 120, history: [], today: 5 };
    case 'my_quests': return { on: true, week_ends: ago(-3 * 1440), quests: [{ id: 1, goal: 'daily', every: 'day', title: "Today's coins", target: 1, coins: 5, done: 1, collected: false },
      { id: 2, goal: 'play', every: 'week', title: 'Finish a game with 3 different people', target: 3, coins: 20, done: 1, collected: false }] };
    case 'claim_quest': return 125;
    case 'my_streaks': return [{ chat_id: CHAT, days: 12, best: 14, today_done: true }];
    default: return one ? null : [];
  }
}

// The live connection, as far as a voice call needs it: joining a channel, a call that comes in, and the other side's signals.
// What the app says there is written to requests.log as "live <signal>".
const lines = new Set();
const CALL = id('e');
const RINGING = id('9');   // a call of its own: Porch never rings again for one that is over
function live(q, socket) {
  if (!existsSync(`${dir}/live.on`)) { socket.destroy(); return; }   // only while calls are tried
  const key = createHash('sha1').update(q.headers['sec-websocket-key'] + '258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64');
  socket.write(`HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${key}\r\n\r\n`);
  const line = { topics: new Map(), say(topic, event, payload, ref = null, join = null) {
    const lists = line.lists; const data = Buffer.from(JSON.stringify(lists ? [join, ref, topic, event, payload] : { topic, event, payload, ref, join_ref: join }));
    const head = data.length < 126 ? Buffer.from([0x81, data.length]) : data.length < 65536 ? Buffer.from([0x81, 126, data.length >> 8, data.length & 255]) : null;
    if (head) socket.write(Buffer.concat([head, data]));
  } };
  lines.add(line); socket.on('close', () => lines.delete(line)).on('error', () => {});
  const said = (s) => appendFileSync(`${dir}/requests.log`, `live ${s.t} ${String(s.sdp || '').includes('maxaveragebitrate=20000') ? 'thrifty' : ''}\n`);
  // The app packs what it tells the other side: seven numbers (kind 3, five lengths, 1 = JSON), the names, and then the message.
  const unpack = (d) => { if (d[0] === 3 && d[6] === 1) said(JSON.parse(d.subarray(7 + d[1] + d[2] + d[3] + d[4] + d[5]).toString())); };
  const hear = (text) => {
    let m = JSON.parse(text); line.lists = Array.isArray(m);
    if (line.lists) m = { join_ref: m[0], ref: m[1], topic: m[2], event: m[3], payload: m[4] };
    let response = {};
    if (m.event === 'phx_join') {
      const wants = (m.payload?.config?.postgres_changes || []).map((c, i) => ({ id: 1000 + i, ...c }));
      line.topics.set(m.topic, wants); response = { postgres_changes: wants };
      appendFileSync(`${dir}/requests.log`, `live joined ${m.topic}\n`);
    }
    if (m.event === 'broadcast') { said(m.payload?.payload || {}); return; }
    line.say(m.topic, 'phx_reply', { status: 'ok', response }, m.ref, m.join_ref);
    // the other side picks up a moment after we call
    if (m.event === 'phx_join' && m.topic.includes('call:') && existsSync(`${dir}/they-answer`)) setTimeout(() => line.say(m.topic, 'broadcast', { type: 'broadcast', event: 'sig', payload: { from: 'callee', t: 'ready' } }), 2500);
  };
  let got = Buffer.alloc(0); let whole = []; let packed = false;
  socket.on('data', (d) => {
    got = Buffer.concat([got, d]);
    for (;;) {
      if (got.length < 2) return;
      let n = got[1] & 127; let at = 2;
      if (n === 126) { if (got.length < 4) return; n = got.readUInt16BE(2); at = 4; } else if (n === 127) { if (got.length < 10) return; n = Number(got.readBigUInt64BE(2)); at = 10; }
      if (got.length < at + 4 + n) return;
      const mask = got.subarray(at, at + 4); const data = Buffer.from(got.subarray(at + 4, at + 4 + n)).map((b, i) => b ^ mask[i & 3]);
      const kind = got[0] & 15; const last = got[0] & 128; got = got.subarray(at + 4 + n);
      if (kind === 8) { socket.end(); return; }
      if (kind === 9) { socket.write(Buffer.concat([Buffer.from([0x8a, data.length]), data])); continue; }
      if (kind > 2) continue;
      if (kind) packed = kind === 2;
      whole.push(data); if (last) { const all = Buffer.concat(whole); whole = []; try { if (packed) unpack(all); else hear(all.toString()); } catch (e) { console.log('live', e.message); } }
    }
  });
}
/** Somebody calls: said to whoever follows their own calls. */
function ring() {
  let told = 0;
  for (const line of lines) for (const [topic, wants] of line.topics) for (const w of wants) if (w.table === 'calls' && w.event !== 'UPDATE') {
    told++;
    line.say(topic, 'postgres_changes', { ids: [w.id], data: { schema: 'public', table: 'calls', type: 'INSERT', commit_timestamp: ago(0), errors: null,
      columns: ['id', 'chat_id', 'caller', 'callee', 'state'].map((name) => ({ name, type: 'text' })), record: { id: RINGING, chat_id: CHAT, caller: id(2), callee: id(1), state: 'ringing' } } });
  }
  return told;
}

const person = (account) => ({ id: account, aud: 'authenticated', role: 'authenticated', email: 'test@example.com', app_metadata: {}, user_metadata: {}, identities: [], created_at: ago(9000), updated_at: ago(9000) });
const readBody = (text) => { try { return JSON.parse(text) || {}; } catch { return {}; } };
const b64 = (o) => Buffer.from(JSON.stringify(o)).toString('base64url');
const accountOf = (q) => { try { return JSON.parse(Buffer.from(q.headers.authorization.split('.')[1], 'base64url')).sub || ACCOUNT; } catch { return ACCOUNT; } };
// Signing in as at the real server: each refresh key works once.
let keys = 0; const good = new Map([['r', ACCOUNT]]);
const signInAs = (account) => {
  const exp = Math.floor(Date.now() / 1000) + 86400; const key = `r${++keys}`; good.set(key, account);
  return { access_token: `${b64({ alg: 'HS256', typ: 'JWT' })}.${b64({ sub: account, exp, role: 'authenticated', aal: 'aal1', session_id: account })}.${b64('signature')}`, refresh_token: key, expires_in: 86400, expires_at: exp, token_type: 'bearer', user: person(account) };
};
createServer({ key: readFileSync(`${dir}/srv.key`), cert: readFileSync(`${dir}/srv.pem`) }, (q, s) => {
  let sent = ''; let size = 0; q.on('data', (d) => { size += d.length; if (size < 1e6) sent += d; }).on('end', () => {
    const url = new URL(q.url, `https://${q.headers.host}`);
    const send = (status, type, body) => { appendFileSync(`${dir}/requests.log`, `${status} ${q.method} ${url.host}${url.pathname}\n`); s.writeHead(status, { 'content-type': type, 'content-range': '0-9/10' }); s.end(body); };
    if (url.pathname.endsWith('.png')) return send(200, 'image/png', PICTURE);
    if (url.pathname === '/test/ring') return send(200, 'text/plain', String(ring()));
    // the file helper (cloudflare/photos.js)
    if (url.host.startsWith('porch-photos.')) {
      if (url.pathname.endsWith('.mp4') && q.method === 'GET') return send(200, 'video/mp4', url.pathname.endsWith('/1.mp4') ? MINUTE : VIDEO);
      if (url.pathname.startsWith('/object/sign/')) return send(200, 'image/png', PICTURE);
      if (!q.headers.authorization) return send(401, 'application/json', '{"error":"sign_in"}');
      if (url.pathname === '/call') return send(200, 'application/json', JSON.stringify({ iceServers: [{ urls: ['turn:127.0.0.1:3478?transport=udp'], username: 'u', credential: 'p' }] }));
      if (url.pathname === '/sign') return send(200, 'application/json', JSON.stringify({ url: `https://${url.host}/object/sign/chat-media/${JSON.parse(sent).name}?until=1&sig=1` }));
      if (url.pathname.startsWith('/file/')) return send(200, 'application/json', JSON.stringify({ name: url.pathname.split('/').slice(3).join('/') }));
    }
    if (!/^\/(rest|auth)\//.test(url.pathname)) return send(404, 'application/json', '{}');
    if (url.pathname === '/auth/v1/token') {
      const ask = JSON.parse(sent || '{}'); const account = ask.email ? (ask.email === 'second@example.com' ? SECOND : ACCOUNT) : good.get(ask.refresh_token);
      good.delete(ask.refresh_token);
      return account ? send(200, 'application/json', JSON.stringify(signInAs(account))) : send(400, 'application/json', '{"code":400,"error_code":"refresh_token_already_used","msg":"Invalid Refresh Token: Already Used"}');
    }
    const account = accountOf(q); const signIn = person(account);
    const eq = (k) => (url.searchParams.get(k) || '').replace(/^eq\./, '');
    const one = (q.headers.accept || '').includes('object');
    return send(200, 'application/json', JSON.stringify(answer(url.pathname.split('/').pop(), { host: url.host, one, eq, signIn, account, body: readBody(sent) })));
  });
}).on('upgrade', live).listen(Number(port), '127.0.0.1', () => console.log('ready'));
