// Keep the original path for the audited view and servers before 170.
// Do not turn timeouts or permission errors into three more requests.
export async function loadProfileBundle(db, accountId, viewAs) {
  if (!viewAs) {
    const { data, error } = await db.rpc('my_profile_bundle', { p_account: accountId });
    if (error?.code !== 'PGRST202') {
      if (error) return { error };
      if (!Array.isArray(data?.owned) || !Array.isArray(data?.pages)) {
        return { error: { code: 'PROFILE_UNAVAILABLE' } };
      }
      return { owned: data.owned, pages: data.pages, settings: { active_profile: data.active } };
    }
  }
  const [{ data: owned, error }, { data: settings }, { data: pages }] = await Promise.all([
    db.from('profile_owners').select('is_main, profile:profiles(*)').eq('owner_id', accountId),
    db.from('account_settings').select('active_profile').eq('owner_id', accountId).maybeSingle(),
    db.from('page_admins').select('role, page:profiles!page_admins_page_id_fkey(*)').eq('owner_id', accountId),
  ]);
  return { owned, error, settings, pages };
}
