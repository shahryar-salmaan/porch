// The drawings on top of a shop bubble belong to the first message in a row, those below to the last. What comes before or
// after and wears no bubble doesn't count: typing dots, a photo, a sticker, a card. The Android app does the same (BubbleEnds.kt).

/** Words and voice messages wear a bubble; photos, cards and big emoji have a look of their own.
 *  `looks` says it of the words: card(words), alone(words) = only emoji or only a link. */
export function wearsBubble(m, looks, replied = Boolean(m?.reply_to)) {
  if (!m || m.kind === 'system' || m.deleted_at || m.poll || m.call || m.coins || m.image_url) return false;
  if (looks.card(m.body)) return false;
  return replied || !looks.alone(m.body, Boolean(m.audio_url));
}
