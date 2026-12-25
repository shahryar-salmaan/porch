import { supabase } from '../supabase.js';
import { viewAs } from './viewAs.js';

/**
 * The owner takes something away for everyone (migration 131). Inside the read-only view the view itself still changes
 * nothing: the owner does it as the owner, with that view's reason. kind: post, comment, story, message,
 * reaction (of `profile`, on message `id`) or note (of `profile`). Returns the error, or null.
 */
export async function ownerRemove(kind, id, profile = null) {
  if (viewAs) {
    const { data, error } = await supabase.rpc('owner_view_as_remove', { p_session: viewAs.session, p_kind: kind, p_id: id, p_profile: profile });
    return error || (data === false ? new Error('view_as_ended') : null);
  }
  const { error } = kind === 'note' ? await supabase.rpc('owner_remove_note', { p_profile: profile })
    : await supabase.rpc('owner_remove_in_chat', { p_message: id, p_profile: profile });
  return error;
}
