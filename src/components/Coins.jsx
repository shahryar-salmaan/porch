import { useCallback, useEffect, useRef, useState } from 'react';
import { useGiftFriends } from '../lib/useGiftFriends.js';
import { matchFriends, resultOf } from '../lib/giftRequests.js';
import ListLoading from './ListLoading.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { Avatar, LoadFailed, NameBadges } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import { Collect, useQuests } from './Collect.jsx';

// Porch coins (#/coins): what you have, sending some to a friend, and every change (updates 097 and 098).
// They are points, not money. The database moves them; this page only asks.
export default function CoinsPage() {
  const t = useT();
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const { staff } = useApp();
  const [quests, setQuests, reloadQuests] = useQuests();
  const [history, setHistory] = useState(false);
  const [sending, setSending] = useState(false);
  const [managing, setManaging] = useState(false);
  const load = useCallback(async () => {
    const { data: d, error: e } = await supabase.rpc('my_coins');
    if (e) setError(e); else { setData(d); setError(null); }
  }, []);
  useEffect(() => { load(); }, [load]);
  const [totals, setTotals] = useState(null);
  useEffect(() => { if (staff.role === 'owner') supabase.rpc('owner_coin_totals').then(({ data: d, error: e }) => { if (!e) setTotals(d); }, () => {}); }, [staff.role, data]);

  return (
    <>
      <section className="card coins-card">
        <div className="row">
          <span className="coin-mark"><Icon name="coins" size={24} /></span>
          <div className="grow">
            <div className="muted small">{t('coinsYours')}</div>
            <div className="coins-total">{data ? t.num(data.balance) : '–'}</div>
          </div>
          <button type="button" className="btn primary" disabled={!data?.balance} onClick={() => setSending(true)}><Icon name="send" size={18} /> {t('coinsSend')}</button>
        </div>
        {staff.role === 'owner' && <button type="button" className="btn coins-manage" onClick={() => setManaging(true)}><Icon name="plus" size={18} /> {t('coinsManage')}</button>}
        {totals && <p className="small">{t('coinsTotals', { coins: t.num(totals.coins), n: t.num(totals.holders) })}</p>}
        <p className="muted small">{t('coinsHelp')}</p>
      </section>
      <a className="card row shop-link" href="#/shop">
        <span className="coin-mark shop-mark"><Icon name="shop" size={22} /></span>
        <span className="grow"><strong>{t('shop')}</strong><span className="muted small block">{t('shopLine')}</span></span>
        <Icon name="chevron" size={18} />
      </a>
      {quests?.on && <div className="segmented">{[false, true].map((h) => <button key={String(h)} type="button" className={history === h ? 'on' : ''} onClick={() => setHistory(h)}>{t(h ? 'coinsHistory' : 'questTab')}</button>)}</div>}
      {quests?.on && !history ? <Collect quests={quests} setQuests={setQuests} reload={reloadQuests} onBalance={(n) => { setData((d) => d && { ...d, balance: n }); load(); }} /> : <section className="card">
        {!quests?.on && <h3>{t('coinsHistory')}</h3>}
        {error && !data && <LoadFailed error={error} onRetry={load} />}
        {!error && !data && <ListLoading />}
        {data?.history.length === 0 && <p className="muted">{t('coinsNothing')}</p>}
        {data?.history.map((r) => <CoinLine key={r.id} row={r} />)}
      </section>}
      {sending && data && <SendCoins balance={data.balance} onClose={() => setSending(false)} onSent={load} />}
      {managing && <OwnerCoins onClose={() => setManaging(false)} onDone={load} />}
    </>
  );
}

