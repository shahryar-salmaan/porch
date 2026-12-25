import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { Icon } from './Icons.jsx';
import { EmojiPane } from './EmojiPicker.jsx';
import {
  STICKER_PACKS, findStickers, isPorchSticker, loadFavourites, loadMine, makeSticker, recentStickers,
  removeMine, saveMine, setFavourite, stickerAsset, stickerSrc,
} from '../lib/stickers.js';

function stickerProblem(t, err) {
  if (err?.badPhoto) return toast(t('err_bad_photo'));
  if (/too_many/.test(err?.message || '')) return toast(t('tooManyStickers'));
  return showError(err);
}

let last = 'emoji'; // what was open last time

/** Under the message box: emoji to write with, and stickers. stickers = false when only words can be sent now. */
export function EmojiAndStickers({ stickers, onSticker, onEmoji }) {
  const t = useT();
  const [picked, setPicked] = useState(last);
  const tab = stickers ? picked : 'emoji';
  return (
    <div className="sticker-panel" role="dialog" aria-label={t('emojiAndStickers')}>
      {stickers && (
        <div className="panel-switch" role="tablist">
          {[['emoji', t('emojiWord')], ['stickers', t('stickers')]].map(([key, label]) => (
            <button key={key} type="button" role="tab" aria-selected={tab === key} className={tab === key ? 'on' : ''} onClick={() => { last = key; setPicked(key); }}>{label}</button>
          ))}
        </div>
      )}
      {tab === 'emoji' ? <EmojiPane onPick={onEmoji} /> : <StickerPanel onPick={onSticker} />}
    </div>
  );
}

/** The stickers: recent, favourites, your own and Porch's packs. */
function StickerPanel({ onPick }) {
  const { me } = useApp();
  const t = useT();
  const [recent] = useState(() => recentStickers(me.id));
  const [tab, setTab] = useState(recent.length ? 'recent' : STICKER_PACKS[0][0]);
  const [favs, setFavs] = useState(null); // null while loading
  const [mine, setMine] = useState(null);
  const [query, setQuery] = useState('');
  const [held, setHeld] = useState(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let on = true;
    const fetched = (set) => [(list) => on && set(list), (e) => { console.error('[Porch]', e); if (on) set([]); }];
    loadFavourites(me.id).then(...fetched(setFavs));
    loadMine(me.id).then(...fetched(setMine));
    return () => { on = false; };
  }, [me.id]);

  async function make(e) {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file || busy) return;
    setBusy(true);
    try {
      const url = await makeSticker(me.id, file);
      setMine((list) => [url, ...(list || [])]);
    } catch (err) { stickerProblem(t, err); } finally { setBusy(false); }
  }

  const found = query.trim() ? findStickers(query) : null;
  const pack = STICKER_PACKS.find(([name]) => name === tab);
  const list = found || (tab === 'recent' ? recent : tab === 'favs' ? favs : tab === 'mine' ? mine : pack[1].map(([n]) => n));
  const empty = found ? t('stickersNoMatch') : tab === 'recent' ? t('stickersNoRecent') : tab === 'favs' ? t('stickersNoFavs') : t('stickersNoMine');
  const tabs = [['recent', t('stickersRecent'), <Icon name="clock" size={22} />], ['favs', t('stickersFavs'), <Icon name="star" size={22} />],
    ['mine', t('stickersMine'), <Icon name="image" size={22} />], ...STICKER_PACKS.map(([name, all]) => [name, name, <img src={stickerAsset(all[0][0])} alt="" />])];

  return (
    <div>
      <div className="sticker-top">
        <div className="sticker-tabs" role="tablist">
          {tabs.map(([key, label, icon]) => (
            <button key={key} type="button" role="tab" aria-selected={!found && key === tab} aria-label={label} title={label}
              className={!found && key === tab ? 'on' : ''} onClick={() => { setTab(key); setQuery(''); }}>{icon}</button>
          ))}
        </div>
        <input className="sticker-search" type="search" value={query} onChange={(e) => setQuery(e.target.value)} maxLength={40}
          placeholder={t('stickersSearch')} aria-label={t('stickersSearch')} onKeyDown={(e) => { if (e.key === 'Enter') e.preventDefault(); }} />
      </div>
      <div className="sticker-grid">
        {!found && tab === 'mine' && (
          <label className="sticker-add" title={t('stickerMake')} aria-label={t('stickerMake')} aria-busy={busy}>
            <Icon name="plus" size={26} /><span>{busy ? t('stickerMaking') : t('stickerMake')}</span>
            <input type="file" accept="image/*" hidden disabled={busy} onChange={make} />
          </label>
        )}
        {list === null && Array.from({ length: 8 }, (_, i) => <span key={i} className="skel sticker-skel" />)}
        {list?.map((ref) => (
          <StickerTile key={ref} sticker={ref} fav={favs?.includes(ref)} onPick={() => onPick(ref)} onHold={() => setHeld(ref)} />
        ))}
      </div>
      {list?.length === 0 && <p className="muted small sticker-empty">{empty}</p>}
      {list?.length > 0 && <p className="muted small sticker-hint">{t('stickersHint')}</p>}
      {held && (
        <StickerPreview sticker={held} favs={favs} mine={mine} onFavs={setFavs} onMine={setMine}
          onSend={() => onPick(held)} onClose={() => setHeld(null)} />
      )}
    </div>
  );
}

