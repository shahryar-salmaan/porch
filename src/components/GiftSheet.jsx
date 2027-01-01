import { useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { Avatar, NameBadges } from './Bits.jsx';
import { Icon } from './Icons.jsx';

/** Coins on a post (update 098): give some to its author, or, on your own post, see who gave. */
export function GiftSheet({ post, mine, onTotal, onClose }) {
  const t = useT();
  const [info, setInfo] = useState(null);
  const [failed, setFailed] = useState(false);
  const [amount, setAmount] = useState('');
  const [busy, setBusy] = useState(false);
  const request = useRef(crypto.randomUUID()); // trying again can't give twice
  const total = useRef(onTotal);
  total.current = onTotal;
  useEffect(() => {
    let alive = true;
    supabase.rpc('post_gift_info', { p_post: post.id }).then(({ data, error }) => {
      if (!alive) return;
      if (error) { setFailed(true); showError(error); } else { setInfo(data); total.current(data.coins); }
    });
    return () => { alive = false; };
  }, [post.id]);

  const n = Number(amount) || 0;
  async function give(e) {
    e.preventDefault();
    setBusy(true);
    const { data, error } = await supabase.rpc('gift_post', { p_post: post.id, p_amount: n, p_request: request.current });
    setBusy(false);
    if (error) return showError(error);
    onTotal(data.coins);
    toast(t('giftDone', { name: post.author.display_name, n }));
    onClose();
  }

  const title = mine ? t('giftYours') : t('giftTo', { name: post.author.display_name });
  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card gift-sheet" onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label={title}>
        <div className="row">
          <h3 className="grow">{title}</h3>
          <button className="btn icon-only" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button>
        </div>
        {!info && !failed && <p className="muted small">{t('loading')}</p>}
        {info && mine && (
          <>
            <p className="muted small">{t('giftOnlyYou', { n: info.coins })}</p>
            {info.givers.map((g) => (
              <a key={g.id} className="send-row" href={`#/u/${g.username}`}>
                <Avatar profile={g} size={42} />
                <div className="grow send-who"><strong>{g.display_name} <NameBadges profile={g} /></strong><span className="muted small">@{g.username}</span></div>
                <strong>{t.num(g.amount)}</strong>
              </a>
            ))}
          </>
        )}
        {info && !mine && (
          <form onSubmit={give}>
            <p className="muted small">{info.balance > 0 ? t('giftHave', { n: info.balance }) : t('giftNone')}</p>
            <label className="gift-any"><Icon name="coins" size={26} />
              <input inputMode="numeric" value={amount} placeholder={t('giftAny')} aria-label={t('giftAny')} autoFocus onChange={(e) => setAmount(e.target.value.replace(/[^0-9]/g, '').replace(/^0+/, '').slice(0, 10))} />
            </label>
            <div className="gift-amounts quick">
              {[10, 50, 100, 500].map((q) => (
                <button key={q} type="button" aria-pressed={n === q} className={n === q ? 'on' : ''} disabled={busy || q > info.balance} onClick={() => setAmount(String(q))}>{q}</button>
              ))}
            </div>
            <button className="btn primary" disabled={busy || n < 1 || n > info.balance}>{n ? t('giftGive', { n }) : t('giftCoins')}</button>
            <p className="muted small">{t('giftPrivacy')}</p>
          </form>
        )}
      </div>
    </div>
  );
}
