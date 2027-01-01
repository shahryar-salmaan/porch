// All layer geometry is in export pixels. Angles are radians around a layer's centre.
export const WIDTH = 1080, HEIGHT = 1920;
export const centre = { x: WIDTH / 2, y: HEIGHT / 2 };
export const identity = { ...centre, scale: 1, angle: 0 };
export const clamp = (n, min, max) => Math.max(min, Math.min(max, n));

export function stagePoint(rect, x, y) {
  return { x: (x - rect.left) * WIDTH / rect.width, y: (y - rect.top) * HEIGHT / rect.height };
}

export function photoSize(width, height, fill = false) {
  const ratio = (fill ? Math.max : Math.min)(WIDTH / width, HEIGHT / height);
  return { width: width * ratio, height: height * ratio };
}

export function rotate({ x, y }, angle) {
  const c = Math.cos(angle), s = Math.sin(angle);
  return { x: x * c - y * s, y: x * s + y * c };
}

export function localPoint(layer, p) {
  const { x, y } = rotate({ x: p.x - layer.x, y: p.y - layer.y }, -layer.angle);
  return { x: x / layer.scale + layer.width / 2, y: y / layer.scale + layer.height / 2 };
}

export function snapped(point, margin = 14) {
  const x = Math.abs(point.x - centre.x) <= margin ? centre.x : point.x;
  const y = Math.abs(point.y - centre.y) <= margin ? centre.y : point.y;
  return { x: clamp(x, 0, WIDTH), y: clamp(y, 0, HEIGHT) };
}

// Keep the point between the fingers pinned to the same part of the picture.
export function transform(layer, anchor, target, zoom = 1, turn = 0) {
  const scale = clamp(layer.scale * zoom, .3, 5);
  const delta = rotate({ x: layer.x - anchor.x, y: layer.y - anchor.y }, turn);
  return { ...layer, scale, angle: layer.angle + turn,
    x: target.x + delta.x * scale / layer.scale, y: target.y + delta.y * scale / layer.scale };
}

export function fingers([a, b = a]) {
  return { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2,
    distance: Math.hypot(b.x - a.x, b.y - a.y), angle: Math.atan2(b.y - a.y, b.x - a.x) };
}

export function gesture(layer, start, current) {
  const zoom = start.distance ? current.distance / start.distance : 1;
  const next = transform(layer, start, current, zoom, current.angle - start.angle);
  return { ...next, ...snapped(next) };
}

// Blend a small, alpha-weighted sample towards warm white.
export function softColour(pixels) {
  const totals = [0, 0, 0];
  let weight = 0;
  for (let i = 0; i < pixels.length; i += 4) {
    const alpha = pixels[i + 3];
    weight += alpha;
    for (let j = 0; j < 3; j++) totals[j] += pixels[i + j] * alpha;
  }
  if (!weight) return '#e5ddd7';
  return '#' + totals.map((sum, i) => Math.round(sum / weight * .62 + [255, 249, 244][i] * .38)
    .toString(16).padStart(2, '0')).join('');
}

export function storyCaption(caption, mentions) {
  let text = caption.trim();
  const used = new Set((text.match(/@[a-z0-9](?:[a-z0-9._-]*[a-z0-9])?/gi) || []).map(s => s.toLowerCase()));
  for (const tag of mentions) {
    if (used.has(tag.toLowerCase())) continue;
    const next = text ? text + ' ' + tag : tag;
    if (next.length <= 200) { text = next; used.add(tag.toLowerCase()); }
  }
  return text;
}

export function originalGif(photo, layers, background) {
  return photo?.file.type === 'image/gif' && !layers.length && !photo.fill && background === photo.tint &&
    Object.keys(identity).every(key => photo[key] === identity[key]);
}

export function surface(width = WIDTH, height = HEIGHT) {
  const canvas = document.createElement('canvas');
  canvas.width = Math.ceil(width);
  canvas.height = Math.ceil(height);
  return canvas;
}

export async function picture(src) {
  const img = new Image();
  img.crossOrigin = 'anonymous';
  img.src = src;
  await img.decode();
  return img;
}

