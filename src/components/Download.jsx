import { useEffect, useRef, useState } from 'react';
import { toast } from '../lib/feedback.jsx';
import { APP } from '../config.js';
import { useT } from '../lib/i18n.jsx';
import { Icon } from './Icons.jsx';
import { viewAs } from '../lib/viewAs.js';
import { appAskHidden, chromeLink, hideAppAsk, insideAnotherApp, isAndroid, isIPhone } from '../lib/getApp.js';

// The public page where anyone (signed in or not) gets the Android app.
// It reads the newest release from the PUBLIC releases repository on GitHub,
// which the Android build publishes to automatically (see ANDROID.md).

// The short address to share: a small page with a picture for Messenger and Facebook, that opens this one.
const shareUrl = () => `${window.location.origin}/get/`;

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
  const [guide, setGuide] = useState(false); // the download was started
  useEffect(() => {
    latestRelease().then(setRel, () => setRel(APP.releasesRepo ? { url: directApkUrl() } : null));
  }, []);
  const mb = rel?.size ? (rel.size / 1048576).toFixed(1) : null;
  const about = [rel?.version && t('dl_version', { v: rel.version }), mb && `${mb} MB`, rel?.date && t.date(rel.date)].filter(Boolean).join(' · ');
  const blocked = isAndroid() && insideAnotherApp();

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
        {isIPhone() ? <OnIPhone /> : (
          <>
            {rel === undefined && <p className="muted">{t('loading')}</p>}
            {rel === null && <p className="muted">{APP.releasesRepo ? t('dl_none') : t('androidNoLink')}</p>}
            {rel && blocked && <OpenInChrome url={rel.url} />}
            {rel && !blocked && isAndroid() && (
              <a className="btn primary download-btn" href={rel.url} onClick={() => setGuide(true)}><Icon name="download" size={26} /> {t('dl_big')}</a>
            )}
            {rel && !isAndroid() && <OnComputer apk={rel.url} />}
            {rel && about && <p className="muted small">{about}</p>}
          </>
        )}
      </section>

      {guide && <NextSteps url={rel.url} />}

      <section className="download-features">
        {[['bell', 'dl_f_push'], ['chat', 'dl_f_heads'], ['zap', 'dl_f_fast'], ['rocket', 'dl_f_updates']].map(([icon, key]) => (
          <div key={key} className="download-feature">
            <span className="stat-icon"><Icon name={icon} size={18} /></span>
            <span className="small">{t(key)}</span>
          </div>
        ))}
      </section>

      {!guide && !isIPhone() && <section className="card download-steps">
        <h2>{t('dl_howTitle')}</h2>
        <ol>
          <li><strong>{t('dl_s1')}</strong><span className="muted small block">{t('dl_s1h')}</span></li>
          <Steps />
        </ol>
        <p className="muted small icon-line"><Icon name="lock" size={13} /> {t('dl_safe')}</p>
      </section>}

      {!isIPhone() && <section className="card download-help">
        <h2>{t('dl_helpTitle')}</h2>
        {['find', 'warn', 'fail', 'mess'].map((k) => <details key={k}><summary>{t(`dl_h_${k}`)}</summary><p>{t(`dl_h_${k}A`)}</p></details>)}
      </section>}

      {rel?.notes && (
        <section className="card">
          <h3>{t('dl_new')}</h3>
          <p className="small pre-wrap">{rel.notes}</p>
        </section>
      )}
    </div>
  );
}

// What the phone shows after the file is downloaded, one small picture for each step.
function Steps() {
  const t = useT();
  return (
    <>
      <li><strong>{t('dl_s2')}</strong><span className="muted small block">{t('dl_s2h')}</span>
        <span className="dl-pic" aria-hidden="true"><span className="dl-note"><img src="/icon.svg" alt="" /><span><b>Porch.apk</b><i>{t('dl_picDone')}</i></span></span></span></li>
      <li><strong>{t('dl_s3')}</strong><span className="muted small block">{t('dl_s3h')}</span>
        <span className="dl-pic" aria-hidden="true"><span className="dl-note"><span><b>{t('dl_picAllow')}</b></span><span className="dl-switch" /></span></span></li>
      <li><strong>{t('dl_s4')}</strong><span className="muted small block">{t('dl_s4h')}</span>
        <span className="dl-pic" aria-hidden="true"><span className="dl-note"><img src="/icon.svg" alt="" /><span><b>{t('dl_picInstall')}</b></span><em>{t('dl_picButton')}</em></span></span></li>
    </>
  );
}