function CoinLine({ row }) {
  const t = useT();
  const porch = row.kind === 'given' || row.kind === 'taken' || (row.kind === 'spent' && !row.other_name);
  const name = row.other_name || t('deletedProfile');
  const match = { match_in: 'coinsMatch', match_won: 'coinsMatchWon', match_back: 'coinsMatchBack' }[row.kind];
  const title = match ? t(match, { name }) : row.kind === 'spent' ? t(row.other_name ? 'coinsGiftFor' : 'coinsShop', { name }) : row.kind === 'given' ? t('coinsFromPorch') : row.kind === 'taken' ? t('coinsTaken') : t(row.kind === 'sent' ? 'coinsTo' : 'coinsFrom', { name });
  const body = (
    <>
      {porch ? <span className="coin-mark"><Icon name="coins" size={22} /></span> : <Avatar profile={{ id: null, display_name: name, avatar_url: row.other_avatar }} size={42} />}
      <div className="grow send-who">
        <strong>{title}</strong>
        <span className="muted small">{[t.ago(row.created_at), row.post_id && t('coinsForPost'), row.note].filter(Boolean).join(' · ')}</span>
      </div>
      <strong className={row.amount > 0 ? '' : 'muted'}>{row.amount > 0 ? '+' : '−'}{t.num(Math.abs(row.amount))}</strong>
    </>
  );
  const link = row.post_id ? `#/p/${row.post_id}` : row.other_username ? `#/u/${encodeURIComponent(row.other_username)}` : null;
  return link ? <a className="send-row coin-line" href={link}>{body}</a> : <div className="send-row coin-line">{body}</div>;
}

// From a chat: `chat` is its id and `people` who can get them; with one person there's nothing to pick.
export function SendCoins({ balance, chat = null, people = null, onClose, onSent }) {
  const t = useT();
  const { me } = useApp();
  const friends = useGiftFriends(!people, 'id, username, display_name, avatar_url, verified, is_bot');
  const [query, setQuery] = useState('');
  const [to, setTo] = useState(people?.length === 1 ? people[0] : null);
  const [text, setText] = useState('');
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const request = useRef(people?.length === 1 ? crypto.randomUUID() : null); // one per send: trying again after a lost connection can't send twice

  // Friends at once, then everyone else who matches.
  const q = query.trim().toLowerCase().replace(/^@/, '');
  const [found, setFound] = useState({ q: '', rows: [] });
  const [again, setAgain] = useState(0);
  useEffect(() => {
    if (!q || people) return undefined;
    let alive = true;
    const timer = setTimeout(async () => {
      const { data, error } = await resultOf(() => supabase.rpc('search_all', { p_query: q, p_kind: 'people', p_limit: 30, p_offset: 0 }));
      if (!alive) return;
      setFound({ q, error, rows: (data || []).filter((r) => !r.extra?.is_bot && r.id !== me.id)
        .map((r) => ({ id: r.id, username: r.extra?.username || '', display_name: r.title, avatar_url: r.image_url, verified: r.verified })) });
    }, 250);
    return () => { alive = false; clearTimeout(timer); };
  }, [q, me.id, again, people]);
  const mine = matchFriends(people || friends.rows || [], q);
  const failed = q ? found.q === q && found.error : friends.error;
  const searching = !people && Boolean(q) && found.q !== q;
  const rows = q && found.q === q ? [...mine, ...found.rows.filter((r) => !mine.some((p) => p.id === r.id))] : mine;
  const amount = Number(text) || 0;
  const most = Math.min(balance, 100000);
  const title = to ? t('giftTo', { name: to.display_name }) : t('coinsSend');

  async function send(e) {
    e.preventDefault();
    if (busy || amount < 1 || amount > most) return;
    setBusy(true);
    const { error } = await resultOf(() => supabase.rpc('send_coins', { p_to: to.id, p_amount: amount, p_note: note.trim(), p_request: request.current, ...(chat ? { p_chat: chat } : {}) }));
    setBusy(false);
    if (error) return showError(error);
    toast(t('giftDone', { name: to.display_name, n: t.num(amount) }));
    onSent();
    onClose();
  }

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card send-sheet" onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label={title}>
        <div className="row">
          <h3 className="grow">{title}</h3>
          <button type="button" className="btn icon-only" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button>
        </div>
        {!to ? (
          <>
            <input className="input" autoFocus placeholder={t('coinsSearch')} aria-label={t('coinsSearch')} value={query} onChange={(e) => setQuery(e.target.value)} />
            <div className="send-list">
              {failed && <LoadFailed error={failed} onRetry={q ? () => { setFound({ q: '', rows: [] }); setAgain(n => n + 1); } : friends.retry} />}
              {!q && !people && rows.length > 0 && <p className="muted small">{t('coinsYourFriends')}</p>}
              {!failed && rows.length === 0 && <p className="muted small">{(q ? searching : !friends.rows && !people) ? t('loading') : t(q || people ? 'noMatch' : 'coinsNoFriends')}</p>}
              {rows.map((p) => (
                <button type="button" key={p.id} className="send-row coin-pick" onClick={() => { request.current = crypto.randomUUID(); setTo(p); }}>
                  <Avatar profile={{ ...p, id: null }} size={42} />
                  <span className="grow send-who"><strong>{p.display_name} <NameBadges profile={p} /></strong><span className="muted small">@{p.username}</span></span>
                </button>
              ))}
            </div>
          </>
        ) : (
          <form onSubmit={send} className="gift-sheet">
            <input className="input" inputMode="numeric" autoFocus aria-label={t('coinsHowMany')} placeholder={t('coinsHowMany')} value={text} onChange={(e) => setText(e.target.value.replace(/\D/g, '').replace(/^0+/, '').slice(0, 6))} />
            <p className={`small ${amount > most ? 'error' : 'muted'}`}>{amount > balance ? t('giftHave', { n: t.num(balance) }) : amount > most ? t('coinsMost', { n: t.num(most) }) : t('coinsLeft', { n: t.num(balance - amount) })}</p>
            <div className="gift-amounts">
              {[10, 50, 100, 500].map((n) => <button key={n} type="button" className={amount === n ? 'on' : ''} disabled={n > most} onClick={() => setText(String(n))}>{n}</button>)}
            </div>
            <input className="input" maxLength={100} placeholder={t('coinsNote')} aria-label={t('coinsNote')} value={note} onChange={(e) => setNote(e.target.value)} />
            {people?.length > 1 && <p className="small muted">{t('coinsGroupSees')}</p>}
            <button className="btn primary" disabled={busy || amount < 1 || amount > most}>{amount > 0 ? t('giftGive', { n: t.num(amount) }) : t('send')}</button>
          </form>
        )}
      </div>
    </div>
  );
}

