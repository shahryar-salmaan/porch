import { useEffect, useState } from 'react';
import { APP } from '../config.js';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ProfileMenu } from './Profiles.jsx';
import { isAndroid } from '../lib/getApp.js';
import { Icon } from './Icons.jsx';
import { Avatar } from './Bits.jsx';

export default function Header({ page }) {
  const { rel, unread, staff, chatUnread, me } = useApp();
  const t = useT();
  const count = (n) => (n > 0 ? <span className="count">{n > 99 ? t('num99') : t.num(n)}</span> : null);
  // for staff: how much waits for them, asked when Porch opens and when they come to Admin or leave it
  const [staffWaits, setStaffWaits] = useState(0);
  const role = staff?.role;
  const inAdmin = page === 'admin';
  useEffect(() => {
    let gone = false;
    if (role) supabase.rpc('staff_waiting').then(({ data }) => { if (data && !gone) setStaffWaits(Object.values(data).reduce((a, n) => a + n, 0)); });
    return () => { gone = true; };
  }, [role, inAdmin]);
  const isOn = (name) =>
    page === name || (name === 'chats' && page === 'c') || (name === 'apps' && ['coins', 'shop'].includes(page)) || (name === 'people' && ['groups', 'g', 'pages'].includes(page)) ||
    (name === 'me' && page === 'u' && me && window.location.hash.startsWith(`#/u/${encodeURIComponent(me.username)}`));
  const tab = (name, href, icon, label, extra = null, desktopOnly = false, phoneOnly = false) => (
    <a className={`tab ${isOn(name) ? 'active' : ''} ${desktopOnly ? 'desk-only' : ''} ${phoneOnly ? 'phone-only' : ''}`} href={href} aria-label={label} title={label}>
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
        <a className="brand" href="#/" aria-label={APP.name}>
          <img src="/icon.svg" alt="" width="28" height="28" />
          <span>{APP.name}</span>
          <span className="wordmark" aria-hidden="true">{APP.name.toLowerCase()}<i>.</i></span>
        </a>
        <nav className="tabs">
          {tab('feed', '#/', 'home', t('feed'))}
          {tab('search', '#/search', 'search', t('searchTab'))}
          {tab('people', '#/people', 'people', t('people'), count(rel.incoming.length))}
          {tab('chats', '#/chats', 'chat', t('chats'), count(chatUnread))}
          {tab('alerts', '#/alerts', 'bell', t('notifications'), count(unread), true)}
          {tab('apps', '#/apps', 'apps', t('ma_apps'), null, true)}
          {staff?.role && tab('admin', '#/admin', 'shield', t('admin'), count(staffWaits), true)}
          {tab('settings', '#/settings', 'settings', t('settings'), null, true)}
          {APP.releasesRepo && tab('download', '#/download', 'download', t('getAndroidApp'), null, true)}
          {me && (
            <a className={`tab tab-me phone-only ${isOn('me') ? 'active' : ''}`} href={`#/u/${encodeURIComponent(me.username)}`} aria-label={t('yourProfile')}>
              <span className="tab-icon"><Avatar profile={{ ...me, id: null }} size={26} /></span>
            </a>
          )}
        </nav>
        <div className="top-actions">
          <a className={`top-icon ${isOn('apps') ? 'active' : ''}`} href="#/apps" aria-label={t('ma_apps')} title={t('ma_apps')}>
            <Icon name="apps" size={22} />
          </a>
          {staff?.role && (
            <a className={`top-icon ${isOn('admin') ? 'active' : ''}`} href="#/admin" aria-label={t('admin')}>
              <Icon name="shield" size={22} />{count(staffWaits)}
            </a>
          )}
          {APP.releasesRepo && (
            <a className={`top-icon top-get-app ${isOn('download') ? 'active' : ''}`} href="#/download" aria-label={t('getAndroidApp')} title={t('getAndroidApp')}>
              {isAndroid() ? <span className="get-pill">{t('dl_getApp')}</span> : <Icon name="download" size={22} />}
            </a>
          )}
          <a className={`top-icon ${isOn('alerts') ? 'active' : ''}`} href="#/alerts" aria-label={t('notifications')}>
            <Icon name="bell" size={24} />
            {count(unread)}
          </a>
          <a className={`top-icon ${isOn('settings') ? 'active' : ''}`} href="#/settings" aria-label={t('settings')}>
            <Icon name="settings" size={22} />
          </a>
        </div>
        <ProfileMenu />
      </div>
    </header>
  );
}
