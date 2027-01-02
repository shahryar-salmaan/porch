import { writeNoteReply } from '../lib/notes.js';
import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { viewAs } from '../lib/viewAs.js';
import { ownerRemove } from '../lib/ownerRemove.js';
import { useT } from '../lib/i18n.jsx';
import { Avatar } from './Bits.jsx';
import { songOnly } from '../lib/songs.js';
import { Icon } from './Icons.jsx';
import { SongCard, SongPicker } from './Song.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';

const NOTE_MAX = 60;

/** A note's words; with only a song, its title. */
const noteWords = (n) => (songOnly(n.body, n.song) ? n.song.title : n.body);

let memory = null; // { owner, friends, notes }: the row as you left it, so it's there at once

// The row at the top of Chats and the Feed: your note, then friends with
// notes or who are active now. Like Messenger's active row + Instagram notes.
export default function ActiveStrip() {
  const { me, rel, version, statusOf, banned } = useApp();
  const t = useT();
  const kept = memory?.owner === me.id ? memory : null;
  const [friends, setFriends] = useState(kept?.friends || null); // null: not known yet
  const [notes, setNotes] = useState(kept?.notes || {});
  const [open, setOpen] = useState(null); // { kind: 'mine' } | { kind: 'friend', profile }

  const friendKey = [...rel.friends].sort().join(',');

  const load = useCallback(async () => {
    const ids = friendKey ? friendKey.split(',') : [];
    const [{ data: people, error }, { data: noteRows }, { data: bots }] = await Promise.all([
      ids.length
        ? supabase.from('profiles').select('id, username, display_name, avatar_url, verified').in('id', ids)
        : Promise.resolve({ data: [] }),
      supabase.from('notes').select('profile_id, body, audience, created_at, expires_at, song').in('profile_id', [me.id, ...ids]),
      supabase.rpc('bot_notes'),   // of bots you follow or made (210); older databases don't know it
    ]);
    if (error) return; // no internet: keep the row as it is
    const all = [...(people || []), ...(bots || []).map((n) => n.profile)];
    setFriends(all);
    const map = {};
    for (const n of [...(noteRows || []), ...(bots || [])]) if (new Date(n.expires_at) > new Date()) map[n.profile_id] = n;
    setNotes(map);
    memory = { owner: me.id, friends: all, notes: map };
  }, [friendKey, me.id]);

  useEffect(() => {
    load();
  }, [load, version]);

  const isActive = (id) => {
    const s = statusOf(id);
    return Boolean(s && s.state !== 'offline');
  };
  const shown = (friends || [])
    .filter((p) => notes[p.id] || isActive(p.id))
    .sort((a, b) => Number(Boolean(notes[b.id])) - Number(Boolean(notes[a.id])) || Number(isActive(b.id)) - Number(isActive(a.id)));

  const myNote = notes[me.id];

  return (
    <>
      <div className="active-strip" role="list">
        <button className="strip-item" role="listitem" onClick={() => !banned && setOpen({ kind: 'mine' })}>
          <span className={`note-bubble ${myNote ? '' : 'empty'}`}><b>{myNote?.song && <Icon name="music" size={11} />}{myNote ? noteWords(myNote) : t('addNote')}</b></span>
          <Avatar profile={me} size={58} />
          <span className="strip-name">{t('yourNote')}</span>
        </button>
        {shown.map((p) => (
          <button key={p.id} className="strip-item" role="listitem" onClick={() => setOpen({ kind: 'friend', profile: p })}>
            {notes[p.id] && <span className="note-bubble"><b>{notes[p.id].song && <Icon name="music" size={11} />}{noteWords(notes[p.id])}</b></span>}
            <Avatar profile={p} size={58} />
            <span className="strip-name">{p.display_name.split(' ')[0]}</span>
          </button>
        ))}
        {friends && shown.length === 0 && <p className="strip-empty muted small">{t('noActiveFriends')}</p>}
      </div>

      {open?.kind === 'mine' && <MyNoteSheet note={myNote} onClose={() => setOpen(null)} onSaved={load} />}
      {open?.kind === 'friend' && (
        <FriendSheet profile={open.profile} note={notes[open.profile.id]} onClose={() => setOpen(null)} onRemoved={load} />
      )}
    </>
  );
}

function Sheet({ children, onClose }) {
  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card" onClick={(e) => e.stopPropagation()}>
        {children}
      </div>
    </div>
  );
}