export async function readPhoto(file) {
  const url = URL.createObjectURL(file);
  try {
    const image = await picture(url);
    const sample = surface(24, 24).getContext('2d');
    sample.drawImage(image, 0, 0, 24, 24);
    const tint = softColour(sample.getImageData(0, 0, 24, 24).data);
    return { ...identity, ...photoSize(image.width, image.height), image, tint, file, kind: 'photo', id: 0 };
  } finally { URL.revokeObjectURL(url); }
}

export function paintLayer(ctx, layer) {
  const { x, y, scale, angle, image, width, height } = layer;
  ctx.save();
  ctx.translate(x, y);
  ctx.rotate(angle);
  ctx.scale(scale, scale);
  ctx.drawImage(image, -width/2, -height/2, width, height);
  ctx.restore();
}

export function paint(canvas, bg, layers) {
  const ctx = canvas.getContext('2d');
  const [top, bottom] = bg.split(' ');
  if (bottom) {
    const gradient = ctx.createLinearGradient(0, 0, WIDTH, HEIGHT);
    gradient.addColorStop(0, top);
    gradient.addColorStop(1, bottom);
    ctx.fillStyle = gradient;
  } else ctx.fillStyle = top;
  ctx.fillRect(0, 0, WIDTH, HEIGHT);
  ctx.imageSmoothingQuality = 'high';
  layers.forEach(layer => paintLayer(ctx, layer));
}

export function jpeg(canvas) {
  return new Promise((resolve, reject) => canvas.toBlob(blob => blob ? resolve(blob) : reject(), 'image/jpeg', .9));
}

export function hit(layer, point) {
  const { x, y } = localPoint(layer, point);
  if (x < 0 || y < 0 || x >= layer.width || y >= layer.height) return false;
  // Let a finger reach the photo through the empty parts of a drawing.
  if (layer.kind !== 'draw') return true;
  const data = layer.image.getContext('2d').getImageData(x-16, y-16, 32, 32).data;
  return data.some((v,i) => i % 4 === 3 && v);
}

export function drawStroke(ctx, { points, brush, colour, thickness }) {
  ctx.save();
  ctx.lineCap = ctx.lineJoin = 'round';
  ctx.lineWidth = thickness;
  ctx.strokeStyle = colour;
  if (brush === 'marker') ctx.globalAlpha = .5;
  if (brush === 'eraser') ctx.globalCompositeOperation = 'destination-out';
  if (brush === 'neon') {
    ctx.shadowBlur = thickness * 1.5;
    ctx.shadowColor = colour;
    ctx.strokeStyle = '#fff';
  }
  ctx.beginPath();
  ctx.moveTo(points[0].x - .01, points[0].y);
  for (const p of points) ctx.lineTo(p.x, p.y);
  ctx.stroke();
  if (brush === 'neon') ctx.stroke();
  ctx.restore();
}

// Give a drawing its own centre and a small bitmap for subsequent moves.
export function trimDrawing(canvas) {
  const ctx = canvas.getContext('2d');
  const pixels = ctx.getImageData(0, 0, WIDTH, HEIGHT).data;
  let left = WIDTH, right = -1, top = HEIGHT, bottom = -1;
  for (let i = 3; i < pixels.length; i += 4) {
    if (!pixels[i]) continue;
    const x = (i >> 2) % WIDTH, y = Math.floor((i >> 2) / WIDTH);
    left = Math.min(left, x);
    right = Math.max(right, x);
    top = Math.min(top, y);
    bottom = Math.max(bottom, y);
  }
  if (right < 0) return null;
  const width = right-left+1, height = bottom-top+1;
  const image = surface(width, height);
  image.getContext('2d').drawImage(canvas, -left, -top);
  return { ...identity, image, width, height, x: left+width/2, y: top+height/2, kind: 'draw' };
}

