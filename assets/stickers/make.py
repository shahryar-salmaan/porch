"""Draws Porch's own sticker packs (original characters) as SVG.
Run: python3 assets/stickers/make.py  (then render.mjs turns them into 512x512 WebP)."""
import os, math
OUT = os.path.join(os.path.dirname(__file__), 'svg'); os.makedirs(OUT, exist_ok=True)
INK = '#3B2416'

def eyes(kind, y=215, dx=58, cx=256, light=False):
    L, R = cx - dx, cx + dx
    g = ''
    if kind == 'dot':
        for x in (L, R):
            g += f'<ellipse cx="{x}" cy="{y}" rx="17" ry="22" fill="#1d1d1d"/><circle cx="{x+6}" cy="{y-8}" r="6" fill="#fff"/>'
    elif kind == 'happy':
        for x in (L, R):
            g += f'<path d="M{x-20},{y+6} Q{x},{y-22} {x+20},{y+6}" fill="none" stroke="#1d1d1d" stroke-width="9" stroke-linecap="round"/>'
    elif kind == 'closed':
        for x in (L, R):
            g += f'<path d="M{x-20},{y} Q{x},{y+16} {x+20},{y}" fill="none" stroke="#1d1d1d" stroke-width="9" stroke-linecap="round"/>'
    elif kind == 'heart':
        for x in (L, R):
            g += f'<path transform="translate({x},{y}) scale(1.5)" d="M0,12 C-22,-4 -14,-22 0,-10 C14,-22 22,-4 0,12 Z" fill="#E8364F"/>'
    elif kind == 'wide':
        for x in (L, R):
            g += f'<circle cx="{x}" cy="{y}" r="27" fill="#fff" stroke="#1d1d1d" stroke-width="6"/><circle cx="{x}" cy="{y+3}" r="13" fill="#1d1d1d"/><circle cx="{x+5}" cy="{y-3}" r="4" fill="#fff"/>'
    elif kind == 'angry':
        for x, s in ((L, 1), (R, -1)):
            g += f'<ellipse cx="{x}" cy="{y+6}" rx="15" ry="17" fill="#1d1d1d"/>'
            g += f'<path d="M{x-26*s},{y-28} L{x+22*s},{y-12}" stroke="#1d1d1d" stroke-width="9" stroke-linecap="round"/>'
    elif kind == 'cry':
        for x in (L, R):
            g += f'<path d="M{x-20},{y+4} Q{x},{y-14} {x+20},{y+4}" fill="none" stroke="#1d1d1d" stroke-width="9" stroke-linecap="round"/>'
            g += f'<path d="M{x-6},{y+12} q-10,40 -4,80 q14,6 22,0 q2,-40 -6,-80 Z" fill="#6EC6FF" opacity=".9"/>'
    elif kind == 'laugh':
        for x, s in ((L, 1), (R, -1)):
            g += f'<path d="M{x-18*s},{y-14} L{x+16*s},{y} L{x-18*s},{y+14}" fill="none" stroke="#1d1d1d" stroke-width="9" stroke-linecap="round" stroke-linejoin="round"/>'
            g += f'<path d="M{x+(-34 if s==1 else 34)},{y+10} q{-14*s},18 {-8*s},34 q{12*s},4 {16*s},-6 Z" fill="#6EC6FF"/>'
    elif kind == 'star':
        for x in (L, R):
            pts = ' '.join(f'{x+math.cos(a)*r:.1f},{y+math.sin(a)*r:.1f}' for i in range(10) for a, r in [(-math.pi/2 + i*math.pi/5, 24 if i % 2 == 0 else 10)])
            g += f'<polygon points="{pts}" fill="#FFD43B" stroke="#1d1d1d" stroke-width="4" stroke-linejoin="round"/>'
    elif kind == 'wink':
        g += f'<ellipse cx="{L}" cy="{y}" rx="17" ry="22" fill="#1d1d1d"/><circle cx="{L+6}" cy="{y-8}" r="6" fill="#fff"/>'
        g += f'<path d="M{R-20},{y+6} Q{R},{y-18} {R+20},{y+6}" fill="none" stroke="#1d1d1d" stroke-width="9" stroke-linecap="round"/>'
    if light:  # on a dark face: line eyes turn white, dot eyes get a white eye around them
        g = g.replace('stroke="#1d1d1d"', 'stroke="#fff"')
        if kind in ('dot', 'wink'):
            xs = (L, R) if kind == 'dot' else (L,)
            g = ''.join(f'<circle cx="{x}" cy="{y}" r="30" fill="#fff"/>' for x in xs) + g
    return g

