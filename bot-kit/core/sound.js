// Reads what Porch needs to know about a sound file: its kind, how long it is, and its shape (the little bars).
// Nothing to install: it only looks at how m4a, mp3 and wav files are written.

const PARTS = 48;

/** The shape: how loud each part is, 48 small numbers from 0 to f. The apps make it the same way for people. */
export function shapeOf(levels) {
  if (levels.length < 8) return undefined;
  const parts = Array.from({ length: PARTS }, (_, i) => {
    const from = Math.floor((i * levels.length) / PARTS);
    const some = levels.slice(from, Math.max(from + 1, Math.floor(((i + 1) * levels.length) / PARTS)));
    return some.reduce((a, b) => a + b, 0) / some.length;
  });
  const loudest = Math.max(1e-9, ...parts);
  return parts.map((p) => Math.round((p / loudest) ** 0.6 * 15).toString(16)).join('');
}

/** { type, ms, wave } of these bytes, or null when it isn't an m4a, mp3 or wav that can be read. */
export function soundOf(b) {
  try { return wav(b) || m4a(b) || mp3(b); } catch { return null; }   // cut off in the middle
}

function wav(b) {
  if (b.toString('latin1', 0, 4) !== 'RIFF' || b.toString('latin1', 8, 12) !== 'WAVE') return null;
  let kind; let perSecond; let bits; let each;
  for (let at = 12; at + 8 <= b.length;) {
    const name = b.toString('latin1', at, at + 4); const size = b.readUInt32LE(at + 4); const from = at + 8;
    if (name === 'fmt ') { kind = b.readUInt16LE(from); perSecond = b.readUInt32LE(from + 8); each = b.readUInt16LE(from + 12); bits = b.readUInt16LE(from + 14); }
    if (name === 'data') {
      const end = Math.min(b.length, from + size);   // some programs don't write the real size
      if (!perSecond || end <= from) return null;
      const levels = [];
      if (bits === 16 && kind !== 3) {
        const step = Math.max(each, Math.round(perSecond / 50 / each) * each);   // fifty times a second
        for (let p = from; p + step <= end; p += step) {
          let sum = 0; let n = 0;
          for (let q = p; q + 2 <= p + step; q += each) { sum += (b.readInt16LE(q) / 32768) ** 2; n += 1; }
          levels.push(Math.sqrt(sum / n));
        }
      }
      return { type: 'audio/wav', ms: Math.round(((end - from) / perSecond) * 1000), wave: shapeOf(levels) };
    }
    at = from + size + (size % 2);
  }
  return null;
}

/** The boxes an m4a is made of, between two places: [name, from, to]. */
function* boxes(b, at, end) {
  while (at + 8 <= end) {
    let size = b.readUInt32BE(at); let from = at + 8;
    if (size === 1) { size = Number(b.readBigUInt64BE(at + 8)); from = at + 16; }
    if (size === 0) size = end - at;
    if (size < from - at) return;
    yield [b.toString('latin1', at + 4, at + 8), from, Math.min(end, at + size)];
    at += size;
  }
}
const box = (b, [, from, to], name) => [...boxes(b, from, to)].find((x) => x[0] === name);

function m4a(b) {
  if (b.toString('latin1', 4, 8) !== 'ftyp') return null;
  const moov = box(b, ['', 0, b.length], 'moov');
  if (!moov) return null;
  const tracks = [...boxes(b, moov[1], moov[2])].filter((x) => x[0] === 'trak').map((t) => box(b, t, 'mdia'));
  const is = (t, what) => { const h = t && box(b, t, 'hdlr'); return h && b.toString('latin1', h[1] + 8, h[1] + 12) === what; };
  const sound = tracks.find((t) => is(t, 'soun'));
  if (!sound || tracks.some((t) => is(t, 'vide'))) return null;   // a video isn't a voice message
  const at = box(b, sound, 'mdhd')[1]; const long = b[at] === 1;
  const ms = Math.round(((long ? Number(b.readBigUInt64BE(at + 24)) : b.readUInt32BE(at + 16)) / b.readUInt32BE(at + (long ? 20 : 12))) * 1000);
  // how many bytes each bit of sound takes: louder parts take more
  let sizes = box(b, sound, 'minf'); sizes = sizes && box(b, sizes, 'stbl'); sizes = sizes && box(b, sizes, 'stsz');
  const levels = [];
  if (sizes && b.readUInt32BE(sizes[1] + 4) === 0) for (let p = sizes[1] + 12; p + 4 <= sizes[2]; p += 4) levels.push(b.readUInt32BE(p));
  const quiet = levels.reduce((a, x) => Math.min(a, x), Infinity);
  return ms > 0 ? { type: 'audio/mp4', ms, wave: shapeOf(levels.map((x) => x - quiet)) } : null;
}

const SPEEDS = [[], [32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320], [8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160]];
const RATES = { 3: [44100, 48000, 32000], 2: [22050, 24000, 16000], 0: [11025, 12000, 8000] };

function mp3(b) {
  let at = 0;
  if (b.toString('latin1', 0, 3) === 'ID3') at = 10 + ((b[6] << 21) | (b[7] << 14) | (b[8] << 7) | b[9]);   // the title and so on
  const levels = []; let seconds = 0; let frames = 0;
  while (at + 4 <= b.length) {
    const version = (b[at + 1] >> 3) & 3; const first = version === 3;
    const speed = SPEEDS[first ? 1 : 2][(b[at + 2] >> 4) - 1]; const rate = RATES[version]?.[(b[at + 2] >> 2) & 3];
    if (b[at] !== 0xff || (b[at + 1] & 0xe6) !== 0xe2 || !speed || !rate) {
      if (frames) break;   // the end, or words after it
      at += 1; if (at > 200000) return null;
      continue;
    }
    const mono = b[at + 3] >> 6 === 3;
    // how loud this bit is stands in the file itself, a few bits after its start
    const bit = (at + 4 + (b[at + 1] & 1 ? 0 : 2)) * 8 + (first ? (mono ? 39 : 41) : (mono ? 30 : 31));
    const gain = bit + 16 <= b.length * 8 ? (b.readUInt16BE(bit >> 3) >> (8 - (bit % 8))) & 255 : 0;
    const many = bit + 8 <= b.length * 8 ? (b.readUInt16BE((bit - 9) >> 3) >> (7 - ((bit - 9) % 8))) & 511 : 0;   // 0: nothing to hear in it, whatever it says
    levels.push(gain && many ? 2 ** ((gain - 210) / 4) : 0);
    seconds += (first ? 1152 : 576) / rate; frames += 1;
    at += Math.floor(((first ? 144000 : 72000) * speed) / rate) + ((b[at + 2] >> 1) & 1);
  }
  const loud = [...levels].sort((a, c) => a - c)[Math.floor(levels.length * 0.95)];   // one odd bit must not make all the others look silent
  return frames >= 3 ? { type: 'audio/mpeg', ms: Math.round(seconds * 1000), wave: shapeOf(levels.map((x) => Math.min(x, loud))) } : null;
}
