import { useCallback, useEffect, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { endsIn, supplySays } from '../lib/quests.js';
import { Avatar, LoadFailed } from './Bits.jsx';
import { FromPorchPreview } from './FromPorch.jsx';

const COINS_LINK = 'https://porch.bd/#/coins';
const GOALS = ['talk', 'play', 'comment', 'reacted', 'post', 'follow', 'picture'];
const LASTS = [[24, 'giftDay1'], [48, 'giftDay2'], [72, 'giftDay3'], [168, 'giftDay7']];
const num = (n) => Number(n).toLocaleString('en');
const digits = (v, n) => v.replace(/\D/g, '').replace(/^0+/, '').slice(0, n);

function useAsked(name) {
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const load = useCallback(async () => {
    const { data: d, error: e } = await supabase.rpc(name);
    if (e) setError(e); else { setData(d); setError(null); }
  }, [name]);
  useEffect(() => { load(); }, [load]);
  return [data, load, error && !data ? <LoadFailed error={error} onRetry={load} /> : data ? null : <ListLoading />];
}

/** Admin, Coins (owner only, update 190): all coins at a glance, the quests, and a gift to everybody. Android: CoinsTab.kt. */
export function CoinsAdmin() {
  const t = useT();
  const [part, setPart] = useState(0);
  return (
    <div className="cn">
      <div className="segmented">{['cnOverview', 'cnPeople', 'cnQuests', 'cnGift'].map((w, i) => <button key={w} type="button" className={part === i ? 'on' : ''} onClick={() => setPart(i)}>{t(w)}</button>)}</div>
      {part === 0 ? <Supply /> : part === 1 ? <People /> : part === 2 ? <Quests /> : <Gift />}
    </div>
  );
}

function Supply() {
  const t = useT();
  const [s, , wait] = useAsked('owner_coin_supply');
  if (!s) return wait;
  const m = s.month, n = num;
  const byHand = Math.max(0, m.made - m.quests - m.gifts - m.welcome), all = m.made - m.shop - m.taken;
  const most = Math.max(1, ...s.weeks.flatMap((w) => [Number(w.made), Number(w.gone)])), crowd = Math.max(1, ...s.groups.map((g) => g.people));
  const signed = (v) => `${v >= 0 ? '+' : '−'}${n(Math.abs(v))}`;
  const day = (w) => new Date(`${w}T12:00`).toLocaleDateString('en', { day: 'numeric', month: 'short' });
  const now = s.weeks.at(-1);
  return (
    <>
      <section className="card form">
        <div className="coins-total">{n(s.coins)}</div>
        <p className="muted small">{t('cnHeld', { n: n(s.holders), all: n(s.people) })}{s.holders > 0 && ` · ${t('cnHalf', { n: n(s.middle) })}`}</p>
        <p>{supplySays(m)}</p>
      </section>
      <section className="card form">
        <h3>{t('cnWeeks')}</h3>
        <div className="cn-weeks">{s.weeks.map((w) => {
          const words = t('cnWeek', { day: day(w.week), in: n(w.made), out: n(w.gone) });
          return <span key={w.week} role="img" aria-label={words} title={words}><i className="in" style={{ height: `${Math.max(2, (w.made * 100) / most)}%` }} /><i style={{ height: `${Math.max(2, (w.gone * 100) / most)}%` }} /></span>;
        })}</div>
        <div className="row between muted small"><span>{day(s.weeks[0].week)}</span><span>{t('questWeek')}</span></div>
        <p className="small cn-signs"><i className="in" /> {t('cnIn', { n: n(now.made) })} <i /> {t('cnOut', { n: n(now.gone) })}</p>
      </section>
      <section className="card form">
        <h3>{t('cnMonth')}</h3>
        {[['cnFromQuests', m.quests], ['cnFromGifts', m.gifts], ['cnFromWelcome', m.welcome], ['cnByHand', byHand], ['cnShop', -m.shop], ['cnTaken', -m.taken]].filter(([, v]) => v).map(([w, v]) => (
          <div key={w} className="rule-row"><span className="grow">{t(w)}</span><strong>{signed(v)}</strong></div>))}
        <div className="rule-row"><strong className="grow">{t('cnTogether')}</strong><strong>{signed(all)}</strong></div>
        <p className="muted small">{t('cnOnlyMoves')}</p>
      </section>
      <section className="card form">
        <h3>{t('cnWho')}</h3>
        {s.groups.map((g) => (
          <div key={g.from} className="rule-row cn-group"><span>{g.to === 0 ? t('cnNoneYet') : g.to ? `${n(g.from)}–${n(g.to)}` : t('cnOrMore', { n: n(g.from) })}</span>
            <span className="grow"><i style={{ width: `${Math.max(1, (g.people * 100) / crowd)}%` }} /></span><strong>{n(g.people)}</strong></div>))}
      </section>
    </>
  );
}

/** Everybody, from the most coins to the fewest or the other way round. */
function People() {
  const t = useT();
  const [least, setLeast] = useState(false);
  const [list, setList] = useState(null);
  const [more, setMore] = useState(false);
  const [error, setError] = useState(null);
  const load = useCallback(async (had) => {
    const { data, error: e } = await supabase.rpc('owner_coin_people', { p_from: had.length, p_least: least });
    if (e) return setError(e);
    setError(null); setMore(data.length === 50);
    setList([...had, ...data.filter((p) => !had.some((h) => h.id === p.id))]);
  }, [least]);
  useEffect(() => { setList(null); load([]); }, [load]);
  return (
    <section className="card form">
      <div className="segmented">{[false, true].map((l) => <button key={String(l)} type="button" className={least === l ? 'on' : ''} onClick={() => setLeast(l)}>{t(l ? 'cnFewest' : 'cnMost')}</button>)}</div>
      {error && !list ? <LoadFailed error={error} onRetry={() => load([])} /> : !list ? <ListLoading /> : (
        <>
          {list.map((p, n) => <a key={p.id} className="rule-row" href={`#/u/${p.username}`}><Avatar profile={p} size={36} /><span className="grow">{!least && `${n + 1}. `}{p.display_name} <span className="muted small">@{p.username}</span></span><strong>{num(p.coins)}</strong></a>)}
          {more && <button type="button" className="btn" onClick={() => load(list)}>{t('cnMore')}</button>}
          <p className="muted small">{t('cnOnlyYou')}</p>
        </>)}
    </section>
  );
}

function Quests() {
  const t = useT();
  const [d, load, wait] = useAsked('owner_quests');
  const [edit, setEdit] = useState(null);
  if (!d) return wait;
  return (
    <>
      <section className="card form">
        {!d.on && <p className="error">{t('cnOff')}</p>}
        <p>{t('cnCollected', { coins: num(d.coins_week), n: num(d.people_week) })}</p>
        <p className="muted small">{t('cnNeverWho')}</p>
        <div className="row gap"><button type="button" className="btn small primary" onClick={() => setEdit({ goal: 'talk', every: 'week', target: 3, coins: 20, title: '', live: true })}>{t('cnNew')}</button><a className="btn small" href="#/admin/rules">{t('cnRules')}</a></div>
      </section>
      {edit && <QuestForm key={edit.id || 'new'} q={edit} onDone={(saved) => { setEdit(null); if (saved) load(); }} />}
      {['day', 'week', 'once'].map((every) => {
        const list = d.quests.filter((q) => q.every === every && q.goal !== 'gift');
        return list.length > 0 && (
          <section key={every} className="card form">
            <h3>{t(`cn_${every}`)}</h3>
            {list.map((q) => (
              <div key={q.id} className="rule-row">
                <span className="grow">{q.words}<span className="muted small block">{[!q.live ? t('cnSwitchedOff') : q.ended ? t('cnEnded') : q.ends_at && endsIn(q.ends_at), t(`cnGot_${every}`, { n: every === 'once' ? q.total : q.now })].filter(Boolean).join(' · ')}</span></span>
                <strong>{q.coins}</strong>
                <button type="button" className="btn small" onClick={() => setEdit(q)}>{t('edit')}</button>
              </div>))}
          </section>);
      })}
    </>
  );
}

function QuestForm({ q, onDone }) {
  const t = useT();
  const [f, setF] = useState({ goal: q.goal, every: q.every, target: String(q.target), coins: String(q.coins), title: q.title, live: q.live, ends: q.ends_at ? 'keep' : '' });
  const [busy, setBusy] = useState(false);
  const set = (k) => (v) => setF((x) => ({ ...x, [k]: v }));
  const counts = !['picture', 'daily'].includes(f.goal), coins = Number(f.coins), target = counts ? Number(f.target) : 1;
  async function save(e) {
    e.preventDefault();
    setBusy(true);
    const ends = f.ends === 'keep' ? q.ends_at : f.ends ? new Date(Date.now() + Number(f.ends) * 864e5).toISOString() : null;
    const { error } = await supabase.rpc('owner_save_quest', { p_id: q.id ?? null, p_goal: f.goal, p_every: f.goal === 'picture' ? 'once' : f.every, p_target: target, p_coins: coins, p_title: f.title.trim(), p_live: f.live, p_ends: ends });
    setBusy(false);
    if (error) return showError(error);
    toast(t('cnSaved')); onDone(true);
  }
  return (
    <form className="card form" onSubmit={save}>
      <h3>{q.id ? q.words : t('cnNew')}</h3>
      {!q.id && <label className="small">{t('cnWhat')}<select className="input" value={f.goal} onChange={(e) => set('goal')(e.target.value)}>{GOALS.map((g) => <option key={g} value={g}>{t(`cnGoal_${g}`)}</option>)}</select></label>}
      {!q.id && f.goal !== 'picture' && <label className="small">{t('cnHowOften')}<select className="input" value={f.every} onChange={(e) => set('every')(e.target.value)}><option value="week">{t('cn_week')}</option><option value="once">{t('cn_once')}</option></select></label>}
      {counts && <label className="small">{t('cnHowMany')}<input className="input" inputMode="numeric" value={f.target} onChange={(e) => set('target')(digits(e.target.value, 2))} /></label>}
      <label className="small">{t('coinsWord')}<input className="input" inputMode="numeric" value={f.coins} onChange={(e) => set('coins')(digits(e.target.value, 4))} /></label>
      <label className="small">{t('cnOwnWords')}<input className="input" maxLength={80} value={f.title} onChange={(e) => set('title')(e.target.value)} /></label>
      <label className="small">{t('cnEnds')}<select className="input" value={f.ends} onChange={(e) => set('ends')(e.target.value)}>{q.ends_at && <option value="keep">{t('cnKeep')}</option>}<option value="">{t('cnNever')}</option>{[3, 7, 30].map((n) => <option key={n} value={n}>{t('cnInDays', { n })}</option>)}</select></label>
      {q.id && <label className="row gap"><input type="checkbox" checked={f.live} onChange={(e) => set('live')(e.target.checked)} /> {t('cnSeen')}</label>}
      <div className="row gap"><button className="btn primary" disabled={busy || coins < 1 || coins > 1000 || target < 1 || target > 50}>{t('save')}</button><button type="button" className="btn" onClick={() => onDone(false)}>{t('cancel')}</button></div>
    </form>
  );
}

function Gift() {
  const t = useT();
  const [d, load, wait] = useAsked('owner_quests');
  const [supply, setSupply] = useState(null);
  const [f, setF] = useState({ title: '', body: '', coins: '', hours: 48 });
  const [busy, setBusy] = useState(false);
  useEffect(() => { supabase.rpc('owner_coin_totals').then(({ data }) => setSupply(data?.coins ?? null), () => {}); }, []);
  if (!d) return wait;
  const coins = Number(f.coins), set = (k) => (e) => setF((x) => ({ ...x, [k]: e.target.value }));
  const gifts = d.quests.filter((q) => q.goal === 'gift').sort((a, b) => b.id - a.id);
  async function send(e) {
    e.preventDefault();
    if (busy || !(await ask(t('giftAllSure', { n: num(coins), people: d.people }), { confirm: t('send') }))) return;
    setBusy(true);
    const { data, error } = await supabase.rpc('owner_gift', { p_title: f.title.trim(), p_body: f.body.trim(), p_coins: coins, p_hours: Number(f.hours) });
    setBusy(false);
    if (error) return showError(error);
    toast(t('giftAllSent', { n: data })); setF({ title: '', body: '', coins: '', hours: 48 }); load();
  }
  async function end(q) {
    if (!(await ask(t('giftAllEndSure'), { danger: true, confirm: t('giftAllEnd') }))) return;
    const { error } = await supabase.rpc('owner_end_gift', { p_id: q.id });
    if (error) showError(error); else load();
  }
  return (
    <>
      <form className="card form" onSubmit={send}>
        <h3>{t('cnGift')}</h3>
        <p className="muted small">{t('giftAllHelp')}</p>
        <input className="input" maxLength={80} placeholder={t('giftAllTitle')} aria-label={t('giftAllTitle')} value={f.title} onChange={set('title')} />
        <textarea className="input" rows={3} maxLength={500} placeholder={t('giftAllBody')} aria-label={t('giftAllBody')} value={f.body} onChange={set('body')} />
        <input className="input" inputMode="numeric" placeholder={t('giftAllCoins')} aria-label={t('giftAllCoins')} value={f.coins} onChange={(e) => setF((x) => ({ ...x, coins: digits(e.target.value, 6) }))} />
        {coins > 0 && <p className={`small ${coins > 100000 ? 'error' : 'muted'}`}>{coins > 100000 ? t('coinsMost', { n: num(100000) }) : t('giftAllCost', { n: num(coins * d.people), now: supply === null ? '–' : num(supply) })}</p>}
        <label className="small">{t('giftAllLasts')}<select className="input" value={f.hours} onChange={set('hours')}>{LASTS.map(([h, w]) => <option key={h} value={h}>{t(w)}</option>)}</select></label>
        <FromPorchPreview title={f.title} body={f.body} link={COINS_LINK} />
        <button className="btn primary" disabled={busy || !f.title.trim() || !f.body.trim() || coins < 1 || coins > 100000}>{t('giftAllSend')}</button>
      </form>
      {gifts.length > 0 && (
        <section className="card form">
          <h3>{t('giftAllSoFar')}</h3>
          {gifts.map((q) => <div key={q.id} className="rule-row"><span className="grow">{q.words}<span className="muted small block">{t('giftAllClaimed', { n: q.total, all: d.people })} · {q.ended ? t('cnEnded') : endsIn(q.ends_at)}</span></span><strong>{num(q.coins)}</strong>
            {!q.ended && <button type="button" className="btn small" onClick={() => end(q)}>{t('giftAllEnd')}</button>}</div>)}
        </section>
      )}
    </>
  );
}
