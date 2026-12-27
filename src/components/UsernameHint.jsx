import { useEffect, useState } from 'react';
import { Icon } from './Icons.jsx';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';

// Usernames: 3 to 20 characters, lowercase letters, numbers, dots, dashes
// and underscores, starting and ending with a letter or number, never two
// of . - _ in a row. The database checks the same rule.
export const USERNAME_PATTERN = '[a-z0-9][a-z0-9._\\-]{1,18}[a-z0-9]';

export function validUsername(u) {
  return /^[a-z0-9][a-z0-9._-]{1,18}[a-z0-9]$/.test(u) && !/[._-]{2}/.test(u);
}

// Lowercase and no spaces while typing.
export function cleanUsername(v) {
  return v.toLowerCase().replace(/\s+/g, '');
}

// Shows "✓ available", "taken" or the rule while someone types a username.
export function UsernameHint({ value, current }) {
  const t = useT();
  const [state, setState] = useState('');
  const u = (value || '').trim();

  useEffect(() => {
    if (!u || u === current) return setState('');
    if (!validUsername(u) || u.endsWith('bot')) return setState('bad_username');
    setState('checking');
    let stale = false;
    const timer = setTimeout(async () => {
      const { data, error } = await supabase.rpc('username_status', { p_username: u });
      if (!stale) setState(error ? '' : data);
    }, 400);
    return () => {
      stale = true;
      clearTimeout(timer);
    };
  }, [u, current]);

  if (!state) return null;
  if (state === 'checking') return <p className="small muted username-hint">{t('un_checking')}</p>;
  if (state === 'ok') return <p className="small username-hint ok"><Icon name="check" size={14} /> {t('un_ok', { name: u })}</p>;
  const long = /^username_length (\d+) (\d+)$/.exec(state); // the owner's rule (157)
  if (long) return <p className="small username-hint bad"><Icon name="close" size={14} /> {t('un_length', { from: long[1], to: long[2] })}</p>;
  if (state === 'taken') return <p className="small username-hint bad"><Icon name="close" size={14} /> {t('err_taken')}</p>;
  return <p className="small username-hint bad"><Icon name="close" size={14} /> {u.endsWith('bot') && validUsername(u) ? t('un_bot') : t('usernameRule')}</p>;
}
