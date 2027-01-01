import { useEffect, useMemo, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { Avatar, NameBadges } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import { VoicePlayer } from './Voice.jsx';
import { isVoice } from '../lib/voiceWave.js';
import { photosOf } from '../lib/forward.js';
import { useAttachment } from '../lib/attachment.js';
import { loadMyChats } from '../lib/util.js';
import { copyChatPhoto, uploadVoice } from '../lib/chatActions.js';
import { voiceBlob } from '../lib/voicePlayback.js';

// Sending a post to a friend: the chat gets a message holding the post's link,
// and chats show that link as a small preview of the post. Whether the person
// may see the post is still decided by the database when the preview loads.

export function postLink(id) {
  return `${window.location.origin}${window.location.pathname}#/p/${id}`;
}

/** The post id when a whole message is just a link to a Porch post, else null. */
export function sharedPostId(body) {
  const m = /^https?:\/\/\S+\/#\/p\/(\d+)$/.exec((body || '').trim());
  return m ? Number(m[1]) : null;
}

// One message as a row of the other chat, its photos and voice copied there.
async function forwardRow(m, meId, chatId) {
  const voice = isVoice(m) ? await uploadVoice(meId, await voiceBlob(m.audio_url), chatId) : null;
  const [photo, ...more] = await Promise.all(photosOf(m).map((ref) => copyChatPhoto(ref, meId, chatId)));
  return { chat_id: chatId, sender_id: meId, body: voice ? '' : String(m.body || '').slice(0, 4000), forwarded: true,
    ...(photo ? { image_url: photo, additional_image_urls: more } : {}), ...(voice ? { audio_url: voice, audio_ms: m.audio_ms, audio_wave: m.audio_wave } : {}) };
}

// Also forwards messages (instead of a post), oldest first: their words, photos or voice, copied into the other chat.
export function SendPostSheet({ post, messages = [], onClose }) {
  const message = messages.length === 1 ? messages[0] : null;
  const gone = useRef({}); // how many of them each chat has already: after a failure "Send" goes on there, so nothing arrives twice
  const t = useT();
  const { me, rel } = useApp();
  const [chats, setChats] = useState(null);
  const [friends, setFriends] = useState([]);
  const [query, setQuery] = useState('');
  const [note, setNote] = useState('');
  const [sent, setSent] = useState({}); // key -> 'sending' | 'sent'

  useEffect(() => {
    loadMyChats(`${me.id}:send`).then(({ data }) => setChats(data || []));
    const ids = [...rel.friends];
    if (ids.length) {
      supabase.from('profiles').select('id, username, display_name, avatar_url, verified, is_bot').in('id', ids.slice(0, 500))
        .then(({ data }) => setFriends(data || []));
    }
  }, [rel.friends]);

  // Recent chats first, then friends you have no chat with yet.
  const rows = useMemo(() => {
    const list = (chats || []).map((c) => ({
      key: `c-${c.id}`,
      chatId: c.id,
      name: c.kind === 'group' ? c.name || t('group') : c.other_id === me.id ? t('nameYou', { name: c.other_name }) : c.other_nickname || c.other_name || c.other_username || '',
      sub: c.kind === 'group' ? t('groupChat') : `@${c.other_username || ''}`,
      avatar: c.kind === 'group' ? { display_name: c.name || 'G', avatar_url: c.avatar_url } : { display_name: c.other_name || '', avatar_url: c.other_avatar, verified: c.other_verified },
      otherId: c.other_id,
    }));
    const inChat = new Set(list.map((r) => r.otherId).filter(Boolean));
    if (chats && !inChat.has(me.id)) list.push({ key: `f-${me.id}`, profileId: me.id, name: t('nameYou', { name: me.display_name }), sub: t('messageYourself'), avatar: me });
    for (const f of friends) {
      if (inChat.has(f.id) || f.is_bot) continue;
      list.push({ key: `f-${f.id}`, profileId: f.id, name: f.display_name, sub: `@${f.username}`, avatar: f });
    }
    const q = query.trim().toLowerCase();
    return q ? list.filter((r) => r.name.toLowerCase().includes(q) || r.sub.toLowerCase().includes(q)) : list;
  }, [chats, friends, query, t, me]);

  async function send(r) {
    if (sent[r.key]) return;
    setSent((s) => ({ ...s, [r.key]: 'sending' }));
    try {
      let chatId = r.chatId;
      if (!chatId) {
        const { data, error } = await supabase.rpc('start_direct_chat', { p_other: r.profileId });
        if (error) throw error;
        chatId = data;
      }
      const put = async (row) => { const { error } = await supabase.from('messages').insert(row); if (error) throw error; };
      if (post) await put({ chat_id: chatId, sender_id: me.id, body: postLink(post.id) });
      while (!post && (gone.current[r.key] || 0) < messages.length) {
        await put(await forwardRow(messages[gone.current[r.key] || 0], me.id, chatId));
        gone.current[r.key] = (gone.current[r.key] || 0) + 1;
      }
      if (note.trim()) await put({ chat_id: chatId, sender_id: me.id, body: note.trim().slice(0, 4000) });
      setSent((s) => ({ ...s, [r.key]: 'sent' }));
    } catch (e) {
      setSent((s) => { const n = { ...s }; delete n[r.key]; return n; });
      showError(e);
    }
  }

  async function shareOutside() {
    const url = postLink(post.id);
    if (navigator.share && window.matchMedia('(pointer: coarse)').matches) {
      try { await navigator.share({ url }); return; } catch (e) { if (e?.name === 'AbortError') return; }
    }
    try { await navigator.clipboard.writeText(url); toast(t('linkCopied')); } catch { window.prompt(t('shareLink'), url); }
  }

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card send-sheet" onClick={(e) => e.stopPropagation()} role="dialog" aria-label={t(post ? 'sendTo' : 'forwardTo')}>
        <div className="row">
          <h3 className="grow">{t(post ? 'sendTo' : 'forwardTo')}</h3>
          <button className="btn icon-only" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button>
        </div>
        {messages.length > 1 && <p className="muted small">{t('pickForward', { n: messages.length })}</p>}
        {message && isVoice(message) && <div className="forward-voice"><VoicePlayer at={message.audio_url} ms={message.audio_ms} wave={message.audio_wave} /></div>}
        {message && photosOf(message).length > 0 && (
          <div className="forward-photos">
            {photosOf(message).slice(0, 5).map((ref) => <ForwardPhoto key={ref} photoRef={ref} />)}
            {photosOf(message).length > 5 && <strong className="muted">+{photosOf(message).length - 5}</strong>}
          </div>
        )}
        <input className="input" placeholder={t('searchWord')} value={query} onChange={(e) => setQuery(e.target.value)} />
        <div className="send-list">
          {chats === null && <p className="muted small">{t('loading')}</p>}
          {chats !== null && rows.length === 0 && <p className="muted small">{t('sendNobody')}</p>}
          {rows.map((r) => (
            <div key={r.key} className="send-row">
              <Avatar profile={{ ...r.avatar, id: null }} size={42} />
              <div className="grow send-who">
                <strong>{r.name} <NameBadges profile={r.avatar} /></strong>
                <span className="muted small">{r.sub}</span>
              </div>
              <button className={`btn small ${sent[r.key] ? '' : 'primary'}`} disabled={!!sent[r.key]} onClick={() => send(r)}>
                {sent[r.key] === 'sent' ? t('sentWord') : sent[r.key] ? '…' : t('send')}
              </button>
            </div>
          ))}
        </div>
        <input className="input" placeholder={t('addMessage')} value={note} maxLength={500} onChange={(e) => setNote(e.target.value)} />
        {post && (
          <button className="btn send-outside" onClick={shareOutside}>
            <Icon name="link" size={18} /> {t('shareOutside')}
          </button>
        )}
      </div>
    </div>
  );
}