// Only for the owner: add coins to a profile (their own too) or take some away. The database checks and logs it.
function OwnerCoins({ onClose, onDone }) {
  const t = useT();
  const { me } = useApp();
  const [to, setTo] = useState(null);
  const [query, setQuery] = useState('');
  const [found, setFound] = useState(null);
  const [failed, setFailed] = useState(null);
  const [has, setHas] = useState(null);
  const [take, setTake] = useState(false);
  const [text, setText] = useState('');
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const request = useRef(null); // { id, what }: the same try again keeps its number, so it can't count twice

  useEffect(() => {
    if (to) return undefined;
    let alive = true;
    const timer = setTimeout(async () => {
      const q = query.trim().toLowerCase().replace(/^@/, '').replace(/[%,()]/g, '');
      let req = supabase.from('profiles').select('id, username, display_name, avatar_url, verified').eq('is_bot', false).neq('id', me.id).order('display_name').limit(30);
      if (q) req = req.or(`username.ilike.%${q}%,display_name.ilike.%${q}%`);
      const { data, error } = await req;
      if (!alive) return;
      setFailed(error);
      if (!error) setFound(!q || me.username.includes(q) || me.display_name.toLowerCase().includes(q) ? [me, ...data] : data);
    }, query ? 250 : 0);
    return () => { alive = false; clearTimeout(timer); };
  }, [query, to, me]);

  useEffect(() => {
    if (!to) return;
    supabase.rpc('owner_coins_of', { p_profile: to.id }).then(({ data, error }) => { if (!error) setHas(data); });
  }, [to]);

  const amount = Number(text) || 0;
  const most = take ? Math.min(has ?? 1000000, 1000000) : 1000000;
  const title = to ? t('coinsOf', { name: to.display_name }) : t('coinsManage');

  async function save(e) {
    e.preventDefault();
    if (busy || amount < 1 || amount > most) return;
    const change = take ? -amount : amount;
    const what = `${change}/${note.trim()}`;
    if (request.current?.what !== what) request.current = { id: crypto.randomUUID(), what };
    setBusy(true);
    const { error } = await supabase.rpc('owner_give_coins', { p_to: to.id, p_amount: change, p_note: note.trim(), p_request: request.current.id });
    setBusy(false);
    if (error) return showError(error);
    toast(t(take ? 'coinsTakenDone' : 'coinsAddedDone', { name: to.display_name, n: t.num(amount) }));
    onDone?.();
    onClose();
  }

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card send-sheet" onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label={title}>
        <div className="row">
          <h3 className="grow">{title}</h3>
          <button type="button" className="btn icon-only" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button>
        </div>
        {!to ? (
          <>
            <input className="input" placeholder={t('searchPeople')} aria-label={t('searchPeople')} value={query} onChange={(e) => setQuery(e.target.value)} />
            <div className="send-list">
              {failed && <LoadFailed error={failed} onRetry={() => setQuery((q) => `${q} `)} />}
              {!failed && !found && <ListLoading />}
              {!failed && found?.length === 0 && <p className="muted small">{t('noMatch')}</p>}
              {!failed && found?.map((p) => (
                <button type="button" key={p.id} className="send-row coin-pick" onClick={() => setTo(p)}>
                  <Avatar profile={{ ...p, id: null }} size={42} />
                  <span className="grow send-who"><strong>{p.display_name} <NameBadges profile={p} /></strong><span className="muted small">@{p.username}{p.id === me.id ? ` · ${t('coinsYou')}` : ''}</span></span>
                </button>
              ))}
            </div>
          </>
        ) : (
          <form onSubmit={save} className="gift-sheet">
            <div className="gift-amounts two">
              <button type="button" className={take ? '' : 'on'} aria-pressed={!take} onClick={() => setTake(false)}>{t('coinsAdd')}</button>
              <button type="button" className={take ? 'on' : ''} aria-pressed={take} onClick={() => setTake(true)}>{t('coinsTake')}</button>
            </div>
            <input className="input" inputMode="numeric" autoFocus aria-label={t('coinsHowMany')} placeholder={t('coinsHowMany')} value={text} onChange={(e) => setText(e.target.value.replace(/\D/g, '').replace(/^0+/, '').slice(0, 7))} />
            <p className={`small ${amount > most ? 'error' : 'muted'}`}>
              {amount > most ? (take && has !== null ? t('coinsHas', { n: t.num(has) }) : t('coinsMost', { n: t.num(most) }))
                : has === null ? '\u00a0' : `${t('coinsHas', { n: t.num(has) })} · ${t('coinsLeft', { n: t.num(take ? has - amount : has + amount) })}`}
            </p>
            <input className="input" maxLength={100} placeholder={t('coinsNote')} aria-label={t('coinsNote')} value={note} onChange={(e) => setNote(e.target.value)} />
            <button className="btn primary" disabled={busy || amount < 1 || amount > most}>{t(take ? 'coinsTake' : 'coinsAdd')}{amount > 0 ? ` ${t.num(amount)}` : ''}</button>
          </form>
        )}
      </div>
    </div>
  );
}

