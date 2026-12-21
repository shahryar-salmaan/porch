import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createAudioCall, isAudioDescription, openCallMicrophone } from '../android/app/src/main/assets/calls/audio-call.js';
import { createCallSession } from '../android/app/src/main/assets/calls/call-session.js';

const sdp = 'v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\na=fmtp:111 minptime=10;useinbandfec=1\r\na=candidate:1 1 udp 123 127.0.0.1 9000 typ host\r\n';
const yieldTask = () => new Promise(resolve => setImmediate(resolve));

test('the audio engine rejects video and data-channel descriptions', () => {
  assert.equal(isAudioDescription(sdp), true);
  assert.equal(isAudioDescription(sdp + 'm=video 9 UDP/TLS/RTP/SAVPF 96\r\n'), false);
  assert.equal(isAudioDescription(sdp + 'm=application 9 UDP/DTLS/SCTP webrtc-datachannel\r\n'), false);
});

test('microphone capture requests mono audio and no camera', async () => {
  const result = await openCallMicrophone({
    async getUserMedia(options) {
      assert.equal(options.video, false);
      assert.equal(options.audio.channelCount.ideal, 1);
      return 'stream';
    },
  });
  assert.equal(result, 'stream');
});

test('a peer sets a narrow Opus budget and closes without stopping the shared mic', async () => {
  let closed = false;
  const track = { stop: () => assert.fail('a peer does not own the microphone') };
  class Peer {
    iceGatheringState = 'complete';
    addTrack(actual) { assert.equal(actual, track); }
    async createOffer() { return { sdp }; }
    async setLocalDescription(value) { this.localDescription = value; }
    close() { closed = true; }
  }
  const peer = createAudioCall({ Peer, stream: { getAudioTracks: () => [track] }, audio: {} });
  assert.match(await peer.makeOffer(), /maxaveragebitrate=24000;stereo=0;sprop-stereo=0;usedtx=1/);
  peer.close();
  assert.equal(closed, true);
});

test('ringing opens no microphone, and a joined room shares one mic between peers', async () => {
  let opens = 0;
  let stopped = 0;
  let closed = 0;
  const actions = [];
  const track = { enabled: true, stop: () => stopped++ };
  const stream = { getAudioTracks: () => [track], getTracks: () => [track] };
  let row = { state: 'invited', ttl_ms: 45000, peers: [] };
  const session = createCallSession({
    started: false,
    api: {
      state: async () => row,
      ice: async () => ({}),
      action: async (action, peer) => {
        actions.push([action, peer]);
        if (action === 'accept') row = { state: 'joined', ttl_ms: 55000, peers: [
          { id: 'one', state: 'joined', offerer: true },
          { id: 'two', state: 'joined', offerer: false, description: sdp },
        ] };
      },
      invite: async peer => actions.push(['invite', peer]),
    },
    openMic: async () => { opens++; return stream; },
    makeMedia: options => {
      assert.equal(options.stream, stream);
      return { makeOffer: async () => sdp, makeAnswer: async () => sdp, close: () => closed++ };
    },
    onChange: () => {},
  });
  session.setVisible(true);
  await yieldTask();
  assert.equal(opens, 0);
  await session.accept();
  await yieldTask();
  assert.equal(opens, 1);
  assert.ok(actions.some(([action, peer]) => action === 'offer' && peer === 'one'));
  assert.ok(actions.some(([action, peer]) => action === 'answer' && peer === 'two'));
  await session.invite('friend');
  assert.ok(actions.some(([action, peer]) => action === 'invite' && peer === 'friend'));
  session.mute();
  assert.equal(track.enabled, false);
  session.setVisible(false);
  session.dispose();
  assert.equal(stopped, 1);
  assert.equal(closed, 2);
  assert.equal(actions.filter(([action]) => action === 'leave').length, 1);
});

test('closing while permission is pending releases a microphone that resolves late', async () => {
  let resolveMic;
  let stopped = 0;
  const session = createCallSession({
    started: true,
    api: {
      state: async () => ({ state: 'joined', ttl_ms: 55000, peers: [{ id: 'peer', state: 'joined', offerer: true }] }),
      ice: async () => ({}),
      action: async () => {},
    },
    openMic: () => new Promise(resolve => { resolveMic = resolve; }),
    makeMedia: () => assert.fail('no peer connection after leaving'),
    onChange: () => {},
  });
  session.setVisible(true);
  await yieldTask();
  session.dispose();
  resolveMic({ getTracks: () => [{ stop: () => stopped++ }] });
  await yieldTask();
  assert.equal(stopped, 1);
});
