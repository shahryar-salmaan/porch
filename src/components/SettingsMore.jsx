import { buildExport } from '../lib/dataExport.js';
import ListLoading from './ListLoading.jsx';
import { viewAs } from '../lib/viewAs.js';
import { useCallback, useEffect, useRef, useState } from 'react';
import { LINK_KINDS, cancelRequest, requestIdBadge } from '../lib/verification.js';
import { Icon } from './Icons.jsx';
import { friendlyError } from '../lib/util.js';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { getTheme, setTheme } from '../lib/theme.js';
import { dataSaverOn, setDataSaver } from '../lib/dataSaver.js';
import { autoPlayChoice, setAutoPlay } from '../lib/autoPlay.js';
import { Avatar, NameBadges } from './Bits.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import PasswordInput from './PasswordInput.jsx';

// ---------------------------------------------------------------- verification

export function VerificationSection() {
  const { me, version, refreshMe } = useApp();
  const t = useT();
  const [checked, setChecked] = useState(false);
  const [request, setRequest] = useState(undefined);
  const [kind, setKind] = useState(null);
  const [asking, setAsking] = useState(false);

  const load = useCallback(async () => {
    const { data } = await supabase
      .from('verification_requests')
      .select('id, kind, status, created_at, decline_reason')
      .eq('profile_id', me.id)
      .order('created_at', { ascending: false })
      .limit(1);
    // The profile kept in this tab can be older than the answer: ask again before saying a badge was removed.
    if (data?.[0]?.status === 'approved' && !me.verified && !checked) { await refreshMe(); setChecked(true); }
    setRequest(data?.[0] || null);
  }, [me.id, me.verified, checked, refreshMe]);

  useEffect(() => {
    load();
  }, [load, version]);

  async function cancel() {
    if (!(await ask(t('verifyCancelAsk'), { confirm: t('verifyCancel') }))) return;
    try { await cancelRequest(me.id); toast(t('verifyCancelled')); } catch (error) { showError(error); }
    load();
  }

  if (request === undefined) return null;
  const pending = request?.status === 'pending';
  const canId = !me.is_page && me.verified !== 'identity';
  const chosen = kind === 'identity' && !canId ? null : kind;
  // Someone with the ID badge can still ask for the blue one.
  const showForm = !pending && (!me.verified || (me.verified === 'identity' && asking));
  return (
    <section className="card form" id="verification">
      <h3>{t('verification')}</h3>
      {me.verified && (
        <div className="verify-now">
          <NameBadges profile={me} /> <div><strong>{t(`verified_${me.verified}`)}</strong><p className="small muted">{t(`youHave_${me.verified === 'identity' ? 'identity' : 'other'}`)}</p></div>
        </div>
      )}
      {me.verified === 'identity' && !pending && !asking && (
        <button className="btn small" onClick={() => { setAsking(true); setKind(null); }}>{t('verifyAskBlue')}</button>
      )}
      {pending && (
        <>
          <p><strong>{t('verificationPending')}</strong></p>
          <p className="small muted">{t(request.kind === 'identity' ? 'verifyPendingId' : 'verifyPendingBlue')}</p>
          {request.kind !== 'identity' && <p className="small muted">{t('verifyTeamNote')}</p>}
          <button className="btn small" onClick={cancel}>{t('verifyCancel')}</button>
        </>
      )}
      {showForm && (
        <>
          {request?.status === 'approved' && !me.verified && checked && <p className="small muted">{t('badgeRemoved')}</p>}
          {request?.status === 'declined' && (
            <p className="small error">
              {t('verificationDeclined')}
              {request.decline_reason ? ` ${t('declineReasonWas', { reason: request.decline_reason })}` : ''}
            </p>
          )}
          <div className="verify-kinds" role="radiogroup" aria-label={t('verifyAs')}>
            {(chosen ? [chosen] : canId ? ['everyone', 'identity', 'known', ...LINK_KINDS] : LINK_KINDS).filter((k) => k !== 'person' || !me.is_page).map((k) => (k === 'everyone' || k === 'known' ? <p key={k} className="verify-group">{t(`verifyFor_${k}`)}</p> : (
              <button key={k} type="button" role="radio" aria-checked={chosen === k} className={`verify-kind${chosen === k ? ' on' : ''}`} onClick={() => setKind(k)}>
                <NameBadges profile={{ verified: k }} />
                <span><strong>{t(`verifyKind_${k}`)}</strong><span className="small muted">{t(`verifyKind_${k}_what`)}</span></span>
              </button>
            )))}
          </div>
          {chosen && (
            <>
              <button type="button" className="link small" onClick={() => setKind(null)}>{t('verifyOther')}</button>
              <p className="verify-group">{t('verifyPreview')}</p>
              <div className="verify-preview">
                <Avatar profile={me} size={64} />
                <div className="grow"><strong>{me.display_name}</strong><NameBadges profile={{ verified: chosen }} /><div className="small muted">@{me.username} · {t(`verified_${chosen}`)}</div></div>
              </div>
            </>
          )}
          {chosen === 'identity' ? <IdForm key="id" profileId={me.id} onSent={load} /> : chosen && <BlueForm key={chosen} kind={chosen} onSent={load} />}
        </>
      )}
    </section>
  );
}

