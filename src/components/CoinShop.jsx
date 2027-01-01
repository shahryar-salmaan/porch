import { useCallback, useEffect, useRef, useState } from 'react';
import { JustBought, ShopBuy, useShopTilt } from './ShopMotion.jsx';
import ListLoading from './ListLoading.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { useGiftFriends } from '../lib/useGiftFriends.js';
import { matchFriends, resultOf } from '../lib/giftRequests.js';
import { setLook } from '../lib/looks.js';
import { loadShop } from '../lib/shop.js';
import { shopGroups } from '../lib/shopGroups.js';
import { Avatar, LoadFailed, PersonName, avatarColor, CoverPhoto } from './Bits.jsx';
import ShopEffect from './ShopEffect.jsx';
import { BubbleWords } from './WornBubble.jsx';
import { Icon } from './Icons.jsx';

// The coin shop (#/shop, update 109): picture frames, name fonts and colours, profile themes and cover effects, and
// chat themes. The database decides everything; how a thing looks comes with it, so new things need no new website.
const KINDS = { frame: 'frame', font: 'font', name: 'palette', profile: 'person', effect: 'sparkles', bubble: 'comment', theme: 'chat', mine: 'bag' };

export default function CoinShop() {
  const t = useT();
  const { me } = useApp();
  const [shop, setShop] = useState(null);
  const grid = useShopTilt(Boolean(shop));
  const [error, setError] = useState(null);
  const [open, setOpen] = useState(null);
  const [busy, setBusy] = useState(false);
  const [show, setShow] = useState('frame'); // a kind, or 'mine'
  const take = useCallback((d) => { setShop(d); setLook(me.id, d.wears, d.items); }, [me.id]);
  const load = useCallback(async () => {
    const { data, error: e } = await resultOf(loadShop);
    if (e) setError(e); else { take(data); setError(null); }
  }, [take]);
  useEffect(() => { load(); }, [load]);

  async function claim() {
    setBusy(true);
    const { error: e } = await resultOf(() => supabase.rpc('claim_welcome_coins'));
    setBusy(false);
    if (e) showError(e); else toast(t('shopWelcomeDone'));
    load();
  }

  if (error && !shop) return <section className="card"><LoadFailed error={error} onRetry={load} /></section>;
  if (!shop) return <section className="card"><ListLoading /></section>;
  const list = shop.items.filter((i) => (show === 'mine' ? i.owned : i.kind === show));
  return (
    <>
      <div className="motion-grid shop-arrive" ref={grid}>
        <div className="row shop-head">
          <h2 className="grow">{t('shop')}</h2>
          <a className="shop-balance" href="#/coins" aria-label={`${t('coinsYours')}: ${t.num(shop.balance)}`}><Icon name="coins" size={18} /> {t.num(shop.balance)}</a>
        </div>
        <Preview me={me} look={wornItems(shop)} />
        {shop.welcome && (
          <section className="card row shop-welcome">
            <span className="coin-mark"><Icon name="gift" size={22} /></span>
            <div className="grow"><strong>{t('shopWelcome')}</strong><div className="muted small">{t('shopWelcomeText')}</div></div>
            <button type="button" className="btn primary" disabled={busy} onClick={claim}>{t('shopWelcomeGet')}</button>
          </section>
        )}
        <div className="shop-kinds" role="tablist" aria-label={t('shop')}>
          {Object.entries(KINDS).map(([k, icon]) => <button key={k} type="button" role="tab" aria-selected={show === k} className={show === k ? 'on' : ''} onClick={() => setShow(k)}><Icon name={icon} size={20} />{t(`shop_${k}`)}</button>)}
        </div>
        <p className="muted small shop-kind-text">{t(`shop_${show}_text`)}</p>
        {list.length === 0 && <p className="muted">{t('shopNothing')}</p>}
        {shopGroups(list, show !== 'mine').map(({ pack, items }) => (
        <section key={pack ?? items[0].id}>
        {pack !== '' && <h3 className="shop-pack">{pack ?? t('shopSets')}</h3>}
        <div className="shop-grid">
          {items.map((i) => (
            <button key={i.id} type="button" className={`shop-item ${i.on_sale || i.owned ? '' : 'hidden-item'}`} onClick={() => setOpen(i)}>
              <ItemPicture item={i} me={me} size={64} />
              <span className="shop-item-name">{i.name}</span>
              <ItemState item={i} shop={shop} />
            </button>
          ))}
        </div>
        </section>
        ))}
      </div>
      {open && <ShopItemSheet item={shop.items.find((i) => i.id === open.id) || open} shop={shop} onClose={() => setOpen(null)} onShop={(d) => { if (d) take(d); else load(); }} />}
    </>
  );
}

