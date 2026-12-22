import { Fragment, forwardRef, useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { Avatar } from './Bits.jsx';
import { emojify } from '../lib/emoji.jsx';
import { sameSiteHash, tokenize } from '../lib/richText.js';

// Shows text with @mentions, #hashtags and web addresses as links.
// The database decides who is really mentioned (and notified) and which tags a
// post has; this only makes them clickable.
export function MentionText({ text }) {
  if (!text) return null;
  return tokenize(text).map((part, i) => {
    if (part.type === 'mention') {
      return <a key={i} className="mention" href={`#/u/${encodeURIComponent(part.username)}`}>{part.value}</a>;
    }
    if (part.type === 'tag') {
      return <a key={i} className="mention" href={`#/tag/${encodeURIComponent(part.tag)}`}>{part.value}</a>;
    }
    if (part.type === 'url') {
      const inside = sameSiteHash(part.value);
      return inside
        ? <a key={i} className="text-link" href={inside}>{part.value}</a>
        : <a key={i} className="text-link" href={part.value} target="_blank" rel="noopener noreferrer nofollow ugc">{part.value}</a>;
    }
    return <Fragment key={i}>{emojify(part.value)}</Fragment>;
  });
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
