import { useState } from 'react';
import { supabase } from '../supabase.js';
import { Icon } from './Icons.jsx';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';

// How a message from Porch will look in somebody's notifications.
export function FromPorchPreview({ title, body, link }) {
  const t = useT();
  if (!title.trim() && !body.trim()) return null;
  return (
    <div className="from-porch-preview">
      <span className="muted small">{t('noticePreview')}</span>
      <div className="notification broadcast-note unread">
        <span className="note-pic broadcast-pic"><img src="/icon.svg" alt="" /></span>
        <div className="grow note-text">
          <strong>{title.trim()}</strong> <span className="pill">{t('fromPorch')}</span>
          <span className="block broadcast-body">{body.trim()}</span>
          {link?.trim() && <span className="small tag-link">{t('openLink')}</span>}
          <span className="muted small block">{t('justNow')}</span>
        </div>
        <span className="unread-dot" />
      </div>
    </div>
  );
}

// Write to one person or page as Porch (power notice.send, database update 148): it comes in their
// notifications and on their phone. [badge]: from a badge request, with words to ask for proof.
export function NoticeTool({ profile, badge = false }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const [title, setTitle] = useState('');
  const [body, setBody] = useState('');
  const [busy, setBusy] = useState(false);
  async function send() {
    setBusy(true);
    const { error } = await supabase.rpc('send_notice', { p_profile: profile.id, p_title: title.trim(), p_body: body.trim() });
    setBusy(false);
    if (error) return showError(error);
    toast(t('noticeSent'));
    setTitle(''); setBody(''); setOpen(false);
  }
  if (!open) return <button type="button" className="btn small" onClick={() => setOpen(true)}><Icon name="send" size={15} /> {t('sendNotice')}</button>;
  return (
    <div className="staff-block notice-tool">
      <h4><Icon name="send" size={16} /> {t('sendNotice')}</h4>
      <p className="muted small">{t('sendNoticeHelp')}</p>
      {badge && !body && <button type="button" className="btn small ghost" onClick={() => { setTitle(t('proofTitle')); setBody(t('proofWords', { name: profile.username })); }}>{t('proofAsk')}</button>}
      <input className="input" maxLength={120} placeholder={t('noticeTitle')} aria-label={t('noticeTitle')} value={title} onChange={(e) => setTitle(e.target.value)} />
      <textarea className="input" rows={6} maxLength={2000} placeholder={t('noticeBody')} aria-label={t('noticeBody')} value={body} onChange={(e) => setBody(e.target.value)} />
      <FromPorchPreview title={title} body={body} />
      <div className="row gap">
        <button type="button" className="btn small primary" disabled={busy || !title.trim() || !body.trim()} onClick={send}>{t('send')}</button>
        <button type="button" className="btn small ghost" onClick={() => setOpen(false)}>{t('cancel')}</button>
      </div>
    </div>
  );
}
