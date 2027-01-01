import { useEffect, useRef, useState } from 'react';
import { useT } from '../lib/i18n.jsx';
import { Icon } from './Icons.jsx';
import { purchaseStep, tilt } from '../lib/motion.js';

// Keep the hit target fixed. Only the label follows a fine pointer.
function magnet(e) {
  if (e.pointerType !== 'mouse') return;
  const el = e.currentTarget;
  const r = el.getBoundingClientRect();
  el.style.setProperty('--pull-x', Math.max(-4, Math.min(4, (e.clientX - r.left - r.width / 2) * .09)) + 'px');
  el.style.setProperty('--pull-y', Math.max(-2, Math.min(2, (e.clientY - r.top - r.height / 2) * .12)) + 'px');
}

export function useShopTilt(ready) {
  const ref = useRef(null);
  useEffect(() => {
    const root = ref.current;
    if (!root) return;
    const media = matchMedia('(prefers-reduced-motion: reduce)');
    let y = window.scrollY, time = performance.now(), reset;
    function scroll() {
      if (media.matches) return;
      const now = performance.now();
      root.style.setProperty('--lean-card', tilt(window.scrollY - y, now - time) + 'deg');
      y = window.scrollY;
      time = now;
      clearTimeout(reset);
      reset = setTimeout(() => root.style.removeProperty('--lean-card'), 90);
    }
    window.addEventListener('scroll', scroll, { passive: true });
    return () => { window.removeEventListener('scroll', scroll); clearTimeout(reset); };
  }, [ready]);
  return ref;
}

// The click is the only commit point. Holding never submits on a timer.
// Two buttons that stay where they are, only their words change (the same in ShopBuy.kt).
export function ShopBuy({ price, busy, enough, onBuy, onGive }) {
  const t = useT();
  const press = useRef(null);
  const [review, setReview] = useState(false);
  const asked = useRef(0);
  const label = price ? t(review ? 'shopYesBuy' : 'shopBuy', { n: t.num(price) }) : t('shopGetFree');
  function cancel(e) {
    press.current = null;
    e.currentTarget.removeAttribute('data-holding');
  }
  function start(e) {
    if (!e.isPrimary || e.button !== 0) return cancel(e);
    if (!price || review) return;
    press.current = { id: e.pointerId, start: e.timeStamp };
    e.currentTarget.dataset.holding = 'true';
  }
  function leave(e) {
    // Touch browsers may dispatch pointerleave between pointerup and click.
    if (press.current?.elapsed == null) cancel(e);
  }
  function release(e) {
    const p = press.current;
    if (p?.id !== e.pointerId) return;
    const r = e.currentTarget.getBoundingClientRect();
    if (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) return cancel(e);
    p.elapsed = e.timeStamp - p.start;
    e.currentTarget.removeAttribute('data-holding');
  }
  function activate(e) {
    const action = purchaseStep(price, review, e.detail ? press.current?.elapsed : 0);
    cancel(e);
    if (busy) return;
    if (action === 'review') { setReview(true); asked.current = e.timeStamp; }
    else if (!review || e.timeStamp - asked.current > 350) onBuy(); // a quick double tap isn't a yes
  }
  return <>
    <button type="button" className="btn primary motion-buy" disabled={!enough} aria-busy={busy}
      onPointerDown={start} onPointerUp={release} onPointerLeave={leave} onPointerCancel={cancel} onBlur={cancel}
      onClick={activate} onPointerMove={magnet}>
      <span key={busy ? 2 : review ? 1 : 0}>{busy ? t('shopBuying') : label}</span>
    </button>
    <button type="button" className="btn" disabled={busy || (!review && !enough)} onClick={() => (review ? setReview(false) : onGive())}>{review && !busy ? t('notNow') : <><Icon name="gift" size={18} /> {t('shopGive')}</>}</button>
  </>;
}

/** What you look at, with a little jump and light around it the moment it becomes yours. */
export function JustBought({ yes, children }) {
  return <div className={yes ? 'just-bought' : undefined}>{children}{yes && <div className="sparks" aria-hidden="true">{Array.from({ length: 18 }, (_, i) => <i key={i} style={{ '--x': `${Math.round(Math.cos(i * 2.4) * (24 + (i % 5) * 6))}cqw`, '--y': `${Math.round(Math.sin(i * 2.4) * (60 + (i % 5) * 16))}px`, '--c': ['#e0a100', '#ffe08a', '#7cc4ff', '#ff9ec4'][i % 4] }} />)}</div>}</div>;
}