def cat_mouth(kind, y=262):
    if kind == 'w':
        return f'<path d="M226,{y} q15,18 30,0 q15,18 30,0" fill="none" stroke="{INK}" stroke-width="8" stroke-linecap="round" stroke-linejoin="round"/>'
    if kind == 'open':
        return f'<path d="M218,{y-4} q38,6 76,0 q-6,52 -38,52 q-32,0 -38,-52 Z" fill="#8C2A2A" stroke="{INK}" stroke-width="7" stroke-linejoin="round"/><path d="M236,{y+34} q20,-14 40,0 q-8,12 -20,12 q-12,0 -20,-12 Z" fill="#F28C9A"/>'
    if kind == 'o':
        return f'<ellipse cx="256" cy="{y+14}" rx="18" ry="22" fill="#8C2A2A" stroke="{INK}" stroke-width="7"/>'
    if kind == 'frown':
        return f'<path d="M228,{y+20} q28,-26 56,0" fill="none" stroke="{INK}" stroke-width="8" stroke-linecap="round"/>'
    if kind == 'small':
        return f'<path d="M244,{y+4} q12,10 24,0" fill="none" stroke="{INK}" stroke-width="8" stroke-linecap="round"/>'
    return ''

def cat(e, m, extra_back='', extra_front='', blush=True):
    body = f'''
  {extra_back}
  <ellipse cx="256" cy="380" rx="130" ry="96" fill="#F59E42" stroke="{INK}" stroke-width="8"/>
  <ellipse cx="256" cy="400" rx="78" ry="62" fill="#FFE3C2"/>
  <path d="M150,148 L128,46 L222,112 Z" fill="#F59E42" stroke="{INK}" stroke-width="8" stroke-linejoin="round"/>
  <path d="M362,148 L384,46 L290,112 Z" fill="#F59E42" stroke="{INK}" stroke-width="8" stroke-linejoin="round"/>
  <path d="M154,128 L142,74 L196,112 Z" fill="#F7A6B4"/><path d="M358,128 L370,74 L316,112 Z" fill="#F7A6B4"/>
  <ellipse cx="256" cy="228" rx="152" ry="124" fill="#F59E42" stroke="{INK}" stroke-width="8"/>
  <path d="M236,112 q20,26 40,0" fill="none" stroke="#D9772A" stroke-width="9" stroke-linecap="round"/>
  <path d="M212,118 q-4,24 6,40" fill="none" stroke="#D9772A" stroke-width="9" stroke-linecap="round"/>
  <path d="M300,118 q4,24 -6,40" fill="none" stroke="#D9772A" stroke-width="9" stroke-linecap="round"/>
  {'<ellipse cx="170" cy="262" rx="28" ry="17" fill="#F7A6B4" opacity=".8"/><ellipse cx="342" cy="262" rx="28" ry="17" fill="#F7A6B4" opacity=".8"/>' if blush else ''}
  <path d="M246,244 h20 l-10,12 Z" fill="#E35D6A" stroke="{INK}" stroke-width="4" stroke-linejoin="round"/>
  {eyes(e)}
  {cat_mouth(m)}
  <path d="M104,240 l-56,-10 M104,258 l-58,8 M408,240 l56,-10 M408,258 l58,8" stroke="{INK}" stroke-width="6" stroke-linecap="round"/>
  {extra_front}'''
    return body

