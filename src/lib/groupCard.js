import { porchPlace } from './porchLinks.js';

// A link to a group or a group chat, shown as a card (GroupCard.jsx). The Android app says the same (GroupCard.kt).

const groupIn = (url) => { const m = /^#\/([gj])\/([a-z0-9-]{3,40})\/?$/i.exec(porchPlace(url) || ''); return m ? { type: m[1].toLowerCase(), id: m[2].toLowerCase() } : null; };

/** The first link to a group in a post's words, else null. */
export function firstGroupLink(text) {
  for (const m of (text || '').matchAll(/https?:\/\/[^\s<>"]+/gi)) { const g = groupIn(m[0].replace(/[.,;:!?)\]'"]+$/, '')); if (g) return g; }
  return null;
}

/** The group when the whole text is only its link, else null. */
export const sharedGroup = (body) => (/^https?:\/\/[^\s<>"]+$/i.test((body || '').trim()) ? groupIn(body.trim()) : null);

/** A post's words beside the card: the group's link on the last line goes, its card says it better. */
export function wordsBesideCard(text) {
  const end = (text || '').trimEnd(); const last = end.slice(end.lastIndexOf('\n') + 1); const only = sharedGroup(last); const first = firstGroupLink(text);
  return only && first && only.id === first.id && only.type === first.type ? end.slice(0, end.length - last.length).trimEnd() : text || '';
}

/** The button when the card is only one line, under a photo. */
export const shortGroupWord = (g, t) => t(!g || g.page || g.chat ? 'gc_open' : g.approval ? 'askToJoin' : 'gc_join');

/** [what stands under the name, what stands on the button or null]. `here`: the chat the card stands in. */
export function groupCardWords(g, t, here) {
  const people = t(g.members === 1 ? 'gc_one' : 'gc_many', { n: g.members });
  if (g.page) return [`${t('gc_group')} · ${people}`, t('gc_view')];
  if (g.chat && g.chat === here) return [`${t('gc_here')} · ${people}`, null];
  return [`${t('join_chat')} · ${people}`, t(g.chat ? 'join_open' : g.approval ? 'askToJoin' : 'join_go')];
}
