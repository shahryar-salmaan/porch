import { coverPlace, placeStyle, plainCover } from '../lib/coverPlace.js';
import { GOLD, SEAL, SIGNS, STAFF } from '../lib/verifiedSigns.js';
import { fastPhoto } from '../lib/photoHost.js';
import { createContext, useContext, useEffect, useId, useLayoutEffect, useRef, useState } from 'react';
import { initialsOf } from '../lib/initials.js';
import { BADGES, STATUS_COLOR } from '../config.js';
import { BADGE_ART } from '../lib/badgeArt.js';
import { Icon } from './Icons.jsx';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { nameStyle, useCompany, useLook } from '../lib/looks.js';
import ShopFrame from './ShopFrame.jsx';
import { friendlyError, loadBadgeCatalog } from '../lib/util.js';

// Same colours and the same choice as the Android app, so a person looks the same everywhere.
const AVATAR_COLORS = ['#d9692b', '#7b5cd6', '#2e9e5b', '#2b7bd9', '#c8412f', '#b08a1e', '#1e9aa8', '#9c4a8b'];
function javaHash(s) {
  let h = 0;
  for (let i = 0; i < s.length; i++) h = (Math.imul(31, h) + s.charCodeAt(i)) | 0;
  return h;
}
export const avatarColor = (name) => AVATAR_COLORS[(javaHash(name || '') & 0x7fffffff) % AVATAR_COLORS.length];

export const FeedPresenceContext = createContext(false);

function useVisiblePresence(id) {
  const { statusOf } = useApp() || {}; // nobody is signed in on the sign-in page
  const onlineOnly = useContext(FeedPresenceContext);
  const live = id ? statusOf(id) : null;
  if (onlineOnly === 'none') return null; // "View as": they can't see your status
  return onlineOnly && live?.state !== 'online' ? null : live;
}

// Inside a conversation, a moving (GIF) profile picture shows its first picture only.
export const StillPictures = createContext(false);
const stills = new Map(); // address -> its first picture, small, ready to draw

function StillPicture({ src }) {
  const ref = useRef(null);
  useLayoutEffect(() => {
    let active = true;
    const draw = (from) => {
      const c = ref.current;
      if (!active || !c) return;
      c.width = from.width; c.height = from.height;
      c.getContext('2d').drawImage(from, 0, 0);
    };
    const kept = stills.get(src);
    if (kept) { draw(kept); return undefined; }
    const img = new Image();
    img.onload = () => {
      const side = Math.min(img.naturalWidth, img.naturalHeight);
      const small = document.createElement('canvas');
      small.width = small.height = Math.min(side, 200) || 1;
      small.getContext('2d').drawImage(img, (img.naturalWidth - side) / 2, (img.naturalHeight - side) / 2, side, side, 0, 0, small.width, small.height);
      if (stills.size > 100) stills.delete(stills.keys().next().value);
      stills.set(src, small);
      draw(small);
    };
    img.onerror = () => { if (img.src !== src) { img.onerror = null; img.src = src; } };
    img.src = fastPhoto(src);
    return () => { active = false; };
  }, [src]);
  return <canvas ref={ref} aria-hidden="true" />;
}

// frame: a shop item to show instead of the one the person wears (the shop's try-on)
export function Avatar({ profile, size = 40, frame: tryOn }) {
  const t = useT();
  const still = useContext(StillPictures);
  const live = useVisiblePresence(profile?.id);
  const look = useLook(size >= 24 ? profile?.look_id || profile?.id : null);
  const frame = tryOn || look.frame;
  const name = (profile?.display_name || profile?.username || '').trim();
  const initials = initialsOf(name);
  const photo = Boolean(profile?.avatar_url);
  // the online dot: on the edge of the circle, and never bigger than 18px
  const dot = Math.min(size * 0.3, 18);
  const dotAt = Math.max(-1, size * 0.146 - dot / 2);
  return (
    <span
      className={`avatar ${photo ? '' : 'initials'} ${frame ? 'framed' : ''}`}
      style={{ width: size, height: size, fontSize: size * (frame ? 0.31 : 0.38), background: photo || frame ? undefined : avatarColor(name) }}
    >
      {photo && still && /\.gif(\?|$)/i.test(profile.avatar_url) ? <StillPicture src={profile.avatar_url} />
        : photo ? <img src={profile.avatar_url} alt="" /> : frame ? <span className="in-frame" style={{ background: avatarColor(name) }}>{initials}</span> : initials}
      {frame && <ShopFrame item={frame} moving={size >= 40} />}
      {live && (
        <span
          className="dot"
          title={t(`st_${live.state}`)}
          style={{ background: STATUS_COLOR[live.state], width: dot, height: dot, right: dotAt, bottom: dotAt }}
        />
      )}
    </span>
  );
}

