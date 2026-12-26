import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { supabase } from '../supabase.js';
import { uploadPhoto } from '../lib/util.js';
import { pastedPictures } from '../lib/pasted.js';
import { emojiCode, emojiUrl } from '../lib/emoji.jsx';
import { rememberSticker, stickerShown, stickerSrc } from '../lib/stickers.js';
import { centre, identity, fonts, fontString, textStyle, photoSize, readPhoto, picture, transform,
  storyCaption, originalGif, jpeg, lettering, trimDrawing } from '../lib/storyMaker.js';
import { Icon } from './Icons.jsx';
import { EmojiAndStickers } from './StickerPanel.jsx';
import { PlacePicker } from './PlacePicker.jsx';
import CloseFriendsEditor from './CloseFriends.jsx';
import { Stage, Drawing } from './StoryStage.jsx';
import './storyMaker.css';

const colours = ['#ffffff','#19191e','#ff5477','#ff9448','#ffe46b','#53e2a4','#59cfff','#727aff','#c99aff'];
const backgrounds = ['#49366e #ed836b','#18385b #51bcac','#3d2859 #bc79dd','#7b283e #faac69','#1a2340 #4065db','#292631 #141319', ...colours];
const tools = ['text','stickers','background','mention','location','draw','save'];
const icons = { stickers:'sticker', background:'palette', location:'map', draw:'pen', save:'download', gallery:'image', camera:'camera' };

function ToolIcon({ name }) {
  if (icons[name]) return <Icon name={icons[name]} size={21} />;
  if (name === 'mention') return <b aria-hidden="true">@</b>;
  if (name === 'text' || name === 'words') return <b aria-hidden="true">Aa</b>;
  const paths = {
    paste: 'M8 5H5V22H19V5H16M9 3H15V7H9ZM9 12H15M9 16H13',
    turn: 'M4 11A8 8 0 1 1 6 18M4 4V11H11',
    smaller: 'M5 12H19',
    larger: 'M5 12H19M12 5V19',
  };
  return <svg width="21" height="21" viewBox="0 0 24 24" aria-hidden="true">
    <path d={paths[name]} fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
  </svg>;
}

function MovingPhoto({ file }) {
  const image = useRef(null);
  useEffect(() => {
    const url = URL.createObjectURL(file);
    image.current.src = url;
    return () => URL.revokeObjectURL(url);
  }, [file]);
  return <img className="sm-gif" ref={image} alt="" draggable={false} />;
}

function Swatches({ values = colours, value, choose }) {
  const t = useT();
  return <div className="sm-swatches">{values.map((c,i) =>
    <button key={c} aria-label={t('sm_swatch',{ n:i+1 })} aria-pressed={value === c} onClick={() => choose(c)}
      style={{ background: c.includes(' ') ? 'linear-gradient(150deg,'+c.replace(' ', ',')+')' : c }} />)}</div>;
}

function Options({ values, value, choose }) {
  const t = useT();
  return <div className="sm-options">{values.map(v =>
    <button key={v} aria-pressed={v === value} onClick={() => choose(v)}>{t('sm_'+v)}</button>)}</div>;
}

function TextEditor({ draft, setDraft, cancel, done, busy }) {
  const t = useT();
  const change = key => value => setDraft({ ...draft, [key]:value });
  const { font, size, colour, align, effect, label } = draft;
  const dark = colour === '#19191e';
  return <div className="sm-editor" role="dialog" aria-label={t('sm_text')}>
    <div className="sm-row"><button onClick={cancel}>{t('cancel')}</button>
      <button className="sm-primary" disabled={!draft.text.trim() || busy} onClick={done}>{t('done')}</button></div>
    <div className="sm-type">
      <input type="range" min="40" max="190" aria-label={t('sm_size')} value={size} onChange={e => change('size')(+e.target.value)} />
      <textarea autoFocus placeholder={t('storyTextPlaceholder')} maxLength={250} value={draft.text}
        onChange={e => change('text')(e.target.value)} onKeyDown={e => {
          if ((e.ctrlKey || e.metaKey) && e.key === 'Enter' && draft.text.trim()) done();
        }}
        style={{ font:fontString(font, size*.34), color:effect === 'neon' ? '#fff' : colour, textAlign:align,
          background:label === 'none' ? 'transparent' : (dark ? '#ffffff' : '#19191e') + (label === 'glass' ? '85' : ''),
          WebkitTextStroke:effect === 'outline' ? '1px ' + (dark ? '#fff' : '#15151c') : undefined,
          textShadow:effect === 'neon' ? '0 0 9px '+colour+',0 0 18px '+colour : effect === 'shadow' ? '0 3px 6px #000a' : 'none' }} />
    </div>
    <div className="sm-settings">
      <div className="sm-options">{fonts.map((name,i) => <button key={name} style={{ font:fontString(i, 17) }}
        aria-pressed={i === font} onClick={() => change('font')(i)}>{t('sm_font'+i)}</button>)}</div>
      <Swatches value={colour} choose={change('colour')} />
      <Options values={['left','center','right']} value={align} choose={change('align')} />
      <Options values={['none','solid','glass']} value={label} choose={change('label')} />
      <Options values={['plain','shadow','outline','neon']} value={effect === 'none' ? 'plain' : effect} choose={change('effect')} />
    </div>
  </div>;
}

