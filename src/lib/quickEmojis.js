// Emojis above the comment box, for a photo that is hard to find words for (only one photo in three got a comment, Dec 2026).
// A tap puts one in the box; they go as soon as words are written. The same list and rules as QuickEmojis.kt.
export const QUICK_EMOJIS = ['❤️', '🔥', '😂', '😍', '👏', '😮', '😢', '🙌'];
export const showQuick = (text) => !/[\p{L}\p{Nd}]/u.test(text);
// Where the cursor is, or in place of what is selected: [the new text, where the cursor goes].
export function addQuick(text, from, to, emoji, most = 500) {
  const out = text.slice(0, from) + emoji + text.slice(to);
  return out.length > most ? [text, to] : [out, from + emoji.length];
}
