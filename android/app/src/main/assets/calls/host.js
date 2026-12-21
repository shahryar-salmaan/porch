import { createAudioCall } from './audio-call.js';
import { createCallSession } from './call-session.js';

// The app transfers one port to this packaged HTTPS origin. No account token enters this page.
window.addEventListener('message', function connect(event) {
  const port = event.ports[0];
  if (!port || event.data !== 'porch-audio') return;
  window.removeEventListener('message', connect);
  let session;
  let seq = 0;
  const waiting = new Map();

  function request(method, params = {}) {
    return new Promise((resolve, reject) => {
      const id = ++seq;
      const timer = setTimeout(() => {
        waiting.delete(id);
        reject(new Error('call_unavailable'));
      }, 15000);
      waiting.set(id, { resolve, reject, timer });
      port.postMessage(JSON.stringify({ id, method, params }));
    });
  }

  port.onmessage = ({ data }) => {
    const message = JSON.parse(data);
    if (message.method === 'init' && !session) {
      session = createCallSession({
        started: message.started,
        api: {
          state: descriptions => request('state', { descriptions }),
          action: (action, peer, description) => request('action', { action, peer, description }),
          ice: () => request('ice'),
          invite: peer => request('invite', { peer }),
        },
        makeMedia: (config, onState) => {
          const audio = document.createElement('audio');
          audio.autoplay = true;
          document.body.append(audio);
          try {
            const media = createAudioCall({ ...config, audio, onState });
            return { ...media, close() { media.close(); audio.remove(); } };
          } catch (error) {
            audio.remove();
            throw error;
          }
        },
        onChange: ui => port.postMessage(JSON.stringify({ ui })),
      });
      session.setVisible(message.visible);
      return;
    }
    if (message.method === 'visible') session?.setVisible(message.value);
    else if (message.method === 'invite') session?.invite(message.value);
    else if (['refresh', 'accept', 'decline', 'leave', 'mute', 'play', 'dispose'].includes(message.method)) {
      session?.[message.method]();
    } else if (waiting.has(message.id)) {
      const pending = waiting.get(message.id);
      waiting.delete(message.id);
      clearTimeout(pending.timer);
      if (message.error) pending.reject(new Error(message.error));
      else pending.resolve(message.value);
    }
  };
  port.postMessage(JSON.stringify({ ready: true }));
});
