// The shape of a voice message: how loud each part is, as small numbers from 0 to f (update 130).
// The Android app makes and reads it the same way (VoiceWave.kt); both have the same tests.

export const WAVE_PARTS = 48;

/** levels: how loud it was, 0 to 1, measured many times a second. Null when nothing was measured. */
export function waveOf(levels) {
  if (!levels.length) return null;
  const parts = Array.from({ length: WAVE_PARTS }, (_, i) => {
    const from = Math.floor((i * levels.length) / WAVE_PARTS);
    const to = Math.max(from + 1, Math.floor(((i + 1) * levels.length) / WAVE_PARTS));
    const some = levels.slice(from, to);
    return some.reduce((a, b) => a + b, 0) / some.length;
  });
  const loudest = Math.max(0.04, ...parts); // so a silent clip stays flat instead of showing its noise
  return parts.map((p) => Math.round(Math.min(1, Math.max(0, p / loudest)) ** 0.6 * 15).toString(16)).join('');
}

// Voice messages from before the update have no shape: a calm, even one.
const PLAIN = '4685796847586974';

/** The heights of `count` bars, 0 to 1. */
export function waveBars(wave, count) {
  const known = wave?.length >= 8 ? wave : null;
  return Array.from({ length: count }, (_, i) => {
    if (!known) return parseInt(PLAIN[i % PLAIN.length], 16) / 15;
    const a = Math.floor((i * known.length) / count);
    const b = Math.max(a + 1, Math.floor(((i + 1) * known.length) / count));
    return Math.max(...[...known.slice(a, b)].map((c) => parseInt(c, 16) || 0)) / 15;
  });
}

/** How tall a bar is while recording: soft talking should still move it. */
export const liveHeight = (level) => Math.min(1, Math.max(0, level * 2.2)) ** 0.55;

export const voiceTime = (ms) => {
  const s = Math.max(0, Math.floor((ms || 0) / 1000));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
};

/** A voice message kept in its chat's private place (not the oldest ones, and not one still on its way). */
export const isVoice = (m) => Boolean(!m.body && m.audio_url?.startsWith('chat-media/'));

/** The voice message right after `ref`, when the same person sent it and you haven't heard it. */
export function voiceAfter(messages, ref, me, isNew) {
  const i = messages.findIndex((m) => m.audio_url === ref);
  const next = i < 0 ? null : messages[i + 1];
  return next?.audio_url && !next.deleted_at && next.sender_id === messages[i].sender_id && next.sender_id !== me && isNew(next) ? next : null;
}
