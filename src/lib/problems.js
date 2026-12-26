import { supabase } from '../supabase.js';
import { shrinkImage } from './util.js';

// "Report a problem" (database update 151). Screenshots are in a private place: only the sender and staff who answer reports open them.
const shots = () => supabase.storage.from('problem-photos');
export const MOST_SHOTS = 4;

export async function sendProblem(profileId, kind, words, files, device) {
  const sent = [];
  try {
    for (const file of files) {
      const path = `${profileId}/${crypto.randomUUID()}.jpg`;
      const { error } = await shots().upload(path, await shrinkImage(file, 2000, 0.85), { contentType: 'image/jpeg', cacheControl: '0' });
      if (error) throw error;
      sent.push(path);
    }
    const { error } = await supabase.rpc('send_problem', { p_kind: kind, p_body: words.trim(), p_device: device, p_files: sent });
    if (error) throw error;
  } catch (error) {
    if (sent.length) await shots().remove(sent).catch(() => {});
    throw error;
  }
}
export async function problemPictures(paths) {
  return Promise.all(paths.map(async (path) => {
    const { data, error } = await shots().download(path);
    if (error) throw error;
    return URL.createObjectURL(data);
  }));
}
export async function deleteProblem(p) {
  if (p.files?.length) { const { error } = await shots().remove(p.files); if (error) throw error; }
  const { error } = await supabase.rpc('delete_problem', { p_id: p.id });
  if (error) throw error;
}
/** Before an account is deleted. */
export async function deleteMyProblemPictures(profileId) {
  const { data } = await shots().list(profileId, { limit: 1000 });
  if (data?.length) await shots().remove(data.map((f) => `${profileId}/${f.name}`));
}
