import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { viewAs } from './viewAs.js';

// Private chat files. Each needs a link that works for ten minutes, and a new link meant downloading the
// same picture again: every nine minutes, and every time the page opened. So the file itself is kept in this
// browser, for the profile looking at it, for a week at most, and thrown away when you sign out.
const STORE = 'porch-chat-files';
const MOST = 200;
const WEEK = 7 * 86400000;
const open = new Map(); // "profile/ref" -> a promise of its address in this tab

export function forgetChatFiles() {
  for (const at of open.values()) at.then((url) => url && URL.revokeObjectURL(url), () => {});
  open.clear();
  globalThis.caches?.delete(STORE).catch(() => {});
}

async function sign(ref) {
  const { data, error } = await supabase.storage.from('chat-media').createSignedUrl(ref.slice(11), 600);
  if (error) throw error;
  return data.signedUrl;
}

async function load(key, ref) {
  const at = `https://porch.invalid/${key}`;
  const store = await globalThis.caches?.open(STORE).catch(() => null);
  const saved = await store?.match(at).catch(() => null);
  if (saved && Date.now() - Number(saved.headers.get('x-kept')) < WEEK) return URL.createObjectURL(await saved.blob());
  const answer = await fetch(await sign(ref));
  if (!answer.ok) throw new Error(`file ${answer.status}`);
  const blob = await answer.blob();
  try {
    await store?.put(at, new Response(blob, { headers: { 'content-type': blob.type, 'x-kept': String(Date.now()) } }));
    const all = await store?.keys();
    for (const old of (all || []).slice(0, Math.max(0, (all || []).length - MOST))) await store.delete(old);
  } catch { /* no room: it still shows */ }
  return URL.createObjectURL(blob);
}

function keptFile(viewer, ref) {
  const key = `${viewer}/${ref}`;
  if (!open.has(key)) {
    const file = load(key, ref);
    open.set(key, file);
    file.catch(() => { if (open.get(key) === file) open.delete(key); });
  }
  return open.get(key);
}

/**
 * The address of a file in a chat. `viewer`: the profile looking, to keep the file in this browser.
 * Without it (the owner's tools, messages that disappear) nothing is kept and the short link is renewed.
 */
export function useAttachment(ref, viewer = null) {
  const [link, setLink] = useState(null);
  const privateFile = ref?.startsWith('chat-media/');
  const keep = viewAs ? null : viewer;
  useEffect(() => {
    if (!privateFile) return;
    let stopped = false, timer;
    const show = (url) => { if (!stopped) setLink({ ref, url }); };
    async function linkOnly() {
      const url = await sign(ref).catch(() => null);
      if (stopped) return;
      if (url) show(url);
      timer = setTimeout(linkOnly, url ? 540000 : 30000);
    }
    if (keep) keptFile(keep, ref).then(show, () => { if (!stopped) linkOnly(); });
    else linkOnly();
    return () => { stopped = true; clearTimeout(timer); };
  }, [ref, privateFile, keep]);
  return privateFile ? (link?.ref === ref ? link.url : null) : ref;
}