function MyNoteSheet({ note, onClose, onSaved }) {
  const { me } = useApp();
  const t = useT();
  const [body, setBody] = useState(note && !songOnly(note.body, note.song) ? note.body : '');
  const [song, setSong] = useState(note?.song || null);
  const [picking, setPicking] = useState(false);
  const [audience, setAudience] = useState(note?.audience || (me.is_page ? 'everyone' : 'friends'));
  const [busy, setBusy] = useState(false);

  async function save(e) {
    e.preventDefault();
    if (!body.trim() && !song) return;
    setBusy(true);
    const { error } = await supabase
      .from('notes')
      .upsert({ profile_id: me.id, body: body.trim().slice(0, NOTE_MAX), audience, song }, { onConflict: 'profile_id' });
    setBusy(false);
    if (error) return showError(error);
    onSaved();
    onClose();
  }

  async function remove() {
    if (viewAs) {
      const failed = await ownerRemove('note', null, me.id);
      if (failed) return showError(failed);
    } else await supabase.from('notes').delete().eq('profile_id', me.id);
    onSaved();
    onClose();
  }

  return (
    <Sheet onClose={onClose}>
      <form onSubmit={save}>
        <h3>{t('yourNote')}</h3>
        <p className="small muted">{t('noteHint')}</p>
        <div className="note-input">
          <input
            autoFocus
            maxLength={NOTE_MAX}
            placeholder={t('notePlaceholder')}
            value={body}
            onChange={(e) => setBody(e.target.value)}
          />
          <span className="counter">{NOTE_MAX - body.length}</span>
        </div>
        {picking ? <SongPicker onPick={(s) => { setSong(s); setPicking(false); }} />
          : song ? <SongCard song={song} id="mynote" onRemove={() => setSong(null)} />
            : <button type="button" className="btn small song-add" onClick={() => setPicking(true)}><Icon name="music" size={16} /> {t('songAdd')}</button>}
        {!me.is_page && (
          <div className="segmented">
            <button type="button" className={audience === 'friends' ? 'on' : ''} onClick={() => setAudience('friends')}>{t('vis_friends')}</button>
            <button type="button" className={audience === 'everyone' ? 'on' : ''} onClick={() => setAudience('everyone')}>{t('vis_everyone')}</button>
          </div>
        )}
        {note && <p className="small muted">{t('noteSharedAgo', { time: t.ago(note.created_at) })}</p>}
        <div className="row between">
          {note ? <button type="button" className="btn small danger" onClick={remove}>{t('deleteNote')}</button> : <span />}
          <div className="row">
            <button type="button" className="btn" onClick={onClose}>{t('cancel')}</button>
            <button className="btn primary" disabled={busy || (!body.trim() && !song)}>{t('share')}</button>
          </div>
        </div>
      </form>
    </Sheet>
  );
}

function FriendSheet({ profile, note, onClose, onRemoved }) {
  const { me, staff, statusOf } = useApp();
  const t = useT();
  const [reply, setReply] = useState('');
  const [busy, setBusy] = useState(false);
  const live = statusOf(profile.id);

  // The owner can take a note away for everyone (131).
  async function remove() {
    if (!(await ask(t('ownRemoveAsk', { name: profile.display_name }), { confirm: t('remove') }))) return;
    const failed = await ownerRemove('note', null, profile.id);
    if (failed) return showError(failed);
    toast(t('ownRemoved'));
    onRemoved();
    onClose();
  }

  async function openChat(firstMessage) {
    setBusy(true);
    const { data: chatId, error } = await supabase.rpc('start_direct_chat', { p_other: profile.id });
    if (error) {
      setBusy(false);
      return showError(error, /not_allowed/.test(error.message) ? t('cantMessage') : null);
    }
    if (firstMessage) {
      const { error: err } = await supabase.from('messages').insert({ chat_id: chatId, sender_id: me.id, body: firstMessage });
      if (err) {
        setBusy(false);
        return showError(err);
      }
    }
    window.location.hash = `#/c/${chatId}`;
  }

  return (
    <Sheet onClose={onClose}>
      <div className="row">
        <button type="button" className="avatar-btn" disabled={busy} aria-label={t('message')} title={t('message')} onClick={() => openChat(null)}><Avatar profile={profile} size={52} /></button>
        <div className="grow">
          <a href={`#/u/${encodeURIComponent(profile.username)}`} onClick={onClose}><strong>{profile.display_name}</strong></a>
          <div className="small muted">
            {live && live.state !== 'offline' ? t(`st_${live.state}`) : ''}
            {live?.activity ? ` · ${live.activity}` : ''}
          </div>
        </div>
      </div>
      {note && (
        <>
          <p className="note-big">{noteWords(note)}</p>
          {note.song && <SongCard song={note.song} id={`note/${profile.id}`} />}
          <div className="story-reacts">
            {['❤️','😂','😮','👏','🔥'].map(e => <button type="button" disabled={busy} key={e}
              onClick={() => openChat(writeNoteReply(note.body, e))}>{e}</button>)}
          </div>
          <p className="small muted">{t.ago(note.created_at)}{(viewAs || staff?.role === 'owner') && <> · <button type="button" className="link-btn danger-text" onClick={remove}>{t('ownRemoveNote')}</button></>}</p>
          <form
            className="row"
            onSubmit={(e) => {
              e.preventDefault();
              if (reply.trim()) openChat(writeNoteReply(note.body, reply));
            }}
          >
            <input className="grow" placeholder={t('replyToNote')} value={reply} maxLength={500} onChange={(e) => setReply(e.target.value)} />
            <button className="btn primary" disabled={busy || !reply.trim()}>{t('send')}</button>
          </form>
        </>
      )}
      <div className="row wrap">
        <button className="btn" disabled={busy} onClick={() => openChat(null)}>{t('message')}</button>
        <a className="btn" href={`#/u/${encodeURIComponent(profile.username)}`}>{t('viewProfile')}</a>
      </div>
    </Sheet>
  );
}