function Friends({ choose }) {
  const { rel } = useApp();
  const t = useT();
  const [query,setQuery] = useState('');
  const [people,setPeople] = useState(null);
  useEffect(() => {
    let active = true;
    async function load() {
      const ids = [...rel.friends];
      const rows = [];
      for (let i = 0; active && i < ids.length; i += 100) {
        const { data,error } = await supabase.from('profiles').select('username,display_name').in('id',ids.slice(i,i+100));
        if (error) throw error;
        rows.push(...data);
      }
      if (active) setPeople(rows);
    }
    load().catch(e => { if (active) { setPeople([]); showError(e); } });
    return () => { active = false; };
  }, [rel.friends]);
  const matches = people?.filter(p => (p.display_name+' @'+p.username).toLowerCase().includes(query.trim().toLowerCase()));
  return <>
    <input type="search" autoFocus aria-label={t('search')} placeholder={t('search')} value={query} onChange={e => setQuery(e.target.value)} />
    {!matches ? t('loading') : !matches.length ? t('sm_noFriends') : matches.map(p =>
      <button className="sm-friend" key={p.username} onClick={() => choose('@'+p.username)}>
        <strong>{p.display_name}</strong> @{p.username}</button>)}
  </>;
}

// A same-URL history entry lets the browser Back button close a tool or ask about the draft.
function useMakerDialog(root, leave, dirty) {
  const latest = useRef();
  latest.current = { leave, dirty };
  useEffect(() => {
    const previous = document.activeElement;
    const overflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    // Mobile keyboards can shrink the visual viewport without resizing fixed pages.
    const viewport = window.visualViewport;
    const fit = () => {
      if (!viewport || !root.current || viewport.scale !== 1) return;
      root.current.style.setProperty('--sm-height', viewport.height + 'px');
      root.current.style.top = viewport.offsetTop + 'px';
    };
    fit();
    viewport?.addEventListener('resize', fit);
    viewport?.addEventListener('scroll', fit);
    const token = Math.random();
    const push = () => history.pushState({ ...history.state, storyMaker:token }, '');
    push();
    function back() {
      push();
      latest.current.leave();
    }
    function unload(e) {
      if (latest.current.dirty) { e.preventDefault(); e.returnValue = ''; }
    }
    function key(e) {
      if (document.querySelector('.modal-backdrop')) return;
      if (e.key === 'Escape') { e.preventDefault(); latest.current.leave(); }
      if (e.key !== 'Tab') return;
      const scope = root.current.querySelector('.sm-question') ||
        root.current.querySelector('.sm-sheet,.sm-editor,.sheet-backdrop') || root.current;
      const focusable = [...scope.querySelectorAll('button:enabled,input,textarea,select,[tabindex="0"]')].filter(el => el.getClientRects().length);
      const first = focusable[0], last = focusable.at(-1);
      if (!scope.contains(document.activeElement) || document.activeElement === (e.shiftKey ? first : last)) {
        e.preventDefault();
        (e.shiftKey ? last : first)?.focus();
      }
    }
    window.addEventListener('keydown',key);
    window.addEventListener('popstate',back);
    window.addEventListener('beforeunload',unload);
    return () => {
      document.body.style.overflow = overflow;
      viewport?.removeEventListener('resize', fit);
      viewport?.removeEventListener('scroll', fit);
      window.removeEventListener('keydown',key);
      window.removeEventListener('popstate',back);
      window.removeEventListener('beforeunload',unload);
      if (history.state?.storyMaker === token) history.back();
      previous?.focus();
    };
  }, [root]);
}

