import { useEffect, useMemo, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { createPortal } from 'react-dom';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { setLook } from '../lib/looks.js';
import { styleQueue } from '../lib/styleQueue.js';
import { loadShop } from '../lib/shop.js';
import { LoadFailed } from './Bits.jsx';
import { ItemPicture, Preview, wornItems } from './CoinShop.jsx';
import { BubbleWords } from './WornBubble.jsx';
import { Icon } from './Icons.jsx';

const KINDS = ['frame', 'font', 'name', 'profile', 'effect', 'bubble']; // a chat theme belongs to a chat

/** Your style: put on and take off what you have from the shop, from your own profile. [shopLink]: show the way to the shop. */
export default function MyStyle({ onClose, shopLink = true }) {
  const t = useT();
  const { me } = useApp();
  const [shop, setShop] = useState(null);
  const [error, setError] = useState(null);
  const queue = useMemo(styleQueue, [me.id]);

  async function load() {
    const current = queue.beginRead();
    try {
      const { data, error: e } = await loadShop();
      if (!current()) return;
      if (e) throw e;
      setShop(data); setLook(me.id, data.wears, data.items); setError(null);
    } catch (e) {
      if (current()) setError(e);
    }
  }
  useEffect(() => { load(); }, [me.id]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    const key = (e) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  }, [onClose]);

  function wear(kind, item) {
    if ((shop.wears[kind] || null) === (item?.id || null)) return;
    // shows at once, everywhere; the database has the last word
    const wears = { ...shop.wears };
    if (item) wears[kind] = item.id; else delete wears[kind];
    setShop({ ...shop, wears }); setLook(me.id, wears, shop.items);
    queue.save(
      () => supabase.rpc('wear_shop_item', { p_kind: kind, p_item: item?.id || null }),
      showError, load,
    );
  }

  const mine = shop?.items.filter((i) => i.owned && KINDS.includes(i.kind)) || [];
  // on the page itself: inside a profile with a theme (its own layer), the bottom bar would cover it
  return createPortal(
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card send-sheet shop-sheet my-style" onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label={t('myStyle')}>
        <div className="row">
          <h3 className="grow">{t('myStyle')}</h3>
          <button type="button" className="btn icon-only" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button>
        </div>
        {!shop && (error ? <LoadFailed error={error} onRetry={load} /> : <ListLoading />)}
        {shop && error && <LoadFailed error={error} onRetry={load} />}
        {shop && <Preview me={me} look={wornItems(shop)} />}
        {shop && wornItems(shop).bubble && <div className="my-bubble"><BubbleWords item={wornItems(shop).bubble} words={t('myStyleWrites')} /></div>}
        {shop && !mine.length && <p className="muted shop-about">{t('myStyleNone')}</p>}
        {KINDS.filter((k) => mine.some((i) => i.kind === k)).map((k) => (
          <section key={k}>
            <h4>{t(`shop_${k}`)}</h4>
            <div className="shop-grid" role="radiogroup" aria-label={t(`shop_${k}`)}>
              {[null, ...mine.filter((i) => i.kind === k)].map((i) => {
                const on = (shop.wears[k] || null) === (i?.id || null);
                return (
                  <button key={i?.id || ''} type="button" role="radio" aria-checked={on} className={`shop-item ${on ? 'on' : ''}`} onClick={() => wear(k, i)}>
                    {i ? <ItemPicture item={i} me={me} size={52} /> : <span className="no-style"><Icon name="close" size={18} /></span>}
                    <span className="shop-item-name">{i ? i.name : t('myStyleOff')}</span>
                  </button>
                );
              })}
            </div>
          </section>
        ))}
        {shop && shopLink && <a className="btn primary" href="#/shop">{t(mine.length ? 'myStyleMore' : 'myStyleShop')}</a>}
      </div>
    </div>,
    document.body,
  );
}
