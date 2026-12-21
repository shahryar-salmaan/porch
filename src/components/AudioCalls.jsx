import { useEffect, useRef, useState } from 'react';
import { createAudioCall } from '../../android/app/src/main/assets/calls/audio-call.js';
import { createCallSession } from '../../android/app/src/main/assets/calls/call-session.js';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { Icon } from './Icons.jsx';

const startedCalls = new Map();

async function rpc(name, params) {
  const { data, error } = await supabase.rpc(name, params);
  if (error) throw error;
  return data;
}

export function AudioCallStart({ chatId, group, people }) {
  const t = useT();
  const [choosing, setChoosing] = useState(false);
  const [selected, setSelected] = useState([]);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState('');

  async function start(ids) {
    if (busy || !ids.length) return;
    if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia || !window.RTCPeerConnection) {
      setFailure('call_unsupported');
      return;
    }
    setFailure('');
    setBusy(true);
    try {
      const id = await rpc('start_audio_call', { p_chat: chatId, p_people: ids });
      startedCalls.set(id, window.location.hash || '#/chats');
      window.location.hash = `#/call/${id}`;
    } catch (error) {
      setFailure(error?.message === 'call_busy' ? 'call_busy' : error?.message === 'call_rate_limit' ? 'call_rate-limit' : 'call_unavailable');
    } finally { setBusy(false); }
  }

  if (!people.length) return null;
  return <>
    <button type="button" className="icon-btn" aria-label={t('startAudioCall')} title={t('startAudioCall')}
      disabled={busy} onClick={() => group ? setChoosing(!choosing) : start([people[0].id])}>
      <Icon name="call" size={21} />
    </button>
    {choosing && <div className="modal-back" onClick={() => setChoosing(false)}>
      <section className="card form modal-card" role="dialog" aria-modal="true" aria-label={t('chooseCallPeople')}
        onClick={event => event.stopPropagation()}>
        <strong>{t('chooseCallPeople')}</strong>
        {people.map(person => <label className="row gap" key={person.id}>
          <input type="checkbox" checked={selected.includes(person.id)} disabled={busy || (!selected.includes(person.id) && selected.length >= 3)}
            onChange={e => setSelected(ids => e.target.checked ? [...ids, person.id] : ids.filter(id => id !== person.id))} />
          {person.display_name}
        </label>)}
        {failure && <p role="alert">{t(failure)}</p>}
        <button type="button" className="btn primary" disabled={busy || !selected.length} onClick={() => start(selected)}>{t('startAudioCall')}</button>
        <button type="button" className="btn" onClick={() => setChoosing(false)}>{t('cancel')}</button>
      </section>
    </div>}
    {failure && !choosing && <span role="alert" className="small">{t(failure)}</span>}
  </>;
}

export function IncomingAudioCall({ hidden }) {
  const { me } = useApp();
  const t = useT();
  const [id, setId] = useState(null);
  useEffect(() => {
    if (hidden || !me?.id) return;
    let active = true;
    async function refresh() {
      if (document.hidden) return;
      const { data } = await supabase.rpc('incoming_audio_call');
      if (active) setId(data || null);
    }
    refresh();
    const timer = setInterval(refresh, 10000);
    document.addEventListener('visibilitychange', refresh);
    return () => {
      active = false;
      clearInterval(timer);
      document.removeEventListener('visibilitychange', refresh);
    };
  }, [hidden, me?.id]);
  return !hidden && id ? <a className="btn primary" href={`#/call/${id}`}>{t('incomingAudioCall')}</a> : null;
}