PAW = lambda x, y, r=0: f'<g transform="translate({x},{y}) rotate({r})"><ellipse cx="0" cy="0" rx="34" ry="30" fill="#F59E42" stroke="{INK}" stroke-width="8"/><path d="M-12,-28 v14 M12,-28 v14" stroke="{INK}" stroke-width="5" stroke-linecap="round"/></g>'
HEART = lambda x, y, s=1, c='#E8364F': f'<path transform="translate({x},{y}) scale({s})" d="M0,30 C-55,-10 -35,-55 0,-25 C35,-55 55,-10 0,30 Z" fill="{c}" stroke="{INK}" stroke-width="{6/s:.1f}" stroke-linejoin="round"/>'
SPARK = lambda x, y, s=1, c='#FFD43B': f'<path transform="translate({x},{y}) scale({s})" d="M0,-24 Q4,-4 24,0 Q4,4 0,24 Q-4,4 -24,0 Q-4,-4 0,-24 Z" fill="{c}" stroke="{INK}" stroke-width="{4/s:.1f}"/>'

def caption(text, color='#E8642C', y=440):
    w = max(150, 24 * len(text) + 64)
    return (f'<g><rect x="{256-w/2}" y="{y}" width="{w}" height="64" rx="32" fill="{color}" stroke="{INK}" stroke-width="7"/>'
            f'<text x="256" y="{y+44}" text-anchor="middle" font-family="DejaVu Sans, Liberation Sans, sans-serif" font-weight="bold" font-size="34" fill="#fff">{text}</text></g>')

CAT = {
    'hi':      cat('happy', 'open', extra_front=PAW(410, 300, -20) + '<path d="M450,240 q16,-10 26,4 M458,212 q22,-10 34,8" fill="none" stroke="'+INK+'" stroke-width="7" stroke-linecap="round"/>'),
    'love':    cat('heart', 'w', extra_front=HEART(410, 90, 1.1) + HEART(100, 120, .7, '#FF8FA3')),
    'laugh':   cat('laugh', 'open'),
    'cry':     cat('cry', 'frown', blush=False),
    'angry':   cat('angry', 'frown', blush=False, extra_front='<path d="M400,80 l20,20 m0,-20 l-20,20 M430,70 l20,20 m0,-20 l-20,20" stroke="#E8364F" stroke-width="10" stroke-linecap="round"/><path d="M200,330 l-30,-10" stroke="none"/>'),
    'sleepy':  cat('closed', 'small', extra_front='<text x="380" y="110" font-family="DejaVu Sans, sans-serif" font-weight="800" font-size="56" fill="#6C8CFF" stroke="'+INK+'" stroke-width="3">z</text><text x="420" y="70" font-family="DejaVu Sans, sans-serif" font-weight="800" font-size="40" fill="#6C8CFF" stroke="'+INK+'" stroke-width="3">z</text><text x="450" y="40" font-family="DejaVu Sans, sans-serif" font-weight="800" font-size="28" fill="#6C8CFF" stroke="'+INK+'" stroke-width="2">z</text>'),
    'tea':     cat('happy', 'w', extra_front='<g transform="translate(256,410)"><path d="M-70,-40 h140 v50 q0,46 -70,46 q-70,0 -70,-46 Z" fill="#fff" stroke="'+INK+'" stroke-width="8" stroke-linejoin="round"/><path d="M70,-24 q40,0 34,30 q-6,24 -38,20" fill="none" stroke="'+INK+'" stroke-width="8"/><ellipse cx="0" cy="-40" rx="70" ry="12" fill="#B5652A" stroke="'+INK+'" stroke-width="6"/><path d="M-30,-70 q-12,-20 0,-40 M0,-74 q-12,-20 0,-40 M30,-70 q-12,-20 0,-40" fill="none" stroke="#bbb" stroke-width="6" stroke-linecap="round"/></g>' + PAW(170, 410) + PAW(342, 410)),
    'ok':      cat('wink', 'w', extra_front='<g transform="translate(400,330)"><rect x="-34" y="-20" width="68" height="70" rx="26" fill="#F59E42" stroke="'+INK+'" stroke-width="8"/><rect x="-14" y="-78" width="30" height="70" rx="15" fill="#F59E42" stroke="'+INK+'" stroke-width="8"/></g>' + SPARK(450, 210, .8)),
    'wow':     cat('wide', 'o', blush=False, extra_front=SPARK(90, 110) + SPARK(430, 120, .8) + SPARK(440, 330, .6)),
    'party':   cat('star', 'open', extra_back='', extra_front='<path d="M200,120 L256,-6 L312,120 Z" fill="#8B5CF6" stroke="'+INK+'" stroke-width="8" stroke-linejoin="round" transform="rotate(12 256 60)"/><circle cx="272" cy="0" r="16" fill="#FFD43B" stroke="'+INK+'" stroke-width="6"/>' + ''.join(f'<rect x="{x}" y="{y}" width="16" height="28" rx="6" fill="{c}" transform="rotate({r} {x} {y})"/>' for x, y, c, r in [(70,80,'#22C55E',20),(430,60,'#3B82F6',-25),(60,300,'#F43F5E',40),(450,280,'#FFD43B',-10),(110,40,'#F59E0B',60),(400,180,'#EC4899',30)])),
    'shy':     cat('closed', 'small', extra_front='<ellipse cx="170" cy="262" rx="40" ry="22" fill="#FF6F91" opacity=".75"/><ellipse cx="342" cy="262" rx="40" ry="22" fill="#FF6F91" opacity=".75"/><path d="M150,250 l14,-16 m10,16 l14,-16 m130,16 l14,-16 m10,16 l14,-16" stroke="#C2185B" stroke-width="5" stroke-linecap="round"/>' + PAW(210, 300) + PAW(302, 300)),
    'hug':     cat('happy', 'w', extra_front=HEART(256, 390, 1.6) + PAW(186, 386, 30) + PAW(326, 386, -30)),
}

