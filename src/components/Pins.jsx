import { useEffect } from 'react';
import { useT } from '../lib/i18n.jsx';
import { useAttachment } from '../lib/attachment.js';
import { useApp } from '../lib/live.js';
import { Avatar } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import { pinWords } from '../lib/pinWords.js';

function PinPicture({ m }) {
  const { me } = useApp();
  const url = useAttachment(m.image_url, m.expires_at ? null : me.id);
  return m.image_url ? <span className="pin-picture">{url && <img src={url} alt="" loading="lazy" />}</span> : null;
}

/** The pinned messages of a chat in one line under its top bar: tap to go there, then the next one shows. */
export function PinnedBar({ pins, showing, onOpen, onAll }) {
  const t = useT();
  const at = Math.max(0, pins.findIndex((m) => m.id === showing));
  const pin = pins[at];
  if (!pin) return null;
  const pieces = Math.min(4, pins.length);
  const on = pins.length <= 4 ? at : Math.floor((at * 4) / pins.length);
  return (
    <div className="pin-bar">
      <button type="button" className="pin-bar-main" onClick={() => onOpen(pin)} title={t('goToMessage')}>
        <span className="pin-pieces" aria-hidden="true">{Array.from({ length: pieces }, (_, i) => <i key={i} className={i === on ? 'on' : ''} />)}</span>
        <PinPicture m={pin} />
        <span className="pin-text">
          <strong>{pins.length > 1 ? t('pinnedNofM', { n: at + 1, m: pins.length }) : t('pinnedMessage')}</strong>
          <span className="ellipsis">{pinWords(pin, t)}</span>
        </span>
      </button>
      <button type="button" className="icon-btn" onClick={onAll} aria-label={t('allPinned')} title={t('allPinned')}><Icon name="pushpin" size={20} /></button>
    </div>
  );
}

/** Every pinned message, newest first. Tap one to go to its place in the conversation. */
export function PinnedList({ pins, meId, members, onOpen, onUnpin, onClose }) {
  const t = useT();
  useEffect(() => {
    const esc = (e) => { if (e.key === 'Escape') onClose(); };
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [onClose]);
  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card pin-list" role="dialog" aria-label={t('pinnedMessages')} onClick={(e) => e.stopPropagation()}>
        <div className="row between">
          <h3>{t('pinnedMessages')}</h3>
          <button type="button" className="icon-btn" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button>
        </div>
        {pins.length === 0 && <p className="muted center empty">{t(onUnpin ? 'noPinsHow' : 'noPins')}</p>}
        {pins.map((m) => {
          const who = members[m.sender_id]?.profile;
          return (
            <div key={m.id} className="pin-card">
              <button type="button" className="pin-card-main" onClick={() => onOpen(m)} title={t('goToMessage')}>
                <Avatar profile={who || { display_name: '?' }} size={36} />
                <span className="pin-text">
                  <span><strong>{m.sender_id === meId ? t('youWord') : who?.display_name || t('deletedUser')}</strong> <span className="muted small">{t.ago(m.created_at)}</span></span>
                  <span className="clamp3">{pinWords(m, t)}</span>
                  <PinPicture m={m} />
                </span>
              </button>
              {onUnpin && <button type="button" className="icon-btn" onClick={() => onUnpin(m)} aria-label={t('unpinItem')} title={t('unpinItem')}><Icon name="pinFilled" size={18} /></button>}
            </div>
          );
        })}
      </div>
    </div>
  );
}
