import { useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useT } from '../lib/i18n.jsx';
import { EMOJI_GROUPS } from '../lib/emojiData.js';
import { useReactionSet } from '../lib/reactions.js';
import { Emoji } from '../lib/emoji.jsx';

// Every emoji, like Messenger's "+" in the reaction bar: search, your reactions (with a
// link to change them), the ones you used lately, then all of them by group.
// `selected` is the emoji you reacted with already (picking it again takes it off).
const RECENT_KEY = 'porch.recentEmojis';
const ALL = EMOJI_GROUPS.flatMap((g) => g.emojis);

function readRecent() {
  try { const r = JSON.parse(localStorage.getItem(RECENT_KEY) || '[]'); return Array.isArray(r) ? r : []; } catch { return []; }
}

export function EmojiPicker({ meId, selected, onPick, onClose }) {
  const t = useT();
  const mine = useReactionSet(meId).map((r) => r.emoji);
  const [query, setQuery] = useState('');
  const [active, setActive] = useState(EMOJI_GROUPS[0].key);
  const recent = useMemo(() => readRecent().filter((e) => !mine.includes(e)).slice(0, 16), []); // eslint-disable-line react-hooks/exhaustive-deps
  const body = useRef(null);
  const input = useRef(null);

  useEffect(() => {
    // type to search straight away with a keyboard; on phones don't pop the keyboard up
    if (window.matchMedia?.('(pointer: fine)').matches) input.current?.focus({ preventScroll: true });
    const esc = (e) => { if (e.key === 'Escape') onClose(); };
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [onClose]);

  const words = query.toLowerCase().split(/\s+/).filter(Boolean);
  const results = words.length
    ? [...new Set(ALL.filter(([e, n]) => words.every((w) => n.includes(w) || e === w)).map(([e]) => e))]
    : null;

  function pick(e) {
    localStorage.setItem(RECENT_KEY, JSON.stringify([e, ...readRecent().filter((x) => x !== e)].slice(0, 16)));
    onClose();
    onPick(e);
  }

  // Which group is in view, for the tabs.
  function onScroll() {
    const top = body.current.getBoundingClientRect().top;
    let cur = EMOJI_GROUPS[0].key;
    for (const g of EMOJI_GROUPS) {
      const el = body.current.querySelector(`[data-group="${g.key}"]`);
      if (el && el.getBoundingClientRect().top - top <= 8) cur = g.key;
    }
    setActive(cur);
  }
  const jump = (key) => body.current.querySelector(`[data-group="${key}"]`)?.scrollIntoView({ block: 'start' });

  const grid = (list) => (
    <div className="ep-grid">
      {list.map((e) => (
        <button key={e} type="button" className={e === selected ? 'on' : ''} onClick={() => pick(e)}><Emoji e={e} /></button>
      ))}
    </div>
  );

  return createPortal(
    <div className="sheet-backdrop ep-backdrop" onClick={onClose}>
      <div className="sheet card ep-sheet" role="dialog" aria-label={t('ep_title')} onClick={(e) => e.stopPropagation()}>
        <div className="ep-search">
          <input ref={input} type="search" value={query} placeholder={t('ep_search')} aria-label={t('ep_search')}
            onChange={(e) => setQuery(e.target.value)} />
        </div>
        {!results && (
          <div className="ep-tabs" role="tablist">
            {EMOJI_GROUPS.map((g) => (
              <button key={g.key} type="button" role="tab" aria-selected={active === g.key} title={t(`ep_${g.key}`)}
                className={active === g.key ? 'on' : ''} onClick={() => jump(g.key)}>{g.emojis[0][0]}</button>
            ))}
          </div>
        )}
        <div className="ep-body" ref={body} onScroll={results ? undefined : onScroll}>
          {results ? (
            results.length ? grid(results) : <p className="muted small ep-none">{t('ep_none')}</p>
          ) : (
            <>
              <div className="ep-head">
                <span>{t('rx_title')}</span>
                <a href="#/settings/appearance" onClick={onClose}>{t('ep_customize')}</a>
              </div>
              {grid(mine)}
              {recent.length > 0 && <><div className="ep-head">{t('ep_recent')}</div>{grid(recent)}</>}
              {EMOJI_GROUPS.map((g) => (
                <section key={g.key} data-group={g.key}>
                  <div className="ep-head">{t(`ep_${g.key}`)}</div>
                  {grid(g.emojis.map(([e]) => e))}
                </section>
              ))}
            </>
          )}
        </div>
      </div>
    </div>,
    document.body,
  );
}