export function AudioCallPage({ callId }) {
  const t = useT();
  const controller = useRef(null);
  const [start] = useState(() => startedCalls.get(callId));
  const [ui, setUi] = useState({ mode: 'loading', peers: [] });
  const [notice, setNotice] = useState('');
  const [friends, setFriends] = useState(null);
  useEffect(() => {
    // Retain the start intent for this mount only. Opening an existing room never auto-answers.
    startedCalls.delete(callId);
    const session = createCallSession({
      started: Boolean(start),
      api: {
        state: descriptions => rpc('audio_call_state', { p_call: callId, p_descriptions: descriptions }),
        action: (action, peer, description) => rpc('audio_call_action', {
          p_call: callId, p_action: action, p_peer: peer, p_description: description,
        }),
        invite: peer => rpc('invite_audio_friend', { p_call: callId, p_friend: peer }),
        ice: async () => {
          const { data, error } = await supabase.functions.invoke('call-ice', { body: { callId } });
          if (error?.context?.status === 404) return {};
          if (error) throw new Error('relay-unavailable');
          return data || {};
        },
      },
      makeMedia: (config, onState) => {
        const audio = document.createElement('audio');
        audio.hidden = true;
        document.body.append(audio);
        try {
          const media = createAudioCall({ ...config, audio, onState });
          return { ...media, close() { media.close(); audio.remove(); } };
        } catch (error) {
          audio.remove();
          throw error;
        }
      },
      onChange: next => next.mode === 'notice-inline' ? setNotice(next.notice) : setUi(next),
    });
    controller.current = session;
    const visibility = () => session.setVisible(!document.hidden);
    let mounted = true;
    queueMicrotask(() => { if (mounted) visibility(); });
    document.addEventListener('visibilitychange', visibility);
    return () => {
      mounted = false;
      document.removeEventListener('visibilitychange', visibility);
      controller.current = null;
      session.dispose();
    };
  }, [callId, start]);

  const active = ['outgoing', 'connecting', 'connected', 'reconnecting'].includes(ui.mode);
  const label = ui.mode === 'notice' ? `call_${ui.notice}` : `callMode_${ui.mode}`;
  async function pickFriend() {
    setNotice('');
    try {
      const rows = await rpc('friend_lists');
      setFriends((rows || []).filter(person => person.relation === 'friends' && !ui.peers.some(peer => peer.id === person.id)));
    } catch { setNotice('invite-failed'); }
  }

  return <section className="card form">
    <h1 className="page-title">{t('audioCall')}</h1>
    <p role="status">{ui.mode === 'incoming' && ui.inviter ? t('callInviteFrom', { name: ui.inviter }) : t(label)}</p>
    {ui.peers.map(peer => <div key={peer.id}>{peer.name}{peer.state === 'invited' ? ` · ${t('callInvited')}` : ''}</div>)}
    {notice && <p role="alert">{t(`call_${notice}`)}</p>}
    {ui.mode === 'incoming' && <div className="row gap">
      <button className="btn primary" disabled={ui.pending} onClick={() => controller.current?.accept()}>{t('answerAudioCall')}</button>
      <button className="btn" disabled={ui.pending} onClick={() => controller.current?.decline()}>{t('decline')}</button>
    </div>}
    {active && <div className="row gap">
      <button className="btn" onClick={() => controller.current?.mute()}>{t(ui.muted ? 'unmute' : 'mute')}</button>
      {ui.peers.length < 3 && <button className="btn" onClick={pickFriend}>{t('addCallFriend')}</button>}
      {ui.playbackRequired && <button className="btn" onClick={() => controller.current?.play()}>{t('playCallAudio')}</button>}
      <button className="btn" onClick={() => controller.current?.leave()}>{t('endAudioCall')}</button>
    </div>}
    {friends && active && <div className="form">
      {friends.length === 0 && <p>{t('noCallFriends')}</p>}
      {friends.map(friend => <button className="btn" key={friend.id} disabled={ui.pending} onClick={() => {
        setFriends(null);
        controller.current?.invite(friend.id);
      }}>{friend.display_name}</button>)}
      <button className="btn" onClick={() => setFriends(null)}>{t('cancel')}</button>
    </div>}
    {!active && ui.mode !== 'incoming' && <a href={start || '#/chats'}>{t('chats')}</a>}
  </section>;
}
