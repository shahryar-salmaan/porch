import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { fastPhoto } from '../lib/photoHost.js';
import { CARD_COLORS, drawCard, profileLink } from '../lib/qrCard.js';
import { Icon } from './Icons.jsx';
import { Sheet } from './apps/Shared.jsx';

/** A profile's QR card: any phone's camera opens the profile with it. Share it, save it, or copy the link. */
export function QrSheet({ profile, onClose }) {
  const t = useT();
  const canvas = useRef(null);
  const [color, setColor] = useState(() => Number(localStorage.getItem('porch-qr-color')) || 0);
  const [ready, setReady] = useState(false);
  const { display_name: name, username, avatar_url: avatar } = profile;
  useEffect(() => {
    let on = true;
    // drawn aside first, so quick changes of colour never mix
    const c = document.createElement('canvas');
    drawCard(c, { name, username, avatar: [fastPhoto(avatar), avatar], colors: CARD_COLORS[color] || CARD_COLORS[0] }).then(() => {
      if (!on || !canvas.current) return;
      canvas.current.width = c.width; canvas.current.height = c.height; canvas.current.getContext('2d').drawImage(c, 0, 0); setReady(true);
    }, (e) => on && showError(e));
    return () => { on = false; };
  }, [name, username, avatar, color]);
  const file = () => new Promise((done, no) => { canvas.current.toBlob((b) => (b ? done(new File([b], `porch-${username}.png`, { type: 'image/png' })) : no(new Error(t('qr_failed')))), 'image/png'); });
  async function saveIt() {
    try { const f = await file(), url = URL.createObjectURL(f); Object.assign(document.createElement('a'), { href: url, download: f.name }).click(); setTimeout(() => URL.revokeObjectURL(url), 10000); } catch { toast(t('qr_failed')); }
  }
  async function share() {
    try {
      const f = await file();
      if (navigator.canShare?.({ files: [f] })) await navigator.share({ files: [f], text: profileLink(username) }); else await saveIt();
    } catch (e) { if (e?.name !== 'AbortError') toast(t('qr_failed')); }
  }
  return createPortal(
    <Sheet title={t('qr_title')} onClose={onClose} className="qr-sheet">
      <canvas ref={canvas} role="img" aria-label={t('qr_alt', { link: profileLink(username) })} />
      <div className="qr-colors">{CARD_COLORS.map((c, i) => <button key={c[0]} type="button" className={i === color ? 'on' : ''} aria-label={t('qr_color')} aria-pressed={i === color} style={{ background: `linear-gradient(135deg, ${c})` }} onClick={() => { setColor(i); localStorage.setItem('porch-qr-color', i); }} />)}</div>
      <div className="row qr-actions">
        <button type="button" className="btn primary" disabled={!ready} onClick={share}><Icon name="send" size={18} /> {t('share')}</button>
        <button type="button" className="btn" disabled={!ready} onClick={saveIt}><Icon name="download" size={18} /> {t('save')}</button>
        <button type="button" className="btn" onClick={() => navigator.clipboard.writeText(profileLink(username)).then(() => toast(t('linkCopied')), () => toast(profileLink(username)))}><Icon name="link" size={18} /> {t('dl_copyLink')}</button>
      </div>
    </Sheet>, document.body,
  );
}
