// Saving and opening files at Porch's helper at Cloudflare (cloudflare/photos.js), which asks the database what this
// person may do. If the helper can't be reached, or isn't updated yet, Supabase does it as before.
// The Android app does the same in FileHost.kt.
const REFUSED = { no: 'file_not_allowed', type: 'file_bad_type', big: 'file_too_big', limit: 'file_day_limit', full: 'file_no_room', exists: 'file exists already', gone: 'file_gone',
  video_limit: 'file_video_limit', video_room: 'file_video_room', video_off: 'file_video_off' };
const isRefusal = (e) => Object.values(REFUSED).includes(e?.message);

export function makeFileHost({ host, apikey, token, storage, looking = () => false, forget = () => {}, send = (...a) => fetch(...a), now = Date.now }) {
  let restUntil = 0;

  /** Asks the helper. Throws the refusal, or 'helper' when it couldn't answer. */
  async function ask(path, body, type, wait) {
    if (!host || now() < restUntil) throw new Error('helper');
    const access = await token();
    if (!access) throw new Error('helper');
    let answer, said = {};
    try {
      answer = await send(`${host}/${path}`, {
        method: 'POST', body, headers: { authorization: `Bearer ${access}`, apikey, 'content-type': type },
        ...(wait && { signal: AbortSignal.timeout(wait) }),
      });
      said = await answer.json().catch(() => ({}));
    } catch { restUntil = now() + 60000; throw new Error('helper'); }
    if (answer.ok) return said;
    if (REFUSED[said.error]) throw new Error(REFUSED[said.error]);
    if (said.error !== 'sign_in') restUntil = now() + 60000;
    throw new Error('helper');
  }
  const json = (path, body, wait) => ask(path, JSON.stringify(body), 'application/json', wait);
  const isExists = (e) => /exist|duplicate/i.test(e?.message || '') || String(e?.statusCode) === '409';

  /** Saves a file. A name that is taken throws 'file exists already'. */
  async function upload(bucket, name, blob, type) {
    let tried = false;
    if (!looking()) {
      try { await ask(`file/${bucket}/${name}`, blob, type); return; } catch (e) { if (isRefusal(e)) throw e; tried = true; }
    }
    const { error } = await storage(bucket).upload(name, blob, { contentType: type, upsert: false });
    if (!error) return;
    if (!isExists(error)) throw error;
    // the helper may have saved it although its answer never came
    if (!tried) throw new Error(REFUSED.exists);
  }

  /** A link to a chat's file that works for ten minutes. */
  async function link(name) {
    try { return (await json('sign', { name }, 10000)).url; } catch (e) { if (isRefusal(e)) throw e; }
    const { data, error } = await storage('chat-media').createSignedUrl(name, 600);
    if (error) throw error;
    return data.signedUrl;
  }

  async function download(name) {
    const answer = await send(await link(name)).catch(() => null);
    if (answer?.ok) return answer.blob();
    const { data, error } = await storage('chat-media').download(name);
    if (error) throw error;
    return data;
  }

  /** A chat's file into another chat, without downloading it. */
  async function copy(from, to) {
    if (!looking()) try { await json('copy', { from, to }); return; } catch (e) { if (isRefusal(e)) throw e; }
    const { error } = await storage('chat-media').copy(from, to);
    if (!error) return;
    const file = await download(from);
    await upload('chat-media', to, file, file.type || 'image/jpeg');
  }

  /** A call's way through Cloudflare (update 140). Only the helper can give it. */
  async function callWay(call) {
    restUntil = 0;   // someone is waiting: try, even if it was slow a moment ago
    return json('call', { call }, 12000);
  }

  /** Tells the helper that these videos ended, so their files go at once and not only in the hourly round. */
  async function videosEnded(names) {
    for (let i = 0; i < names.length; i += 1000) await json('clean', { names: names.slice(i, i + 1000) }).catch(() => {});
  }

  /** Deletes your public pictures, at both places. */
  async function remove(bucket, names) {
    if (!names.length) return;
    for (let i = 0; i < names.length; i += 500) {
      const some = names.slice(i, i + 500);
      if (!looking()) try { await json('remove', { bucket, names: some }); continue; } catch { /* Supabase, below */ }
      const { error } = await storage(bucket).remove(some);
      if (error) throw error;
      forget(some.map((n) => `${bucket}/${n}`));
    }
  }

  return { upload, link, download, copy, remove, videosEnded, callWay };
}