/** A badge's colourful picture. They are collected on the profile, never beside a name (the owner's wish). */
export function BadgeArt({ name, size = 24, title }) {
  return (
    <svg width={size} height={size} viewBox="0 0 64 64" strokeLinecap="round" strokeLinejoin="round" role={title ? 'img' : undefined} aria-label={title} aria-hidden={title ? undefined : true}>
      {(BADGE_ART[name] || BADGE_ART.star).map(([d, fill, stroke, w], i) => <path key={i} d={d} fill={fill || 'none'} stroke={stroke || undefined} strokeWidth={w || undefined} />)}
    </svg>
  );
}

/** The badges on a profile in one small pill; a click shows them all with what they mean. children: a button for the owner of the profile. tests: the badges of someone's test results; onTest opens one. */
export function BadgeList({ badges, name, tests = [], onTest, children = null }) {
  const t = useT();
  const [catalog, setCatalog] = useState({});
  const [open, setOpen] = useState(false);
  useEffect(() => {
    let alive = true;
    loadBadgeCatalog().then((c) => alive && setCatalog(c));
    return () => { alive = false; };
  }, []);
  if (!badges?.length && !tests.length) return children;
  // built-in badges have their names in i18n; staff-made ones use their own
  const list = (badges || []).map((b) => {
    const known = BADGES[b]; const c = catalog[b];
    return known || c ? { key: b, icon: c?.icon || known, name: known ? t(`b_${b}`) : c.name, about: known ? t(`b_${b}_hint`) : c.description } : null;
  }).filter(Boolean).concat(tests.map((b) => ({ about: t('bt_from'), ...b })));
  return (
    <div className="badge-list">
      <button type="button" className="badge-strip" aria-label={t('badges_see')} onClick={() => setOpen(true)}>
        {list.slice(0, 6).map((b) => <BadgeArt key={b.key} name={b.icon} title={b.name} />)}
        {list.length > 6 && <span>+{list.length - 6}</span>}
      </button>
      {open && (
        <div className="modal-backdrop" onClick={() => setOpen(false)}>
          <div className="modal card badge-sheet" role="dialog" aria-modal="true" aria-label={t('badgesLabel')} onClick={(e) => e.stopPropagation()}>
            <h2>{name ? t('badges_of', { name }) : t('badgesLabel')}</h2>
            <div className="badge-grid">
              {list.map((b) => <div key={b.key}><BadgeArt name={b.icon} size={52} /><strong>{b.name}</strong><span className="small muted">{b.about}</span>{b.test && onTest && <button type="button" className="link-btn small" onClick={() => { setOpen(false); onTest(b.test); }}>{t('bt_see')}</button>}</div>)}
            </div>
            <div className="row end"><button type="button" className="btn primary" onClick={() => setOpen(false)}>{t('done')}</button></div>
          </div>
        </div>
      )}
      {children}
    </div>
  );
}

export function StatusLine({ id }) {
  const t = useT();
  const live = useVisiblePresence(id);
  const onlineOnly = useContext(FeedPresenceContext);
  if (!live || onlineOnly) return null;
  return (
    <span className="status-line">
      <span className="dot inline" style={{ background: STATUS_COLOR[live.state] }} />
      {t(`st_${live.state}`)}
      {live.activity && live.state !== 'offline' ? ` · ${live.activity}` : ''}
    </span>
  );
}

// A name in the font and colour the person wears from the coin shop, if any. look: to try things on in the shop.
// Emoji keep their own colours. big: a moving colour moves only there. Used on profiles and in chats; names in the feed and comments stay plain.
const EMOJI = /(\p{Extended_Pictographic}(?:\ufe0f|\p{Emoji_Modifier}|\u200d\p{Extended_Pictographic})*|\p{Regional_Indicator}{2})/u;
export function PersonName({ profile, id = profile?.id, look: tryOn, big = false }) {
  const worn = useLook(tryOn ? null : id);
  const { name: color, font } = tryOn || worn;
  const name = profile.display_name;
  if (!color && !font) return name;
  const cls = `${font ? `name-font nf-${font.style}` : ''} ${color ? `shop-name ${big && color.style === 'shine' ? 'shine' : ''}` : ''}`;
  return <span className={cls} style={nameStyle(color)}>{color ? name.split(EMOJI).map((x, i) => (i % 2 ? <span key={i} className="own-color">{x}</span> : x)) : name}</span>;
}

