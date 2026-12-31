// A profile's QR card: the picture people share or save. Drawn the same way in the Android app (QrCard.kt).
export const CARD_COLORS = [['#ffb347', '#e0533d'], ['#f857a6', '#7b4dff'], ['#36d1dc', '#3a66db'], ['#1fa35b', '#0e7063'], ['#654ea3', '#1a1440'], ['#3a3a3c', '#0b0b0c']];
export const CARD_W = 1080, CARD_H = 1500;

/** What the code says: the address any phone's camera can open. */
export const profileLink = (username) => `https://porch.bd/@${username}`;

/** The three big corner squares are drawn by themselves; the middle stays free for the logo. */
export function isDot(n, r, c) {
  const corner = (r < 8 && c < 8) || (r < 8 && c >= n - 8) || (r >= n - 8 && c < 8);
  const half = Math.ceil(n * 0.115), mid = (n - 1) / 2;
  return !corner && !(Math.abs(r - mid) <= half && Math.abs(c - mid) <= half);
}

/** The middle of the three corners: the card's colour, dark enough for every scanner. */
export const eyeColor = (hex) => `#${[1, 3, 5].map((i) => Math.floor(parseInt(hex.slice(i, i + 2), 16) * 0.5).toString(16).padStart(2, '0')).join('')}`;

const picture = (src) => new Promise((done) => {
  if (!src) { done(null); return; }
  const i = new Image(); i.crossOrigin = 'anonymous'; i.onload = () => done(i); i.onerror = () => done(null); i.src = src;
});

const firstPicture = async (all) => { for (const src of all) { const p = await picture(src); if (p) return p; } return null; };

/** [avatar]: where their picture may be, the first that opens is used; none: their first letter. */
export async function drawCard(canvas, { name, username, avatar, colors }) {
  const [{ default: QR }, face, logo] = await Promise.all([import('qrcode'), firstPicture(avatar), picture('/icon-512.png'), document.fonts?.ready]);
  const code = QR.create(profileLink(username), { errorCorrectionLevel: 'H' }).modules, n = code.size;
  canvas.width = CARD_W; canvas.height = CARD_H;
  const g = canvas.getContext('2d'), font = getComputedStyle(document.body).fontFamily;
  const round = (x, y, w, h, r) => { g.beginPath(); g.roundRect(x, y, w, h, r); };
  const back = g.createLinearGradient(0, 0, CARD_W, CARD_H); back.addColorStop(0, colors[0]); back.addColorStop(1, colors[1]);
  g.fillStyle = back; g.fillRect(0, 0, CARD_W, CARD_H);
  g.fillStyle = 'rgba(255,255,255,.10)'; for (const [x, y, r] of [[60, 180, 260], [1040, 1330, 340]]) { g.beginPath(); g.arc(x, y, r, 0, 7); g.fill(); }
  g.shadowColor = 'rgba(0,0,0,.22)'; g.shadowBlur = 60; g.shadowOffsetY = 20; g.fillStyle = '#fff'; round(120, 230, 840, 1040, 72); g.fill(); g.shadowColor = 'transparent';
  // the face, over the card's upper edge
  g.beginPath(); g.arc(540, 230, 122, 0, 7); g.fill();
  g.save(); g.beginPath(); g.arc(540, 230, 110, 0, 7); g.clip();
  if (face) { const s = Math.max(220 / face.width, 220 / face.height); g.drawImage(face, 540 - (face.width * s) / 2, 230 - (face.height * s) / 2, face.width * s, face.height * s); }
  else { g.fillStyle = back; g.fillRect(430, 120, 220, 220); g.fillStyle = '#fff'; g.font = `700 100px ${font}`; g.textAlign = 'center'; g.fillText([...(name || username)][0].toUpperCase(), 540, 266); }
  g.restore();
  g.textAlign = 'center';
  const fit = (text, size, weight, most) => { let s = size; do { g.font = `${weight} ${s}px ${font}`; s -= 2; } while (s > 26 && g.measureText(text).width > most); };
  g.fillStyle = '#141414'; fit(name, 58, 700, 740); g.fillText(name, 540, 430, 760);
  g.fillStyle = '#6b6b6b'; fit(`@${username}`, 38, 500, 740); g.fillText(`@${username}`, 540, 486, 760);
  // the code
  const size = 640, x0 = 220, y0 = 550, m = size / n, ink = '#141414';
  g.fillStyle = ink;
  for (let r = 0; r < n; r++) for (let c = 0; c < n; c++) if (code.get(r, c) && isDot(n, r, c)) { g.beginPath(); g.arc(x0 + (c + 0.5) * m, y0 + (r + 0.5) * m, m * 0.46, 0, 7); g.fill(); }
  for (const [c, r] of [[0, 0], [n - 7, 0], [0, n - 7]]) {
    const x = x0 + c * m, y = y0 + r * m;
    g.fillStyle = ink; round(x, y, 7 * m, 7 * m, 2.1 * m); g.fill(); g.fillStyle = '#fff'; round(x + m, y + m, 5 * m, 5 * m, 1.4 * m); g.fill(); g.fillStyle = eyeColor(colors[1]); round(x + 2 * m, y + 2 * m, 3 * m, 3 * m, 0.9 * m); g.fill();
  }
  if (logo) { const s = size * 0.19; g.save(); round(540 - s / 2, y0 + size / 2 - s / 2, s, s, s * 0.26); g.clip(); g.drawImage(logo, 540 - s / 2, y0 + size / 2 - s / 2, s, s); g.restore(); }
  g.fillStyle = '#6b6b6b'; g.font = `500 32px ${font}`; g.fillText('Scan to find me on Porch', 540, 1242);
  g.fillStyle = '#fff'; fit(`porch.bd/@${username}`, 44, 700, 900); g.fillText(`porch.bd/@${username}`, 540, 1378, 940);
}