const worn = (item, shop) => shop.wears[item.kind] === item.id;
export const wornItems = (shop) => Object.fromEntries(Object.entries(shop.wears).map(([k, id]) => [k, shop.items.find((i) => i.id === id)]).filter(([, i]) => i));

/** Your profile's top as others see it, with everything you wear (and what you are trying on). */
export function Preview({ me, look, whole = false }) {
  const t = useT();
  return (
    <div className={`shop-preview ${look.profile ? 'themed-profile' : ''}`} data-wash={look.profile?.style} style={look.profile && { '--pa': look.profile.colors[0], '--pb': look.profile.colors[1] }}>
      <div className={`profile-cover ${me.cover_url ? '' : 'empty'}`} style={me.cover_url ? undefined : { '--tint': look.profile?.colors[0] || avatarColor(me.display_name) }}>
        {me.cover_url && <CoverPhoto url={me.cover_url} />}
      </div>
      {look.effect && <ShopEffect item={look.effect} tall />}
      <div className="shop-preview-me">
        <Avatar profile={{ ...me, id: null }} size={76} frame={look.frame} />
        <div><strong className="shop-preview-name"><PersonName profile={me} look={look} big /></strong><span className="muted small block">@{me.username}</span></div>
      </div>
      {whole && (
        <div className="shop-rest" aria-hidden="true">
          <i style={{ width: '75%' }} /><i style={{ width: '50%' }} />
          <div className="shop-rest-btns"><span>{t('follow')}</span><span>{t('message')}</span></div>
          <div className="shop-rest-about"><strong>{t('about')}</strong><span><Icon name="home" size={18} /><i style={{ width: '50%' }} /></span><span><Icon name="cake" size={18} /><i style={{ width: '35%' }} /></span></div>
        </div>
      )}
    </div>
  );
}

function ItemState({ item, shop }) {
  const t = useT();
  if (worn(item, shop)) return <span className="shop-price on"><Icon name="check" size={13} /> {t('shopWearing')}</span>;
  if (item.owned) return <span className="shop-price">{t('shopYours')}</span>;
  return <span className="shop-price">{item.on_sale && !item.price ? t('shopFree') : item.on_sale ? <><Icon name="coins" size={13} /> {t.num(item.price)}</> : t('shopHidden')}</span>;
}

/** What one thing looks like, on you. */
export function ItemPicture({ item, me, size }) {
  const t = useT();
  if (item.kind === 'frame') return <Avatar profile={{ ...me, id: null }} size={size} frame={item} />;
  if (item.kind === 'name' || item.kind === 'font') return <span className="shop-pic-name" style={{ height: size, fontSize: size * 0.27 }}><span><PersonName profile={me} look={{ [item.kind]: item }} big /></span></span>;
  if (item.kind === 'profile') return <span className="shop-pic-tile shop-pic-profile" data-wash={item.style} style={{ height: size, '--pa': item.colors[0], '--pb': item.colors[1] }}><i /><b /><u /><u /></span>;
  if (item.kind === 'bubble') return <span className="shop-pic-bubble" style={{ height: size }} aria-hidden="true"><BubbleWords item={item} words={t('shopHi')} small={size < 60 ? 0.6 : 0.72} /></span>;
  if (item.kind === 'effect') return <span className="shop-pic-tile dark" style={{ height: size }}><ShopEffect item={item} /></span>;
  return (
    <span className="shop-pic-theme" style={{ height: size, fontSize: size * 0.18 }} aria-hidden="true">
      <i>{t('shopHi')}</i><b style={{ background: `linear-gradient(135deg, ${item.colors[0]}, ${item.colors[1]})` }}>{t('shopHello')}</b>
    </span>
  );
}

