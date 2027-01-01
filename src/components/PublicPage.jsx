import { lazy, Suspense, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { setLook, useLook } from '../lib/looks.js';
import { cleanLink, linkLabels, linkName, SITE_SIGNS } from '../lib/socialLinks.js';
import { fastPhoto } from '../lib/photoHost.js';
import { profileLink } from '../lib/qrCard.js';
import { inColumns } from '../lib/publicPage.js';
import { toast } from '../lib/feedback.jsx';
import { Avatar, CoverPhoto, LoadFailed, NameBadges, PersonName, avatarColor } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import ShopEffect from './ShopEffect.jsx';
import './publicPage.css';

const QrSheet = lazy(() => import('./QrCard.jsx').then((m) => ({ default: m.QrSheet })));

// porch.bd/@name: somebody's page for people without an account (database update 173). The database sends only what the
// person shows to everyone; nothing here asks for more. [signedIn]: somebody looking at how their own page looks.
function given(name) {
  try {
    const d = JSON.parse(document.getElementById('porch-page').textContent); // put there by api/page.js
    return d.name === name.toLowerCase() ? d.page : undefined;
  } catch { return undefined; }
}

function take(page) {
  // what they wear comes with the page; nobody without an account may ask the shop
  if (page) setLook(page.profile.look_id, page.wears, page.items);
  return page;
}

export default function PublicPage({ name, signedIn = false }) {
  const t = useT();
  const [page, setPage] = useState(() => take(given(name)));
  const [error, setError] = useState(null);
  const [tries, setTries] = useState(0);
  useEffect(() => {
    if (page !== undefined) return undefined;
    let on = true;
    supabase.rpc('public_page', { p_username: name }).then(({ data, error: failed }) => {
      if (!on) return;
      if (failed && failed.code !== 'PGRST202') setError(failed); // before update 173 nobody has a page
      else setPage(take(data || null));
    });
    return () => { on = false; };
  }, [name, page, tries]);

  if (error) return <div className="center-page"><LoadFailed error={error} onRetry={() => { setError(null); setTries(tries + 1); }} /></div>;
  if (page === undefined) return <div className="center-page muted">{t('loading')}</div>;
  if (!page) return (
    <div className="center-page">
      <div className="card narrow center pub-none">
        <img src="/icon.svg" alt="" width="56" height="56" />
        <h2>{t('pub_none')}</h2>
        <p className="muted">{t('pub_noneHint')}</p>
        <a className="btn primary wide" href={`/#/join/${encodeURIComponent(name)}`}>{t('pub_joinPlain')}</a>
        <a className="btn wide" href={`/#/signin/${encodeURIComponent(name)}`}>{t('pub_signin')}</a>
      </div>
    </div>
  );
  return <Page page={page} signedIn={signedIn} />;
}

function Page({ page, signedIn }) {
  const t = useT();
  const { profile, about, posts, followers } = page;
  const look = useLook(profile.look_id);
  const [a, b] = look.profile?.colors || [avatarColor(profile.display_name), '#d9692b'];
  const to = encodeURIComponent(profile.username);
  const [qr, setQr] = useState(false);
  async function share() {
    const url = profileLink(profile.username);
    try {
      if (navigator.share) await navigator.share({ title: profile.display_name, url });
      else { await navigator.clipboard.writeText(url); toast(t('linkCopied')); }
    } catch (e) { if (e?.name !== 'AbortError') toast(url); }
  }
  const first = profile.is_page || profile.is_bot ? profile.display_name : profile.display_name.split(' ')[0];
  const facts = [
    about.work && ['work', about.work],
    about.education && ['school', about.education],
    about.current_city && ['pin', t('pub_in', { place: about.current_city })],
    about.hometown && ['home', t('pub_from', { place: about.hometown })],
  ].filter(Boolean);
  const links = linkLabels([about.website, ...(about.links || [])].filter(Boolean).map(cleanLink).filter((u) => /^https?:\/\//i.test(u)));
  return (
    <div className="pub" style={{ '--pa': a, '--pb': b }}>
      {signedIn && <p className="pub-own"><span>{t('pub_yours')}</span> <a href="/#/settings/privacy">{t('pub_change')}</a></p>}
      {/* nothing worn: the page takes its light from their own picture */}
      {!look.profile && !profile.cover_url && profile.avatar_url && <img className="pub-glow" src={fastPhoto(profile.avatar_url)} alt="" aria-hidden="true" />}
      <main className={`pub-card ${posts.length > 0 ? 'wide' : ''}`}>
        {profile.cover_url && <div className="pub-cover"><CoverPhoto url={fastPhoto(profile.cover_url)} /></div>}
        {look.effect && <ShopEffect item={look.effect} tall />}
        <div className="pub-side">
        <header className={`pub-head ${profile.cover_url ? 'on-cover' : ''}`}>
          <Avatar profile={{ look_id: profile.look_id, display_name: profile.display_name, avatar_url: profile.avatar_url && fastPhoto(profile.avatar_url) }} size={128} />
          <h1><PersonName profile={profile} id={profile.look_id} big /> <NameBadges profile={profile} /></h1>
          <p className="muted">@{profile.username}{about.pronouns ? ` · ${about.pronouns}` : ''}{profile.is_page && profile.page_category ? ` · ${profile.page_category}` : ''}</p>
          {profile.bio && <p className="pub-bio">{profile.bio}</p>}
          <div className="pub-do">
            {followers > 0 && <span className="pub-count"><strong>{t.num(followers)}</strong> {followers === 1 ? t('followerWord') : t('followersWord')}</span>}
            <button type="button" onClick={share}><Icon name="send" size={18} /> {t('share')}</button>
            <button type="button" className="only" onClick={() => setQr(true)} aria-label={t('qr_title')} title={t('qr_title')}><Icon name="qr" size={20} /></button>
          </div>
        </header>
        {(facts.length > 0 || about.hobbies?.length > 0) && (
          <div className="pub-about">
            {facts.length > 0 && <ul>{facts.map(([icon, text]) => <li key={icon}><Icon name={icon} size={18} /> <span>{text}</span></li>)}</ul>}
            {about.hobbies?.length > 0 && <p>{about.hobbies.map((h) => <span key={h}>{h}</span>)}</p>}
          </div>
        )}
        {links.length > 0 && (
          <nav className="pub-links">
            {links.map((l) => (
              <a key={l.url} href={l.url} target="_blank" rel="noopener noreferrer nofollow ugc">
                {SITE_SIGNS[l.site]
                  ? <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{SITE_SIGNS[l.site].map((d) => <path key={d} d={d} />)}</svg>
                  : <Icon name="link" size={20} />}
                <span><strong>{l.label}</strong>{l.label !== linkName(l.url) && <small>{linkName(l.url)}</small>}</span>
              </a>
            ))}
          </nav>
        )}
        </div>
        {posts.length > 0 && (
          <section className="pub-posts" aria-label={t('pub_latest')}>
            <h2>{t('pub_latest')}</h2>
            <div className={`pub-grid ${posts.length > 5 ? 'on' : ''}`}>
              {inColumns(posts).map((column) => (
                <div key={column[0].id}>
                  {column.map((p) => (
                    <a key={p.id} href={`/#/join/${to}`} className={p.image_url ? 'pic' : `say ${p.body.length <= 40 ? 'big' : p.body.length <= 110 ? 'mid' : ''}`}>
                      {p.image_url ? <img src={fastPhoto(p.image_url)} alt="" loading="lazy" /> : <span>{p.body}</span>}
                      {p.video && <i><Icon name="play" size={18} /></i>}
                      {p.photos > 0 && <i>{t('pub_photos', { n: p.photos + 1 })}</i>}
                      {p.image_url && p.body && !p.video && <b>{p.body}</b>}
                    </a>
                  ))}
                </div>
              ))}
            </div>
          </section>
        )}
        <section className="pub-more">
          <img src="/icon.svg" alt="" width="40" height="40" />
          <h2>{t('pub_more')}</h2>
          <p className="muted">{t('pub_moreHint', { name: first })}</p>
          <a className="btn" href={`/#/join/${to}`}>{t('pub_make')}</a>
        </section>
        <footer className="pub-foot">
          <a href="/#/download">{t('getAndroidApp')}</a> · <a href="/#/terms">{t('termsTitle')}</a> · <a href="/#/privacy">{t('privacyTitle')}</a>
        </footer>
      </main>
      <div className="pub-bar">
        <a className="btn primary" href={`/#/join/${to}`}><span>{t('pub_join', { name: first })}</span></a>
        <a className="btn" href={`/#/signin/${to}`}>{t('pub_signin')}</a>
      </div>
      {qr && <Suspense fallback={null}><QrSheet profile={profile} onClose={() => setQr(false)} /></Suspense>}
    </div>
  );
}
