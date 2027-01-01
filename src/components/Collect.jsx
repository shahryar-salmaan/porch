import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { endsIn, questPlace, weekEnds } from '../lib/quests.js';
import { Icon } from './Icons.jsx';

// Collecting coins (update 190): a gift from Porch, today's coins, this week's quests and those you can do once.
// The database says how far you are and gives the coins; this only asks. Android: Collect.kt.
export function useQuests() {
  const [quests, setQuests] = useState(null);
  const load = useCallback(async () => {
    const { data, error } = await supabase.rpc('my_quests');
    if (!error) setQuests(data);   // without it only the quests are missing
  }, []);
  useEffect(() => { load(); }, [load]);
  return [quests, setQuests, load];
}

export function Collect({ quests, setQuests, reload, onBalance }) {
  const t = useT();
  const { me } = useApp();
  const [busy, setBusy] = useState(null);
  async function collect(q) {
    if (busy) return;
    setBusy(q.id);
    const { data, error } = await supabase.rpc('claim_quest', { p_quest: q.id });
    setBusy(null);
    if (error) { showError(error); return void reload(); }
    setQuests((all) => ({ ...all, quests: all.quests.map((x) => (x.id === q.id ? { ...x, collected: true, done: x.target } : x)) }));
    onBalance(data);
  }
  const list = quests.quests;
  const end = (q) => (q.collected ? <span className="muted small quest-got"><Icon name="check" size={16} /> {t('questCollected')}</span>
    : q.done >= q.target ? <button type="button" className="btn primary small" disabled={Boolean(busy)} onClick={() => collect(q)}>{t('questCollect', { n: t.num(q.coins) })}</button>
      : <strong className="quest-coins"><Icon name="coins" size={18} /> {q.coins}</strong>);
  const row = (q) => {
    const words = (
      <span className="grow">
        <span className={`block ${q.collected ? 'muted' : ''}`}>{q.title}</span>
        {q.done < q.target && q.target > 1 && <span className="quest-far small muted"><span className="look-bar"><i style={{ width: `${(q.done * 100) / q.target}%` }} /></span>{t('questFar', { n: q.done, all: q.target })}</span>}
      </span>
    );
    return q.done < q.target && !q.collected ? <a key={q.id} className="quest-row" href={questPlace(q.goal, me.username)}>{words}{end(q)}</a> : <div key={q.id} className="quest-row">{words}{end(q)}</div>;
  };
  const part = (title, note, rows) => rows.length > 0 && <section className="card"><div className="row between"><h3>{title}</h3>{note && <span className="muted small">{note}</span>}</div>{rows.map(row)}</section>;
  return (
    <>
      {list.filter((q) => q.goal === 'gift').map((q) => (
        <section key={q.id} className="card quest-row">
          <span className="coin-mark"><Icon name="gift" size={22} /></span>
          <span className="grow"><strong className="block">{q.title}</strong><span className="muted small">{t('fromPorch')} · {endsIn(q.ends_at)}</span></span>
          {end(q)}
        </section>
      ))}
      {list.filter((q) => q.every === 'day').map((q) => (
        <section key={q.id} className="card quest-row">
          <span className="grow"><strong className="block">{q.title}</strong><span className="muted small">{t(q.collected ? 'questTomorrow' : 'questNoLoss')}</span></span>
          {end(q)}
        </section>
      ))}
      {part(t('questWeek'), weekEnds(quests.week_ends), list.filter((q) => q.every === 'week'))}
      {part(t('questOnce'), '', list.filter((q) => q.every === 'once' && q.goal !== 'gift'))}
      {list.length === 0 && <p className="muted">{t('questNone')}</p>}
    </>
  );
}
