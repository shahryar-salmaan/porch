// A reply to a story keeps showing it, until it is over: its picture is deleted after a day (database update 144),
// and what stayed was a large empty box. Then one small line is enough. The Android app does the same (storyOver).
const DAY = 86400_000;

/** null while the story still shows; else its words, or '' when it had none. [sent]: when the reply was sent. */
export function storyOver(ref, sent, now = Date.now()) {
  if (!ref || ref.image_url || !(now - new Date(sent).getTime() >= DAY)) return null;
  const words = (ref.text || '').trim();
  return words === 'Story' ? '' : words;   // "Story" is what the server writes when there were no words
}