export const fonts = ['TikTok Sans', 'NF pacifico', 'NF playfair', 'NF caveat', 'NF orbitron', 'NF fredoka'];
export const textStyle = { font: 0, size: 94, colour: '#ffffff', align: 'center', label: 'none', effect: 'shadow' };
export const fontString = (font, size) => (font ? '400 ' : '750 ') + size + 'px "' + fonts[font] + '"';

function wrap(ctx, text, max) {
  const lines = [];
  for (const paragraph of text.split('\n')) {
    let line = '';
    for (const word of paragraph.split(/(\s+)/)) {
      if (ctx.measureText(line + word).width > max && line.trim()) {
        lines.push(line.trimEnd());
        line = '';
      }
      if (ctx.measureText(word).width > max) {
        for (const char of word) {
          if (ctx.measureText(line + char).width > max) { lines.push(line); line = ''; }
          line += char;
        }
      } else if (line || word.trim()) line += word;
    }
    lines.push(line.trimEnd());
  }
  return lines;
}

function pin(ctx, x, y, size) {
  ctx.save();
  ctx.translate(x, y);
  ctx.scale(size/24, size/24);
  ctx.fillStyle = '#de493a';
  ctx.beginPath();
  ctx.moveTo(0, 11);
  ctx.bezierCurveTo(-26, -18, 26, -18, 0, 11);
  ctx.fill();
  ctx.beginPath();
  ctx.arc(0, -3, 3.4, 0, Math.PI*2);
  ctx.fillStyle = '#fff';
  ctx.fill();
  ctx.restore();
}

// Rasterize after the chosen face is ready. Moving a label never reflows it.
export async function lettering(style) {
  const { kind, text, font, align, label, effect, colour } = style;
  const pill = kind !== 'text', place = kind === 'location';
  const ctx = surface(1,1).getContext('2d');
  let size = style.size;
  await document.fonts.load(fontString(font, size));
  ctx.font = fontString(font, size);
  if (pill) size = Math.min(size, size * 860 / Math.max(1, ctx.measureText(text).width));
  let lines;
  do {
    ctx.font = fontString(font, size);
    lines = wrap(ctx, text, 900);
    if (lines.length * size * 1.36 <= 1750 || size <= 12) break;
    size *= .9;
  } while (true);
  const lineHeight = size * 1.36;
  const content = Math.max(...lines.map(line => ctx.measureText(line).width)) + (place ? size*1.14 : 0);
  const pad = pill ? size*.55 : Math.max(40, size*.52);
  const image = surface(content + pad*2, lineHeight*lines.length + pad*2);
  const c = image.getContext('2d');
  c.font = ctx.font;
  c.textBaseline = 'middle';
  c.textAlign = align;
  const x = align === 'center' ? image.width/2 : align === 'left' ? pad : image.width-pad;
  const dark = colour === '#19191e';
  if (label !== 'none' || pill) {
    c.fillStyle = pill || dark ? '#ffffff' : '#19191e';
    c.globalAlpha = label === 'glass' ? .52 : 1;
    c.beginPath();
    const inset = pill ? 0 : pad*.48;
    c.roundRect(inset, pad*.77, image.width-inset*2, image.height-pad*1.54, pill ? image.height/2 : size*.24);
    c.fill();
    c.globalAlpha = 1;
  }
  if (place) pin(c, pad+size*.48, image.height/2, size);
  if (effect === 'shadow' || effect === 'neon') {
    c.shadowBlur = size * (effect === 'neon' ? .32 : .13);
    c.shadowOffsetY = effect === 'shadow' ? size*.06 : 0;
    c.shadowColor = effect === 'neon' ? colour : '#000b';
  }
  c.fillStyle = effect === 'neon' ? '#ffffff' : colour;
  lines.forEach((line, i) => {
    const y = pad + (i+.5)*lineHeight;
    if (effect === 'outline') {
      c.strokeStyle = dark ? '#fff' : '#19191e';
      c.lineJoin = 'round';
      c.lineWidth = size*.12;
      c.strokeText(line, x, y);
    }
    c.fillText(line, x+(place ? size*.57 : 0), y);
    if (effect === 'neon') c.fillText(line, x, y);
  });
  return { ...style, image, width: image.width, height: image.height };
}
