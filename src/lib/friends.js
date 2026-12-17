import { supabase } from '../supabase.js';

// Every friend action goes through one database function. They are safe to
// call twice (a double tap, or both people asking at the same time) and never
// show a "duplicate" error. Each returns { data, error } like supabase calls.

export async function sendRequest(_myId, otherId) {
  return supabase.rpc('send_friend_request', { p_other: otherId });
}

export async function acceptRequest(_myId, otherId) {
  return supabase.rpc('respond_friend_request', { p_other: otherId, p_accept: true });
}

export async function declineRequest(_myId, otherId) {
  return supabase.rpc('respond_friend_request', { p_other: otherId, p_accept: false });
}

// Cancels a request you sent, or removes a friend.
export async function removeFriendship(_myId, otherId) {
  return supabase.rpc('remove_friend', { p_other: otherId });
}

export function relationTo(rel, otherId) {
  if (rel.friends.has(otherId)) return 'friends';
  if (rel.outgoing.has(otherId)) return 'sent';
  if (rel.incoming.includes(otherId)) return 'received';
  return 'none';
}