export default function StoryMaker({ onClose, onPosted }) {
  const { me } = useApp();
  const t = useT();
  const root = useRef(null), canvas = useRef(null), ink = useRef(null);
  const gallery = useRef(null), camera = useRef(null), next = useRef(1);
  const [started,setStarted] = useState(false);
  const [background,setBackground] = useState(backgrounds[0]);
  const [layers,setLayers] = useState([]);
  const [id,select] = useState(null);
  const [panel,open] = useState('');
  const [draft,setDraft] = useState(null);
  const [pen,setPen] = useState({ brush:'pen', colour:'#ffffff', thickness:20 });
  const [strokes,setStrokes] = useState([]);
  const [caption,setCaption] = useState('');
  const [audience,setAudience] = useState(me.is_page ? 'everyone' : 'friends');
  const [busy,setBusy] = useState(false);
  const [preview,setPreview] = useState(false);
  const [discard,setDiscard] = useState(false);
  const selected = layers.find(l => l.id === id) || layers.at(-1);
  const photo = layers.find(l => l.kind === 'photo');
  const drawing = layers.find(l => l.kind === 'draw');
  const overlays = layers.filter(l => l !== photo);
  const drawingNow = panel === 'draw';
  const dirty = !!(layers.length || caption || (drawingNow && strokes.length) ||
    (panel === 'text' && draft?.text) || background !== backgrounds[0]);
  const moving = originalGif(photo,overlays,background);
  function cancelTool() {
    if (panel === 'text' && !layers.length && !caption && background === backgrounds[0]) setStarted(false);
    setDraft(null);
    setStrokes([]);
    open('');
  }

  function leave() {
    if (busy) return;
    if (discard) setDiscard(false);
    else if ((panel === 'text' && draft.text.trim()) || (drawingNow && strokes.length)) setDiscard(true);
    else if (panel) cancelTool();
    else if (preview) setPreview(false);
    else if (dirty) setDiscard(true);
    else onClose();
  }
  useMakerDialog(root, leave, dirty);
  useLayoutEffect(() => {
    const el = root.current;
    if (discard) el.querySelector('.sm-question button')?.focus();
    else if (!panel && started) canvas.current?.focus({ preventScroll:true });
    else if (drawingNow) ink.current?.focus({ preventScroll:true });
    else if (panel === 'text') el.querySelector('textarea')?.focus();
    else if (panel && !el.querySelector('input:focus,textarea:focus')) el.querySelector('.sm-sheet button,.sheet-backdrop button')?.focus();
    else if (!started) el.querySelector('header button')?.focus();
  }, [panel, started, discard, drawingNow]);

  function update(layer) {
    select(layer.id);
    setLayers(list => list.map(l => l.id === layer.id ? layer : l));
  }
  function remove(key) {
    setLayers(list => list.filter(l => l.id !== key));
    select(null);
  }
  function fit(fill) {
    update({ ...photo, ...identity, ...photoSize(photo.image.width,photo.image.height,fill), fill });
    open('');
  }
  function add(layer) {
    if (layer.id != null) update(layer);
    else {
      const key = next.current++;
      const y = [960, 580, 1320, 330, 1580][overlays.length%5];
      setLayers(list => [...list, { ...identity, y, ...layer, id:key }]);
      select(key);
    }
    open('');
  }

  async function loadFile(file) {
    if (!file || busy) return;
    setBusy(true);
    try {
      if (!file.type.startsWith('image/')) throw new Error(t('err_bad_photo'));
      const layer = await readPhoto(file);
      setBackground(layer.tint);
      setLayers([layer,...overlays]);
      setStarted(true);
      select(0);
    } catch (err) { showError(err, t('err_bad_photo')); }
    finally { setBusy(false); }
  }
  async function paste() {
    try {
      for (const item of await navigator.clipboard.read()) {
        const type = item.types.find(s => s.startsWith('image/'));
        if (type) return loadFile(await item.getType(type));
      }
      throw new Error(t('sm_pasteHelp'));
    } catch (err) { showError(err, t('sm_pasteHelp')); }
  }
  function onPaste(e) {
    if (panel || busy || discard || preview) return;
    const files = pastedPictures(e);
    if (files) {
      e.preventDefault();
      files.then(([file]) => loadFile(file)).catch(err => showError(err, t('err_bad_photo')));
    }
  }

  async function sticker(ref, emoji = false) {
    setBusy(true);
    try {
      const code = emoji && emojiCode(ref);
      if (emoji && !code) return await addWords('text',ref);
      const image = await picture(emoji ? emojiUrl(code) : stickerShown(stickerSrc(ref)));
      const size = emoji ? 190 : 300;
      const ratio = size / Math.max(image.width,image.height);
      add({ kind:'stickers', image, width:image.width*ratio, height:image.height*ratio });
      if (!emoji) rememberSticker(me.id,ref);
    } catch (err) { showError(err,t('sm_assetError')); }
    finally { setBusy(false); }
  }
  function edit(layer) {
    setDraft(layer || { ...textStyle, kind:'text', text:'' });
    open('text');
  }
  async function addWords(kind, text) {
    setBusy(true);
    try {
      const style = kind === 'text' && panel === 'text' ? draft :
        { ...textStyle, kind, size:kind === 'text' ? 150 : 54, colour:'#19191e', effect:'none' };
      add(await lettering({ ...style, text:text.trim() }));
      setDraft(null);
    } catch (err) { showError(err,t('sm_assetError')); }
    finally { setBusy(false); }
  }
  function finishInk() {
    if (!strokes.length) { open(''); return; }
    const layer = trimDrawing(ink.current);
    if (layer) add({ ...layer, id:drawing?.id });
    else if (drawing) remove(drawing.id);
    setStrokes([]);
    open('');
  }

  async function save(share) {
    if (busy || !layers.length) return;
    setBusy(true);
    try {
      const original = moving;
      const file = original ? photo.file : await jpeg(canvas.current);
      if (!share) {
        const link = document.createElement('a');
        link.href = URL.createObjectURL(file);
        link.download = original ? 'porch-story.gif' : 'porch-story.jpg';
        link.click();
        setTimeout(() => URL.revokeObjectURL(link.href), 30000);
        return;
      }
      const image_url = await uploadPhoto(me.id,file,1920,{ preparedJpeg:!original });
      const tags = layers.filter(l => l.kind === 'mention').map(l => l.text);
      const { error } = await supabase.from('stories').insert({
        profile_id:me.id, image_url, text_body:storyCaption(caption,tags), bg:background.split(' ')[0], audience,
      });
      if (error) throw error;
      onPosted();
      onClose();
    } catch (err) {
      showError(err || new Error(t('sm_saveError')), err?.code === '23514' && audience === 'close_friends' ? t('needUpdate059') : null);
    } finally { setBusy(false); }
  }

  function tool(name) {
    if (name === 'text') edit();
    else if (name === 'save') save(false);
    else { if (name === 'draw') setStrokes([]); open(name); }
  }
  function start(name) {
    if (name === 'gallery') gallery.current.click();
    if (name === 'camera') camera.current.click();
    if (name === 'words') { setStarted(true); edit(); }
    if (name === 'paste') paste();
  }
  const onFile = e => { loadFile(e.target.files?.[0]); e.target.value = ''; };
  const showTools = started && !preview && !panel;
  // Do not repaint the full-resolution background on every keystroke or pen stroke.
  const editing = panel === 'text' ? draft.id : null;
  const shown = useMemo(() => layers.filter(l => !(drawingNow && l === drawing) && l.id !== editing),
    [layers, drawingNow, drawing, editing]);
  return createPortal(
    <div className="sm" role="dialog" aria-modal="true" aria-label={t('newStory')} ref={root} onPaste={onPaste}>
      <input type="file" hidden ref={gallery} accept="image/*" onChange={onFile} />
      <input type="file" hidden ref={camera} accept="image/*" capture="environment" onChange={onFile} />
      <header>
        <button autoFocus className="sm-round" aria-label={t('close')} onClick={leave}><Icon name="close" size={22} /></button>
        {!started || !layers.length || panel || preview ? <strong>{t('newStory')}</strong> :
          <div className="sm-adjust">
            <select aria-label={t('sm_layer')} value={selected.id} onChange={e => select(+e.target.value)}>
              {layers.map((l,i) => <option key={l.id} value={l.id}>{i+1} · {l.text || t('sm_'+l.kind)}</option>)}
            </select>
            {['smaller','larger','turn'].map(k => <button key={k} aria-label={t('sm_'+k)}
              onClick={() => update(transform(selected,selected,selected,k === 'turn' ? 1 : k === 'larger' ? 1.12 : 1/1.12,k === 'turn' ? Math.PI/12 : 0))}>
              <ToolIcon name={k} /></button>)}
            <button aria-label={t('delete')} onClick={() => remove(selected.id)}><Icon name="trash" size={18} /></button>
          </div>}
        {started && !panel ? <button className="sm-round" aria-label={t('sm_preview')} aria-pressed={preview} onClick={() => setPreview(!preview)}><Icon name="eye" size={21} /></button> : <span />}
      </header>
      {!started ? <div className="sm-start">
        <div className="sm-art" aria-hidden="true"><div><i /></div></div>
        <h1>{t('sm_create')}</h1>
        <div className="sm-choices">{['gallery','camera','words','paste'].map(k =>
          <button key={k} className={'sm-'+k} onClick={() => start(k)}><span><ToolIcon name={k} /></span>{t('sm_'+k)}</button>)}</div>
        <small>{t('sm_pasteHint')}</small>
      </div> : <>
        <main className="sm-workspace">
          <Stage canvas={canvas} layers={shown} selected={selected} select={select} background={background}
            update={update} remove={remove} edit={edit} fit={fit} locked={!!panel || preview || busy || discard}>
            {moving && !drawingNow && <MovingPhoto file={photo.file} />}
            {drawingNow && <Drawing canvas={ink} base={drawing} strokes={strokes} setStrokes={setStrokes} pen={pen} />}
            {showTools && <div className="sm-tools">{tools.map(name =>
              <button key={name} disabled={name === 'save' && !layers.length} onClick={() => tool(name)}>
                <span><ToolIcon name={name} /></span>{t('sm_'+name)}</button>)}</div>}
          </Stage>
        </main>
        {drawingNow ? <div className="sm-draw-settings">
          <div className="sm-row"><button onClick={cancelTool}>{t('cancel')}</button>
            <button disabled={!strokes.length} onClick={() => setStrokes(strokes.slice(0,-1))}>{t('undo')}</button>
            <input type="range" aria-label={t('sm_thickness')} min="4" max="110" value={pen.thickness} onChange={e => setPen({ ...pen, thickness:+e.target.value })} />
            <button className="sm-primary" onClick={finishInk}>{t('done')}</button></div>
          <Options values={['pen','marker','neon','eraser']} value={pen.brush} choose={brush => setPen({ ...pen, brush })} />
          <Swatches value={pen.colour} choose={colour => setPen({ ...pen, colour })} />
        </div> : <footer style={{ visibility:preview ? 'hidden' : 'visible' }}>
          <input className="sm-caption" aria-label={t('addCaption')} placeholder={t('addCaption')} maxLength={200} value={caption} onChange={e => setCaption(e.target.value)} />
          <div className="sm-row">
            <select aria-label={t('sm_audience')} disabled={me.is_page} value={audience} onChange={e => setAudience(e.target.value)}>
              {!me.is_page && <option value="friends">{t('vis_friends')}</option>}
              {!me.is_page && <option value="close_friends">{t('closeFriends')}</option>}
              <option value="everyone">{t('vis_everyone')}</option>
            </select>
            {audience === 'close_friends' && <button aria-label={t('editCloseFriends')} onClick={() => open('close')}><Icon name="edit" size={19} /></button>}
            <button className="sm-primary" disabled={busy || !layers.length} onClick={() => save(true)}>{t('share')} <Icon name="chevron" size={18} /></button>
          </div>
        </footer>}
      </>}
      {panel === 'text' && <TextEditor draft={draft} setDraft={setDraft} cancel={cancelTool} done={() => addWords('text',draft.text)} busy={busy} />}
      {panel === 'close' && <CloseFriendsEditor onClose={() => open('')} />}
      {['background','stickers','mention','location'].includes(panel) && <div className="sm-shade" onClick={() => open('')}>
        <div className="sm-sheet" role="dialog" aria-label={t('sm_'+panel)} onClick={e => e.stopPropagation()}>
          <div className="sm-row"><strong>{t('sm_'+panel)}</strong><button className="sm-round" aria-label={t('done')} onClick={() => open('')}><Icon name="check" size={20} /></button></div>
          {panel === 'background' && <>
            <Swatches values={backgrounds} value={background} choose={setBackground} />
            {photo && <div className="sm-row">
              <button onClick={() => setBackground(photo.tint)}>{t('sm_auto')}</button>
              <button onClick={() => fit(false)}>{t('sm_whole')}</button>
              <button onClick={() => fit(true)}>{t('sm_fill')}</button></div>}
          </>}
          {panel === 'stickers' && <EmojiAndStickers stickers onEmoji={e => sticker(e,true)} onSticker={ref => sticker(ref)} />}
          {panel === 'mention' && <Friends choose={name => addWords('mention',name)} />}
          {panel === 'location' && <PlacePicker profile={me.id} onPick={name => addWords('location',name)} />}
        </div>
      </div>}
      {discard && <div className="sm-shade"><div className="sm-question" role="alertdialog" aria-label={t('sm_question')}>
        <h3>{t('sm_question')}</h3>
        <button className="sm-primary" onClick={() => setDiscard(false)}>{t('sm_keep')}</button>
        <button onClick={onClose}>{t('sm_discard')}</button>
      </div></div>}
      {busy && <div className="sm-busy" role="status">{t('loading')}</div>}
    </div>,document.body);
}