def bird(e, beak='closed', wings='down', extra_front='', label=None, lc='#E8642C'):
    belly = '#FFFFFF'; dark = '#343A55'
    w = {
        'down': f'<path d="M140,300 q-40,60 10,110 q40,-20 40,-80 Z" fill="{dark}" stroke="{INK}" stroke-width="8" stroke-linejoin="round"/><path d="M372,300 q40,60 -10,110 q-40,-20 -40,-80 Z" fill="{dark}" stroke="{INK}" stroke-width="8" stroke-linejoin="round"/><path d="M150,340 q10,20 26,30 M362,340 q-10,20 -26,30" stroke="#fff" stroke-width="8" stroke-linecap="round"/>',
        'up':   f'<path d="M140,290 q-90,-30 -80,-110 q60,10 110,70 Z" fill="{dark}" stroke="{INK}" stroke-width="8" stroke-linejoin="round"/><path d="M372,290 q90,-30 80,-110 q-60,10 -110,70 Z" fill="{dark}" stroke="{INK}" stroke-width="8" stroke-linejoin="round"/><path d="M90,210 q30,20 50,50 M422,210 q-30,20 -50,50" stroke="#fff" stroke-width="8" stroke-linecap="round"/>',
    }[wings]
    b = {
        'closed': f'<path d="M232,258 L280,258 L256,290 Z" fill="#FFA62B" stroke="{INK}" stroke-width="6" stroke-linejoin="round"/>',
        'open':   f'<path d="M230,252 L282,252 L256,274 Z" fill="#FFA62B" stroke="{INK}" stroke-width="6" stroke-linejoin="round"/><path d="M234,282 L278,282 L256,306 Z" fill="#FFA62B" stroke="{INK}" stroke-width="6" stroke-linejoin="round"/><path d="M236,274 h40 v8 h-40 Z" fill="#8C2A2A"/>',
    }[beak]
    s = f'''
  <path d="M372,340 q90,-10 120,-110 q-46,8 -66,40 q-8,-36 -40,-48 q14,70 -30,104 Z" fill="{dark}" stroke="{INK}" stroke-width="8" stroke-linejoin="round"/>
  <path d="M220,430 v36 m-14,0 h28 M292,430 v36 m-14,0 h28" stroke="#FFA62B" stroke-width="9" stroke-linecap="round"/>
  <ellipse cx="256" cy="270" rx="150" ry="166" fill="{dark}" stroke="{INK}" stroke-width="8"/>
  <ellipse cx="256" cy="340" rx="104" ry="96" fill="{belly}"/>
  {w}
  <ellipse cx="180" cy="262" rx="22" ry="12" fill="#FF8FA3" opacity=".85"/><ellipse cx="332" cy="262" rx="22" ry="12" fill="#FF8FA3" opacity=".85"/>
  {eyes(e, y=212, dx=56, light=True)}
  {b}
  {extra_front}'''
    if label:
        s += caption(label, lc, y=438)
    return s

