import { useCallback, useEffect, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError } from '../lib/feedback.jsx';
import { Icon } from './Icons.jsx';
import { StoryViewer } from './Stories.jsx';

// Story highlights on a profile (database update 061): old stories kept in named groups.
// Each story keeps its own audience, so people only see the ones they were allowed to.
export default function HighlightsRow({ profile, isMe, given = null }) {
  const t = useT();
  const { version } = useApp();
  const [list, setList] = useState(given);
  const [viewing, setViewing] = useState(null);   // { stories }
  const [editing, setEditing] = useState(null);   // null, 'new' or a highlight

  const load = useCallback(async () => {
    const { data, error } = await supabase.rpc('profile_highlights', { p_profile: profile.id });
    setList(error ? [] : data || []);   // quietly nothing before update 061
  }, [profile.id]);
  useEffect(() => { if (given) setList(given); else load(); }, [load, version, given]);

  async function open(h) {
    const { data, error } = await supabase.rpc('highlight_stories', { p_highlight: h.id });
    if (error) return showError(error);
    if (!data?.length) return isMe ? setEditing(h) : null;
    setViewing({ stories: data.map((s) => ({ ...s, seen: true, author: profile })) });
  }

  if (!list || (!list.length && !isMe)) return null;
  return (
    <section className="highlights-row" aria-label={t('highlights')}>
      {isMe && (
        <button type="button" className="highlight-item" onClick={() => setEditing('new')}>
          <span className="highlight-cover new"><Icon name="plus" size={24} /></span>
          <span className="strip-name">{t('newHighlight')}</span>
        </button>
      )}
      {list.map((h) => (
        <div key={h.id} className="highlight-item">
          <button type="button" className="highlight-cover" onClick={() => open(h)} aria-label={h.title}
            style={{ background: h.cover_image ? `center / cover url("${h.cover_image}")` : h.cover_bg || 'var(--accent-soft)' }}>
            {!h.cover_image && <span className="highlight-text">{h.cover_text}</span>}
          </button>
          <span className="strip-name">
            {h.title}
            {isMe && <button type="button" className="icon-btn small" aria-label={t('editHighlight', { name: h.title })} onClick={() => setEditing(h)}><Icon name="edit" size={13} /></button>}
          </span>
        </div>
      ))}
      {viewing && <StoryViewer groups={[{ profile, stories: viewing.stories }]} start={0} onClose={() => { setViewing(null); load(); }} />}
      {editing && <HighlightEditor highlight={editing === 'new' ? null : editing} onClose={() => { setEditing(null); load(); }} />}
    </section>
  );
}

// Make or change a highlight: a name and your stories to keep in it (from all your old stories).
function HighlightEditor({ highlight, onClose }) {
  const t = useT();
  const { me } = useApp();
  const [title, setTitle] = useState(highlight?.title || '');
  const [stories, setStories] = useState(null);
  const [chosen, setChosen] = useState(new Set());
  const [was, setWas] = useState(new Set());
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    (async () => {
      const [mine, inIt] = await Promise.all([
        supabase.from('stories').select('id, image_url, text_body, bg, created_at').eq('profile_id', me.id)
          .order('created_at', { ascending: false }).limit(200),
        highlight ? supabase.from('story_highlight_items').select('story_id').eq('highlight_id', highlight.id) : Promise.resolve({ data: [] }),
      ]);
      if (mine.error) showError(mine.error);
      setStories(mine.data || []);
      const ids = new Set((inIt.data || []).map((r) => r.story_id));
      setChosen(ids);
      setWas(ids);
    })();
  }, [me.id, highlight]);

  const toggle = (id) => setChosen((old) => { const n = new Set(old); n.has(id) ? n.delete(id) : n.add(id); return n; });

  async function save() {
    const name = title.trim();
    if (!name || !chosen.size) return;
    setBusy(true);
    try {
      let id = highlight?.id;
      if (!id) {
        const { data, error } = await supabase.from('story_highlights').insert({ profile_id: me.id, title: name }).select('id').single();
        if (error) throw error;
        id = data.id;
      } else if (name !== highlight.title) {
        const { error } = await supabase.from('story_highlights').update({ title: name }).eq('id', id);
        if (error) throw error;
      }
      const add = [...chosen].filter((s) => !was.has(s)).map((s) => ({ highlight_id: id, story_id: s }));
      const drop = [...was].filter((s) => !chosen.has(s));
      if (add.length) { const { error } = await supabase.from('story_highlight_items').insert(add); if (error) throw error; }
      if (drop.length) { const { error } = await supabase.from('story_highlight_items').delete().eq('highlight_id', id).in('story_id', drop); if (error) throw error; }
      onClose();
    } catch (e) {
      showError(e, e?.code === '42P01' ? t('needUpdate061') : null);
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    if (!(await ask(t('deleteHighlightAsk'), { danger: true }))) return;
    const { error } = await supabase.from('story_highlights').delete().eq('id', highlight.id);
    if (error) return showError(error);
    onClose();
  }

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card send-sheet" role="dialog" aria-label={highlight ? t('editHighlightTitle') : t('newHighlight')} onClick={(e) => e.stopPropagation()}>
        <div className="row between">
          <h3>{highlight ? t('editHighlightTitle') : t('newHighlight')}</h3>
          <button type="button" className="icon-btn" aria-label={t('close')} onClick={onClose}><Icon name="close" size={20} /></button>
        </div>
        <input className="input" value={title} maxLength={30} placeholder={t('highlightName')} onChange={(e) => setTitle(e.target.value)} />
        <p className="muted small">{t('highlightPick')}</p>
        {stories === null && <ListLoading />}
        {stories?.length === 0 && <p className="muted small">{t('noOldStories')}</p>}
        <div className="highlight-grid">
          {stories?.map((s) => (
            <button key={s.id} type="button" className={`highlight-pick ${chosen.has(s.id) ? 'on' : ''}`} aria-pressed={chosen.has(s.id)}
              onClick={() => toggle(s.id)}
              style={{ background: s.image_url ? `center / cover url("${s.image_url}")` : s.bg }}>
              {!s.image_url && <span className="highlight-text">{s.text_body.slice(0, 40)}</span>}
              <span className="highlight-date">{t.date(s.created_at)}</span>
              {chosen.has(s.id) && <span className="highlight-check"><Icon name="check" size={16} /></span>}
            </button>
          ))}
        </div>
        <div className="row between">
          {highlight ? <button type="button" className="btn small danger" onClick={remove}>{t('deleteHighlight')}</button> : <span />}
          <button type="button" className="btn primary" disabled={busy || !title.trim() || !chosen.size} onClick={save}>{busy ? t('saving') : t('save')}</button>
        </div>
      </div>
    </div>
  );
}
