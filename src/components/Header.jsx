import { APP } from '../config.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ProfileMenu } from './Profiles.jsx';

export default function Header({ page }) {
  const { rel, unread, staff, chatUnread } = useApp();
  const t = useT();
  const count = (n) => (n > 0 ? <span className="count">{n > 99 ? t('num99') : t.num(n)}</span> : null);
  const tab = (name, href, icon, label, extra = null) => (
    <a className={`tab ${page === name || (name === 'chats' && page === 'c') || (name === 'people' && ['groups', 'g', 'pages'].includes(page)) ? 'active' : ''}`} href={href} aria-label={label}>
      <span className="tab-icon">{icon}</span>
      <span className="tab-label">{label}</span>
      {extra}
    </a>
  );
  return (
    <header className={`topbar ${page === 'c' ? 'in-chat' : ''}`}>
      <div className="topbar-inner">
        <a className="brand" href="#/">
          <img src="/icon.svg" alt="" width="28" height="28" />
          <span>{APP.name}</span>
        </a>
        <nav className="tabs">
          {tab('feed', '#/', '🏠', t('feed'))}
          {tab('search', '#/search', '🔍', t('searchTab'))}
          {tab('chats', '#/chats', '💬', t('chats'), count(chatUnread))}
          {tab('people', '#/people', '👥', t('people'), count(rel.incoming.length))}
          {tab('alerts', '#/alerts', '🔔', t('notifications'), count(unread))}
          {staff?.role && tab('admin', '#/admin', '🛡️', t('admin'))}
          {tab('settings', '#/settings', '⚙️', t('settings'))}
        </nav>
        <ProfileMenu />
      </div>
    </header>
  );
}
