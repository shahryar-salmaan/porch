import { useT } from '../lib/i18n.jsx';
import { reached } from '../lib/messageInfo.js';
import { Avatar } from './Bits.jsx';
import { Icon } from './Icons.jsx';

const full = (iso) => new Date(iso).toLocaleString([], { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric', hour: 'numeric', minute: '2-digit' });

/** When a message was sent, who has seen it, who has it on their device and who doesn't yet. */
export function MessageInfo({ m, members, meId, onClose }) {
  const t = useT();
  const r = reached(m, members, meId);
  const people = (icon, title, list) => list.length > 0 && (
    <section className="chat-poll-votes msg-info">
      <div className="row muted"><Icon name={icon} size={16} /> <strong className="small">{t(title)} · {list.length}</strong></div>
      {list.map(({ profile: p, nickname }) => <a key={p.id} className="row" href={`#/u/${encodeURIComponent(p.username)}`}><Avatar profile={{ ...p, id: null }} size={32} /> {nickname || p.display_name}</a>)}
    </section>
  );
  return (
    <div className="modal-back" onClick={onClose}>
      <div className="modal card" role="dialog" aria-label={t('messageInfo')} onClick={(e) => e.stopPropagation()}>
        <div className="row between"><h3>{t('messageInfo')}</h3><button type="button" className="icon-btn" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button></div>
        <div className="row between small"><span className="muted">{t('infoSent')}</span><span>{full(m.created_at)}</span></div>
        {m.edited_at && <div className="row between small"><span className="muted">{t('infoEdited')}</span><span>{full(m.edited_at)}</span></div>}
        {people('eye', 'infoSeen', r.seen)}
        {people('check', 'infoDelivered', r.delivered)}
        {people('clock', 'infoNotYet', r.notYet)}
      </div>
    </div>
  );
}
