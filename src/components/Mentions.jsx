import { Fragment, forwardRef, useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { Avatar, NameBadges } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import { useT } from '../lib/i18n.jsx';
import { emojify } from '../lib/emoji.jsx';
import { sameSiteHash, tokenize } from '../lib/richText.js';
import { knowNames, mentionName, useMentionNames } from '../lib/mentionNames.js';
import { sharedGroup } from '../lib/groupCard.js';
import { porchLabel } from '../lib/porchLinks.js';
import { fitting, typingName, withoutName } from '../lib/mentioning.js';

// Shows text with @mentions, #hashtags and web addresses as links.
// The database decides who is really mentioned (and notified) and which tags a
// post has; this only makes them clickable.
export function MentionText({ text }) {
  useMentionNames();
  if (!text) return null;
  return tokenize(text).map((part, i) => {
    if (part.type === 'mention') {
      // "@everyone" is nobody's profile
      if (part.username === 'everyone') return <Fragment key={i}>{part.value}</Fragment>;
      return <a key={i} className="mention" href={`#/u/${encodeURIComponent(part.username)}`}>{emojify(mentionName(part.username) || part.value)}</a>;
    }
    if (part.type === 'tag') {
      return <a key={i} className="tag-link" href={`#/tag/${encodeURIComponent(part.tag)}`}>{part.value}</a>;
    }
    if (part.type === 'url') {
      const group = sharedGroup(part.value); // its address says nothing: "Porch group chat"
      if (group) return <a key={i} className="text-link" href={`#/${group.type}/${group.id}`}>{porchLabel(part.value)}</a>;
      const inside = sameSiteHash(part.value);
      return inside
        ? <a key={i} className="text-link" href={inside}>{part.value}</a>
        : <a key={i} className="text-link" href={part.value} target="_blank" rel="noopener noreferrer nofollow ugc">{part.value}</a>;
    }
    return <Fragment key={i}>{emojify(part.value)}</Fragment>;
  });
}

// The people to choose from while typing "@name" (posts, comments and chats).
// What you typed so far is blue in their names.
export function MentionList({ people, query, active = -1, onPick }) {
  const t = useT();
  const box = useRef(null);
  useEffect(() => { box.current?.querySelector('.on')?.scrollIntoView({ block: 'nearest' }); }, [active]);
  return (
    <div className="mention-list" role="listbox" ref={box}>
      {people.map((p, i) => {
        const typed = query && p.username.toLowerCase().startsWith(query.toLowerCase()) ? query.length + 1 : 0;
        const name = `@${p.username}`;
        return (
          <button type="button" key={p.id} role="option" aria-selected={i === active} className={i === active ? 'on' : ''}
            onMouseDown={(e) => e.preventDefault()} onClick={() => onPick(p)}>
            {p.id === 'chat-everyone' ? <span className="mention-all"><Icon name="people" size={20} /></span> : <Avatar profile={{ ...p, id: null }} size={36} />}
            <span className="grow">
              <strong>{p.display_name}<NameBadges profile={p} /></strong>
              <span className="muted">{typed > 0 && <b>{name.slice(0, typed)}</b>}{name.slice(typed)}</span>
            </span>
            {p.is_friend && <span className="muted small">{t('ma_friend')}</span>}
          </button>
        );
      })}
    </div>
  );
}

const unique = (people) => people.filter((p, i) => people.findIndex((x) => x.id === p.id) === i);

// A textarea (or input) that suggests people while you type "@name".
// Friends come first; people who blocked you, or you them, are never suggested.
// nearby: the people of this conversation (who commented), offered before the server answers.
export const MentionInput = forwardRef(function MentionInput({ value, onChange, as = 'textarea', chatId = null, nearby = [], ...rest }, outerRef) {
  const innerRef = useRef(null);
  const ref = outerRef || innerRef;
  const [list, setList] = useState([]);
  const [active, setActive] = useState(0);
  const [cursor, setCursor] = useState(0);
  const before = value.slice(0, cursor);
  const chosen = useRef(new Set()); // picked from the list: a whole name, so no list for it again
  const typed = typingName(value, cursor);
  const query = typed !== null && chosen.current.has(typed.toLowerCase()) ? null : typed;
  const near = useRef(nearby);
  near.current = nearby;

  useEffect(() => {
    if (query === null) { setList([]); return; }
    let stale = false;
    // who still fits stays in sight while the server looks: the list never goes away between two letters
    setList((now) => fitting(query, unique([...near.current, ...now])).slice(0, 12));
    setActive(0);
    const id = setTimeout(async () => {
      const { data } = await supabase.rpc('mention_suggestions', { p_query: query, p_chat: chatId, p_limit: 6 });
      if (!stale && data) setList(unique([...fitting(query, near.current).map((n) => data.find((p) => p.id === n.id) || n), ...data]).slice(0, 12));
    }, 180);
    return () => { stale = true; clearTimeout(id); };
  }, [query, chatId]);

  function pick(p) {
    const start = before.length - query.length - 1;
    const next = `${value.slice(0, start)}@${p.username} ${value.slice(cursor).replace(/^ /, '')}`;
    onChange({ target: { value: next } });
    setList([]);
    chosen.current.add(p.username.toLowerCase());
    knowNames([p]);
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
    <div className={`mention-wrap ${as === 'input' ? 'up' : ''}`}>
      {list.length > 0 && query !== null && (
        <MentionList people={list} query={query} active={active} onPick={pick} />
      )}
      <Tag
        {...rest}
        ref={ref}
        value={value}
        onChange={(e) => {
          const at = e.target.selectionStart ?? e.target.value.length;
          // Backspace right behind a whole name takes all of it
          const cut = withoutName(value, e.target.value, at, (u) => chosen.current.has(u));
          if (!cut) { onChange(e); setCursor(at); return; }
          onChange({ target: { value: cut.text } });
          setCursor(cut.cursor);
          requestAnimationFrame(() => ref.current?.setSelectionRange(cut.cursor, cut.cursor));
        }}
        onSelect={(e) => setCursor(e.target.selectionStart ?? 0)}
        onKeyDown={onKeyDown}
      />
    </div>
  );
});
