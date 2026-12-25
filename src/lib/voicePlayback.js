import { useSyncExternalStore } from 'react';
import { supabase } from '../supabase.js';

// Plays voice messages, one at a time. It belongs to the page and not to the message on screen,
// so it goes on while you scroll. The speed is kept for every clip until the page closes.

const SPEEDS = [1, 1.5, 2];
const IDLE = { ref: null, loading: false, playing: false, at: 0, length: 0 };
let now = { ...IDLE };
let speed = 1;
let audio = null;
let turn = 0;            // so a slow download can't start a clip after another was chosen
let frame = 0;
let onError = null;
const listeners = new Set();
const set = (change) => { now = { ...now, ...change }; listeners.forEach((f) => f()); };
const subscribe = (f) => { listeners.add(f); return () => listeners.delete(f); };

/** What the player is doing with this clip; clips that aren't playing are never redrawn. */
export const useVoice = (ref) => useSyncExternalStore(subscribe, () => (now.ref === ref ? now : IDLE));
export const useVoiceSpeed = () => useSyncExternalStore(subscribe, () => speed);

// ---------- the sound: downloaded once, kept while the page is open ----------
const MOST = 30;
const files = new Map(); // ref -> { blob, url }
export function keepVoice(ref, blob) {
  if (files.has(ref)) return;
  files.set(ref, { blob, url: URL.createObjectURL(blob) });
  for (const [key, f] of files) {
    if (files.size <= MOST) break;
    if (key !== now.ref) { URL.revokeObjectURL(f.url); files.delete(key); }
  }
}
export async function voiceBlob(ref) {
  if (!files.has(ref)) {
    const { data, error } = await supabase.storage.from('chat-media').download(ref.slice('chat-media/'.length));
    if (error) throw error;
    keepVoice(ref, data);
    return data;
  }
  return files.get(ref).blob;
}
async function source(ref) {
  if (!ref.startsWith('chat-media/')) return ref;
  await voiceBlob(ref);
  return files.get(ref).url;
}

// ---------- which ones you listened to: known only to this browser, told to nobody ----------
let heard = null;
function readHeard() {
  if (heard) return heard;
  try { heard = JSON.parse(localStorage.getItem('porch.voiceHeard')); } catch { /* starts new below */ }
  if (!heard?.since) {
    heard = { since: Date.now(), ids: [] }; // messages from before this was there don't all get a dot
    saveHeard();
  }
  return heard;
}
function saveHeard() { try { localStorage.setItem('porch.voiceHeard', JSON.stringify(heard)); } catch { /* private window */ } }
export const isNewVoice = (m) => {
  const h = readHeard();
  return m.id > 0 && !h.ids.includes(m.id) && Date.parse(m.created_at) > h.since;
};
function markHeard(id) {
  const h = readHeard();
  if (!(id > 0) || h.ids.includes(id)) return;
  heard = { since: h.since, ids: [...h.ids, id].slice(-400) };
  saveHeard();
}

// ---------- playing ----------
let nextOf = null;
/** The open chat says which clip comes after this one. */
export const setNextVoice = (f) => { nextOf = f; };

function follow() {
  cancelAnimationFrame(frame);
  if (!audio || audio.paused) return;
  set({ at: audio.currentTime * 1000 });
  frame = requestAnimationFrame(follow);
}

export function stopVoice() {
  turn += 1;
  cancelAnimationFrame(frame);
  if (audio) { const a = audio; audio = null; a.pause(); a.removeAttribute('src'); }
  if (now.ref) set(IDLE);
}

async function play(ref, { id = 0, from = 0, ms = 0 }) {
  stopVoice();
  const mine = turn;
  set({ ...IDLE, ref, loading: true, length: ms, at: from * ms });
  // made now and not after the download: phones only let a tap start sound
  const a = new Audio();
  audio = a;
  a.onloadedmetadata = () => { if (audio === a && Number.isFinite(a.duration)) set({ length: a.duration * 1000 }); };
  a.onplay = () => { if (audio === a) { set({ playing: true }); follow(); } };
  a.onpause = () => { if (audio === a) set({ playing: false }); };
  a.onended = () => {
    if (audio !== a) return;
    const after = nextOf?.(now.ref);
    stopVoice();
    if (after) play(after.audio_url, { id: after.id, ms: after.audio_ms || 0 });
  };
  try {
    a.src = await source(ref);
    if (mine !== turn) return;
    if (from) a.currentTime = (from * ms) / 1000;
    a.playbackRate = speed;
    await a.play();
    if (mine !== turn) return;
    set({ loading: false });
    markHeard(id);
  } catch (e) {
    if (mine !== turn) return;
    stopVoice();
    onError?.(e);
  }
}

export function toggleVoice(ref, { id, ms, onFail } = {}) {
  onError = onFail;
  if (now.ref !== ref) return play(ref, { id, ms });
  if (now.loading) return stopVoice();
  if (audio?.paused) { audio.playbackRate = speed; audio.play().catch(() => {}); } else audio?.pause();
}

/** part: 0 is the start, 1 the end. A clip that wasn't playing starts there. */
export function seekVoice(ref, part, { id, ms, onFail } = {}) {
  onError = onFail;
  if (now.ref !== ref) return play(ref, { id, ms, from: part });
  if (!audio || now.loading || !now.length) return;
  audio.currentTime = (part * now.length) / 1000;
  set({ at: part * now.length });
}

export function nextVoiceSpeed() {
  speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.length];
  if (audio) audio.playbackRate = speed;
  listeners.forEach((f) => f());
}

/** Your voice message was sent while you listened to it: it goes on under its new address. */
export function renameVoice(from, to) { if (now.ref === from) set({ ref: to }); }

/** Signing out: nothing stays for the next person. */
function forgetVoices() {
  stopVoice();
  files.forEach((f) => URL.revokeObjectURL(f.url));
  files.clear();
  heard = null;
  try { localStorage.removeItem('porch.voiceHeard'); } catch { /* private window */ }
}
supabase.auth?.onAuthStateChange?.((event) => { if (event === 'SIGNED_OUT') forgetVoices(); });
