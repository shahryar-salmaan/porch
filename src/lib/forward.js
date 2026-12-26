import { isVoice } from './voiceWave.js';
import { isSticker } from './stickerPacks.js';

/** The photos of a message, first one first. */
export const photosOf = (m) => [m?.image_url, ...(m?.additional_image_urls || [])].filter(Boolean);

/**
 * Words, shared posts, voice messages, photos and stickers can be forwarded (photos and voices are copied into the other
 * chat). Disappearing messages must not travel on. The app has the same rule: `Message.canBeForwarded`.
 */
export const canForward = (m) => Boolean(m && !m.poll && !m.coins && !m.call && !m.video && !m.deleted_at && !m.expires_at && m.kind !== 'system' && !m.sending && !m.failed
  && (isVoice(m) || (!m.audio_url && (m.body || m.image_url)))
  && photosOf(m).every((ref) => ref.startsWith('chat-media/') || isSticker(ref)));

/** Up to `max` photos: what was picked before, then the new ones, and whether some didn't fit. */
export function addPhotos(have, more, max = 10) {
  const photos = [...more].filter((f) => f?.type?.startsWith('image/'));
  return { files: [...have, ...photos].slice(0, max), tooMany: have.length + photos.length > max };
}
