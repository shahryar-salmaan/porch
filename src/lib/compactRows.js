import { viewAs } from './viewAs.js';

// Only for lists where absent and null fields mean the same thing. Build a
// fresh query for an older PostgREST that doesn't accept this response type.
export async function compactRows(query) {
  const request = query();
  if (viewAs || !request.stripNulls) return request;
  const result = await request.stripNulls();
  return result.error?.code === 'PGRST107' ? query() : result;
}
