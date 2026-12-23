import { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import { toast } from '../lib/feedback.jsx';
import { APP } from '../config.js';
import { useT } from '../lib/i18n.jsx';
import { Icon } from './Icons.jsx';

// The public page where anyone (signed in or not) gets the Android app.
// It reads the newest release from the PUBLIC releases repository on GitHub,
// which the Android build publishes to automatically (see ANDROID.md).

const isAndroid = () => /Android/i.test(navigator.userAgent);

// Always the newest app (the build uploads a copy named Porch.apk).
export const directApkUrl = () => `https://github.com/${APP.releasesRepo}/releases/latest/download/Porch.apk`;

export async function latestRelease() {
  if (!APP.releasesRepo) return null;
  const res = await fetch(`https://api.github.com/repos/${APP.releasesRepo}/releases/latest`, {
    headers: { Accept: 'application/vnd.github+json' },
  });
  if (res.status === 404) return null; // nothing published yet
  // GitHub's API allows 60 lookups an hour per network. If it says no, still
  // offer the newest app through a link that needs no lookup.
  if (!res.ok) return { url: directApkUrl() };
  const r = await res.json();
  // Prefer the copy named with its version (Porch-1.0.42.apk), so the saved file says which version it is.
  const apks = (r.assets || []).filter((a) => a.name.endsWith('.apk'));
  const apk = apks.find((a) => /^Porch-.+\.apk$/.test(a.name)) || apks.find((a) => a.name === 'Porch.apk') || apks[0];
  if (!apk) return null;
  return {
    version: (r.name || r.tag_name || '').replace(/^Porch\s*/, ''),
    notes: r.body || '',
    date: r.published_at,
    url: apk.browser_download_url,
    size: apk.size,
  };
}

export default function Download({ signedIn }) {
  const t = useT();
  const [rel, setRel] = useState(undefined); // undefined = loading, null = none
  useEffect(() => {
    latestRelease().then(setRel, () => setRel(APP.releasesRepo ? { url: directApkUrl() } : null));
  }, []);
  const mb = rel?.size ? (rel.size / 1048576).toFixed(1) : null;

  return (
    <div className="download-page">
      {!signedIn && (
        <header className="download-top">
          <a href="#/" className="download-logo"><img src="/icon.svg" alt="" /> {APP.name}</a>
          <a className="btn small" href="#/">{t('signIn')}</a>
        </header>
      )}
      <section className="download-hero">
        <img className="download-icon" src="/icon.svg" alt="" />
        <h1>{t('dl_title', { app: APP.name })}</h1>
        <p className="muted">{t('dl_sub')}</p>
        {rel === undefined && <p className="muted">{t('loading')}</p>}
        {rel === null && <p className="muted">{APP.releasesRepo ? t('dl_none') : t('androidNoLink')}</p>}
        {rel && (
          <>
            <a className="btn primary download-btn" href={rel.url}>
              <Icon name="download" size={20} /> {rel.version ? t('dl_buttonVersion', { v: rel.version }) : t('dl_button')}
            </a>
            {(mb || rel.date) && <p className="muted small">
              {[mb && `${mb} MB`, rel.date && t.date(rel.date)].filter(Boolean).join(' · ')}
            </p>}
            {!isAndroid() && <OnComputer />}
          </>
        )}
      </section>

      <section className="download-features">
        {[['bell', 'dl_f_push'], ['chat', 'dl_f_heads'], ['zap', 'dl_f_fast'], ['rocket', 'dl_f_updates']].map(([icon, key]) => (
          <div key={key} className="download-feature">
            <span className="stat-icon"><Icon name={icon} size={18} /></span>
            <span className="small">{t(key)}</span>
          </div>
        ))}
      </section>

      <section className="card download-steps">
        <h3>{t('dl_howTitle')}</h3>
        <ol>
          <li><strong>{t('dl_s1')}</strong><span className="muted small block">{t('dl_s1h')}</span></li>
          <li><strong>{t('dl_s2')}</strong><span className="muted small block">{t('dl_s2h')}</span></li>
          <li><strong>{t('dl_s3')}</strong><span className="muted small block">{t('dl_s3h')}</span></li>
          <li><strong>{t('dl_s4')}</strong><span className="muted small block">{t('dl_s4h')}</span></li>
        </ol>
        <p className="muted small icon-line"><Icon name="lock" size={13} /> {t('dl_safe')}</p>
      </section>

      {rel?.notes && (
        <section className="card">
          <h3>{t('dl_new')}</h3>
          <p className="small pre-wrap">{rel.notes}</p>
        </section>
      )}
    </div>
  );
}

// A small "Get the app" bar for people using the website on an Android phone.
export function GetAppBar() {
  const t = useT();
  const [hidden, setHidden] = useState(() => localStorage.getItem('porch.getapp.hidden') === '1');
  if (hidden || !isAndroid() || !APP.releasesRepo) return null;
  return (
    <div className="get-app">
      <img src="/icon.svg" alt="" />
      <span className="grow small"><strong>{t('dl_barTitle')}</strong><span className="block muted">{t('dl_barSub')}</span></span>
      <a className="btn small primary" href="#/download">{t('dl_barGet')}</a>
      <button className="icon-btn" aria-label={t('close')} onClick={() => { localStorage.setItem('porch.getapp.hidden', '1'); setHidden(true); }}>
        <Icon name="close" size={16} />
      </button>
    </div>
  );
}

// On a computer: a QR code to scan with the phone's camera, and the link to copy.
function OnComputer() {
  const t = useT();
  const url = `${window.location.origin}/#/download`;
  const [qr, setQr] = useState(null);
  useEffect(() => {
    QRCode.toDataURL(url, { margin: 1, width: 280, color: { dark: '#141414', light: '#ffffff' } }).then(setQr, () => setQr(null));
  }, [url]);
  async function copy() {
    try { await navigator.clipboard.writeText(url); toast(t('linkCopied')); } catch { window.prompt(t('dl_copyLink'), url); }
  }
  return (
    <div className="download-computer">
      {qr && <img className="download-qr" src={qr} alt="" width="140" height="140" />}
      <div className="download-computer-text">
        <strong>{t('dl_onComputer')}</strong>
        <span className="muted small">{t('dl_onComputerHelp')}</span>
        <div className="download-link-row">
          <code>{url.replace(/^https?:\/\//, '')}</code>
          <button className="btn small" onClick={copy}><Icon name="copy" size={16} /> {t('dl_copyLink')}</button>
        </div>
      </div>
    </div>
  );
}
