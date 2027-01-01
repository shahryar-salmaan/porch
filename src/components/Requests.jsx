import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast, toastAction } from '../lib/feedback.jsx';
import { Avatar, NameBadges } from './Bits.jsx';
import { InvitationSheet } from './GroupInvites.jsx';

// Message requests: accept, decline, and change your mind about one you declined (update 128).

const answerRequest = async (chat, accept) => {
  const { error } = await supabase.rpc('answer_chat_request', { p_chat: chat, p_accept: accept });
  if (error) showError(error);
  return !error;
};

/** "Request declined · Undo": puts the request back as it was, unanswered. */
export function declinedToast(chat, t, onUndone) {
  toastAction(t('requestDeclinedToast'), t('undo'), async () => {
    const { error } = await supabase.rpc('undo_decline_request', { p_chat: chat });
    if (error) return showError(error);
    if (onUndone) onUndone(); else window.location.hash = `#/c/${chat}`;
  });
}

/** Two equal buttons, both off while the answer is on its way. */
export function Answer({ onAnswer }) {
  const t = useT();
  const [busy, setBusy] = useState(false);
  const go = async (yes) => { setBusy(true); try { await onAnswer(yes); } finally { setBusy(false); } };
  return (
    <div className="request-buttons">
      <button type="button" className="btn" disabled={busy} onClick={() => go(false)}>{t('decline')}</button>
      <button type="button" className="btn primary" disabled={busy} onClick={() => go(true)}>{t('accept')}</button>
    </div>
  );
}

/** At the bottom of a request you opened, where the message box will be. */
export function RequestBar({ name, onAnswer, onBlock }) {
  const t = useT();
  return (
    <div className="request-bar">
      <strong>{t('requestWants', { name })}</strong>
      <p>{t('requestQuiet')}</p>
      <Answer onAnswer={onAnswer} />
      {onBlock && <button type="button" className="link-btn danger" onClick={onBlock}>{t('blockName', { name })}</button>}
    </div>
  );
}

export function DeclinedBar({ name, onAccept }) {
  const t = useT();
  const [busy, setBusy] = useState(false);
  return (
    <div className="request-bar">
      <strong>{t('requestYouDeclined')}</strong>
      <p>{t('requestChanged')}</p>
      <div className="request-buttons">
        <button type="button" className="btn primary" disabled={busy} onClick={async () => { setBusy(true); try { await onAccept(); } finally { setBusy(false); } }}>{t('requestAcceptName', { name })}</button>
      </div>
    </div>
  );
}

export function WaitingBar({ name }) {
  const t = useT();
  return <div className="request-bar"><strong>{t('requestWaitingTitle')}</strong><p>{t('requestWaiting', { name })}</p></div>;
}

/** One request in the list: who, their message, and both answers. */
export function RequestCard({ c, meId, words, onAnswered }) {
  const t = useT();
  const group = c.kind === 'group';
  const name = group ? c.name : c.other_name || t('deletedUser');
  const [open, setOpen] = useState(false);
  async function answer(yes) {
    if (!(await answerRequest(c.id, yes))) return;
    if (yes) { window.location.hash = `#/c/${c.id}`; return; }
    onAnswered();
    declinedToast(c.id, t, onAnswered);
  }
  return (
    <div className="card request-card">
      {open && <InvitationSheet chat={c.id} onClose={() => setOpen(false)} onAnswer={answer} onBlocked={onAnswered} />}
      <a href={`#/c/${c.id}`} onClick={group ? (e) => { e.preventDefault(); setOpen(true); } : undefined}>
        <Avatar profile={{ id: c.other_id, display_name: name, avatar_url: c.kind === 'group' ? c.avatar_url : c.other_avatar }} size={48} />
        <span className="request-who">
          <strong>{name}</strong>
          <span className="muted small">{group ? t('inv_group', { n: c.member_count }) : c.other_username ? `@${c.other_username}` : ''}{c.last_message_at ? ` · ${t.ago(c.last_message_at)}` : ''}</span>
        </span>
        {words && <span className="request-words clamp3">{c.last_sender === meId ? t('youPrefix') : ''}{words}</span>}
      </a>
      <Answer onAnswer={answer} />
    </div>
  );
}

/** The requests you declined: only you see these, and Accept still works. */
export function DeclinedList({ version, onAccepted }) {
  const t = useT();
  const [list, setList] = useState([]);
  const [busy, setBusy] = useState(null);
  useEffect(() => {
    let active = true;
    supabase.rpc('declined_requests').then(({ data }) => { if (active && data) setList(data); });
    return () => { active = false; };
  }, [version]);
  if (!list.length) return null;
  return (
    <section>
      <h3 className="section-title">{t('declinedRequests')}</h3>
      <div className="card chat-list">
        {list.map((d) => (
          <div key={d.id} className="declined-row">
            <a href={`#/c/${d.id}`} onClick={d.other_username ? undefined : (e) => e.preventDefault()}>
              <Avatar profile={{ id: d.other_id, display_name: d.other_name, avatar_url: d.other_avatar }} size={44} />
              <span className="request-who">
                <span><strong>{d.other_name}</strong> <NameBadges profile={{ is_bot: d.other_is_bot, verified: d.other_verified }} /></span>
                <span className="muted small">{d.other_username ? `@${d.other_username}` : t('inv_groupOnly')}</span>
              </span>
            </a>
            <button type="button" className="btn small" disabled={busy === d.id} onClick={async () => {
              setBusy(d.id);
              const ok = await answerRequest(d.id, true);
              setBusy(null);
              if (ok) { toast(t('saved')); onAccepted(); window.location.hash = `#/c/${d.id}`; }
            }}>{t('accept')}</button>
          </div>
        ))}
      </div>
    </section>
  );
}
