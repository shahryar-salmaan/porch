import { APP } from '../config.js';
import { supabase } from '../supabase.js';
import { makeFileHost } from './fileHost.js';
import { forgetPhotos } from './photoHost.js';
import { viewAs } from './viewAs.js';

/** Where Porch's photos and voice messages are saved. ID pictures don't use this (verification.js). */
export const files = makeFileHost({
  host: APP.photosUrl.replace(/\/+$/, ''),
  apikey: import.meta.env.VITE_SUPABASE_ANON_KEY,
  token: async () => (await supabase.auth.getSession()).data.session?.access_token,
  storage: (bucket) => supabase.storage.from(bucket),
  forget: forgetPhotos,
  looking: () => Boolean(viewAs), // the owner's read-only view: only opening
});

export const publicUrl = (bucket, name) => supabase.storage.from(bucket).getPublicUrl(name).data.publicUrl;

/** The names of a profile's own photos, for deleting the account. */
export async function myPhotoNames(profileId) {
  const { data, error } = await supabase.rpc('my_files', { p_profile: profileId });
  if (!error) return data || [];
  const { data: list } = await supabase.storage.from('photos').list(profileId, { limit: 1000 });
  return (list || []).map((f) => `${profileId}/${f.name}`);
}
