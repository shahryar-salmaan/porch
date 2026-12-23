import { Icon } from './Icons.jsx';
import { useT } from '../lib/i18n.jsx';

// The banner itself, also used at the top of the app (see App.jsx).
export function AnnouncementBar({ a, onClose }) {
  const t = useT();
  const icon = a.tone === 'warning' ? 'info' : a.tone === 'celebrate' ? 'sparkles' : 'bell';
  return (
    <div className={`announce announce-${a.tone}`} role="status">
      <Icon name={icon} size={18} />
      <span className="grow">{a.body}{a.link && <> <a href={a.link} target="_blank" rel="noreferrer noopener">{/#\/(terms|privacy)$/.test(a.link) ? t('readThem') : new URL(a.link, 'https://x').hostname}</a></>}</span>
      {onClose && <button className="icon-btn" onClick={onClose} aria-label="Close"><Icon name="close" size={16} /></button>}
    </div>
  );
}
