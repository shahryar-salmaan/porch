import { supabase } from '../supabase.js';
import { APP } from '../config.js';
import { viewAs } from './viewAs.js';

// Database update 151, only for totals the owner sees: gender if you say it, the app you use, and roughly where you
// are (country and city, guessed from the internet connection by the file helper; the address itself isn't kept).
const WEEK = 7 * 86400000;
const kept = (key) => { try { return localStorage.getItem(`porch.facts.${key}`); } catch { return null; } };
const keep = (key, value) => { try { localStorage.setItem(`porch.facts.${key}`, value); } catch { /* blocked */ } };
const account = async () => (await supabase.auth.getSession()).data.session?.user.id;

/** "Windows", "iPhone"... from what the browser says about itself. */
export function systemOf(agent) {
  const a = agent || '';
  if (/iPhone|iPod/.test(a)) return 'iPhone';
  if (/iPad/.test(a)) return 'iPad';
  if (/Android/.test(a)) return 'Android browser';
  if (/Windows/.test(a)) return 'Windows';
  if (/CrOS/.test(a)) return 'Chromebook';
  if (/Mac OS X|Macintosh/.test(a)) return 'Mac';
  return /Linux/.test(a) ? 'Linux' : 'Other';
}

/** What they said: in the About of the profile in use (154), or before that for the totals only. */
export async function myGender(profileId) {
  const about = await supabase.from('profile_details').select('gender').eq('profile_id', profileId).maybeSingle();
  if (about.data?.gender) return about.data.gender;
  const { data, error } = await supabase.from('person_facts').select('gender').maybeSingle();
  if (error) throw error;
  return data?.gender || '';
}
export async function saveGender(value) {
  const { error } = await supabase.rpc('tell_gender', { p_gender: value });
  if (error) throw error;
}
export async function shouldAskGender(profileId) {
  const id = await account();
  if (viewAs || !id || kept(`asked.${id}`)) return false;
  return (await myGender(profileId)) === '';
}
export async function dontAskGender() { keep(`asked.${await account()}`, '1'); }

/** Once a week, never while looking at Porch as someone else. */
export async function tellFacts() {
  const id = await account();
  if (viewAs || !id || Date.now() - Number(kept(`told.${id}`) || 0) < WEEK) return;
  let place = {};
  if (APP.photosUrl) place = await fetch(`${APP.photosUrl}/where`).then((r) => (r.ok ? r.json() : {})).catch(() => ({}));
  const { error } = await supabase.rpc('set_my_facts', {
    p_country: place.country || null, p_region: place.region || null, p_city: place.city || null,
    p_app: 'Website', p_system: systemOf(navigator.userAgent), p_language: (navigator.language || '').split('-')[0],
  });
  if (!error) keep(`told.${id}`, String(Date.now()));
}
