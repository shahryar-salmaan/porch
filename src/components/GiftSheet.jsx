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
  const [amount, setAmount] = useState(10);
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

  async function give() {
    setBusy(true);
    const { data, error } = await supabase.rpc('gift_post', { p_post: post.id, p_amount: amount, p_request: request.current });
    setBusy(false);
    if (error) return showError(error);
    onTotal(data.coins);
    toast(t('giftDone', { name: post.author.display_name, n: amount }));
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
          <>
            <p className="muted small">{info.balance > 0 ? t('giftHave', { n: info.balance }) : t('giftNone')}</p>
            <div className="gift-amounts" role="radiogroup" aria-label={t('giftCoins')}>
              {[5, 10, 25, 50].map((n) => (
                <button key={n} type="button" role="radio" aria-checked={amount === n && n <= info.balance} className={amount === n && n <= info.balance ? 'on' : ''}
                  disabled={busy || n > info.balance} onClick={() => setAmount(n)}><Icon name="coins" size={22} /> {n}</button>
              ))}
            </div>
            <button type="button" className="btn primary" disabled={busy || amount > info.balance} onClick={give}>{t('giftGive', { n: amount })}</button>
            <p className="muted small">{t('giftPrivacy')}</p>
          </>
        )}
      </div>
    </div>
  );
}