// Tap sends; hold (or right-click) opens it bigger.
function StickerTile({ sticker, fav, onPick, onHold }) {
  const t = useT();
  const timer = useRef(null);
  const held = useRef(false);
  const stop = () => clearTimeout(timer.current);
  useEffect(() => stop, []);
  const open = () => { stop(); if (!held.current) { held.current = true; onHold(); } };
  return (
    <button type="button" aria-label={isPorchSticker(sticker) ? sticker.replace('-', ' ') : t('sticker')}
      onPointerDown={() => { held.current = false; stop(); timer.current = setTimeout(open, 450); }}
      onPointerUp={stop} onPointerLeave={stop} onPointerCancel={stop}
      onContextMenu={(e) => { e.preventDefault(); open(); }}
      onClick={() => { if (held.current) held.current = false; else onPick(); }}>
      <img src={stickerSrc(sticker)} alt="" loading="lazy" draggable="false" />
      {fav && <span className="sticker-star"><Icon name="starFilled" size={12} /></span>}
    </button>
  );
}

/** A sticker up close: send it, make it a favourite, or keep it in your own stickers. */
export function StickerPreview({ sticker, favs: givenFavs, mine: givenMine, onFavs, onMine, onSend, onClose }) {
  const { me } = useApp();
  const t = useT();
  const [ownFavs, setOwnFavs] = useState(null);
  const [ownMine, setOwnMine] = useState(null);
  const openedAt = useRef(Date.now());
  const [favs, setFavs] = onFavs ? [givenFavs, onFavs] : [ownFavs, setOwnFavs];
  const [mine, setMine] = onMine ? [givenMine, onMine] : [ownMine, setOwnMine];
  const standalone = !onFavs;
  useEffect(() => {
    if (!standalone) return;
    loadFavourites(me.id).then(setOwnFavs, () => setOwnFavs([]));
    loadMine(me.id).then(setOwnMine, () => setOwnMine([]));
  }, [me.id, standalone]);
  useEffect(() => {
    const onKey = (e) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  // shown at once; put back if saving fails
  async function toggle(list, set, save) {
    const on = !list.includes(sticker);
    set(on ? [sticker, ...list] : list.filter((x) => x !== sticker));
    try { await save(on); } catch (err) { set(list); stickerProblem(t, err); }
  }
  const isFav = favs?.includes(sticker);
  const isMine = mine?.includes(sticker);
  return createPortal(
    <div className="modal-backdrop" onClick={(e) => { e.stopPropagation(); if (Date.now() - openedAt.current > 450) onClose(); }}>
      <div className="modal card sticker-preview" role="dialog" aria-modal="true" aria-label={t('sticker')} onClick={(e) => e.stopPropagation()}>
        <img src={stickerSrc(sticker)} alt="" />
        <button type="button" className="btn primary wide" onClick={() => { onClose(); onSend(); }}><Icon name="send" size={18} /> {t('stickerSend')}</button>
        <button type="button" className="btn wide" disabled={!favs} onClick={() => toggle(favs, setFavs, (on) => setFavourite(me.id, sticker, on))}>
          <Icon name={isFav ? 'starFilled' : 'star'} size={18} /> {t(isFav ? 'stickerUnfav' : 'stickerFav')}
        </button>
        {!isPorchSticker(sticker) && (
          <button type="button" className="btn wide" disabled={!mine}
            onClick={() => toggle(mine, setMine, (on) => (on ? saveMine(me.id, sticker) : removeMine(me.id, sticker)))}>
            <Icon name={isMine ? 'trash' : 'plus'} size={18} /> {t(isMine ? 'stickerRemoveMine' : 'stickerSaveMine')}
          </button>
        )}
      </div>
    </div>,
    document.body,
  );
}