/** The blue badge: who you are and a link that shows it. */
function BlueForm({ kind, onSent }) {
  const t = useT();
  const [note, setNote] = useState('');
  const [link, setLink] = useState('');
  const [busy, setBusy] = useState(false);
  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    // The database checks everything: one request at a time, a day's wait after
    // a decline, a note, and a safe link.
    const { error } = await supabase.rpc('request_verification', { p_kind: kind, p_note: note.trim().slice(0, 500), p_link: link.trim().slice(0, 300) });
    setBusy(false);
    if (error) return showError(error);
    toast(t('verificationSent'));
    onSent();
  }
  return (
    <form onSubmit={submit}>
      <label>
        {t(`verifyAskAbout_${kind}`)}
        <textarea rows={3} maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} required />
      </label>
      <label>
        {t('verifyLink')}
        <input type="url" placeholder="https://" maxLength={300} value={link} onChange={(e) => setLink(e.target.value)} required />
      </label>
      <p className="small muted">{t(kind === 'government' ? 'verifyLinkHintGov' : 'verifyLinkHint')}</p>
      <p className="small muted">{t('verifyTeamNote')}</p>
      <button className="btn primary" disabled={busy}>{t('requestVerification')}</button>
    </form>
  );
}

/** The ID badge: one or two pictures of an official ID, sent to the private place. */
function IdForm({ profileId, onSent }) {
  const t = useT();
  const [sides, setSides] = useState([null, null]);
  const [agreed, setAgreed] = useState(false);
  const [busy, setBusy] = useState(false);
  const shown = useRef([]);
  useEffect(() => () => shown.current.forEach((u) => URL.revokeObjectURL(u)), []);

  function pick(i, file) {
    if (!file) return;
    const url = URL.createObjectURL(file);
    shown.current.push(url);
    setSides((s) => s.map((x, n) => (n === i ? { file, url } : x)));
  }
  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    try {
      await requestIdBadge(profileId, sides.filter(Boolean).map((s) => s.file));
      toast(t('verificationSent'));
      onSent();
    } catch (error) { showError(error); }
    setBusy(false);
  }
  return (
    <form onSubmit={submit}>
      <p className="small">{t('idWhich')}</p>
      <div className="id-sides">
        {sides.map((s, i) => (
          <div key={i} className="id-side">
            <label className={s ? 'id-pick has' : 'id-pick'}>
              {s ? <img src={s.url} alt={t(i ? 'idBack' : 'idFront')} /> : <><Icon name="camera" size={22} /><span>{t(i ? 'idBack' : 'idFront')}</span>{i === 1 && <span className="small muted">{t('idIfAny')}</span>}</>}
              <input type="file" accept="image/*" hidden disabled={busy} onChange={(e) => { pick(i, e.target.files[0]); e.target.value = ''; }} />
            </label>
            {s && <button type="button" className="link small" disabled={busy} onClick={() => setSides((x) => x.map((y, n) => (n === i ? null : y)))}>{t('remove')}</button>}
          </div>
        ))}
      </div>
      <ul className="small muted id-promises">
        <li>{t('idPromiseWho')}</li>
        <li>{t('idPromiseDeleted')}</li>
        <li>{t('idPromiseCover')}</li>
      </ul>
      <label className="check"><input type="checkbox" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} /> <span>{t('idAgree')}</span></label>
      <button className="btn primary" disabled={busy || !agreed || !sides[0]}>{busy ? t('sending') : t('idSend')}</button>
    </form>
  );
}