BIRD = {
    'hi':         bird('happy', 'open', 'up', label='Hi!', lc='#3B82F6'),
    'thanks':     bird('happy', 'closed', 'down', HEART(400, 120, .8), label='Thank you', lc='#E8642C'),
    'sorry':      bird('cry', 'closed', 'down', label='Sorry', lc='#8B5CF6'),
    'goodnight':  bird('closed', 'closed', 'down', '<path d="M390,70 a50,50 0 1,0 50,70 a40,40 0 1,1 -50,-70 Z" fill="#FFD43B" stroke="'+INK+'" stroke-width="6"/>' + SPARK(110, 90, .7), label='Good night', lc='#4C5BD4'),
    'eid':        bird('happy', 'open', 'up', '<path d="M100,60 a46,46 0 1,0 36,80 a36,36 0 1,1 -36,-80 Z" fill="#FFD43B" stroke="'+INK+'" stroke-width="6"/>' + SPARK(420, 70, .8) + SPARK(70, 200, .5), label='Eid Mubarak', lc='#16A34A'),
    'loveyou':    bird('heart', 'closed', 'down', HEART(256, 120, .0001) + HEART(420, 110, 1) + HEART(96, 140, .6, '#FF8FA3'), label='Love you', lc='#E8364F'),
    'lol':        bird('laugh', 'open', 'up', label='LOL', lc='#F59E0B'),
    'ok':         bird('wink', 'closed', 'down', '<g transform="translate(410,330)"><circle r="40" fill="#22C55E" stroke="'+INK+'" stroke-width="6"/><path d="M-18,0 l12,14 l24,-28" fill="none" stroke="#fff" stroke-width="10" stroke-linecap="round" stroke-linejoin="round"/></g>', label='OK!', lc='#22C55E'),
    'missyou':    bird('cry', 'closed', 'down', HEART(410, 110, .8, '#B9C3D6'), label='Miss you', lc='#64748B'),
    'congrats':   bird('star', 'open', 'up', ''.join(f'<rect x="{x}" y="{y}" width="16" height="28" rx="6" fill="{c}" transform="rotate({r} {x} {y})"/>' for x, y, c, r in [(70,80,'#22C55E',20),(430,60,'#3B82F6',-25),(60,300,'#F43F5E',40),(450,280,'#FFD43B',-10),(130,40,'#F59E0B',60),(380,30,'#EC4899',30)]), label='Congrats!', lc='#EC4899'),
    'getwell':    bird('dot', 'closed', 'down', '<g transform="translate(410,120)"><rect x="-44" y="-16" width="88" height="32" rx="16" fill="#fff" stroke="'+INK+'" stroke-width="6"/><rect x="-16" y="-44" width="32" height="88" rx="16" fill="#E8364F" stroke="'+INK+'" stroke-width="6"/></g>', label='Get well soon', lc='#0EA5E9'),
    'yay':        bird('happy', 'open', 'up', SPARK(90, 100) + SPARK(430, 120, .8) + SPARK(440, 300, .6), label='Yay!', lc='#F97316'),
}

def svg(inner):
    # a thick white sticker border around everything, then the drawing
    return f'''<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="-16 -16 544 544" width="512" height="512">
<defs><g id="art">{inner}</g>
<filter id="edge" x="-10%" y="-10%" width="120%" height="120%"><feMorphology in="SourceAlpha" operator="dilate" radius="10" result="d"/><feFlood flood-color="#fff"/><feComposite in2="d" operator="in" result="w"/>
<feMorphology in="SourceAlpha" operator="dilate" radius="12" result="d2"/><feGaussianBlur in="d2" stdDeviation="4" result="b"/><feFlood flood-color="#000" flood-opacity=".18"/><feComposite in2="b" operator="in" result="s"/>
<feMerge><feMergeNode in="s"/><feMergeNode in="w"/></feMerge></filter></defs>
<use href="#art" filter="url(#edge)"/><use href="#art"/></svg>'''

for pack, items in (('mishti', CAT), ('doel', BIRD)):
    for name, inner in items.items():
        open(os.path.join(OUT, f'{pack}-{name}.svg'), 'w').write(svg(inner))
print(len(CAT) + len(BIRD), 'stickers')
