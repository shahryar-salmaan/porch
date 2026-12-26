import { useEffect, useRef, useState } from 'react';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { Emoji } from '../lib/emoji.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { forMessages } from '../lib/chatReactions.js';
import { MAX_SET, saveReactionSet, useReactionSet, useUsual } from '../lib/reactions.js';
import { moveReaction, putReaction } from '../lib/reactionSet.js';
import { EmojiPane } from './EmojiPicker.jsx';
import { Icon } from './Icons.jsx';

// Your reactions, like Messenger: tap a place, then the emoji for it; drag to move one. It saves by itself.
export function ReactionsEditor() {
  const { me } = useApp();
  const t = useT();
  const usual = useUsual();
  const saved = forMessages(useReactionSet(me?.id), usual).map((r) => r.emoji);
  const [list, setList] = useState(null);
  const [at, setAt] = useState(null);
  const [drag, setDrag] = useState(null); // { from, to, x }
  const row = useRef(null);
  const start = useRef(null);
  const waiting = useRef(null); // { timer, id, list }: the last change, not saved yet
  const turn = useRef(Promise.resolve()); // one after the other, so the last change is the one that stays

  const store = (id, next) => {
    turn.current = turn.current.then(async () => {
      const error = await saveReactionSet(id, next);
      if (error) { setList(null); showError(error); }
    });
  };
  const flush = () => {
    const w = waiting.current;
    if (!w) return;
    clearTimeout(w.timer);
    waiting.current = null;
    store(w.id, w.list);
  };
  useEffect(() => flush, []); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { setList(null); setAt(null); }, [me?.id]);

  if (!me) return null;
  const shown = list || saved;
  const chosen = at !== null && at < shown.length ? at : null;

  function change(next) {
    setList(next);
    clearTimeout(waiting.current?.timer);
    waiting.current = { id: me.id, list: next, timer: setTimeout(flush, 700) };
  }
  function pick(e) {
    const next = putReaction(shown, at, e, MAX_SET);
    if (!next) return toast(t('rx_full'));
    setAt(next[1]);
    if (next[0] !== shown) change(next[0]);
  }
  function usualOnes() {
    clearTimeout(waiting.current?.timer);
    waiting.current = null;
    setList(null); setAt(null);
    store(me.id, null);
    toast(t('rx_back'));
  }
  const cell = () => row.current.getBoundingClientRect().width / MAX_SET;
  function move(e) {
    const s = start.current;
    if (!s || (!drag && Math.abs(e.clientX - s.x) < 8)) return;
    const x = e.clientX - s.x;
    setDrag({ from: s.i, x, to: Math.min(shown.length - 1, Math.max(0, Math.round(s.i + x / cell()))) });
  }
  function up() {
    const s = start.current;
    start.current = null;
    if (!s) return;
    if (!drag) return setAt(at === s.i ? null : s.i);
    setDrag(null);
    if (drag.to !== drag.from) { setAt(null); change(moveReaction(shown, drag.from, drag.to)); }
  }
  // while dragging the others make room
  const shift = (i) => {
    if (!drag) return undefined;
    if (i === drag.from) return { transform: `translateX(${drag.x}px) scale(1.15)`, zIndex: 1, transition: 'none' };
    const by = i > drag.from && i <= drag.to ? -100 : i < drag.from && i >= drag.to ? 100 : 0;
    return { transform: `translateX(${by}%)` };
  };

  return (
    <section className="card form">
      <h3>{t('rx_title')}</h3>
      <div className="rx-set" ref={row}>
        {shown.map((e, i) => (
          <button key={e} type="button" className={`rx-slot ${at === i ? 'on' : ''}`} style={shift(i)} aria-pressed={at === i}
            aria-label={t('rx_place', { n: i + 1, emoji: e })}
            onPointerDown={(ev) => { if (ev.button) return; ev.currentTarget.setPointerCapture(ev.pointerId); start.current = { i, x: ev.clientX }; }}
            onPointerMove={move} onPointerUp={up} onPointerCancel={() => { start.current = null; setDrag(null); }}
            onKeyDown={(ev) => { if (ev.key === 'Enter' || ev.key === ' ') { ev.preventDefault(); setAt(at === i ? null : i); } }}>
            <Emoji e={e} />
          </button>
        ))}
        {shown.length < MAX_SET && (
          <button type="button" className={`rx-slot rx-add ${at === shown.length ? 'on' : ''}`} aria-label={t('rx_add')}
            onClick={() => setAt(at === shown.length ? null : shown.length)}><Icon name="plus" size={20} /></button>
        )}
      </div>
      <span className="rx-first muted" aria-hidden="true">{t('rx_first')}</span>
      <div className="rx-do">
        <span className="grow small muted">{t(at !== null ? 'rx_pick' : 'rx_tap')}</span>
        {chosen > 0 && <button type="button" className="btn small" onClick={() => { change(moveReaction(shown, chosen, 0)); setAt(0); }}>{t('rx_makeQuick')}</button>}
        {chosen !== null && shown.length > 1 && <button type="button" className="btn small danger" onClick={() => { change(shown.filter((_, i) => i !== chosen)); setAt(null); }}>{t('remove')}</button>}
        {at === null && !(usual && !list) && <button type="button" className="btn small" onClick={usualOnes}>{t('rx_reset')}</button>}
      </div>
      <EmojiPane onPick={pick} />
      <p className="muted small">{t('rx_hint')}</p>
    </section>
  );
}
