// One audio-only WebRTC engine for the website and the app's local WebView.
const AUDIO_BITRATE = 24000;
const ICE_TIMEOUT = 10000;

export function isAudioDescription(sdp) {
  if (typeof sdp !== 'string' || sdp.length > 16384 || !sdp.startsWith('v=0')) return false;
  const media = sdp.split(/\r?\n/).filter(line => line.startsWith('m='));
  return media.length === 1 && /^m=audio\s+[1-9]\d*\s+(UDP\/TLS\/RTP\/SAVPF|RTP\/SAVPF)\s/.test(media[0]);
}

function tuneOpus(sdp) {
  const payload = /^a=rtpmap:(\d+) opus\/48000\/2\r?$/im.exec(sdp)?.[1];
  if (!payload) return sdp;
  const wanted = 'maxaveragebitrate=24000;stereo=0;sprop-stereo=0;usedtx=1';
  const line = new RegExp(`^a=fmtp:${payload} ([^\\r\\n]*)`, 'm');
  if (line.test(sdp)) {
    return sdp.replace(line, (_, current) => {
      const other = current.split(';').filter(part =>
        !/^(maxaveragebitrate|stereo|sprop-stereo|usedtx)=/i.test(part.trim()));
      return `a=fmtp:${payload} ${[...other, wanted].join(';')}`;
    });
  }
  const newline = sdp.includes('\r\n') ? '\r\n' : '\n';
  return sdp.replace(new RegExp(`(^a=rtpmap:${payload} opus/48000/2)(\\r?\\n)`, 'im'),
    (_, map) => `${map}${newline}a=fmtp:${payload} ${wanted}${newline}`);
}

export async function openCallMicrophone(media = globalThis.navigator?.mediaDevices) {
  if (!media?.getUserMedia) throw new Error('unsupported');
  try {
    return await media.getUserMedia({
      video: false,
      audio: { channelCount: { ideal: 1 }, echoCancellation: true, noiseSuppression: true, autoGainControl: true },
    });
  } catch (error) {
    throw new Error(error?.name === 'NotAllowedError' || error?.name === 'SecurityError'
      ? 'microphone-denied' : 'microphone-unavailable');
  }
}

export function createAudioCall({ iceServers = [], relayOnly = false, audio, stream, onState = () => {},
  Peer = globalThis.RTCPeerConnection }) {
  let peer;
  let closed = false;
  let disconnectTimer;
  let finishGathering;

  function report(state) {
    if (!closed) onState(state);
  }

  async function capSender(sender) {
    try {
      const params = sender.getParameters();
      if (!params.encodings?.length) return;
      for (const encoding of params.encodings) encoding.maxBitrate = AUDIO_BITRATE;
      await sender.setParameters(params);
    } catch {
      // The Opus SDP still sets a cap on engines without writable encoding parameters.
    }
  }

  function play() {
    return Promise.resolve(audio.play()).catch(() => report('playback-required'));
  }

  async function prepare() {
    if (closed || peer || !Peer) throw new Error('unsupported');
    const pc = new Peer({ iceServers, iceTransportPolicy: relayOnly ? 'relay' : 'all', bundlePolicy: 'max-bundle' });
    peer = pc;
    pc.ontrack = ({ track, streams }) => {
      if (closed || track.kind !== 'audio') return;
      audio.srcObject = streams[0] || new MediaStream([track]);
      play();
    };
    pc.onconnectionstatechange = () => {
      clearTimeout(disconnectTimer);
      if (pc.connectionState === 'connected') {
        pc.getSenders().forEach(capSender);
        report('connected');
      } else if (pc.connectionState === 'disconnected') {
        report('reconnecting');
        disconnectTimer = setTimeout(() => report('network-failed'), 10000);
      } else if (pc.connectionState === 'failed') report('network-failed');
    };
    const track = stream?.getAudioTracks()[0];
    if (!track || track.readyState === 'ended') throw new Error('microphone-unavailable');
    pc.addTrack(track, stream);
    return pc;
  }

  async function localDescription(pc, kind) {
    const desc = kind === 'offer' ? await pc.createOffer() : await pc.createAnswer();
    if (!isAudioDescription(desc.sdp)) throw new Error('invalid-audio');
    await pc.setLocalDescription({ type: kind, sdp: tuneOpus(desc.sdp) });
    if (pc.iceGatheringState !== 'complete') {
      await new Promise((resolve, reject) => {
        const finish = (error) => {
          clearTimeout(timer);
          pc.removeEventListener('icegatheringstatechange', check);
          finishGathering = null;
          if (error) reject(error);
          else resolve();
        };
        const check = () => { if (pc.iceGatheringState === 'complete') finish(); };
        const timer = setTimeout(() => finish(new Error('network-failed')), ICE_TIMEOUT);
        finishGathering = finish;
        pc.addEventListener('icegatheringstatechange', check);
        if (closed) finish(new Error('closed'));
        else check();
      });
    }
    if (closed) throw new Error('closed');
    const sdp = pc.localDescription?.sdp;
    if (!sdp || !/^a=candidate:/m.test(sdp)) throw new Error('network-failed');
    return sdp;
  }

  return {
    async makeOffer() {
      return localDescription(await prepare(), 'offer');
    },
    async makeAnswer(offer) {
      if (!isAudioDescription(offer)) throw new Error('invalid-audio');
      const pc = await prepare();
      await pc.setRemoteDescription({ type: 'offer', sdp: offer });
      return localDescription(pc, 'answer');
    },
    async receiveAnswer(answer) {
      if (!peer || closed || !isAudioDescription(answer)) throw new Error('invalid-audio');
      await peer.setRemoteDescription({ type: 'answer', sdp: answer });
    },
    play,
    close() {
      if (closed) return;
      closed = true;
      clearTimeout(disconnectTimer);
      finishGathering?.(new Error('closed'));
      if (peer) {
        peer.ontrack = null;
        peer.onconnectionstatechange = null;
        peer.close();
      }
      audio.srcObject = null;
    },
  };
}
