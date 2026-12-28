import { branding } from './mail.mjs';

export async function policy(action, authorize, request) {
  if (!['read', 'skip', 'require', 'brand'].includes(action)) throw Error('bad_request');
  if (!await authorize(action)) throw Error('denied');
  const config = await request();
  if (typeof config.mailer_autoconfirm !== 'boolean') throw Error('unavailable');
  const matches = obj => Object.entries(branding).every(([k,v]) => obj[k] === v);
  if (action === 'require' && !matches(config)) throw Error('brand_first');
  const patch = action === 'brand' ? branding :
    action === 'read' ? null : { mailer_autoconfirm: action === 'skip' };
  // Never forward a caller-supplied config or return other project settings.
  if (patch) await request(patch);
  const current = patch ? await request() : config;
  if (typeof current.mailer_autoconfirm !== 'boolean' ||
      (patch && !Object.entries(patch).every(([k,v]) => current[k] === v))) throw Error('unavailable');
  return { required: !current.mailer_autoconfirm, branded: matches(current) };
}
