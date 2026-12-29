import { useEffect, useRef, useState } from 'react';
import { useT } from '../lib/i18n.jsx';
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
export function ShopBuy({ price, busy, enough, onBuy }) {
  const t = useT();
  const press = useRef(null);
  const [review, setReview] = useState(false);
  const label = price ? t('shopBuy', { n: t.num(price) }) : t('shopGetFree');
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
    if (action === 'review') setReview(true);
    else { setReview(false); onBuy(); }
  }
  return <>
    <button type="button" className="btn primary motion-buy" disabled={busy || !enough} aria-busy={busy}
      onPointerDown={start} onPointerUp={release} onPointerLeave={leave} onPointerCancel={cancel} onBlur={cancel}
      onClick={activate} onPointerMove={magnet}>
      <span>{busy ? t('loading') : review ? t('confirm') + ' · ' + label : label}</span>
    </button>
    {price > 0 && !busy && (review
      ? <button type="button" className="btn" onClick={() => setReview(false)}>{t('cancel')}</button>
      : enough && <p className="small muted center">{t('shopHoldHint')}</p>)}
  </>;
}