// "Send coins" in a chat's menu: reads the balance first, then the usual form. A card about it shows in the chat (update 120).
export function ChatCoins({ chatId, people, onClose }) {
  const [balance, setBalance] = useState(null);
  const close = useRef(onClose);
  close.current = onClose;
  useEffect(() => {
    let alive = true;
    supabase.rpc('my_coins').then(({ data, error }) => {
      if (!alive) return;
      if (error) { showError(error); close.current(); } else setBalance(Number(data?.balance) || 0);
    });
    return () => { alive = false; };
  }, []);
  return balance === null ? null : <SendCoins balance={balance} chat={chatId} people={people} onClose={onClose} onSent={() => {}} />;
}

// The card in the chat: how many, who got them (in a group) and the note.
export function CoinCard({ coins, fromMe, to }) {
  const t = useT();
  return (
    <div className="coin-card">
      <span className="coin-mark"><Icon name="coins" size={22} /></span>
      <span className="coin-card-text">
        <span className="small muted">{to ? t(fromMe ? 'coinsYouSentTo' : 'coinsSentTo', { name: to }) : t(fromMe ? 'coinsYouSent' : 'coinsSentYou')}</span>
        <strong>{t(coins.amount === 1 ? 'coinsOne' : 'shopCosts', { n: t.num(coins.amount) })}</strong>
      </span>
      {coins.note && <span className="coin-card-note">{coins.note}</span>}
    </div>
  );
}
