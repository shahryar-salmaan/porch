import { Fragment, forwardRef, useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { Avatar } from './Bits.jsx';
import { emojify } from '../lib/emoji.jsx';

const MENTION = /(?<![\w@.])(@[a-z0-9][a-z0-9._-]{1,18}[a-z0-9])/gi;

// Shows text with @mentions as links to the person's profile.
// The database decides who is really mentioned (and notified); this only makes names clickable.
export function MentionText({ text }) {
  if (!text) return null;
  return text.split(MENTION).map((part, i) =>
    i % 2 === 1 ? (
      <a key={i} className="mention" href={`#/u/${encodeURIComponent(part.slice(1).toLowerCase())}`}>{part}</a>
    ) : (
      <Fragment key={i}>{emojify(part)}</Fragment>
    ),
  );
}

// A textarea (or input) that suggests people while you type "@name".
// Friends come first; people who blocked you, or you them, are never suggested.
export const MentionInput = forwardRef(function MentionInput({ value, onChange, as = 'textarea', chatId = null, ...rest }, outerRef) {
  const innerRef = useRef(null);
  const ref = outerRef || innerRef;
  const [list, setList] = useState([]);
  const [active, setActive] = useState(0);
  const [cursor, setCursor] = useState(0);
  const before = value.slice(0, cursor);
  const match = /(^|\s)@([a-z0-9._-]{0,20})$/i.exec(before);
  const query = match ? match[2] : null;

  useEffect(() => {
    if (query === null) { setList([]); return; }
    let stale = false;
    const id = setTimeout(async () => {
      const { data } = await supabase.rpc('mention_suggestions', { p_query: query, p_chat: chatId, p_limit: 6 });
      if (!stale) { setList(data || []); setActive(0); }
    }, 200);
    return () => { stale = true; clearTimeout(id); };
  }, [query, chatId]);

  function pick(p) {
    const start = before.length - query.length - 1;
    const next = `${value.slice(0, start)}@${p.username} ${value.slice(cursor)}`;
    onChange({ target: { value: next } });
    setList([]);
    const pos = start + p.username.length + 2;
    requestAnimationFrame(() => { ref.current?.focus(); ref.current?.setSelectionRange(pos, pos); setCursor(pos); });
  }

  function onKeyDown(e) {
    if (list.length && query !== null) {
      if (e.key === 'ArrowDown') { e.preventDefault(); setActive((a) => (a + 1) % list.length); return; }
      if (e.key === 'ArrowUp') { e.preventDefault(); setActive((a) => (a - 1 + list.length) % list.length); return; }
      if (e.key === 'Enter' || e.key === 'Tab') { e.preventDefault(); pick(list[active]); return; }
      if (e.key === 'Escape') { setList([]); return; }
    }
    rest.onKeyDown?.(e);
  }

  const Tag = as;
  return (
    <div className="mention-wrap">
      {list.length > 0 && query !== null && (
        <div className="mention-list" role="listbox">
          {list.map((p, i) => (
            <button type="button" key={p.id} role="option" aria-selected={i === active} className={i === active ? 'on' : ''}
              onMouseDown={(e) => e.preventDefault()} onClick={() => pick(p)}>
              <Avatar profile={{ ...p, id: null }} size={22} /> {p.display_name} <span className="muted small">@{p.username}</span>
            </button>
          ))}
        </div>
      )}
      <Tag
        {...rest}
        ref={ref}
        value={value}
        onChange={(e) => { onChange(e); setCursor(e.target.selectionStart ?? e.target.value.length); }}
        onSelect={(e) => setCursor(e.target.selectionStart ?? 0)}
        onKeyDown={onKeyDown}
      />
    </div>
  );
});
