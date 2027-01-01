// The one call this tab can be in (database update 140). callTalk.js makes the two sides find each other.
import { supabase } from '../supabase.js';
import { files } from './files.js';
import { showError, toast } from './feedback.jsx';
import { translate } from './i18n.jsx';
import { makeTalk } from './callTalk.js';
import { tone } from './callTones.js';
import { viewAs } from './viewAs.js';
import { stopVoice } from './voicePlayback.js';

const RING_MS = 45000;
const device = Math.random().toString(36).slice(2) + Date.now().toString(36);
export const callsWork = () => typeof RTCPeerConnection !== 'undefined' && Boolean(navigator.mediaDevices?.getUserMedia) && !viewAs;

// {id, chat, person, mine, rings (their phone says it rings), phase: 'calling'|'ringing'|'connecting'|'talking'|'over', since, muted, theyMuted, weak, why}
let now = null;
let line = null;        // {channel, stream, talk, audio, ring}
const listeners = new Set();
export const callNow = () => now;
export const onCall = (l) => { listeners.add(l); return () => listeners.delete(l); };
const change = (fields) => { now = fields && { ...now, ...fields }; listeners.forEach((l) => l()); };
const is = (id) => now?.id === id && now.phase !== 'over';
const tell = (m) => line?.channel?.send({ type: 'broadcast', event: 'sig', payload: { from: now.mine ? 'caller' : 'callee', ...m } });

async function microphone() {
  try {
    return await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true, channelCount: 1 } });
  } catch { throw new Error(translate('callNoMic')); }
}

/** Joins the call's channel: signals, and "answered" or "ended" from the database. */
function listen(id) {
  const channel = supabase.channel(`call:${id}`, { config: { broadcast: { self: false } } });
  channel.on('broadcast', { event: 'sig' }, ({ payload: m }) => {
    if (!is(id) || !m || m.from === (now.mine ? 'caller' : 'callee')) return;
    if (m.t === 'bye') { const rang = now.phase === 'ringing'; finish(null, false); if (rang) supabase.rpc('end_call', { p_call: id }).then(() => {}); return; }
    if (m.t === 'ringing') { if (now.mine && now.phase === 'calling' && !now.rings) { change({ rings: true }); tone('rings'); } return; }
    if (m.t === 'ready' && now.mine && now.phase === 'calling') pickedUp(id);
    line.talk?.hear(m) ?? line.early?.push(m);
  });
  channel.on('postgres_changes', { event: 'UPDATE', schema: 'public', table: 'calls', filter: `id=eq.${id}` }, ({ new: c }) => changed(c));
  channel.subscribe();
  return channel;
}

/** A call changed in the database: also heard by the other places where you are signed in. */
export function changed(c) {
  if (!c || !is(c.id)) return;
  if (c.state === 'ended') finish(null, false);
  else if (c.state === 'active') {
    if (now.mine) pickedUp(c.id);
    else if (now.phase === 'ringing' && c.device !== device) finish('elsewhere', false);
  }
}

async function connect(id) {
  const { iceServers } = await files.callWay(id).catch(() => { throw new Error('call_way'); });
  if (!is(id)) return;
  const peer = new RTCPeerConnection({ iceServers, iceTransportPolicy: window.__porchTestCalls ? 'all' : 'relay', bundlePolicy: 'max-bundle' });
  const audio = new Audio(); audio.autoplay = true;
  line.audio = audio;
  line.stream.getAudioTracks().forEach((track) => peer.addTrack(track, line.stream));
  peer.addEventListener('track', (e) => { audio.srcObject = e.streams[0] || new MediaStream([e.track]); audio.play().catch(() => {}); });
  line.talk = makeTalk({ peer, caller: now.mine, send: tell,
    onState: (s) => {
      if (!is(id)) return;
      if (s === 'over') finish('lost');
      else if (s === 'talking') { change({ phase: 'talking', since: now.since || Date.now(), weak: false }); tell({ t: 'mute', on: Boolean(now.muted) }); }
      else if (s === 'weak') change({ weak: true });
    },
    onMuted: (theyMuted) => is(id) && change({ theyMuted }) });
  const early = line.early || []; line.early = null;
  line.talk.begin();
  early.forEach((m) => line.talk.hear(m));
}

function pickedUp(id) {
  if (!is(id) || now.phase !== 'calling') return;
  tone(null); clearTimeout(line.ring);
  change({ phase: 'connecting' });
  line.early = [];
  connect(id).catch((e) => { if (is(id)) { showError(e); finish('failed'); } });
}

