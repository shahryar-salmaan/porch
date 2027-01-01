import { useEffect, useState, useSyncExternalStore } from 'react';
import { supabase } from '../supabase.js';
import { Avatar } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import { useT } from '../lib/i18n.jsx';
import { onLiveCall } from '../lib/live.js';
import { browserNotifyOn, show } from '../lib/browserNotify.js';
import { translate } from '../lib/i18n.jsx';
import { answer, callNow, callsWork, changed, finish, onCall, ringing, setMuted, startCall } from '../lib/calls.js';
import { callTime } from '../lib/callTalk.js';

export const useCall = () => useSyncExternalStore(onCall, callNow);

/** Hears of calls to this profile, and shows the call wherever you are in Porch. */
export function CallCorner({ me }) {
  const call = useCall();
  useEffect(() => {
    if (!me?.id) return undefined;
    return onLiveCall(async ({ eventType, new: c }) => {
      if (eventType === 'UPDATE') { changed(c); return; }
      if (eventType !== 'INSERT' || c.state !== 'ringing' || !callsWork()) return;
      const { data } = await supabase.rpc('my_ringing_call');   // who it is; nothing when that chat is muted
      if (data?.id !== c.id) return;
      ringing({ id: c.id, chat: c.chat_id, person: data.person });
      if (document.hidden && browserNotifyOn()) show(data.person.display_name, translate('callIncoming'), `#/c/${c.chat_id}`, data.person.avatar_url, `call-${c.id}`);
    });
  }, [me?.id]);
  return call ? <CallCard call={call} /> : null;
}

function CallCard({ call }) {
  const t = useT();
  const [, tick] = useState(0);
  const talking = call.phase === 'talking';
  useEffect(() => {
    if (!talking) return undefined;
    const timer = setInterval(() => tick((n) => n + 1), 1000);
    return () => clearInterval(timer);
  }, [talking]);
  const line = {
    calling: call.rings ? t('callRings') : t('callCalling'), ringing: t('callIncoming'), connecting: t('callConnecting'),
    talking: call.weak ? t('callWeak') : callTime((Date.now() - call.since) / 1000),
    over: call.why === 'missed' ? t('callNoAnswer') : call.why === 'elsewhere' ? t('callElsewhere') : call.why === 'lost' ? t('callLost')
      : call.lasted ? `${t('callEnded')} · ${callTime(call.lasted)}` : t('callEnded'),
  }[call.phase];
  return (
    <section className={`call-card ${call.phase}`} role={call.phase === 'ringing' ? 'alertdialog' : 'region'} aria-label={t('call')}>
      <span className="call-face"><Avatar profile={call.person} size={52} /></span>
      <div className="grow call-words">
        <strong className="ellipsis">{call.person.display_name}</strong>
        <span className="muted small" aria-live={talking && !call.weak ? 'off' : 'polite'}>{line}{talking && call.theyMuted ? ` · ${t('callTheyMuted')}` : ''}</span>
      </div>
      {call.phase === 'ringing' ? (
        <>
          <button className="call-btn no" aria-label={t('decline')} title={t('decline')} onClick={() => finish()}><Icon name="callEnd" size={22} /></button>
          <button className="call-btn yes" aria-label={t('callAnswer')} title={t('callAnswer')} onClick={answer}><Icon name="call" size={22} /></button>
        </>
      ) : call.phase !== 'over' && (
        <>
          <button className={`call-btn ${call.muted ? 'on' : ''}`} aria-pressed={Boolean(call.muted)} aria-label={t('callMute')} title={call.muted ? t('callUnmute') : t('callMute')} onClick={() => setMuted(!call.muted)}><Icon name={call.muted ? 'micOff' : 'mic'} size={22} /></button>
          <button className="call-btn no" aria-label={t('callHangUp')} title={t('callHangUp')} onClick={() => finish()}><Icon name="callEnd" size={22} /></button>
        </>
      )}
    </section>
  );
}

/** At the top of a chat between two people. */
export function CallButton({ chatId, person, disabled }) {
  const t = useT();
  const call = useCall();
  if (!callsWork()) return null;
  return <button className="icon-btn" aria-label={t('callPerson', { name: person.display_name })} title={t('call')} disabled={disabled || Boolean(call && call.phase !== 'over')} onClick={() => startCall(chatId, person)}><Icon name="call" size={21} /></button>;
}

/** The line a call leaves in the chat: what happened and when, and one press to call again. */
export function CallLine({ call, fromMe, time, onCall: again }) {
  const t = useT();
  const missed = call.result !== 'answered';
  const words = missed ? (fromMe ? t('callNoAnswer') : t('callMissed')) : t('call');
  return (
    <div className="call-line">
      <span className={`call-sign ${!missed ? 'talked' : fromMe ? '' : 'missed'}`}><Icon name={missed ? 'callEnd' : 'call'} size={20} /></span>
      <span className="call-words"><strong>{words}</strong><span className="small">{[!missed && callTime(call.seconds || 0), time].filter(Boolean).join(' · ')}</span></span>
      {missed && again && <button className="call-again" onClick={again}><Icon name="call" size={16} /> {t(fromMe ? 'callAgain' : 'callBack')}</button>}
    </div>
  );
}
