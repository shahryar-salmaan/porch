// Shared room lifecycle. Each connection gets its own peer, but all peers share one microphone.
import { openCallMicrophone } from './audio-call.js';

export function createCallSession({ started, api, makeMedia, onChange, openMic = openCallMicrophone, now = Date.now }) {
  let enabled = false;
  let disposed = false;
  let owned = Boolean(started);
  let pending = false;
  let fetching = false;
  let room;
  let setup;
  let stream;
  let config;
  let muted = false;
  let notice;
  let poll;
  let expiry;
  let nextHeartbeat = 0;
  let wasConnected = false;
  const links = new Map();
  const connectionTimers = new Map();

  function publish() {
    const states = [...links.values()].map(link => link.state);
    const peers = room?.peers || [];
    let mode = notice ? 'notice' : 'loading';
    if (enabled && !notice) {
      if (room?.state === 'invited') mode = 'incoming';
      else if (room?.state === 'joined' && !owned) mode = 'elsewhere';
      else if (room?.state === 'joined' && owned) {
        if (!peers.some(peer => peer.state === 'joined')) mode = 'outgoing';
        else if (states.includes('connected')) mode = 'connected';
        else if (states.includes('reconnecting')) mode = 'reconnecting';
        else mode = 'connecting';
      } else if (room && room.state !== 'joined') mode = 'ended';
    }
    onChange({ mode, muted, pending, notice, inviter: room?.inviter, peers,
      playbackRequired: [...links.values()].some(link => link.playbackRequired) });
  }

  function closeAudio() {
    for (const link of links.values()) link.media?.close();
    links.clear();
    for (const timer of connectionTimers.values()) clearTimeout(timer);
    connectionTimers.clear();
    stream?.getTracks().forEach(track => track.stop());
    stream = undefined;
    config = undefined;
  }

  function finish(reason) {
    const hadRoom = owned;
    owned = false;
    closeAudio();
    clearTimeout(expiry);
    notice = reason;
    publish();
    if (hadRoom) api.action('leave').catch(() => {});
  }

  function clearConnectionTimer(id) {
    clearTimeout(connectionTimers.get(id));
    connectionTimers.delete(id);
  }

  function linkFailed(peer, link) {
    if (links.get(peer.id) !== link) return;
    clearConnectionTimer(peer.id);
    link.state = 'failed';
    link.media?.close();
    const joined = (room?.peers || []).filter(p => p.state === 'joined');
    if (joined.length && joined.every(p => links.get(p.id)?.state === 'failed')) finish('network-failed');
    else publish();
  }

  async function prepare() {
    if (stream || setup || !owned || !enabled) return;
    setup = (async () => {
      try {
        config = await api.ice();
        if (!owned || !enabled) return;
        const opened = await openMic();
        if (!owned || !enabled) {
          opened.getTracks().forEach(track => track.stop());
          return;
        }
        stream = opened;
        stream.getAudioTracks().forEach(track => {
          track.enabled = !muted;
          track.onended = () => { if (owned) finish('microphone-unavailable'); };
        });
        syncPeers();
      } catch (error) {
        if (!owned || !enabled) return;
        const known = ['microphone-denied', 'microphone-unavailable', 'unsupported', 'relay-unavailable', 'audio-focus'];
        finish(known.includes(error?.message) ? error.message : 'network-failed');
      } finally {
        setup = undefined;
      }
    })();
  }

  function syncPeers() {
    const joined = (room?.peers || []).filter(peer => peer.state === 'joined');
    for (const [id, link] of links) {
      if (!joined.some(peer => peer.id === id)) {
        links.delete(id);
        link.media?.close();
      }
    }
    for (const id of connectionTimers.keys()) {
      if (!joined.some(peer => peer.id === id)) clearConnectionTimer(id);
    }
    for (const peer of joined) {
      if (!connectionTimers.has(peer.id) && !links.has(peer.id)) {
        connectionTimers.set(peer.id, setTimeout(() => {
          const link = links.get(peer.id) ?? {};
          links.set(peer.id, link);
          linkFailed(peer, link);
        }, 30000));
      }
    }
    if (!joined.length) {
      closeAudio();
      return;
    }
    if (!stream) { prepare(); return; }

    for (const peer of joined) {
      const existing = links.get(peer.id);
      if (existing) {
        if (peer.offerer && peer.description && existing.sent && !existing.applied && existing.state !== 'failed') {
          existing.applied = true;
          existing.media.receiveAnswer(peer.description).catch(() => linkFailed(peer, existing));
        }
        continue;
      }
      if (!peer.offerer && !peer.description) continue;
      const link = { state: 'connecting', sent: false, applied: false, playbackRequired: false };
      try {
        link.media = makeMedia({ ...config, stream }, state => {
          if (!owned || links.get(peer.id) !== link) return;
          if (state === 'network-failed') return linkFailed(peer, link);
          if (state === 'playback-required') link.playbackRequired = true;
          else link.state = state;
          if (state === 'connected') {
            clearConnectionTimer(peer.id);
            wasConnected = true;
          }
          publish();
        });
      } catch {
        finish('unsupported');
        return;
      }
      links.set(peer.id, link);
      const description = peer.offerer ? link.media.makeOffer() : link.media.makeAnswer(peer.description);
      description.then(async sdp => {
        if (!owned || links.get(peer.id) !== link) return;
        await api.action(peer.offerer ? 'offer' : 'answer', peer.id, sdp);
        link.sent = true;
        refresh();
      }).catch(() => linkFailed(peer, link));
    }
    publish();
  }

  function apply(next) {
    if (room?.state === 'unknown' && next) notice = null;
    room = next ?? { state: 'ended' };
    clearTimeout(expiry);
    if (pending) return publish();
    if (room?.state === 'joined' && owned) {
      if (now() >= nextHeartbeat) {
        nextHeartbeat = now() + 20000;
        api.action('heartbeat').catch(() => { nextHeartbeat = 0; });
      }
      if (!room.peers?.length) {
        finish(wasConnected ? 'ended' : 'no-answer');
        return;
      }
      syncPeers();
    } else if (owned && room?.state !== 'joined') {
      finish('ended');
      return;
    }

    if (room?.ttl_ms > 0 && room.state !== 'ended') {
      expiry = setTimeout(() => {
        if (owned) finish('ended');
        else { room = { state: 'ended' }; publish(); }
      }, room.ttl_ms);
    }
    publish();
  }

  async function refresh() {
    if (!enabled || fetching || disposed) return;
    fetching = true;
    try {
      const needDescriptions = owned && Boolean(room?.peers?.some(peer => {
        if (peer.state !== 'joined') return false;
        const link = links.get(peer.id);
        return !link || (peer.offerer && !link.applied && link.state !== 'failed');
      }));
      const next = await api.state(needDescriptions);
      if (enabled && !disposed) apply(next);
    } catch {
      // The last received deadline still releases media if the network does not return.
      if (enabled && !room) {
        room = { state: 'unknown' };
        notice = 'unavailable';
        publish();
      }
    } finally { fetching = false; }
  }

  async function choose(action, peer) {
    if (!enabled || pending) return;
    if ((action === 'accept' || action === 'decline') && room?.state !== 'invited') return;
    if (action === 'invite' && (!owned || room?.state !== 'joined')) return;
    pending = true;
    publish();
    try {
      if (action === 'invite') await api.invite(peer);
      else await api.action(action);
      if (action === 'accept') {
        if (disposed || !enabled) { api.action('leave').catch(() => {}); return; }
        owned = true;
      }
    } catch (error) {
      const code = error?.message;
      if (action !== 'invite') notice = code === 'call_busy' ? 'busy' : 'unavailable';
      else onChange({ mode: 'notice-inline', notice: code === 'call_full' ? 'full'
        : code === 'call_already_invited' ? 'already-invited' : 'invite-failed' });
    } finally {
      pending = false;
      publish();
      refresh();
    }
  }

  return {
    refresh,
    accept() { return choose('accept'); },
    decline() { return choose('decline'); },
    invite(peer) { return choose('invite', peer); },
    leave() { finish('ended'); },
    mute() {
      muted = !muted;
      stream?.getAudioTracks().forEach(track => { track.enabled = !muted; });
      publish();
    },
    play() {
      for (const link of links.values()) {
        link.playbackRequired = false;
        if (link.state !== 'failed') link.media?.play();
      }
      publish();
    },
    setVisible(value) {
      if (disposed || enabled === value) return;
      enabled = value;
      clearInterval(poll);
      if (!enabled) {
        clearTimeout(expiry);
        if (owned) finish('ended');
        else closeAudio();
      }
      else {
        let nextPoll = 0;
        poll = setInterval(() => {
          if (now() < nextPoll) return;
          nextPoll = now() + (links.size && [...links.values()].every(link => link.state === 'connected') ? 5000 : 2500);
          refresh();
        }, 1000);
        refresh();
      }
      publish();
    },
    dispose() {
      this.setVisible(false);
      disposed = true;
    },
  };
}