/** Calls the other person of this chat. */
export async function startCall(chat, person) {
  if (!callsWork()) return toast(translate('callCant'), 'error');
  if (now && now.phase !== 'over') return undefined;
  now = null;
  change({ id: null, chat, person, mine: true, phase: 'calling' });
  line = {};
  stopVoice();
  try {
    const stream = await microphone();
    if (!now || now.phase === 'over' || now.chat !== chat) { stream.getTracks().forEach((x) => x.stop()); return undefined; }
    line.stream = stream;
    tone('wait');
    const { data: id, error } = await supabase.rpc('start_call', { p_chat: chat });
    if (error) throw error;
    if (!now || now.phase === 'over') { supabase.rpc('end_call', { p_call: id }).then(() => {}); return undefined; }
    // they were calling us at the same moment: that is the call we take
    const { data: c } = await supabase.from('calls').select('caller').eq('id', id).maybeSingle();
    if (c?.caller === person.id) { tone(null); change({ id, mine: false, phase: 'ringing' }); line.channel = listen(id); await answer(); return undefined; }
    change({ id });
    line.channel = listen(id);
    line.ring = setTimeout(() => is(id) && now.phase === 'calling' && finish('missed'), RING_MS);
  } catch (e) { showError(e); finish('failed'); }
  return undefined;
}

/** Somebody calls you. [person]: {id, display_name, avatar_url}. */
export function ringing({ id, chat, person }) {
  if (viewAs || now?.id === id) return;
  if (now && now.phase !== 'over') return void supabase.rpc('end_call', { p_call: id, p_why: 'busy' }).then(() => {});
  now = null;
  change({ id, chat, person, mine: false, phase: 'ringing' });
  line = { channel: listen(id), ring: setTimeout(() => is(id) && now.phase === 'ringing' && finish('missed', false), RING_MS) };
  tone('ring');
  // so the caller hears that it rings here; again and again, they may join the channel later
  const say = () => tell({ t: 'ringing' });
  line.says = setInterval(say, 3000); setTimeout(() => is(id) && now.phase === 'ringing' && say(), 600);
}

export async function answer() {
  const id = now?.id;
  if (!is(id) || now.phase !== 'ringing') return;
  if (!callsWork()) { toast(translate('callCant'), 'error'); return; }
  tone(null); clearTimeout(line.ring); clearInterval(line.says);
  change({ phase: 'connecting' });
  stopVoice();
  try {
    line.stream ||= await microphone();
    if (!is(id)) return;
    const { data: ok, error } = await supabase.rpc('answer_call', { p_call: id, p_device: device });
    if (error) throw error;
    if (!ok) { finish('elsewhere', false); return; }
    line.early = [];
    await connect(id);
  } catch (e) { if (is(id)) { showError(e); finish('failed'); } }
}

/** Ends it. [why]: for the words on screen; [say] false: the other side or the database ended it. */
// Gives back a promise when the server still has to hear about it.
export function finish(why = null, say = true) {
  if (!now || now.phase === 'over') return undefined;
  let told = null;
  const { id, phase, mine } = now; const l = line; line = null;
  tone(phase === 'ringing' ? null : 'end'); clearTimeout(l?.ring); clearInterval(l?.says);
  if (id && say) {
    l?.channel?.send({ type: 'broadcast', event: 'sig', payload: { from: mine ? 'caller' : 'callee', t: 'bye' } });
    told = supabase.rpc('end_call', { p_call: id, p_why: phase === 'ringing' ? 'declined' : why === 'failed' ? 'failed' : 'cancelled' }).then(() => {});
  } else if (id && phase !== 'ringing' && why !== 'elsewhere') told = supabase.rpc('end_call', { p_call: id }).then(() => {});   // twice is fine: their phone may be gone
  l?.talk?.stop();
  l?.stream?.getTracks().forEach((x) => x.stop());
  if (l?.audio) l.audio.srcObject = null;
  if (l?.channel) setTimeout(() => supabase.removeChannel(l.channel), 500);   // the "bye" first
  change({ phase: 'over', why: why || (mine && phase === 'calling' && !say ? 'missed' : null), lasted: now.since ? (Date.now() - now.since) / 1000 : null });
  const ended = now;
  setTimeout(() => { if (now === ended) change(null); }, phase === 'ringing' ? 0 : 1800);
  return told;
}

export function setMuted(muted) {
  if (!now || !line) return;
  line.stream?.getAudioTracks().forEach((x) => { x.enabled = !muted; });
  change({ muted });
  if (now.phase === 'talking') tell({ t: 'mute', on: muted });
}

if (typeof window !== 'undefined') window.addEventListener('pagehide', () => { if (now && now.phase !== 'over' && now.phase !== 'ringing') finish(); });