function ForwardPhoto({ photoRef }) {
  const { me } = useApp();
  const t = useT();
  const src = useAttachment(photoRef, me.id);
  return src ? <img src={src} alt={t('photo')} /> : <span />;
}

/** A post shown inside a chat bubble. Loads only if you are allowed to see it. */
export function SharedPostCard({ id, onLoad }) {
  const t = useT();
  const [post, setPost] = useState(undefined);
  useEffect(() => {
    let alive = true;
    let again;
    // a request that failed is asked again: it doesn't mean the post is gone
    const load = (tries) => supabase
      .from('posts')
      .select('id, body, image_url, author:profiles!posts_author_id_fkey(username, display_name, avatar_url, verified)')
      .eq('id', id)
      .maybeSingle()
      .then(({ data, error }) => {
        if (!alive) return;
        if (error && tries > 0) { again = setTimeout(() => load(tries - 1), 4000); return; }
        setPost(data || null); onLoad?.();
      });
    load(3);
    return () => { alive = false; clearTimeout(again); };
  }, [id, onLoad]);
  if (post === undefined) return <span className="shared-post loading">{t('loading')}</span>;
  if (!post) return <span className="shared-post gone"><Icon name="lock" size={16} /> {t('postUnavailable')}</span>;
  return (
    <a className="shared-post" href={`#/p/${post.id}`} onClick={(e) => e.stopPropagation()}>
      <span className="shared-post-head">
        <Avatar profile={{ ...post.author, id: null }} size={24} />
        <strong>{post.author?.display_name}</strong>
      </span>
      {post.image_url && <img src={post.image_url} alt="" loading="lazy" />}
      {post.body && <span className="shared-post-text">{post.body.length > 160 ? `${post.body.slice(0, 160)}…` : post.body}</span>}
    </a>
  );
}
