// Splits post, comment and bio text into plain text, @mentions, #hashtags and
// web addresses, so each can be shown as the right kind of link.
// The database decides which hashtags a post has (migration 055); the rules match.

const MENTION = '@[a-z0-9][a-z0-9._-]{1,18}[a-z0-9]';
const LINK = 'https?://[^\\s<>"]+';
const TAG = '#[\\p{L}\\p{M}\\p{N}_]{1,50}';
const TOKENS = new RegExp(`(?<![\\w@.])(${MENTION})|(${LINK})|(?<![\\p{L}\\p{N}_&/#])(${TAG})`, 'giu');

// Ending punctuation stays outside a link: "see https://x.com." links x.com.
const trimUrl = (u) => u.replace(/[.,;:!?)\]'"’”]+$/u, '');

export function tokenize(text) {
  const out = [];
  if (!text) return out;
  let last = 0;
  for (const m of text.matchAll(TOKENS)) {
    let [whole, mention, url, tag] = m;
    let end = m.index + whole.length;
    if (url) {
      const clean = trimUrl(url);
      end = m.index + clean.length;
      url = clean;
    }
    if (tag && /^#\p{N}+$/u.test(tag)) continue; // "#1" is not a tag
    if (m.index > last) out.push({ type: 'text', value: text.slice(last, m.index) });
    if (mention) out.push({ type: 'mention', value: mention, username: mention.slice(1).toLowerCase() });
    else if (url) out.push({ type: 'url', value: url });
    else out.push({ type: 'tag', value: tag, tag: tag.slice(1).toLowerCase() });
    last = end;
  }
  if (last < text.length) out.push({ type: 'text', value: text.slice(last) });
  return out;
}

// A Porch link opens inside the website instead of a new tab.
export function sameSiteHash(url, origin = typeof window !== 'undefined' ? window.location.origin : '') {
  try {
    const u = new URL(url);
    return origin && u.origin === origin && u.hash.startsWith('#/') ? u.hash : null;
  } catch {
    return null;
  }
}
