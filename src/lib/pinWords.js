import { POLL_MARK } from './chatPolls.js';
import { sharedProfileName } from './porchLinks.js';
import { sharedGroup } from './groupCard.js';
import { parseNoteReply } from './notes.js';

// The words shown for a pinned message, in the line under the top bar and in the list. The app says the same (`Pins.kt`).
export function pinWords(m, t) {
  const body = (m.body || '').trim();
  if (m.poll) return `${t('poll')}: ${body.replace(POLL_MARK.trim(), '').trim()}`;
  if (/^https?:\/\/\S+\/#\/p\/\d+$/.test(body)) return t('sharedAPost');
  if (sharedProfileName(body)) return `@${sharedProfileName(body)}`;
  if (sharedGroup(body)) return t('gc_link');
  if (body) return (parseNoteReply(body)?.reply || body.replace(/\s*\[game:[0-9a-f-]{36}\]\s*$/, '')).replace(/\s*\n\s*/g, ' ');
  if (m.audio_url) return t('voiceMessage');
  if ((m.image_url || '').includes('/stickers/')) return t('sticker');
  if (/\.gif$/i.test(m.image_url || '')) return t('gif');
  const n = 1 + (m.additional_image_urls?.length || 0);
  return n > 1 ? t('photosN', { n }) : t('photo');
}

/** The pin shown after tapping `now`: the one before it in the chat, then round to the newest. */
export function nextPin(pins, now) {
  if (!pins.length) return null;
  return pins[(Math.max(0, pins.findIndex((m) => m.id === now)) + 1) % pins.length].id;
}
