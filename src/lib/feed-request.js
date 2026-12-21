const FEED_TIMEOUT_MS = 15000;

export async function requestFeedRows(client, args, offset, timeoutMs = FEED_TIMEOUT_MS) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const request = (name, params) => client.rpc(name, params).abortSignal(controller.signal);
    const page = { ...args, p_offset: offset };
    let { data, error } = await request('feed_posts_with_photos', page);
    if (!controller.signal.aborted && error?.code === 'PGRST202') {
      ({ data, error } = await request('feed_posts', page));
      // Before database update 006 the function has no offset.
      if (!controller.signal.aborted && error?.code === 'PGRST202') {
        ({ data, error } = await request('feed_posts', args));
      }
    }
    if (error) throw error;
    return data || [];
  } catch (error) {
    if (controller.signal.aborted) throw new Error('porch_feed_timeout');
    throw error;
  } finally {
    clearTimeout(timeout);
  }
}
