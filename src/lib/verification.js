import { supabase } from '../supabase.js';
import { shrinkImage } from './util.js';

// ID pictures (migration 127): a private place. Only the person who sent them and, with a code, the owner
// of Porch can open them, and they are deleted before a request is decided.
const ids = () => supabase.storage.from('verification-ids');

export async function deleteIds(paths) {
  if (!paths?.length) return;
  const { error } = await ids().remove(paths);
  if (error) throw error;
}

export async function deleteMyIds(profileId) {
  const { data } = await ids().list(profileId, { limit: 100 });
  await deleteIds((data || []).map((f) => `${profileId}/${f.name}`));
}

/** Sends the pictures, then the request. If anything fails, the pictures are taken back. */
export async function requestIdBadge(profileId, files) {
  await deleteMyIds(profileId);   // left from a try that didn't finish
  const sent = [];
  try {
    for (const file of files) {
      const path = `${profileId}/${crypto.randomUUID()}.jpg`;
      const { error } = await ids().upload(path, await shrinkImage(file, 2000, 0.85), { contentType: 'image/jpeg', cacheControl: '0' });
      if (error) throw error;
      sent.push(path);
    }
    const { error } = await supabase.rpc('request_verification', { p_kind: 'identity', p_note: '', p_link: '', p_files: sent });
    if (error) throw error;
  } catch (error) {
    await deleteIds(sent).catch(() => {});
    throw error;
  }
}

/** Your own waiting request. Its pictures go first. */
export async function cancelRequest(profileId) {
  await deleteMyIds(profileId);
  const { error } = await supabase.rpc('cancel_verification');
  if (error) throw error;
}

/** The owner opens the pictures of one request (needs a fresh code; it is logged). Kept in memory only. */
export async function openIds(requestId) {
  const { data: paths, error } = await supabase.rpc('open_verification_id', { p_request: requestId });
  if (error) throw error;
  const pictures = await Promise.all(paths.map(async (path) => {
    const { data, error: e } = await ids().download(path);
    if (e) throw e;
    return { path, url: URL.createObjectURL(data) };
  }));
  return pictures;
}

/** Pictures that belong to no waiting request. The owner's app deletes them. */
export async function deleteLeftoverIds() {
  const { data } = await supabase.rpc('verification_id_leftovers');
  await deleteIds(data);
}

/** The badges you ask for with a link. The app has the same list (`LINK_BADGES` in Verification.kt). */
/** The ticks a page needs to have a team; the same in the database (`may_have_team`) and in the app (CompanyLogo.kt). */
export const hasTeam = (p) => !!p?.is_page && ['business', 'media', 'organization', 'government', 'official'].includes(p.verified);
export const LINK_KINDS = ['person', 'creator', 'figure', 'business', 'media', 'organization', 'government'];
