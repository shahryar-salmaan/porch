// Videos (database update 139). Made and shrunk in the Android app; here they are played.
// The post's or message's photo is the cover. `until` is the day Porch deletes the video.

/** The words of a chat's video that has none of its own: older apps, the chats list and notifications show them. */
export const VIDEO_WORDS = '🎥 Video';

export const videoEnded = (v, now = Date.now()) => Boolean(v?.until && Date.parse(v.until) <= now);
export const videoClock = (s) => `${Math.floor((s || 0) / 60)}:${String(Math.floor((s || 0) % 60)).padStart(2, '0')}`;
/** A video of a post is `<profile>/<file>.mp4`; one from a chat has the chat in between and needs a link. */
export const isPostVideo = (v) => (v?.name || '').split('/').length === 2;
/** A message's own words. */
export const videoBody = (m) => (m?.video && (m.body || '').trim() === VIDEO_WORDS ? '' : m?.body);

export function fileSize(bytes) {
  const b = Number(bytes) || 0;
  if (b >= 1024 ** 3) return `${(b / 1024 ** 3).toFixed(1)} GB`;
  if (b >= 1024 ** 2) return `${(b / 1024 ** 2).toFixed(1)} MB`;
  return `${Math.ceil(b / 1024)} KB`;
}