// Shown the moment the download starts, because this is where people got lost.
function NextSteps({ url }) {
  const t = useT();
  const box = useRef(null);
  useEffect(() => { box.current?.scrollIntoView({ block: 'start', behavior: 'smooth' }); box.current?.focus({ preventScroll: true }); }, []);
  return (
    <section className="card download-steps download-now" ref={box} tabIndex={-1} aria-live="polite">
      <h2>{t('dl_started')}</h2>
      <p>{t('dl_nowDo')}</p>
      <ol><Steps /></ol>
      <p className="muted small">{t('dl_notStarted')} <a className="link" href={url}>{t('dl_again')}</a></p>
    </section>
  );
}

// Messenger's and Facebook's own browser often can't save the app: Chrome first.
function OpenInChrome({ url }) {
  const t = useT();
  return (
    <div className="download-chrome">
      <strong>{t('dl_chromeTitle')}</strong>
      <span className="muted small">{t('dl_chromeWhy')}</span>
      <a className="btn primary download-btn" href={chromeLink(shareUrl())}><Icon name="globe" size={22} /> {t('dl_chrome')}</a>
      <span className="small">{t('dl_chromeElse')}</span>
      <div className="row"><CopyLink /><a className="link small" href={url}>{t('dl_tryHere')}</a></div>
    </div>
  );
}

function OnIPhone() {
  const t = useT();
  return (
    <div className="download-chrome">
      <strong>{t('dl_iosTitle')}</strong>
      <span>{t('dl_iosHow')}</span>
      <a className="btn primary download-btn" href="#/">{t('dl_iosOpen')}</a>
    </div>
  );
}

function CopyLink() {
  const t = useT();
  async function copy() {
    try { await navigator.clipboard.writeText(shareUrl()); toast(t('linkCopied')); } catch { window.prompt(t('dl_copyLink'), shareUrl()); }
  }
  return <button type="button" className="btn small" onClick={copy}><Icon name="copy" size={16} /> {t('dl_copyLink')}</button>;
}

/** Phones: a clear "get the app" card, back three days after it's closed. Computers: the same, smaller. */
export function GetAppBar() {
  const t = useT();
  const [hidden, setHidden] = useState(appAskHidden);
  if (hidden || viewAs || isIPhone() || !APP.releasesRepo) return null;
  const close = (forGood) => { hideAppAsk(forGood); setHidden(true); };
  if (!isAndroid()) return (
    <div className="get-app">
      <img src="/icon.svg" alt="" />
      <span className="grow small"><strong>{t('dl_barDesk')}</strong><span className="block muted">{t('dl_barDeskSub')}</span></span>
      <a className="btn small primary" href="#/download">{t('dl_barDeskGet')}</a>
      <button className="icon-btn" aria-label={t('close')} onClick={() => close(false)}><Icon name="close" size={16} /></button>
    </div>
  );
  return (
    <section className="get-app-big" aria-label={t('dl_barTitle')}>
      <img src="/icon.svg" alt="" />
      <h2>{t('dl_askTitle')}</h2>
      <p>{t('dl_askSub')}</p>
      <a className="btn download-btn" href="#/download"><Icon name="download" size={22} /> {t('dl_big')}</a>
      <div className="row"><button type="button" onClick={() => close(false)}>{t('dl_later')}</button><button type="button" onClick={() => close(true)}>{t('dl_haveIt')}</button></div>
    </section>
  );
}

/** On the sign-in page: impossible to miss on an Android phone, a quiet card anywhere else. */
export function AuthGetApp() {
  const t = useT();
  if (!APP.releasesRepo) return null;
  return (
    <a className={`auth-app ${isAndroid() ? 'on' : ''}`} href="#/download">
      <img src="/icon.svg" alt="" />
      <span className="grow"><strong>{t(isAndroid() ? 'dl_authTitle' : 'dl_barDesk')}</strong><span className="small">{t('dl_authSub')}</span></span>
      <Icon name="download" size={24} />
    </a>
  );
}

// On a computer: a QR code to scan with the phone's camera, and the link to copy.
function OnComputer({ apk }) {
  const t = useT();
  const url = shareUrl();
  const [qr, setQr] = useState(null);
  useEffect(() => {
    // the QR maker is downloaded only on this page
    import('qrcode').then((m) => (m.default || m).toDataURL(url, { margin: 1, width: 400, color: { dark: '#141414', light: '#ffffff' } })).then(setQr, () => setQr(null));
  }, [url]);
  return (
    <div className="download-computer">
      {qr && <img className="download-qr" src={qr} alt={t('dl_qrAlt', { url })} width="180" height="180" />}
      <div className="download-computer-text">
        <strong>{t('dl_onComputer')}</strong>
        <span className="muted small">{t('dl_onComputerHelp')}</span>
        <div className="download-link-row"><code>{url.replace(/^https?:\/\//, '').replace(/\/$/, '')}</code><CopyLink /></div>
        <a className="link small" href={apk}>{t('dl_fileHere')}</a>
      </div>
    </div>
  );
}
