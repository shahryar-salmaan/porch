import { useCallback, useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { Avatar, LoadFailed, NameBadges } from './Bits.jsx';
import { Icon } from './Icons.jsx';

// Porch coins (#/coins): what you have, sending some to a friend, and every change (updates 097 and 098).
// They are points, not money. The database moves them; this page only asks.
export default function CoinsPage() {
  const t = useT();
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [sending, setSending] = useState(false);
  const load = useCallback(async () => {
    const { data: d, error: e } = await supabase.rpc('my_coins');
    if (e) setError(e); else { setData(d); setError(null); }
  }, []);
  useEffect(() => { load(); }, [load]);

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
        <p className="muted small">{t('coinsHelp')}</p>
      </section>
      <section className="card">
        <h3>{t('coinsHistory')}</h3>
        {error && !data && <LoadFailed error={error} onRetry={load} />}
        {!error && !data && <p className="muted">{t('loading')}</p>}
        {data?.history.length === 0 && <p className="muted">{t('coinsNothing')}</p>}
        {data?.history.map((r) => <CoinLine key={r.id} row={r} />)}
      </section>
      {sending && data && <SendCoins balance={data.balance} onClose={() => setSending(false)} onSent={load} />}
    </>
  );
}

function CoinLine({ row }) {
  const t = useT();
  const porch = row.kind === 'given' || row.kind === 'taken';
  const name = row.other_name || t('deletedProfile');
  const title = row.kind === 'given' ? t('coinsFromPorch') : row.kind === 'taken' ? t('coinsTaken') : t(row.kind === 'sent' ? 'coinsTo' : 'coinsFrom', { name });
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

function SendCoins({ balance, onClose, onSent }) {
  const t = useT();
  const { rel } = useApp();
  const [friends, setFriends] = useState(null);
  const [failed, setFailed] = useState(null);
  const [query, setQuery] = useState('');
  const [to, setTo] = useState(null);
  const [text, setText] = useState('');
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const request = useRef(null); // one per send: trying again after a lost connection can't send twice

  const load = useCallback(async () => {
    const ids = [...rel.friends].slice(0, 1000);
    if (ids.length === 0) return setFriends([]);
    const { data, error } = await supabase.from('profiles').select('id, username, display_name, avatar_url, verified, is_bot').in('id', ids).order('display_name');
    if (error) setFailed(error); else { setFailed(null); setFriends(data.filter((p) => !p.is_bot)); }
  }, [rel.friends]);
  useEffect(() => { load(); }, [load]);

  const q = query.trim().toLowerCase();
  const rows = (friends || []).filter((p) => !q || p.display_name.toLowerCase().includes(q) || p.username.includes(q)).slice(0, 100);
  const amount = Number(text) || 0;
  const most = Math.min(balance, 100000);
  const title = to ? t('giftTo', { name: to.display_name }) : t('coinsSend');

  async function send(e) {
    e.preventDefault();
    if (busy || amount < 1 || amount > most) return;
    setBusy(true);
    const { error } = await supabase.rpc('send_coins', { p_to: to.id, p_amount: amount, p_note: note.trim(), p_request: request.current });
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
            <input className="input" placeholder={t('searchWord')} aria-label={t('searchWord')} value={query} onChange={(e) => setQuery(e.target.value)} />
            <div className="send-list">
              {failed && <LoadFailed error={failed} onRetry={load} />}
              {!failed && !friends && <p className="muted small">{t('loading')}</p>}
              {friends && rows.length === 0 && <p className="muted small">{t('coinsNoFriends')}</p>}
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
            <button className="btn primary" disabled={busy || amount < 1 || amount > most}>{amount > 0 ? t('giftGive', { n: t.num(amount) }) : t('send')}</button>
          </form>
        )}
      </div>
    </div>
  );
}
