import { supabase } from '../supabase.js';
// Pieces of the chat screens: the per-chat menu.
import { useCallback, useState } from 'react';
import { useDismiss } from '../lib/useDismiss.js';
import { useT } from '../lib/i18n.jsx';
import { Icon } from './Icons.jsx';
import { ask, showError } from '../lib/feedback.jsx';
import { clearChat, isMuted, markRead, markUnread, setMute } from '../lib/chatActions.js';

// The "⋯" menu for a chat: read/unread, mute, delete. Used in the list and the chat header.
export function ChatMenu({ chatId, meId, unread, mutedUntil, ignored, onChanged, onDeleted, onCoins = null, align = 'right' }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const [muteOpen, setMuteOpen] = useState(false);
  const ref = useDismiss(open, useCallback(() => { setOpen(false); setMuteOpen(false); }, []));
  const muted = isMuted(mutedUntil);

  async function run(fn) {
    setOpen(false);
    setMuteOpen(false);
    const { error } = (await fn()) || {};
    if (error) return showError(error, /column|function|does not exist/i.test(error.message) ? t('needUpdate005') : null);
    onChanged?.();
  }

  return (
    <div className="menu-wrap" ref={ref} onClick={(e) => { e.preventDefault(); e.stopPropagation(); }}>
      <button className="icon-btn" aria-label={t('chatOptions')} onClick={(e) => { e.preventDefault(); e.stopPropagation(); setOpen(!open); }}>
        <Icon name="more" size={20} />
      </button>
      {open && (
        <div className={`menu ${align === 'left' ? 'menu-left' : ''}`} role="menu">
          {onCoins && <button onClick={() => { setOpen(false); onCoins(); }}><Icon name="coins" size={18} /> {t('coinsSend')}</button>}
          {unread
            ? <button onClick={() => run(() => markRead(chatId, meId))}><Icon name="markRead" size={18} /> {t('markRead')}</button>
            : <button onClick={() => run(() => markUnread(chatId, meId))}><Icon name="markUnread" size={18} /> {t('markUnread')}</button>}
          {muted ? (
            <button onClick={() => run(() => setMute(chatId, meId, false))}><Icon name="bell" size={18} /> {t('unmute')}</button>
          ) : (
            <button onClick={(e) => { e.preventDefault(); e.stopPropagation(); setMuteOpen(!muteOpen); }}><Icon name="bellOff" size={18} /> {t('mute')}</button>
          )}
          {muteOpen && (
            <div className="submenu">
              <button onClick={() => run(() => setMute(chatId, meId, 1))}>{t('mute1h')}</button>
              <button onClick={() => run(() => setMute(chatId, meId, 8))}>{t('mute8h')}</button>
              <button onClick={() => run(() => setMute(chatId, meId, 24 * 7))}>{t('mute1w')}</button>
              <button onClick={() => run(() => setMute(chatId, meId, null))}>{t('muteForever')}</button>
            </div>
          )}
          {ignored !== undefined && <button onClick={() => run(() => supabase.rpc('set_chat_ignored', {
            p_chat: chatId, p_ignored: !ignored,
          }))}>
            <Icon name="bellOff" size={18} /> {t(ignored ? 'moveChatToInbox' : 'ignoreChat')}
          </button>}
          <button
            className="danger-text"
            onClick={async () => {
              setOpen(false);
              if (!(await ask(t('confirmDeleteChat')))) return;
              const { error } = await clearChat(chatId);
              if (error) return showError(error, t('needUpdate005'));
              onDeleted?.();
            }}
          >
            <Icon name="trash" size={18} /> {t('deleteChat')}
          </button>
        </div>
      )}
    </div>
  );
}
