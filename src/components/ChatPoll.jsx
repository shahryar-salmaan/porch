import { useState } from 'react';
import { useT } from '../lib/i18n.jsx';
import { ask } from '../lib/feedback.jsx';
import { POLL_CHOICES_MAX, pollQuestion, pollReady, votersOf } from '../lib/chatPolls.js';
import { Icon } from './Icons.jsx';
import { Avatar } from './Bits.jsx';

// A poll in a group chat: tap a choice to vote, tap it again to take it back.
export function ChatPollCard({ m, meId, members, onVote, onVotes }) {
  const t = useT();
  const { poll } = m;
  const people = Object.keys(poll.votes || {}).length;
  const stop = (e) => e.stopPropagation();
  return (
    <div className="chat-poll" role="group" aria-label={t('pollLabel')} onDoubleClick={stop}>
      <strong className="chat-poll-q">{pollQuestion(m.body)}</strong>
      <span className="small muted">{t(poll.ended ? 'pollEnded' : poll.multi ? 'chatPollMany' : 'chatPollOne')}</span>
      {poll.options.map((o, i) => {
        const who = votersOf(poll, i);
        const mine = who.includes(meId);
        return (
          <button key={i} type="button" className={`chat-poll-choice ${mine ? 'mine' : ''}`} aria-pressed={mine} onClick={(e) => { stop(e); if (poll.ended) onVotes(); else onVote(i); }}>
            <span className={`chat-poll-mark ${poll.multi ? 'square' : ''}`}>{mine && <Icon name="check" size={13} strokeWidth={3} />}</span>
            <span className="grow">
              <span className="chat-poll-line">
                <span className="grow">{o}</span>
                {who.length > 0 && <span className="chat-poll-who">{who.slice(0, 3).map((id) => <Avatar key={id} profile={{ ...members[id]?.profile, id: null }} size={18} />)}</span>}
                {who.length > 0 && <b>{t.num(who.length)}</b>}
              </span>
              <span className="chat-poll-bar"><i style={{ width: `${people ? (who.length * 100) / people : 0}%` }} /></span>
            </span>
          </button>
        );
      })}
      <button type="button" className="chat-poll-all" onClick={(e) => { stop(e); onVotes(); }}>{people ? t('chatPollSee', { n: people }) : t('chatPollNone')}</button>
    </div>
  );
}

// Who picked what, and the button that ends the poll.
export function PollVotes({ m, members, canEnd, onEnd, onClose }) {
  const t = useT();
  return (
    <div className="modal-back" onClick={onClose}>
      <div className="modal card" role="dialog" aria-label={t('chatPollVotes')} onClick={(e) => e.stopPropagation()}>
        <div className="row between"><h3>{pollQuestion(m.body)}</h3><button type="button" className="icon-btn" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button></div>
        {m.poll.options.map((o, i) => {
          const who = votersOf(m.poll, i);
          return (
            <section key={i} className="chat-poll-votes">
              <div className="row between"><strong>{o}</strong><span className="small muted">{t('pollVotes', { n: who.length })}</span></div>
              {who.map((id) => {
                const p = members[id]?.profile;
                return p ? <a key={id} className="row" href={`#/u/${p.username}`}><Avatar profile={{ ...p, id: null }} size={32} /> {p.display_name}</a>
                  : <p key={id} className="small muted">{t('chatPollLeft')}</p>;
              })}
            </section>
          );
        })}
        {canEnd && <button type="button" className="btn danger" onClick={async () => { if (await ask(t('pollEndConfirm'), { confirm: t('pollEnd') })) onEnd(); }}>{t('pollEnd')}</button>}
      </div>
    </div>
  );
}

// Make a poll. onSend says whether it went; if not, everything you wrote stays.
export function PollMaker({ group, onSend, onClose }) {
  const t = useT();
  const [question, setQuestion] = useState('');
  const [choices, setChoices] = useState(['', '']);
  const [multi, setMulti] = useState(false);
  const [busy, setBusy] = useState(false);
  const [clientId] = useState(() => crypto.randomUUID()); // a retry can't make a second poll
  const ready = pollReady(question, choices);
  async function submit(e) {
    e.preventDefault();
    if (!ready || busy) return;
    setBusy(true);
    if (await onSend({ question: question.trim(), options: ready, multi, clientId })) onClose();
    else setBusy(false);
  }
  return (
    <div className="modal-back" onClick={onClose}>
      <form className="modal card chat-poll-maker" role="dialog" aria-label={t('chatPollNew')} onClick={(e) => e.stopPropagation()} onSubmit={submit}>
        <div className="row between"><h3>{t('chatPollNew')}</h3><button type="button" className="icon-btn" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button></div>
        <p className="small muted">{t(group ? 'chatPollOpen' : 'chatPollOpenTwo')}</p>
        <input autoFocus maxLength={300} placeholder={t('chatPollQuestion')} aria-label={t('chatPollQuestion')} value={question} onChange={(e) => setQuestion(e.target.value)} />
        {choices.map((c, i) => (
          <div className="row tight" key={i}>
            <input className="grow" maxLength={80} placeholder={t('pollChoice', { n: i + 1 })} aria-label={t('pollChoice', { n: i + 1 })} value={c}
              onChange={(e) => setChoices(choices.map((x, j) => (j === i ? e.target.value : x)))} />
            {choices.length > 2 && <button type="button" className="icon-btn small" aria-label={t('remove')} onClick={() => setChoices(choices.filter((_, j) => j !== i))}><Icon name="close" size={16} /></button>}
          </div>
        ))}
        {choices.length < POLL_CHOICES_MAX && <button type="button" className="link-btn" onClick={() => setChoices([...choices, ''])}>+ {t('pollAddChoice')}</button>}
        <label className="row tight small"><input type="checkbox" checked={multi} onChange={(e) => setMulti(e.target.checked)} /> {t('pollMulti')}</label>
        <button className="btn primary" disabled={!ready || busy}>{t('chatPollSend')}</button>
      </form>
    </div>
  );
}
