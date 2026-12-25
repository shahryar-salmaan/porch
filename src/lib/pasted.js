// Pictures pasted into a text box. A GIF copied from a web page arrives as a still picture with the page's own
// <img> beside it: then the moving one is fetched from there, and the still one is used when that isn't possible.
const MOST = 5 * 1024 * 1024;   // the same limit as a GIF you choose yourself

/** The address of the GIF in copied web page code, when that is one picture and nothing else. */
export function gifAddress(html) {
  const pictures = [...String(html || '').matchAll(/<img\b[^>]*>/gi)];
  if (pictures.length !== 1) return null;
  const src = /\ssrc\s*=\s*(?:"([^"]*)"|'([^']*)')/i.exec(pictures[0][0]);
  const address = (src?.[1] ?? src?.[2] ?? '').replace(/&amp;/gi, '&').trim();
  return /^https:\/\/[^/?#]+\/[^?#]*\.gif([?#]|$)/i.test(address) ? address : null;
}

async function moving(address, still, get) {
  try {
    const r = await get(address, { credentials: 'omit', referrerPolicy: 'no-referrer', signal: AbortSignal.timeout?.(6000) });
    const blob = r.ok ? await r.blob() : null;
    if (blob && blob.size <= MOST && (await blob.slice(0, 4).text()) === 'GIF8') return new File([blob], 'pasted.gif', { type: 'image/gif' });
  } catch { /* that site doesn't allow it, or it is slow */ }
  return still;
}

/** A promise of the pasted pictures, or null when there are none (the words are then pasted as usual). */
export function pastedPictures(e, get = fetch) {
  const found = [...(e.clipboardData?.items || [])].filter((i) => i.kind === 'file' && i.type.startsWith('image/')).map((i) => i.getAsFile()).filter(Boolean);
  if (!found.length) return null;
  const address = found.length === 1 && found[0].type !== 'image/gif' ? gifAddress(e.clipboardData.getData('text/html')) : null;
  return address ? moving(address, found[0], get).then((f) => [f]) : Promise.resolve(found);
}