export function ProfileLink({ profile, children }) {
  return <a href={`#/u/${encodeURIComponent(profile.username)}`}>{children}</a>;
}

// Blue (creators, public figures, businesses); news, organizations and government have their own; gold tick (official);
// green shield (proved who they are with an ID),
// and a BOT label for bots.
function GoldSeal({ label }) {
  const id = useId();
  return (
    <svg className="sign gold" width={17} height={17} viewBox="0 0 24 24" role="img" aria-label={label}>
      <defs>
        <linearGradient id={id} x1="5" y1="2" x2="19" y2="22" gradientUnits="userSpaceOnUse"><stop offset="0" stopColor="#FFE58A" /><stop offset=".45" stopColor="#F2BE2E" /><stop offset="1" stopColor="#C98A0C" /></linearGradient>
      </defs>
      <path d={GOLD.seal} style={{ fill: `url(#${id})`, stroke: '#CE9A28', strokeWidth: 0.7 }} />
      <path d={GOLD.tick} style={{ fill: 'none', stroke: '#3B2500', strokeWidth: 2.5, strokeLinecap: 'round', strokeLinejoin: 'round' }} />
    </svg>
  );
}
/** The logo of where somebody works, beside their name (update 211): a square with round corners, never taken for a tick or a face. */
export function CompanyLogo({ company, link = false }) {
  const t = useT();
  const title = t('team_worksAt', { name: company.name });
  const inside = company.logo ? <img src={fastPhoto(company.logo)} alt="" /> : <b>{[...(company.name || '?')][0].toUpperCase()}</b>;
  return link && company.username
    ? <a className="company-logo" href={`#/u/${encodeURIComponent(company.username)}`} title={title} aria-label={title}>{inside}</a>
    : <span className="company-logo" title={title} role="img" aria-label={title}>{inside}</span>;
}
/** [openCompany]: the logo opens the company's page (on a profile; in a list a touch belongs to the row). */
export function NameBadges({ profile, openCompany = false }) {
  const t = useT();
  const company = useCompany(profile?.id);
  if (!profile) return null;
  return (
    <>
      {profile.verified && (
        <span className={`tick ${profile.verified}`} title={t(`verified_${profile.verified}`)}>
          {profile.verified === 'staff'
            ? <svg className="sign" width={16} height={16} viewBox="0 0 24 24" role="img" aria-label={t('verified_staff')}><path d={SEAL} /><path className="house" d={STAFF.house} /><path d={STAFF.dots} /></svg>
            : profile.verified === 'official' ? <GoldSeal label={t('verified_official')} />
            : SIGNS[profile.verified]
            ? <svg className="sign" width={16} height={16} viewBox="0 0 24 24" role="img" aria-label={t(`verified_${profile.verified}`)}><path fillRule="evenodd" d={`${SEAL} ${SIGNS[profile.verified]}`} /></svg>
            : <Icon name={profile.verified === 'identity' ? 'idCheck' : 'verified'} size={16} strokeWidth={2.2} label={t(`verified_${profile.verified}`)} />}
        </span>
      )}
      {company && <CompanyLogo company={company} link={openCompany} />}
      {profile.is_bot && <span className="bot-tag">BOT</span>}
    </>
  );
}

// Shown in place of a list that could not be loaded, so a bad connection never
// looks like "you have no friends" or "you have no chats".
export function LoadFailed({ error, onRetry }) {
  const t = useT();
  return (
    <div className="load-failed" role="alert">
      <p className="muted">{friendlyError(error)}</p>
      <button type="button" className="btn small" onClick={onRetry}>{t('tryAgain')}</button>
    </div>
  );
}

/** A cover, filling its box. A moving one shows the part its owner chose. */
export function CoverPhoto({ url, place = coverPlace(url) }) {
  return <img src={plainCover(url)} alt="" style={placeStyle(place)} />;
}