/** A chat theme in a chat: yours are the coloured ones. */
function ThemeTalk({ item }) {
  const t = useT();
  return (
    <div className="shop-talk" aria-hidden="true" style={{ '--pa': item.colors[0], '--pb': item.colors[1] }}>
      <i>{t('shopTalk1')}</i><b>{t('shopTalk2')}</b><b>{t('shopTalk3')}</b><i>{t('shopTalk4')}</i><b>{t('shopTalk5')}</b>
    </div>
  );
}

/** A chat in which you write in this bubble. */
function BubbleTalk({ item }) {
  const t = useT();
  return (
    <div className="shop-talk bubbles" aria-hidden="true">
      <i>{t('shopTalk1')}</i><BubbleWords item={item} words={t('shopTalkYes')} last={false} /><BubbleWords item={item} words={t('shopTalkLong')} first={false} /><i>{t('shopTalk4')}</i>
    </div>
  );
}

/** Buy it, use it, or give it to a friend. onShop(newShop or undefined). Also opened from a chat's themes. */
export function ShopItemSheet({ item, shop, onClose, onShop }) {
  const t = useT();
  const { me, staff } = useApp();
  const [busy, setBusy] = useState(false);
  const [giving, setGiving] = useState(false);
  const friends = useGiftFriends(giving, 'id, username, display_name, avatar_url, cover_url, is_bot');
  const [query, setQuery] = useState('');
  const [to, setTo] = useState(null);
  const [price, setPrice] = useState(String(item.price));
  const [bought, setBought] = useState(null); // what the sheet says once it is paid
  const [tools, setTools] = useState(false);
  const request = useRef(null); // { id, what }: trying the same again keeps its number, so it can't pay twice
  const enough = shop.balance >= item.price;
  const left = shop.balance - item.price;

  async function run(work, done, close = true) {
    if (busy || bought) return;
    setBusy(true);
    const { data, error } = await resultOf(work);
    setBusy(false);
    if (error) { showError(error); if (/shop_(price|gone|has)/.test(error.message)) onShop(); return; }
    if (typeof done === 'function') done(); else if (done) toast(done);
    onShop(data?.items ? data : undefined);
    if (close) onClose();
  }
  const buy = (person) => {
    const what = `${item.id}/${person?.id || ''}`;
    if (request.current?.what !== what) request.current = { id: crypto.randomUUID(), what };
    return run(() => supabase.rpc('buy_from_shop', { p_item: item.id, p_price: item.price, p_to: person?.id || null, p_request: request.current.id }),
      () => setBought(person ? t('shopGiven', { name: person.display_name }) : t('shopBought', { name: item.name })), false); // stays open: what you got takes the place of the buttons
  };
  const wear = (on) => run(() => supabase.rpc('wear_shop_item', { p_kind: item.kind, p_item: on ? item.id : null }));
  const ownerSave = (onSale) => run(() => supabase.rpc('owner_shop_item', { p_item: item.id, p_price: Number(price) || 0, p_on_sale: onSale }), t('saved'));

  const q = query.trim().toLowerCase().replace(/^@/, '');
  const matches = matchFriends(friends.rows || [], q);
  const title = giving ? t('shopGiveTo') : item.name;
  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card send-sheet shop-sheet" onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label={title}>
        <div className="row">
          <h3 className="grow">{title}</h3>
          <button type="button" className="btn icon-only" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button>
        </div>
        {giving && !to ? (
          <>
            <input className="input" autoFocus placeholder={t('search')} aria-label={t('search')} value={query} onChange={(e) => setQuery(e.target.value)} />
            <div className="send-list">
              {friends.error ? <LoadFailed error={friends.error} onRetry={friends.retry} />
                : !friends.rows ? <ListLoading />
                : !matches.length && <p className="muted small">{t(q ? 'noMatch' : 'coinsNoFriends')}</p>}
              {matches.map((p) => (
                <button type="button" key={p.id} className="send-row coin-pick" onClick={() => setTo(p)}>
                  <Avatar profile={p} size={42} />
                  <span className="grow send-who"><strong>{p.display_name}</strong><span className="muted small">@{p.username}</span></span>
                </button>
              ))}
            </div>
          </>
        ) : (
          <>
            <JustBought yes={Boolean(bought)}>{item.kind === 'theme' ? <ThemeTalk item={item} />
              : item.kind === 'bubble' ? <BubbleTalk item={item} />
              : <Preview me={to || me} look={{ ...(to ? {} : wornItems(shop)), [item.kind]: item }} whole={item.kind === 'profile' || item.kind === 'effect'} />}</JustBought>
            {bought ? <Bought title={bought} about={t(to ? 'shopGotGift' : item.kind === 'theme' ? 'shopGotTheme' : 'shopGotWorn')} left={shop.balance} onDone={onClose} /> : <>
            <p className="muted small shop-about">{item.kind === 'theme' ? t('shop_theme_about') : t(to ? 'shopGiftAbout' : item.price ? 'shopKeep' : 'shopFreeAbout')}</p>
            {to ? (
              <>
                <button type="button" className="btn primary" disabled={busy || !enough} onClick={() => buy(to)}>{item.price ? t('shopGiveFor', { name: to.display_name, n: t.num(item.price) }) : t('shopGiveFree', { name: to.display_name })}</button>
                <button type="button" className="btn" disabled={busy} onClick={() => setTo(null)}>{t('back')}</button>
              </>
            ) : (
              <>
                {!item.owned && item.on_sale && <ShopBuy key={item.id + '/' + item.price} price={item.price} busy={busy} enough={enough} onBuy={() => buy(null)} onGive={() => setGiving(true)} />}
                {item.owned && item.kind !== 'theme' && <button type="button" className="btn primary" disabled={busy} onClick={() => wear(!worn(item, shop))}>{t(worn(item, shop) ? 'shopTakeOff' : 'shopUse')}</button>}
                {item.on_sale && item.owned && <button type="button" className="btn" disabled={busy || !enough} onClick={() => setGiving(true)}><Icon name="gift" size={18} /> {t('shopGive')}</button>}
              </>
            )}
            {item.on_sale && item.price > 0 && (to || !item.owned || !enough) && <p className="muted small shop-about">{enough ? t('coinsLeft', { n: t.num(left) }) : t('shopNeed', { n: t.num(-left) })}</p>}
            {staff.role === 'owner' && !to && !tools && <button type="button" className="link small muted shop-tools" onClick={() => setTools(true)}>{t('shopTools')}</button>}
            {staff.role === 'owner' && !to && tools && (
              <div className="shop-owner">
                <label className="small muted" htmlFor="shop-price">{t('shopOwner')}</label>
                <div className="row">
                  <input id="shop-price" className="input grow" inputMode="numeric" value={price} onChange={(e) => setPrice(e.target.value.replace(/\D/g, '').slice(0, 7))} />
                  <button type="button" className="btn" disabled={busy || price === '' || Number(price) === item.price} onClick={() => ownerSave(item.on_sale)}>{t('save')}</button>
                  <button type="button" className="btn" disabled={busy || price === ''} onClick={() => ownerSave(!item.on_sale)}>{t(item.on_sale ? 'shopHide' : 'shopShow')}</button>
                </div>
              </div>
            )}
            </>}
          </>
        )}
      </div>
    </div>
  );
}

/** In the buttons' place once it is paid. */
function Bought({ title, about, left, onDone }) {
  const t = useT();
  return (
    <div className="shop-got">
      <p className="shop-got-title" role="status"><i><Icon name="check" size={18} strokeWidth={2.6} /></i>{title}</p>
      <p className="muted small">{about}</p>
      <p><strong>{t('shopLeftNow', { n: t.num(left) })}</strong></p>
      <button type="button" className="btn primary" autoFocus onClick={onDone}>{t('done')}</button>
    </div>
  );
}
