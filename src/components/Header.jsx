import { APP } from '../config.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ProfileMenu } from './Profiles.jsx';
import { Icon } from './Icons.jsx';

export default function Header({ page }) {
  const { rel, unread, staff, chatUnread } = useApp();
  const t = useT();
  const count = (n) => (n > 0 ? <span className="count">{n > 99 ? t('num99') : t.num(n)}</span> : null);
  const isOn = (name) =>
    page === name || (name === 'chats' && page === 'c') || (name === 'people' && ['groups', 'g', 'pages'].includes(page));
  const tab = (name, href, icon, label, extra = null, desktopOnly = false) => (
    <a className={`tab ${isOn(name) ? 'active' : ''} ${desktopOnly ? 'desk-only' : ''}`} href={href} aria-label={label} title={label}>
      <span className="tab-icon">
        <Icon name={isOn(name) && icon === 'home' ? 'homeFilled' : icon} strokeWidth={isOn(name) ? 2.3 : 1.8} />
      </span>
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
          {tab('feed', '#/', 'home', t('feed'))}
          {tab('search', '#/search', 'search', t('searchTab'))}
          {tab('people', '#/people', 'people', t('people'), count(rel.incoming.length))}
          {tab('chats', '#/chats', 'chat', t('chats'), count(chatUnread))}
          {tab('alerts', '#/alerts', 'bell', t('notifications'), count(unread))}
          {staff?.role && tab('admin', '#/admin', 'shield', t('admin'), null, true)}
          {tab('settings', '#/settings', 'settings', t('settings'), null, true)}
        </nav>
        <div className="top-actions">
          {staff?.role && (
            <a className={`top-icon ${isOn('admin') ? 'active' : ''}`} href="#/admin" aria-label={t('admin')}>
              <Icon name="shield" size={22} />
            </a>
          )}
          <a className={`top-icon ${isOn('settings') ? 'active' : ''}`} href="#/settings" aria-label={t('settings')}>
            <Icon name="settings" size={22} />
          </a>
        </div>
        <ProfileMenu />
      </div>
    </header>
  );
}
