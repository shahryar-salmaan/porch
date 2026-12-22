import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { Avatar } from './Bits.jsx';
import { Icon } from './Icons.jsx';

// "Today is Rafi's birthday": friends' birthdays today and this week, at the top of Home.
// Only birthdays friends share with friends or everyone; the database never sends the year.
// Hidden for the rest of the day with the ×.
export default function Birthdays() {
  const { me } = useApp();
  const t = useT();
  const weekday = (day) => new Date(`${day}T12:00:00`).toLocaleDateString(t.lang === 'bn' ? 'bn-BD' : 'en-GB', { weekday: 'long' });
  const today = new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Dhaka' });
  const key = `porch.birthdays.hidden.${me?.id}`;
  const [hidden, setHidden] = useState(() => localStorage.getItem(key) === today);
  const [list, setList] = useState([]);

  useEffect(() => {
    if (!me || me.is_page || me.is_bot || hidden) return;
    let active = true;
    // quietly nothing before database update 057
    supabase.rpc('friend_birthdays', { p_days: 7 }).then(({ data }) => { if (active) setList(data || []); });
    return () => { active = false; };
  }, [me, hidden]);

  const todays = list.filter((b) => b.days_away === 0);
  if (hidden || !todays.length) return null;
  // Only on the day itself, like Facebook: a list of upcoming ones in the feed every day was noise.
  const soon = [];

  async function wish(b) {
    const { data, error } = await supabase.rpc('start_direct_chat', { p_other: b.profile_id });
    if (error) return showError(error, /not_allowed/.test(error.message) ? t('cantMessage') : null);
    window.location.hash = `#/c/${data}`;
  }

  return (
    <div className="card birthdays">
      <div className="row between">
        <strong><Icon name="cake" size={18} /> {t('birthdays')}</strong>
        <button className="icon-btn small" aria-label={t('hideForToday')} title={t('hideForToday')}
          onClick={() => { localStorage.setItem(key, today); setHidden(true); }}>
          <Icon name="close" size={18} />
        </button>
      </div>
      {todays.map((b) => (
        <div key={b.profile_id} className="row birthday-row">
          <a href={`#/u/${encodeURIComponent(b.username)}`}><Avatar profile={{ id: b.profile_id, display_name: b.display_name, avatar_url: b.avatar_url }} size={40} /></a>
          <span className="grow">{t('birthdayToday', { name: b.display_name })}</span>
          <button className="btn small primary" onClick={() => wish(b)}>{t('sendWishes')}</button>
        </div>
      ))}
      {soon.length > 0 && (
        <p className="muted small">
          {t('birthdaysSoon')}{' '}
          {soon.slice(0, 5).map((b, i) => (
            <span key={b.profile_id}>
              {i > 0 && ', '}
              <a href={`#/u/${encodeURIComponent(b.username)}`}>{b.display_name}</a> ({b.days_away === 1 ? t('tomorrow') : weekday(b.next_birthday)})
            </span>
          ))}
        </p>
      )}
    </div>
  );
}
