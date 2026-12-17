import { supabase } from '../supabase.js';

export async function sendRequest(myId, otherId) {
  return supabase.from('friendships').insert({ requester: myId, addressee: otherId });
}

export async function acceptRequest(myId, otherId) {
  return supabase
    .from('friendships')
    .update({ status: 'accepted' })
    .match({ requester: otherId, addressee: myId });
}

// Declines a request, cancels one you sent, or removes a friend.
export async function removeFriendship(myId, otherId) {
  return supabase
    .from('friendships')
    .delete()
    .or(`and(requester.eq.${myId},addressee.eq.${otherId}),and(requester.eq.${otherId},addressee.eq.${myId})`);
}

export function relationTo(rel, otherId) {
  if (rel.friends.has(otherId)) return 'friends';
  if (rel.outgoing.has(otherId)) return 'sent';
  if (rel.incoming.includes(otherId)) return 'received';
  return 'none';
}