// ---------------------------------------------------------------- devices

function deviceName(ua = '') {
  const os = /Android/i.test(ua) ? 'Android' : /iPhone|iPad/i.test(ua) ? 'iPhone / iPad' : /Windows/i.test(ua) ? 'Windows'
    : /Mac OS/i.test(ua) ? 'Mac' : /Linux/i.test(ua) ? 'Linux' : '';
  const app = /; wv\)/.test(ua) ? 'Porch app' : /Edg\//.test(ua) ? 'Edge' : /OPR\//.test(ua) ? 'Opera'
    : /Firefox\//.test(ua) ? 'Firefox' : /Chrome\//.test(ua) ? 'Chrome' : /Safari\//.test(ua) ? 'Safari' : '';
  return [app, os].filter(Boolean).join(' on ') || 'Unknown device';
}

export function DevicesSection() {
  const t = useT();
  const [sessions, setSessions] = useState(null);
  const [error, setError] = useState('');

  const load = useCallback(async () => {
    const { data, error: err } = await supabase.rpc('my_sessions');
    setError(err ? friendlyError(err) : '');
    if (!err) setSessions(data || []);
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  async function logOut(s) {
    if (!(await ask(t('confirmLogOutDevice')))) return;
    const { error } = await supabase.rpc('end_session', { p_session: s.id });
    if (error) showError(error);
    load();
  }

  async function logOutOthers() {
    if (!(await ask(t('confirmLogOutOthers')))) return;
    const { error } = await supabase.auth.signOut({ scope: 'others' });
    if (error) showError(error);
    load();
  }

  return (
    <section className="card">
      <h3>{t('devices')}</h3>
      <p className="small muted">{t('devicesHint')}</p>
      {sessions === null && !error && <ListLoading />}
      {error && <p className="error small">{error}</p>}
      {error && !sessions && <button className="btn small" onClick={load}>{t('tryAgain')}</button>}
      {sessions?.map((s) => (
        <div key={s.id} className="person">
          <span className="device-icon"><Icon name={/Android|iPhone|iPad/i.test(s.user_agent || '') ? 'phone' : 'laptop'} size={22} /></span>
          <div className="grow">
            <strong>{deviceName(s.user_agent || '')}</strong>
            {s.current && <span className="pill small-pill">{t('thisDevice')}</span>}
            <div className="small muted">
              {t('signedInOn', { date: t.date(s.created_at) })} · {t('lastActive', { time: t.ago(s.last_active) })}
              {s.ip ? ` · ${s.ip}` : ''}
            </div>
          </div>
          {!s.current && <button className="btn small" onClick={() => logOut(s)}>{t('logOut')}</button>}
        </div>
      ))}
      {sessions?.length > 1 && (
        <button className="btn small danger" onClick={logOutOthers}>{t('logOutOthers')}</button>
      )}
    </section>
  );
}

// ---------------------------------------------------------------- appearance

export function AppearanceSection() {
  const t = useT();
  const [theme, setLocal] = useState(getTheme());
  const [saver, setSaver] = useState(dataSaverOn);
  const [auto, setAuto] = useState(autoPlayChoice);
  const choose = (v) => {
    setTheme(v);
    setLocal(v);
  };
  return (
    <section className="card">
      <h3>{t('appearance')}</h3>
      <div className="segmented">
        {['auto', 'light', 'dark'].map((v) => (
          <button key={v} type="button" className={theme === v ? 'on' : ''} onClick={() => choose(v)}>
            {t(`theme_${v}`)}
          </button>
        ))}
      </div>
      <label className="toggle" style={{ marginTop: 12 }}>
        <input type="checkbox" checked={saver} onChange={(e) => { setDataSaver(e.target.checked); setSaver(e.target.checked); }} />
        <span><strong>{t('dataSaver')}</strong><span className="muted small" style={{ display: 'block', marginTop: 4, lineHeight: 1.4 }}>{t('dataSaverHint')}</span></span>
      </label>
      <h3 style={{ marginTop: 16 }}>{t('autoPlay')}</h3>
      <div className="segmented">
        {['always', 'wifi', 'never'].map((v) => (
          <button key={v} type="button" className={auto === v ? 'on' : ''} aria-pressed={auto === v} onClick={() => { setAutoPlay(v); setAuto(v); }}>{t(`autoPlay_${v}`)}</button>
        ))}
      </div>
      <p className="muted small">{t('autoPlayHint')}</p>
    </section>
  );
}

// ---------------------------------------------------------------- account

export function AccountDetailsSection() {
  const { accountId, profiles } = useApp();
  const t = useT();
  const [email, setEmail] = useState('');
  const [currentEmail, setCurrentEmail] = useState('');
  const [password, setPassword] = useState('');
  const [note, setNote] = useState('');

  useEffect(() => {
    supabase.auth.getUser().then(({ data }) => setCurrentEmail(data.user?.email || ''));
  }, []);

  async function changeEmail(e) {
    e.preventDefault();
    const { error } = await supabase.auth.updateUser({ email: email.trim() });
    setNote(error ? friendlyError(error) : t('emailChangeSent'));
    if (!error) setEmail('');
  }

  async function changePassword(e) {
    e.preventDefault();
    if (password.length < 8) return setNote(t('pwShort'));
    const { error } = await supabase.auth.updateUser({ password });
    setNote(error ? friendlyError(error) : t('passwordChanged'));
    if (!error) setPassword('');
  }

  // Everything your profiles made, as one JSON file. Read page by page so nothing is cut off;
  // if something fails, nothing half-done is saved.
  const [exporting, setExporting] = useState(false);
  async function download() {
    if (exporting) return;
    if (viewAs) return showError({ message: 'read_only_view' }); // looking, not taking a copy home
    setExporting(true);
    try {
      const lists = await buildExport(supabase, profiles.map((p) => p.id));
      const data = { exported_at: new Date().toISOString(), account: { id: accountId, email: currentEmail }, profiles, ...lists };
      const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
      const a = document.createElement('a');
      a.href = URL.createObjectURL(blob);
      a.download = `porch-data-${new Date().toISOString().slice(0, 10)}.json`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 1000);
    } catch (e) {
      showError(e);
    } finally {
      setExporting(false);
    }
  }

  return (
    <section className="card form">
      <h3>{t('loginDetails')}</h3>
      <p className="small muted">{t('currentEmail', { email: currentEmail })}</p>
      <form className="row wrap" onSubmit={changeEmail}>
        <input type="email" placeholder={t('newEmail')} value={email} onChange={(e) => setEmail(e.target.value)} required />
        <button className="btn small">{t('changeEmail')}</button>
      </form>
      <form className="row wrap" onSubmit={changePassword}>
        <PasswordInput placeholder={t('newPasswordLabel')} value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="new-password" />
        <button className="btn small">{t('changePassword')}</button>
      </form>
      {note && <p className="notice small">{note}</p>}
      <div className="row wrap">
        <button type="button" className="btn small" disabled={exporting} onClick={download}>{exporting ? t('preparingData') : t('downloadData')}</button>
      </div>
    </section>
  );
}
