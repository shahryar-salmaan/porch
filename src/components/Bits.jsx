import { useEffect, useState } from 'react';
import { BADGES, STATUS_COLOR } from '../config.js';
import { Icon } from './Icons.jsx';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { loadBadgeCatalog } from '../lib/util.js';

export function Avatar({ profile, size = 40 }) {
  const { statusOf } = useApp();
  const t = useT();
  const live = profile?.id ? statusOf(profile.id) : null;
  const initial = (profile?.display_name || profile?.username || '?').trim().charAt(0).toUpperCase();
  return (
    <span className="avatar" style={{ width: size, height: size, fontSize: size * 0.42 }}>
      {profile?.avatar_url ? <img src={profile.avatar_url} alt="" /> : initial}
      {live && (
        <span
          className="dot"
          title={t(`st_${live.state}`)}
          style={{ background: STATUS_COLOR[live.state], width: size * 0.3, height: size * 0.3 }}
        />
      )}
    </span>
  );
}

export function BadgeIcons({ badges }) {
  const t = useT();
  if (!badges?.length) return null;
  return (
    <span className="badge-icons">
      {badges.map((b) =>
        BADGES[b] ? (
          <span key={b} title={t(`b_${b}`)}>
            <Icon name={BADGES[b]} size={15} />
          </span>
        ) : null,
      )}
    </span>
  );
}

export function BadgeList({ badges }) {
  const t = useT();
  const [catalog, setCatalog] = useState({});
  useEffect(() => {
    let alive = true;
    loadBadgeCatalog().then((c) => alive && setCatalog(c));
    return () => { alive = false; };
  }, []);
  if (!badges?.length) return null;
  return (
    <div className="badge-list">
      {badges.map((b) => {
        // built-in badges have translated names; staff-made ones use their own
        const known = BADGES[b];
        const c = catalog[b];
        if (!known && !c) return null;
        const name = known ? t(`b_${b}`) : c.name;
        const hint = known ? t(`b_${b}_hint`) : c.description;
        return (
          <span key={b} className="badge-chip" title={hint}>
            <Icon name={c?.icon || known} size={15} /> {name}
          </span>
        );
      })}
    </div>
  );
}

export function StatusLine({ id }) {
  const { statusOf } = useApp();
  const t = useT();
  const live = statusOf(id);
  if (!live) return null;
  return (
    <span className="status-line">
      <span className="dot inline" style={{ background: STATUS_COLOR[live.state] }} />
      {t(`st_${live.state}`)}
      {live.activity && live.state !== 'offline' ? ` · ${live.activity}` : ''}
    </span>
  );
}

export function ProfileLink({ profile, children }) {
  return <a href={`#/u/${encodeURIComponent(profile.username)}`}>{children}</a>;
}

// Blue tick for verified profiles and a BOT label for bots.
export function NameBadges({ profile }) {
  const t = useT();
  if (!profile) return null;
  return (
    <>
      {profile.verified && (
        <span className="tick" title={t(`verified_${profile.verified}`)}>
          <Icon name="verified" size={16} strokeWidth={2.2} label={t(`verified_${profile.verified}`)} />
        </span>
      )}
      {profile.is_bot && <span className="bot-tag">BOT</span>}
    </>
  );
}
