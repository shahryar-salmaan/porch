import { useCallback, useEffect, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { botDid } from '../lib/botNumbers.js';
import { findBots } from '../lib/findBots.js';
import { Avatar } from './Bits.jsx';

const PAUSES = [[1, 'bots_1h'], [24, 'bots_1d'], [168, 'bots_7d'], [null, 'bots_untilResumed']];

/** Admin, Bots: what every bot does, in numbers; pause one, or decide what it may do. The app has the same (BotsTab.kt). */
export function BotsAdmin({ onRules }) {
  const t = useT();
  const [now, setNow] = useState(null);
  const [busy, setBusy] = useState(false);
  const [words, setWords] = useState('');
  const [pausing, setPausing] = useState(null);   // { id, hours, reason }
  const load = useCallback(async () => {
    const { data, error } = await supabase.rpc('staff_bots');
    if (error) showError(error); else setNow(data);
  }, []);
  useEffect(() => { load(); }, [load]);

  async function act(name, values, after) {
    if (busy) return;
    setBusy(true);
    const { error } = await supabase.rpc(name, values);
    setBusy(false);
    if (error) return void showError(error);
    setPausing(null); toast(t(after)); load();
  }
  async function allow(b, what, yes) {
    if (!yes && b[`can_${what}`] === 'yes' && !await ask(t(`bots_take_${what}`, { name: b.name }), { danger: true, confirm: t('bots_takeBack') })) return;
    act('review_bot_access', { p_bot: b.id, p_what: what, p_approve: yes }, yes ? 'bots_allowed' : 'bots_done');
  }

  async function staff(b) {
    if (!b.staff && !await ask(`${t('bots_staffAsk', { name: b.name })}\n\n${t('bots_staffWhat')}`, { confirm: t('bots_staffOn'), danger: false })) return;
    act('set_bot_staff', { p_bot: b.id, p_on: !b.staff }, b.staff ? 'bots_staffOffDone' : 'bots_staffOnDone');
  }

  if (!now) return <ListLoading />;
  const shown = findBots(now.bots, words);
  return (
    <>
      <section className="card">
        {!now.on && <p className="error">{t('bots_off')}</p>}
        <p><strong>{t('bots_now', { n: now.running, all: now.bots.length })}</strong> · {t('bots_messagesToday', { n: now.messages_today.toLocaleString() })}
          {now.paused > 0 && <> · {t('bots_pausedN', { n: now.paused })}</>}</p>
        <p className="muted small">{t('bots_privacy')}</p>
        {onRules && <button type="button" className="btn small" onClick={onRules}>{t('bots_limits')}</button>}
      </section>
      {now.bots.length === 0 && <p className="muted">{t('bots_none')}</p>}
      {now.bots.length > 3 && <input type="search" value={words} placeholder={t('bots_search')} aria-label={t('bots_search')} onChange={(e) => setWords(e.target.value)} />}
      {now.bots.length > 0 && shown.length === 0 && <p className="muted">{t('bots_notFound')}</p>}
      {shown.map((b) => (
        <section key={b.id} className="card report bot-card">
          <div className="row">
            <Avatar profile={{ id: b.id, username: b.username, display_name: b.name, avatar_url: b.avatar }} size={40} />
            <div className="grow">
              <a href={`#/u/${b.username}`}><strong>{b.name}</strong></a> <span className="muted small">@{b.username}</span>
              {b.maker && <div className="muted small">{t('bots_madeBy')} <a href={`#/u/${b.maker}`}>@{b.maker}</a></div>}
            </div>
            <span className={`pill ${b.paused ? 'danger' : ''}`}>{t(b.paused ? 'bots_paused' : b.running ? 'bots_running' : 'bots_asleep')}</span>
          </div>
          <p className="bot-did">{t('bots_today')} {botDid(b.today, t) || t('bots_nothing')}<br />{t('bots_week')} {botDid(b.week, t) || t('bots_nothing')}<br />
            <span className="muted small">{t('bots_chats', { n: b.chats })}{b.blocks > 0 && ` · ${t('bots_blocks', { n: b.blocks })}`}</span></p>
          {b.paused && <p className="error small">{t(b.paused_by_itself ? 'bots_pausedItself' : 'bots_pausedWhy')} {b.pause_reason}{b.paused_until && ` · ${t('bots_until', { when: new Date(b.paused_until).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' }) })}`}</p>}
          {b.reports > 0 && <p className="error small">{t('bots_reports', { n: b.reports })}</p>}
          {!b.paused && b.full_minutes >= 5 && <p className="error small">{t('bots_atLimit', { n: b.full_minutes })}</p>}
          {b.note && (b.can_post === 'requested' || b.can_read === 'requested') && <blockquote>{b.note}</blockquote>}
          {['post', 'read'].map((what) => (['requested', 'yes'].includes(b[`can_${what}`]) && (
            <div key={what} className="row wrap">
              <span className="small grow">{t(`bots_${b[`can_${what}`] === 'yes' ? 'may' : 'wants'}_${what}`)}</span>
              {b[`can_${what}`] === 'requested' && <button type="button" className="btn small primary" disabled={busy} onClick={() => allow(b, what, true)}>{t('approve')}</button>}
              <button type="button" className="btn small" disabled={busy} onClick={() => allow(b, what, false)}>{t(b[`can_${what}`] === 'yes' ? 'bots_takeBack' : 'declineRequest')}</button>
            </div>
          )))}
          {b.may_be_staff && (
            <div className="row wrap">
              <span className="small grow"><strong>{t('bots_staff')}</strong><br /><span className="muted">{t('bots_staffNote')}</span></span>
              <button type="button" className="btn small" disabled={busy} onClick={() => staff(b)}>{t(b.staff ? 'bots_takeBack' : 'bots_staffOn')}</button>
            </div>
          )}
          {pausing?.id === b.id ? (
            <form onSubmit={(e) => { e.preventDefault(); act('staff_pause_bot', { p_bot: b.id, p_hours: pausing.hours, p_reason: pausing.reason.trim() }, 'bots_done'); }}>
              <div className="pill-tabs">{PAUSES.map(([h, k]) => <button key={k} type="button" className={pausing.hours === h ? 'on' : ''} onClick={() => setPausing({ ...pausing, hours: h })}>{t(k)}</button>)}</div>
              <input value={pausing.reason} maxLength={200} placeholder={t('bots_why')} aria-label={t('bots_why')} onChange={(e) => setPausing({ ...pausing, reason: e.target.value })} />
              <div className="row">
                <button className="btn small danger" disabled={busy || !pausing.reason.trim()}>{t('bots_pause')}</button>
                <button type="button" className="btn small" onClick={() => setPausing(null)}>{t('cancel')}</button>
              </div>
            </form>
          ) : (
            <div className="row">
              {b.paused ? <button type="button" className="btn small" disabled={busy} onClick={() => act('staff_resume_bot', { p_bot: b.id }, 'bots_done')}>{t('bots_resume')}</button>
                : <button type="button" className="btn small danger" onClick={() => setPausing({ id: b.id, hours: 24, reason: '' })}>{t('bots_pause')}</button>}
            </div>
          )}
        </section>
      ))}
    </>
  );
}
