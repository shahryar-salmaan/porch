import React, { useCallback, useEffect, useMemo, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { supabase } from '../supabase.js';
import { showError } from '../lib/feedback.jsx';
import { listTime } from '../lib/listTime.js';
import { callTime } from '../lib/callTalk.js';
import { groupCalls } from '../lib/recentCalls.js';
import { Avatar, LoadFailed } from './Bits.jsx';
import { CallButton } from './Call.jsx';
import { Icon } from './Icons.jsx';

const PAGE = 40;

/** Your calls, newest first (update 143). A tap opens the chat; the phone calls again. */
export function RecentCalls() {
  const t = useT();
  const { chatVersion, me } = useApp();
  const [calls, setCalls] = useState(null);
  const [failed, setFailed] = useState(null);
  const [more, setMore] = useState(false);
  const [busy, setBusy] = useState(false);
  const load = useCallback(() => supabase.rpc('recent_calls').then(({ data, error }) => {
    setFailed(error || null);
    if (error) return;
    setCalls(data || []);
    setMore(data?.length === PAGE);
  }), []);
  useEffect(() => { load(); }, [load, chatVersion, me.id]);
  async function older() {
    setBusy(true);
    const { data, error } = await supabase.rpc('recent_calls', { p_before: calls[calls.length - 1].id });
    setBusy(false);
    if (error) return showError(error);
    setCalls([...calls, ...data]);
    setMore(data.length === PAGE);
  }
  const rows = useMemo(() => calls && groupCalls(calls), [calls]);
  return (
    <>
      <div className="row between chat-list-head">
        <div className="row tight">
          <a className="round-btn" href="#/chats" aria-label={t('chats')} title={t('back')}><Icon name="back" size={20} /></a>
          <h1 className="page-title">{t('calls')}</h1>
        </div>
      </div>
      {!rows && (failed ? <LoadFailed error={failed} onRetry={load} /> : <ListLoading />)}
      {rows?.length === 0 && <p className="muted center empty">{t('callsNone')}</p>}
      {rows?.length > 0 && (
        <div className="card chat-list call-list">
          {rows.map((c) => {
            const person = { id: c.person_id, username: c.username, display_name: c.display_name, avatar_url: c.avatar_url, verified: c.verified };
            const missed = !c.answered && !c.mine;
            const words = c.answered ? t(c.mine ? 'callOut' : 'callIn') : t(c.mine ? 'callNoAnswer' : 'callMissedShort');
            return (
              <div className="call-row" key={c.id}>
                <a className="call-row-open" href={`#/c/${c.chat_id}`}>
                  <Avatar profile={{ ...person, id: null }} size={48} />
                  <span className="grow">
                    <strong className={`ellipsis ${missed ? 'missed' : ''}`}>{c.display_name}{c.times > 1 && ` (${c.times})`}</strong>
                    <span className="muted small call-row-what">
                      <Icon name={c.answered ? 'call' : 'callEnd'} size={13} />
                      {[words, c.answered && callTime(c.seconds || 0), listTime(c.at)].filter(Boolean).join(' · ')}
                    </span>
                  </span>
                </a>
                <CallButton chatId={c.chat_id} person={person} />
              </div>
            );
          })}
        </div>
      )}
      {more && <button className="btn center-btn" disabled={busy} onClick={older}>{t('showMore')}</button>}
    </>
  );
}
