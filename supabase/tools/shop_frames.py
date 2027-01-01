#!/usr/bin/env python3
"""Draws the shop's picture frames as data the apps can show (shop_items.art, update 111).

A frame is a list of layers on a 100 x 100 square; the picture is a circle in the middle with radius 40.
  d  an SVG path          f  fill colour, or a list for a diagonal gradient
  s  line colour(s)       w  line width        o  opacity
  c  0: line ends cut straight
  m  how it moves: spin, back (the other way), twinkle, glow, sway (rocks around q), bob (up and down),
     throb (beats like a heart around q), shake (a short angry shake around q); older apps keep those two still
  p  0..1: where in the movement it starts         q  [x, y]: the point a swaying part hangs from or stands on
The picture leaves 10 all around, most of it in the corners. A drawing may stick out of the square by about 6.
Run it to print the SQL for a migration, or with --svg FOLDER to write pictures to look at.
"""
import json, math, re, sys

TAU = 2 * math.pi
n = lambda v: f'{v:.1f}'.rstrip('0').rstrip('.').replace('-0', '0') if abs(v) < 0.05 else f'{v:.1f}'.rstrip('0').rstrip('.')
def pt(deg, r, c=(50, 50)):
    a = math.radians(deg - 90)          # 0 is the top, going clockwise
    return c[0] + math.cos(a) * r, c[1] + math.sin(a) * r
P = lambda xy: f'{n(xy[0])} {n(xy[1])}'

def circle(c, r): return f'M{n(c[0]-r)} {n(c[1])}a{n(r)} {n(r)} 0 1 0 {n(2*r)} 0a{n(r)} {n(r)} 0 1 0 {n(-2*r)} 0z'
def ring(r): return circle((50, 50), r)
def arc(a, b, r): return f'M{P(pt(a, r))}A{n(r)} {n(r)} 0 {int(b - a > 180)} 1 {P(pt(b, r))}'
def poly(points): return 'M' + 'L'.join(P(p) for p in points) + 'z'
def leaf(base, deg, length, width):
    """A pointed leaf that starts at base and grows towards deg."""
    tip = pt(deg, length, base); mid = pt(deg, length * .45, base)
    return f'M{P(base)}Q{P(pt(deg + 90, width, mid))} {P(tip)}Q{P(pt(deg - 90, width, mid))} {P(base)}z'
def flower(c, r, petals=5, turn=0, slim=.62):
    """Round petals with a small notch between them."""
    out = ''
    for i in range(petals):
        a = turn + i * 360 / petals; half = 180 / petals * 1.02
        out += f'M{P(c)}C{P(pt(a - half * 1.25, r * slim, c))} {P(pt(a - half * .9, r * 1.12, c))} {P(pt(a, r * .94, c))}C{P(pt(a + half * .9, r * 1.12, c))} {P(pt(a + half * 1.25, r * slim, c))} {P(c)}z'
    return out
def star(c, r):
    x, y = c
    return f'M{n(x)} {n(y-r)}Q{P(c)} {n(x+r)} {n(y)}Q{P(c)} {n(x)} {n(y+r)}Q{P(c)} {n(x-r)} {n(y)}Q{P(c)} {n(x)} {n(y-r)}z'
def wave(r, amp, waves, phase, steps=120):
    return poly([pt(i * 360 / steps, r + amp * math.sin(i * TAU * waves / steps + phase)) for i in range(steps)])

def blossoms(spots, petal, petal2, heart, leaves, vein=None, petals=5):
    """Clusters of flowers with leaves tucked behind. spots: (angle, distance, size)."""
    out = []
    green, dark = '', ''
    for a, r, s in spots:
        if s < 5: continue
        for side in (-1, 1):
            green += leaf(pt(a + side * s * .5, r), a + side * 100, s * 1.75, s * .52)
            dark += leaf(pt(a + side * s * .4, r + .5), a + side * 62, s * 1.25, s * .42)
    out += [dict(d=green, f=leaves[0]), dict(d=dark, f=leaves[1])]
    for i, (a, r, s) in enumerate(spots):
        c = pt(a, r)
        out.append(dict(d=flower(c, s, petals, i * 31), f=petal))
        out.append(dict(d=flower(c, s * .62, petals, i * 31), f=petal2, o=.75))
        out.append(dict(d=circle(c, s * .2), f=heart))
    return out

def comet(a, length, r, w, color, steps=16):
    seg = length / steps
    return [dict(d=arc(a + i * seg, a + (i + 1) * seg + .25, r), s=color, c=0, w=round(w * (.35 + .65 * (i + 1) / steps), 2), o=round(((i + 1) / steps) ** 1.7, 2)) for i in range(steps)]
def move(layers, how, phase=None):
    return [{**l, 'm': how, **({'p': phase} if phase is not None else {})} for l in layers]

def sunrise():
    gold, rose = '#FFC15A', '#FF5E7E'
    long = ''.join(f'M{P(pt(a, 44.8))}L{P(pt(a, 49.6 - abs(a) / 40))}' for a in range(-90, 91, 12))
    short = ''.join(f'M{P(pt(a, 44.8))}L{P(pt(a, 46.8 - abs(a) / 90))}' for a in range(-84, 85, 12))
    return [dict(d=ring(42.6), s=[gold, rose], w=2.2), dict(d=long, s=gold, w=1.3, m='glow'), dict(d=short, s=rose, w=1.1)]

def river():
    return [dict(d=ring(42), s='#BFF3FF', w=.8, o=.8)] + [
        dict(d=wave(45, 2.6, 9, k * TAU / 3), s=c, w=1.5, o=o) for k, (c, o) in enumerate([('#2F6FED', 1), ('#1FC8DB', .95), ('#8FE9FF', .8)])]

def leaf_frame():
    out, light, deep = [], '', ''
    for side in (-1, 1):
        for i in range(10):
            a = 180 - side * (12 + i * 15.5); size = 13 - i * .55
            light += leaf(pt(a, 43.2), a + side * -52, size * .82, size * .3)          # outside
            deep += leaf(pt(a + side * -4, 43.2), a + side * -118, size * .74, size * .28)   # over the edge of the picture
    stem = arc(24, 168, 43.2) + arc(192, 336, 43.2)
    return [dict(d=deep, f='#2E9E5B'), dict(d=light, f=['#A8E063', '#4DBB6A']), dict(d=stem, s='#1F7F46', w=1.1),
            dict(d=circle(pt(180, 43.4), 2.1), f='#FFD25E'), dict(d=circle(pt(174, 44.6), 1.3) + circle(pt(186, 44.6), 1.3), f='#FFE9A8')]

def shiuli():
    return [dict(d=ring(42.4), s=['#FFE3C2', '#FF9A4D'], w=1.7)] + blossoms(
        [(236, 43, 6.4), (207, 43.5, 8.6), (182, 44.5, 5.6), (30, 43.5, 7.4), (53, 44.5, 5.2)], '#FFDDBB', '#FFFFFF', '#FF7A1F', ('#4FA36B', '#2F7F50'), petals=6) + \
        [dict(d=flower(pt(a, 46), s, 6, a), f='#FFDDBB') for a, s in ((74, 2.6), (160, 2.7), (262, 2.8), (8, 2.6))]

def krishnachura():
    return [dict(d=ring(42.4), s=['#FFB347', '#E3262E'], w=1.7)] + blossoms(
        [(333, 43.5, 8.2), (2, 43, 9.2), (30, 43.5, 7.2), (306, 44.8, 5.2), (54, 45, 5)], '#F23A2F', '#FF8A3D', '#FFE08A', ('#5BB36B', '#2F7F50')) + \
        [dict(d=leaf(pt(a, 45), a + 70, 5, 1.8), f='#F2503A') for a in (112, 152, 201, 246)]

def nakshi():
    red, green, cream = '#E0344A', '#17936A', '#FFF3DC'
    k = 20
    diamonds = ''.join(poly([pt(a, 48.7), pt(a + 3.6, 45.4), pt(a, 42.1), pt(a - 3.6, 45.4)]) for a in (i * 360 / k for i in range(k)))
    inner = ''.join(poly([pt(a, 46.8), pt(a + 1.5, 45.4), pt(a, 44), pt(a - 1.5, 45.4)]) for a in (i * 360 / k for i in range(k)))
    dots = ''.join(circle(pt((i + .5) * 360 / k, 47.4), .95) + circle(pt((i + .5) * 360 / k, 43.4), .95) for i in range(k))
    return [dict(d=ring(45.4), s='#7A1526', w=8.2), dict(d=ring(49.3), s=cream, w=.8), dict(d=ring(41.4), s=cream, w=.8),
            dict(d=diamonds, f=red), dict(d=inner, f=cream), dict(d=dots, f='#F5B83D'), dict(d=''.join(circle(pt((i + .5) * 360 / k, 45.4), .8) for i in range(k)), f=green)]

def aurora():
    return [dict(d=ring(43.4), s='#5B6BFF', w=1.2, o=.35)] + move(
        comet(0, 150, 43.4, 4.2, '#3DF5B0') + comet(120, 150, 43.4, 4.2, '#5B8CFF') + comet(240, 150, 43.4, 4.2, '#E05CFF')
        + [dict(d=circle(pt(a, 43.4), 2.1), f='#FFFFFF') for a in (150, 270, 30)], 'spin')

def firefly():
    out = [dict(d=ring(42.4), s=['#CFE86A', '#2E7D4F'], w=1.5)]
    for i, (a, s) in enumerate([(20, 3), (68, 2), (104, 2.6), (150, 1.8), (196, 3.1), (241, 2), (283, 2.7), (330, 1.9)]):
        c = pt(a, 45.2 if i % 2 else 43.6)
        out += move([dict(d=circle(c, s * 1.9), f='#C6F03A', o=.28), dict(d=circle(c, s * 1.2), f='#E8F24A', o=.6), dict(d=circle(c, s * .62), f='#FFF7A8')], 'twinkle', round(i * .37 % 1, 2))
    return out

def bloom():
    out = [dict(d=ring(42.8), s=['#F7A8CC', '#C9729F'], w=1.2)]
    k = 9
    out.append(dict(d=''.join(leaf(pt((i + .5) * 360 / k, 43.4), (i + .5) * 360 / k + s, 6, 1.8) for i in range(k) for s in (70, -110)), f='#7CC58F', m='spin'))
    for i in range(k):
        c = pt(i * 360 / k, 43.8); big = 6.1 if i % 2 == 0 else 5
        out += move([dict(d=flower(c, big, 5, i * 40), f='#FFC4DD' if i % 2 else '#FF94C2'), dict(d=flower(c, big * .5, 5, i * 40), f='#FFF0F6', o=.8), dict(d=circle(c, .95), f='#FFD25E')], 'spin')
    return out

def ember():
    """Fire climbing up both sides, with sparks above."""
    layers = {}
    for g, (color, scale, wide) in enumerate([('#F0311E', 1, 7), ('#FF8A1F', .72, 5), ('#FFD75A', .44, 3)]):
        for side in (-1, 1):
            for i in range(9):
                a = 180 - side * (i * 15.5 + 5); h = (9.5, 7, 11, 8, 12, 8.5, 10, 6.5, 5)[i] * scale
                base = pt(a, 42); up = math.radians(-side * (i * 3 - 4))
                l, r = pt(a - wide, 41.4), pt(a + wide, 41.4)
                out = pt(a, 42 + 3.4 * scale)
                tip = (out[0] + math.sin(up) * h * .5, out[1] - h * (.35 + .75 * min(i, 5) / 5) + (3.2 * scale if i < 2 else 0))
                bulge = pt(a, 42 + 6.5 * scale)
                d = f'M{P(l)}Q{P(bulge)} {P(tip)}Q{P(out)} {P(r)}z' if side > 0 else f'M{P(r)}Q{P(bulge)} {P(tip)}Q{P(out)} {P(l)}z'
                key = (g, i % 3); layers.setdefault(key, [color, ''])[1] += d
    out = [dict(d=ring(42), s=['#FFB13B', '#F0311E'], w=2)]
    out += [dict(d=d, f=c, m='glow', p=round((k[1] * .33 + k[0] * .15) % 1, 2)) for k, (c, d) in sorted(layers.items())]
    return out + [dict(d=circle(pt(a, r), z), f=c, m='twinkle', p=ph) for a, r, z, c, ph in
                  ((-28, 46, 1.3, '#FF8A1F', 0), (-12, 48, .9, '#FFD75A', .4), (9, 46.5, 1.2, '#FF5A2A', .7), (24, 48.5, .9, '#FFB13B', .2), (38, 47, 1.1, '#FFD75A', .55))]

def neon():
    def tube(a, b, r, color, how):
        return move([dict(d=arc(a, b, r), s=color, w=6, o=.16), dict(d=arc(a, b, r), s=color, w=3.4, o=.4), dict(d=arc(a, b, r), s=color, w=1.7), dict(d=arc(a, b, r), s='#FFFFFF', w=.6, o=.85)], how)
    return tube(8, 118, 46.6, '#38F0FF', 'spin') + tube(188, 298, 46.6, '#38F0FF', 'spin') + tube(60, 200, 42.6, '#FF4CD8', 'back') + tube(240, 380, 42.6, '#A45CFF', 'back')

# ---- update 114: hats, animals and things, not only rings. Drawn from the pieces below, each around its own middle,
# then put in place. Only M L Q C Z in the pieces, so they can be moved and turned.
def el(cx, cy, rx, ry=None):
    ry = rx if ry is None else ry; k = .5523
    return (f'M{n(cx-rx)} {n(cy)}C{n(cx-rx)} {n(cy-ry*k)} {n(cx-rx*k)} {n(cy-ry)} {n(cx)} {n(cy-ry)}C{n(cx+rx*k)} {n(cy-ry)} {n(cx+rx)} {n(cy-ry*k)} {n(cx+rx)} {n(cy)}'
            f'C{n(cx+rx)} {n(cy+ry*k)} {n(cx+rx*k)} {n(cy+ry)} {n(cx)} {n(cy+ry)}C{n(cx-rx*k)} {n(cy+ry)} {n(cx-rx)} {n(cy+ry*k)} {n(cx-rx)} {n(cy)}z')
def put(layers, x, y, size=1, turn=0, flip=False, **more):
    """The layers moved to (x, y), made bigger, turned (degrees, clockwise) and maybe mirrored."""
    a = math.radians(turn); out = []; size = float(size)
    def path(d):
        res = ''
        for cmd, nums in re.findall(r'([MLQCz])([^MLQCz]*)', d):
            v = [float(t) for t in re.findall(r'-?\d*\.?\d+', nums)]
            pts = []
            for px, py in zip(v[::2], v[1::2]):
                px, py = (-px if flip else px) * size, py * size
                pts.append(P((x + px * math.cos(a) - py * math.sin(a), y + px * math.sin(a) + py * math.cos(a))))
            res += cmd + ' '.join(pts)
        return res
    for l in layers:
        l = {**l, 'd': path(l['d']), **more}
        if 'w' in l: l['w'] = round(l['w'] * size, 2)
        out.append(l)
    return out
def ink(d, f, line, w=1.1): return dict(d=d, f=f, s=line, w=w)
def puff(spots): return ''.join(el(*s) for s in spots)
def fluff(spots, white, line, w=1.1):
    """Soft bumps with one outline around them all."""
    return [dict(d=puff(spots), f=line, s=line, w=w * 2), dict(d=puff(spots), f=white)]
def sparkles(spots, color, m='twinkle'):
    return [dict(d=star((x, y), r), f=color, m=m, p=round(i * .37 % 1, 2)) for i, (x, y, r) in enumerate(spots)]
def rim(color, w=2, r=41): return dict(d=ring(r), s=color, w=w)
HEART = 'M0 5C-9 -1 -7 -8 -3 -8C-1 -8 0 -6 0 -5C0 -6 1 -8 3 -8C7 -8 9 -1 0 5z'

def santa():
    hat = [ink('M-21 0C-20 -17 -9 -29 5 -28C19 -27 29 -15 30 2C25 -4 21 -7 17 -8C20 -5 21 -2 21 0z', ['#FF5A5F', '#C4162B'], '#7E0D1E'),
           dict(d='M7 -23C15 -21 20 -15 17 -8C15 -14 12 -19 7 -23zM-14 -5C-13 -13 -9 -19 -4 -22C-8 -15 -9 -10 -9 -5z', f='#8E1024', o=.45)]
    trim = fluff([(x, 1.5 + (i % 2) * .7, 5.2, 4.8) for i, x in enumerate(range(-20, 22, 5))], '#FFFFFF', '#A9BACB')
    shade = [dict(d=puff([(x, 4.6, 2.6, 1.1) for x in range(-17, 20, 9)]), f='#D5E1EC')]
    pom = fluff([(30, 5, 5.2), (26.5, 3.5, 3), (33.5, 3.5, 3), (28, 8.4, 3), (32.6, 8.2, 3)], '#FFFFFF', '#A9BACB') + [dict(d=el(31.5, 7.8, 2.6, 1.5), f='#D5E1EC')]
    leaf_, x, y = 'M0 0C2 -5 5 -3 6 -6C8 -4 10 -5 13 -7C12 -3 12 -1 11 1C8 1 7 3 5 3C4 1 2 2 0 0z', 22, 84
    holly = put([ink(leaf_, ['#4CC26F', '#1C7F42'], '#0F5229', .9)], x, y, 1.05, 10) + put([ink(leaf_, ['#4CC26F', '#1C7F42'], '#0F5229', .9)], x, y, 1.05, -8, True)
    berries = [ink(el(20, 86, 2.7) + el(25, 86.6, 2.7) + el(22.4, 82.4, 2.7), '#EF2B3F', '#8E1024', .8), dict(d=el(19.2, 85, .8) + el(24.2, 85.6, .8) + el(21.6, 81.4, .8), f='#FFC2C8')]
    snow = [dict(d=el(x, y, r), f='#FFFFFF', s='#BFD6EA', w=.5, m='twinkle', p=p) for x, y, r, p in ((9, 27, 1.7, 0), (5, 50, 1.2, .4), (94, 58, 1.6, .7), (87, 80, 1.3, .2), (22, 9, 1.4, .55))]
    return snow + put(hat + trim + shade + pom, 67, 15.5, .86, 24) + holly + berries

def party():
    cone = [ink('M-12 0L0 -28L12 0C6 4 -6 4 -12 0z', ['#7C6BFF', '#C04CFF'], '#43208F'),
            dict(d='M-9.4 -6L-7 -11.7L9.8 -5.2L12 0C11.6 .3 11 .6 10.4 .9zM-4.6 -17.4L-2.4 -22.5L4.6 -17.2L6.6 -12.6z', f='#FFD84D'),
            dict(d='M-12 0L0 -28L12 0C6 4 -6 4 -12 0z', s='#43208F', w=1.1)]
    top = fluff([(0, -29, 3.4), (-3, -30.5, 2), (3, -30.5, 2), (0, -32.6, 2), (-2.6, -27.4, 1.8), (2.6, -27.4, 1.8)], '#FF6FAE', '#A31E62', .8)
    def balloon(x, y, c, dark, p, turn=0, tail=(0, 0)):
        b = put([dict(d=f'M0 9C2 13 -3 16 {tail[0]} {tail[1]}', s='#B9BED0', w=.7), ink('M0 8.4L-1.7 10.4L1.7 10.4z', c, dark, .8), ink('M0 8.6C-6 6 -7.6 1 -7.4 -2C-7 -6.6 -4 -9 0 -9C4 -9 7 -6.6 7.4 -2C7.6 1 6 6 0 8.6z', c, dark, .9), dict(d=el(-3, -4, 1.6, 2.6), f='#FFFFFF', o=.6)], x, y, 1, turn)
        return move(b, 'bob', p)
    bits = [dict(d=poly([pt(a + k, 1.5, (x, y)) for k in (0, 60, 180, 240)]), f=c, m='twinkle', p=p) for x, y, a, c, p in
            ((30, 6, 20, '#FF5C8A', 0), (20, 14, 70, '#FFD84D', .3), (10, 27, 10, '#4CC9FF', .6), (92, 40, 40, '#5BE08B', .2), (95, 58, 80, '#FF9A3D', .5), (6, 45, 30, '#B57BFF', .8), (87, 78, 15, '#FF5C8A', .9))]
    return bits + balloon(13, 72, ['#FF8FB4', '#F0407C'], '#94194A', 0, -10, (2, 22)) + balloon(25, 83, ['#7FDBFF', '#2A93E8'], '#13528A', .4, 6, (-3, 14)) + put(cone + top, 70, 17.5, .96, 28)

def crown():
    gold, line = ['#FFF0A0', '#F2A51E'], '#8A4B08'
    c = [ink('M-21 0L-24 -17L-12.5 -8.5L0 -23L12.5 -8.5L24 -17L21 0C10 3.6 -10 3.6 -21 0z', gold, line, 1.2),
         dict(d='M-20 -3.8C-9 0 9 0 20 -3.8', s='#C97A12', w=1), dict(d='M-20.5 -13L-18.6 -4.8M-3.4 -16L-6 -6', s='#FFFBE0', w=1.3, o=.85),
         ink(el(-24, -18, 2.5) + el(0, -24.4, 3) + el(24, -18, 2.5), ['#FFF6C4', '#F2A51E'], line, 1),
         ink('M0 -13L3.4 -8.4L0 -3.6L-3.4 -8.4z', ['#FF8AA5', '#D41246'], '#7A0A29', .9), ink(el(-12, -3.8, 2.1) + el(12, -3.8, 2.1), ['#8CE8FF', '#1C7FE0'], '#0F437A', .8)]
    laurel, dark = '', ''
    for side in (-1, 1):
        for i in range(6):
            a = 180 - side * (14 + i * 14); laurel += leaf(pt(a, 42.5), a + side * -48, 9.5 - i * .5, 2.9); dark += leaf(pt(a - side * 3, 42.5), a + side * -125, 7.5 - i * .4, 2.4)
    return [ink(dark, '#D98A12', line, .5), ink(laurel, ['#FFE98A', '#E89B1C'], line, .6), ink(circle(pt(180, 43), 2.6), '#D41246', line, .7)] \
        + put(c, 50, 13.5, .8) + sparkles([(16, 20, 4.4), (85, 24, 5), (92, 46, 3)], '#FFF3B0')

def headphones():
    pad, line = ['#4B4F78', '#23253F'], '#12132A'
    band = [dict(d=arc(-83, 83, 46), s=line, w=7.4), dict(d=arc(-83, 83, 46), s=['#8E7BFF', '#5B4BE0'], w=5.2), dict(d=arc(-46, 30, 47), s='#D6CEFF', w=1.1, o=.9)]
    cups = []
    for x, sx in ((5.6, 1), (94.4, -1)):
        cup = [ink('M-5 -11C-2 -13.5 4 -13 6 -10C7.4 -5 7.4 5 6 10C4 13 -2 13.5 -5 11C-6.6 5 -6.6 -5 -5 -11z', pad, line, 1.2), dict(d='M-2.6 -7.5C-3.6 -3 -3.6 3 -2.6 7.5', s='#3DF5E0', w=2, m='glow', p=0), dict(d='M3 -9C4.2 -4 4.2 4 3 9', s='#6D72A8', w=1)]
        cups += put(cup, x, 53, 1, 0, sx < 0)
    ears = []
    for f in (False, True):
        ears += put([ink('M-8 5C-8 -4 -4 -10 -1 -13C4 -10 8 -4 9 2z', ['#8E7BFF', '#5B4BE0'], line, 1.2), ink('M-4 2C-4 -3 -2 -6 -.6 -8C2 -6 4 -3 5 0z', ['#6FFFEA', '#28C9E8'], '#1B7E9E', .7)], 76 if not f else 24, 5, .92, 32 if not f else -32, f)
    mic = [dict(d='M6 63C8 78 18 88 31 90', s=line, w=3), dict(d='M6 63C8 78 18 88 31 90', s='#7F86B8', w=1.4), ink(el(33.5, 90, 4.4, 3.2), pad, line, 1), dict(d=el(33.5, 90, 1.5), f='#FF4D6D', m='glow', p=.5)]
    return [rim(['#8E7BFF', '#3DF5E0'], 1.6)] + ears + band + mic + cups

def paw(fur, line, pad=None):
    out = [ink('M-7.4 7C-9 0 -7 -6.4 0 -6.4C7 -6.4 9 0 7.4 7C4 9 -4 9 -7.4 7z', fur, line, 1.1)]
    return out + ([dict(d=el(0, 3, 3.1, 2.5) + el(-4.3, -1.4, 1.4) + el(0, -3, 1.5) + el(4.3, -1.4, 1.4), f=pad)] if pad else [dict(d='M-2.6 -5.6L-2.6 -2.2M2.6 -5.6L2.6 -2.2', s=line, w=1)])
def ears(outer, inner, line, shape, x, y, size, turn, tuft=None):
    out = []
    for f in (True, False):
        one = [ink(shape[0], outer, line, 1.2), dict(d=shape[1], f=inner)] + (tuft or [])
        out += put(one, 50 + (-x if f else x), y, size, -turn if f else turn, f, m='sway', q=[50 + (-x if f else x), y], p=0 if f else .5)
    return out
CAT = ('M-13 5C-12 -7 -6 -16 -1 -21C7 -16 13 -6 14 4C6 9 -6 9 -13 5z', 'M-8 3C-7 -5 -4 -10 -.6 -14C4 -10 8 -4 9 3C4 5 -4 5 -8 3z')
ROUND = ('M-12 6C-15 -4 -11 -14 -1 -14C10 -14 14 -4 12 6C5 10 -6 10 -12 6z', 'M-7.4 4C-9 -3 -6 -8.6 -.6 -8.6C6 -8.6 8.4 -3 7.4 4C3 6 -4 6 -7.4 4z')
LONG = ('M-8 6C-13 -8 -11 -25 -4 -30C4 -28 9 -10 8 6C3 9 -4 9 -8 6z', 'M-4.4 2C-7 -8 -6.4 -19 -3.4 -23.4C1.4 -20 4.6 -8 4.4 2C2 4 -2 4 -4.4 2z')

def kitty():
    fur, line = ['#FFFFFF', '#F1DCE6'], '#8A5A72'
    bow = [ink('M0 0C-5 -7 -12 -7 -12 0C-12 7 -5 7 0 0zM0 0C5 -7 12 -7 12 0C12 7 5 7 0 0z', ['#FF9CC4', '#F0417F'], '#8F1846', 1), dict(d='M-3 0L-8 -2M-3 1L-8 2.6M3 0L8 -2M3 1L8 2.6', s='#A8225A', w=.8), ink(el(0, 0, 3, 3.4), '#FF6FA6', '#8F1846', 1)]
    return ears(fur, ['#FFB8D2', '#FF86B2'], line, CAT, 25, 16, .92, 28) + put(paw(fur, line, '#FF9CC0'), 30, 88, .95, 14) + put(paw(fur, line, '#FF9CC0'), 70, 88, .95, -14) \
        + put(bow, 82, 20, .78, 34) + [{**l, 'm': 'bob', 'p': round(i * .4, 1)} for i, (x, y, z, t) in enumerate([(6, 50, .55, -14), (95, 58, .5, 16), (11, 68, .38, -20)]) for l in put([ink(HEART, ['#FF9CC4', '#F0417F'], '#B62560', .9)], x, y, z, t)]

def tiger():
    fur, line = ['#FFC04D', '#F07A12'], '#5B2503'
    marks = [dict(d='M-12 -4C-9 -3 -7 -4 -6 -6zM12 -5C9 -4 7 -4.6 6 -7z', f=line)]
    stripes = ''.join(poly([pt(a - 3.4, 44.6), pt(a, 36.6 + (i % 2) * 1.6), pt(a + 3.4, 44.6)]) for i, a in enumerate((-13, 0, 13, 96, 110, 124, 236, 250, 264)))
    arm = [ink('M-8 7C-9.4 0 -7.6 -7 0 -7C7.6 -7 9.4 0 8 7C4 9.4 -4 9.4 -8 7z', fur, line, 1.2), dict(d='M-2.8 -6L-2.8 -2.4M2.8 -6L2.8 -2.4', s=line, w=1.1), dict(d='M-8.4 2L-3.6 3.4L-8.2 5zM8.4 2L3.6 3.4L8.2 5z', f=line), dict(d='M-5.6 -5.6L-5 -8.6L-3.8 -6zM-1 -6.6L0 -9.6L1 -6.6zM3.8 -6L5 -8.6L5.6 -5.6z', f='#FFFFFF', s=line, w=.4)]
    tail = move([dict(d='M86 82C97 78 101 66 93 59C89 56 86 60 88 63', s=line, w=7), dict(d='M86 82C97 78 101 66 93 59C89 56 86 60 88 63', s='#F58A1C', w=4.8), dict(d='M93.4 78.4L90.6 74.4M98 71L93.6 69.8M96 62L92.4 64.4', s=line, w=1.9)], 'sway')
    for l in tail: l['q'] = [86, 82]
    return tail + [dict(d=ring(42), s=line, w=6.4), dict(d=ring(42), s=['#FFC04D', '#F07A12'], w=4.4), dict(d=stripes, f=line)] + ears(fur, ['#FFF3DC', '#FFD9A6'], line, ROUND, 28, 14, .84, 32, marks) + put(arm, 29, 87, 1, 16) + put(arm, 69, 88, 1, -14)

def bunny():
    fur, line = ['#FFFFFF', '#E6E1F5'], '#6F6791'
    daisies = []
    for x, y, r, c in ((17, 81, 7.4, '#FFFFFF'), (28, 89, 5.6, '#FFD9EA'), (9.5, 71, 4.6, '#FFE9A8')):
        daisies += [ink(flower((x, y), r, 7, 12, .5), c, '#B7A7D6', .7), dict(d=el(x, y, r * .3), f='#FFC23D')]
    carrot = put([ink('M-1 -9C-5 -14 -3 -16 -1.4 -12C-2 -18 2 -18 1.4 -12C3 -16 5 -14 1 -9z', ['#7BD66B', '#2F9A4A'], '#1D6230', .8), ink('M-5 -7C-3 -10 3 -10 5 -7C6 -2 2 8 0 11C-2 8 -6 -2 -5 -7z', ['#FFB257', '#F26A16'], '#8E3505', 1), dict(d='M-4.6 -3L-1.6 -2.6M4.2 -.6L1.6 0M-2.8 3L-.4 3.2', s='#B84A08', w=.9)], 81, 82, .95, 42)
    return ears(fur, ['#FFD0E0', '#FFA6C6'], line, LONG, 15.5, 14.5, .84, 22) + [ink(leaf((13, 88), 200, 8, 2.6) + leaf((22, 92), 170, 7, 2.4), '#58B86C', '#2A7A3E', .6)] + daisies + carrot

def sleepycat():
    fur, line, dark = ['#FFB866', '#E8812A'], '#6B3208', '#C25F14'
    tail = [{**l, 'm': 'sway', 'q': [77, 17], 'p': 0} for l in ([dict(d='M76 17C88 19 96 27 93 38C92 43 87 42 88 38', s=line, w=7), dict(d='M76 17C88 19 96 27 93 38C92 43 87 42 88 38', s='#EE8F35', w=4.8), dict(d='M93.6 36C93.4 42 87 42.4 88 38', s='#FFF1DC', w=4.6)])]
    body = [ink('M22 20C22 8 34 0 50 0C68 0 80 8 81 19C77 21 72 20 66 17C56 13 44 13 34 17C30 19 26 21 22 20z', fur, line, 1.2),
            dict(d='M52 .8L54 7L57 1.2zM61 2L62 8L66 3.6zM70 6L69 11L74 8.6z', f=dark), dict(d='M66 17C62 11 68 5 75 9', s=dark, w=1.1)]
    head = [ink('M-11 -5L-12.6 -15L-4.6 -10.4zM11 -5L12.6 -15L4.6 -10.4z', fur, line, 1.2), dict(d='M-10.2 -8L-10.6 -12L-7.2 -9.8zM10.2 -8L10.6 -12L7.2 -9.8z', f='#FFB3B8'),
            ink('M-13 0C-13 -8 -7 -11 0 -11C7 -11 13 -8 13 0C13 7 7 9.6 0 9.6C-7 9.6 -13 7 -13 0z', fur, line, 1.2), dict(d='M-1.4 -10.6L0 -5.6L1.4 -10.6zM-5.6 -9.8L-3.8 -6L-3 -10.4zM5.6 -9.8L3.8 -6L3 -10.4z', f=dark),
            dict(d=el(0, 5, 5.4, 3.6), f='#FFF1DC'), dict(d='M-8.4 0C-7.4 2 -4.6 2 -3.6 0M3.6 0C4.6 2 7.4 2 8.4 0M0 4C-.6 6 -2.6 6 -3 5M0 4C.6 6 2.6 6 3 5', s=line, w=1), dict(d='M-1.4 2.6L1.4 2.6L0 4.2z', f='#E0607A', s=line, w=.4), dict(d=el(-8.6, 3.6, 1.9, 1.2) + el(8.6, 3.6, 1.9, 1.2), f='#FF9A8A', o=.7)]
    z = lambda x, y, r, p: dict(d=f'M{x-r} {y-r}L{x+r} {y-r}L{x-r} {y+r}L{x+r} {y+r}', s='#8FA8FF', w=1.3, m='twinkle', p=p)
    return tail + body + put(head, 28, 17, .92, -14) + put(paw(['#FFF1DC', '#FFDDB0'], line), 45, 19.5, .5, 180) + [z(11, 6, 2.4, 0), z(5, 17, 1.8, .3), z(17, -1, 1.6, .6)]

def strawberry():
    def berry(face):
        seeds = ''.join(el(x, y, .55, .9) for x, y in ((-6, -3), (0, -4.4), (6, -3), (-4, 6), (4, 6), (0, 9)) if not (face and y == 9))
        out = [ink('M0 12C-7 10 -12 2 -10.4 -4C-9 -9 -4 -9 0 -7.4C4 -9 9 -9 10.4 -4C12 2 7 10 0 12z', ['#FF7A85', '#E21F3D'], '#7F0E22', 1.1), dict(d=el(-6.6, -2.4, 1.4, 2.6), f='#FFFFFF', o=.45), dict(d=seeds, f='#FFE08A')]
        if face: out += [dict(d=el(-3.6, 1, 1, 1.3) + el(3.6, 1, 1, 1.3), f='#4A0914'), dict(d='M-1.6 3C-1 4.4 1 4.4 1.6 3', s='#4A0914', w=.8), dict(d=el(-6, 3.4, 1.4, .9) + el(6, 3.4, 1.4, .9), f='#FFB3BC')]
        return out + [ink('M0 -6C-3 -3 -5 -3 -8 -4C-7 -7 -5 -9 -2 -9.4L-1 -13L1 -13L2 -9.4C5 -9 7 -7 8 -4C5 -3 3 -3 0 -6z', ['#7BD66B', '#2F9A4A'], '#1D6230', .9)]
    def bloom_(x, y, r): return [ink(flower((x, y), r, 5, 10), '#FFFFFF', '#E3A7BC', .7), dict(d=el(x, y, r * .3), f='#FFC93D')]
    g = ['#8FDB7A', '#2F9A4A']; line = '#1D6230'
    big = ink(leaf((20, 78), 245, 16, 6) + leaf((26, 86), 175, 13, 5) + leaf((82, 20), 60, 15, 6) + leaf((76, 14), -10, 12, 4.6), g, line, .9)
    vine = dict(d=arc(20, 82, 42.4) + arc(196, 262, 42.4), s='#3FA654', w=1.6)
    small = ink(''.join(leaf(pt(a, 42.4), a + t, 7, 2.4) for a, t in ((78, 60), (64, 110), (256, 50), (246, 120))), g, line, .6)
    return [vine, small, big] + bloom_(9.5, 66, 5) + bloom_(91, 33, 5.2) + bloom_(68, 8, 4) + move(put(berry(False), 32, 88, .74, -16), 'bob', .5) + move(put(berry(True), 18.5, 80, 1.02, 14), 'bob', 0) + move(put(berry(True), 82, 17, .86, 16), 'bob', .3)

def moonlit():
    gold, line = ['#FFF3B8', '#FFC24B'], '#A8690F'
    moon = [ink('M31 5C10 12 -1 32 3 54C7 74 22 90 42 94C26 84 14 69 13 51C12 33 18 16 31 5z', gold, line, 1), dict(d=el(8.4, 42, 1.4, 2) + el(12, 62, 1.7, 2.3) + el(17, 76, 1.3, 1.6), f='#F0AE34', o=.7)]
    def lantern(x, top, y, c, p):
        l = [dict(d=f'M{x} {top}L{x} {y-7}', s='#E8C06A', w=.8), ink(f'M{x-2.6} {y-5.4}L{x} {y-8.4}L{x+2.6} {y-5.4}z', '#E39A2B', '#7A4308', .8), dict(d=el(x, y, 7.6, 8), f='#FFDF7A', o=.28),
             ink(f'M{x-3.2} {y-5.2}L{x+3.2} {y-5.2}L{x+4.6} {y+1}L{x+2.6} {y+5}L{x-2.6} {y+5}L{x-4.6} {y+1}z', c, '#7A2A08', .9), dict(d=el(x, y, 1.7, 3), f='#FFF7C9'), ink(f'M{x-3} {y+5}L{x+3} {y+5}L{x+2} {y+7}L{x-2} {y+7}z', '#E39A2B', '#7A4308', .8)]
        return [{**i, 'm': 'sway', 'q': [x, top], 'p': p} for i in l]
    bar = dict(d=arc(18, 92, 43), s='#E8C06A', w=1.3)
    a, b, c = pt(38, 43), pt(60, 43), pt(84, 43)
    cloud = fluff([(66, 92, 5), (73, 88.4, 6.4), (81.5, 86, 6), (88, 89, 4.8), (77, 92.4, 7), (85, 92.6, 4.6)], '#F4F6FF', '#8D9BD6', .9) + [dict(d=puff([(72, 94.6, 5, 1.8), (82, 94.8, 5, 1.7)]), f='#C9D3F7')]
    return [bar] + moon + lantern(n1(a[0]), n1(a[1]), n1(a[1] + 12), ['#FF9A5A', '#E0452B'], 0) + lantern(n1(b[0]), n1(b[1]), n1(b[1] + 14), ['#5BE0C8', '#1C8FA8'], .4) + lantern(n1(c[0]), n1(c[1]), n1(c[1] + 12), ['#C79BFF', '#7A45D6'], .7) \
        + cloud + sparkles([(40, 2.5, 3.4), (55, 97, 3.2), (6, 12, 4), (20, 27, 2.4), (28, 83, 2.6)], '#FFF0A8')
n1 = lambda v: round(v, 1)

def butterflies():
    def fly(x, y, size, turn, a, b, line, p):
        wing = 'M0 0C3 -9 11 -14 15 -10C18 -6 13 1 1 2zM1 1.6C9 1 13 5 10.6 9C8 12.6 3 9 0 3z'
        spots = [dict(d=el(11, -7, 2, 1.6) + el(8, 6.4, 1.4, 1.2), f='#FFFFFF', o=.75)]
        out = []
        for f in (True, False):
            out += put([ink(wing, [a, b], line, 1)] + spots, x, y, size, turn, f, m='flap', q=[x, y, turn], p=p)
        return out + put([dict(d='M0 -4C-1 -8 -3 -10 -5 -10M0 -4C1 -8 3 -10 5 -10', s=line, w=.8), ink(el(0, 1.4, 1.2, 5.6), line, line, .4)], x, y, size, turn)
    vine = dict(d=arc(150, 292, 42.6), s=['#7BD69A', '#2F9A6A'], w=1.7)
    leaves = ink(''.join(leaf(pt(a, 42.6), a + (62 if i % 2 else -118 + 230), 8 - i * .25, 2.6) for i, a in enumerate(range(156, 292, 13))), ['#9BE8A8', '#2F9A6A'], '#1C6B49', .6)
    buds = [l for a, r in ((172, 4.4), (204, 5.4), (236, 4.6), (266, 5)) for l in (ink(flower(pt(a, 43), r, 5, a), '#D9C4FF', '#8A67C9', .7), dict(d=circle(pt(a, 43), r * .28), f='#FFD75A'))]
    return [rim(['#C9B6FF', '#6FD6E8'], 1.8), vine, leaves] + buds + fly(80, 17, .98, 28, '#8FE3FF', '#3B7BF0', '#1B2F6E', 0) + fly(94, 47, .5, -20, '#FFC2E4', '#E0559F', '#7A1C50', .35) + fly(28, 6.5, .46, -24, '#FFE39A', '#FF9A3D', '#8A3F08', .6)

def angel():
    line = '#8C9CC9'
    feathers = [((0, 6), 78, 17, 5), ((0, 0), 60, 22, 5.6), ((-1, -6), 42, 27, 6)]
    w = []
    def feather(d, l, wd, y): return put([ink(f'M0 0C{wd} -{n(l*.3)} {wd} -{n(l*.75)} 0 -{l}C-{wd} -{n(l*.75)} -{wd} -{n(l*.3)} 0 0z', ['#FFFFFF', '#D5E2FF'], line, .9)], 0, y, 1, d)
    for d, l, wd, y in ((112, 13, 3.4, 10), (92, 17, 3.8, 7), (72, 20, 4.2, 4), (52, 24, 4.4, 1), (32, 27, 4.4, -2)): w += feather(d, l, wd, y)
    for d, l, wd, y in ((98, 9, 3, 7), (74, 11, 3.2, 3), (48, 13, 3.2, 0), (22, 14, 3.2, -3)): w += feather(d, l, wd, y)
    wings = put(w, 86, 58, .82, 0, m='sway', q=[86, 60], p=0) + put(w, 14, 58, .82, 0, True, m='sway', q=[14, 60], p=.5)
    halo = move([dict(d=el(50, 3.4, 19, 5), s='#FFE27A', w=5.6, o=.3), dict(d=el(50, 3.4, 19, 5), s='#D98A12', w=3.6), dict(d=el(50, 3.4, 19, 5), s=['#FFF6C4', '#FFC93D'], w=2.3)], 'bob', 0)
    return wings + halo + sparkles([(20, 14, 3.6), (81, 15, 4.2), (50, 95, 4.4), (33, 94, 2.4), (67, 94, 2.4)], '#FFF0A8')

def devil():
    red, line = ['#FF6A5C', '#B3122E'], '#4F0616'
    horn = [ink('M-7 5C-11 -4 -10 -15 3 -23C-1 -15 1 -9 7 -4C9 0 8 4 7 6C3 8 -3 8 -7 5z', red, line, 1.2), dict(d='M-5 0C-7 -6 -5 -11 -2.6 -14.4', s='#FFB3A3', w=1.4), dict(d='M-6 2.6C-2 4.6 3 4.4 7.6 1.8M-6.4 -2.6C-3 -1 1 -1.6 4.6 -4', s=line, w=.8, o=.6)]
    horns = put(horn, 76, 15, .98, 32) + put(horn, 24, 15, .98, -32, True)
    t = 'M72 88C84 97 100 88 97 74C95 66 88 66 88 71'
    tail = [{**l, 'm': 'sway', 'q': [72, 88], 'p': 0} for l in [dict(d=t, s=line, w=5), dict(d=t, s='#D8263F', w=2.9)] + put([ink('M0 -9C3 -4 6 -2 7 3C4 1 2 1 0 3C-2 1 -4 1 -7 3C-6 -2 -3 -4 0 -9z', red, line, 1)], 88, 69, .86, -14)]
    wing = [ink('M0 6C2 -4 8 -12 19 -15C17 -11 18 -8 21 -6C17 -5 16 -2 17 2C13 1 10 3 10 7C7 4 3 5 0 6z', ['#8E1B3F', '#4A0B26'], line, 1.1), dict(d='M1 5C6 -4 11 -10 18 -14M3 4C8 0 13 -3 19 -5.6M4 4.6C8 2.6 12 1.6 16 1.6', s='#D8455F', w=.8)]
    wings = put(wing, 88, 48, .72, 8, m='sway', q=[88, 50], p=.2) + put(wing, 12, 48, .72, -8, True, m='sway', q=[12, 50], p=.7)
    return wings + tail + [rim(red, 2.6)] + horns

def cricket():
    bat = [ink('M-2 -25L2 -25L2.2 -12L-2.2 -12z', ['#4E9BFF', '#1C54C4'], '#0E2E70', 1), dict(d='M-2 -22L2 -20.6M-2 -18.6L2 -17.2M-2 -15.2L2 -13.8', s='#CFE3FF', w=.8),
           ink('M-2.2 -13C-5.6 -11 -6 -8 -6 -5L-6 17C-6 21 6 21 6 17L6 -5C6 -8 5.6 -11 2.2 -13z', ['#FFE3AE', '#D9A255'], '#7A4A14', 1.1), dict(d='M0 -9L0 18', s='#B97E35', w=.9), dict(d='M-5.4 -2L5.4 -2L5.4 5L-5.4 5z', f='#0B7A4B'), dict(d=el(0, 1.5, 2.3), f='#F0304A')]
    ball = [ink(el(0, 0, 7.6), ['#FF6A5C', '#B3122E'], '#5B0818', 1.1), dict(d='M-3 -6.9C.6 -3 .6 3 -3 6.9M.6 -7.4C4.2 -3 4.2 3 .6 7.4', s='#FFE9DC', w=.9), dict(d=el(-4.4, -2.4, 1.1, 1.9), f='#FFFFFF', o=.5)]
    cap = [ink('M-17 0C-17 -13 -9 -18 1 -18C11 -18 17 -11 17 -1C6 -4 -7 -4 -17 0z', ['#1FA36A', '#0A5F3C'], '#063A25', 1.2), dict(d='M1 -18C-3 -13 -5 -8 -5.4 -3.2M1 -18C6 -13 8 -8 8.4 -3', s='#063A25', w=.8, o=.7), ink(el(1, -18, 1.8, 1.2), '#F0304A', '#063A25', .8),
           ink('M-17 0C-7 -4 6 -4 17 -1C24 0 29 3 29 5.4C18 2 -2 1 -16 4C-18 3 -18 1 -17 0z', ['#F0304A', '#B3122E'], '#5B0818', 1.1), dict(d=el(1, -10, 3.6), f='#F0304A', s='#FFFFFF', w=.8)]
    trail = [dict(d='M84 66C90 60 93 52 93.6 45M88.6 70C93 65 95.6 60 96.6 55', s='#FFD6A0', w=1.2, m='glow', p=0)]
    return [rim(['#1FA36A', '#0A5F3C'], 2.2)] + put(cap, 45, 15, .9, -9) + put(bat, 17, 73, .9, -38) + trail + put(ball, 83, 80, .95, 20, m='bob', p=0) + [dict(d=''.join(leaf((x, y), t, l, 1) for x, y, t, l in ((34, 95, -20, 6), (37, 96, 5, 7), (41, 96.6, 25, 5), (60, 96.4, -20, 5), (64, 95.4, 8, 7), (68, 94, 30, 5))), f='#3FB56A')]

THINGS = dict(santahat=santa, sleepycat=sleepycat, crown=crown, headset=headphones, kitty=kitty, tiger=tiger, bunny=bunny, strawberry=strawberry, moonlit=moonlit, butterfly=butterflies, party=party, angel=angel, devil=devil, cricket=cricket)

# ---- update 115: Anime, Dark and Bangladesh. The girls are our own; no character from any show.
SKIN, SKINLINE = ['#FFE9DA', '#FFD3BC'], '#8A4B3C'
def girl(hair, line, eye, tails='twin', shine='#FFFFFF', behind=(), front=(), wink=False, brow=None):
    """A little anime girl's head, about 34 wide around its middle, with two hands under it."""
    back = [ink('M-14 2C-17 -13 -8 -18.5 0 -18.5C8 -18.5 17 -13 14 2C14 8 11 12 8 13L-8 13C-11 12 -14 8 -14 2z', hair, line, 1.1)]
    if tails == 'twin':
        for f in (True, False):
            back = move(put([ink('M12 -9C20 -14 27 -7 25.4 3C24.6 9 27 13 29 15C22 16.4 17.6 13 17 6C16.6 1 14 -3 11 -4z', hair, line, 1.1), dict(d='M18 -7C22 -4 21 4 22.6 10', s=shine, w=.9, o=.5)], 0, 0, 1, 0, f), 'sway', 0 if f else .5) + back
    if tails == 'long':
        back = [ink('M-14 -4C-19 6 -17 17 -21 24C-14 24 -9 20 -8 12L8 12C9 20 14 24 21 24C17 17 19 6 14 -4z', hair, line, 1.1)] + back
    face = [ink('M-10.6 -3C-11.4 5 -6 10.4 0 11.4C6 10.4 11.4 5 10.6 -3C8 -9 -8 -9 -10.6 -3z', SKIN, SKINLINE, .9), dict(d=el(-7.2, 6, 2.3, 1.2) + el(7.2, 6, 2.3, 1.2), f='#FF8FA3', o=.6)]
    for x in (-5.2, 5.2):
        if wink and x > 0: face.append(dict(d='M2.4 3C4 5.2 6.6 5.2 8.2 2.8', s='#3A2230', w=1.3)); continue
        face += [dict(d=el(x, 2.6, 2.7, 3.7), f=eye[1]), dict(d=el(x, 4, 2, 2), f=eye[0]), dict(d=el(x, 2.2, 1.1, 1.7), f='#1E1426'), dict(d=el(x - .9, .7, 1, 1.2) + el(x + 1.1, 4.4, .55), f='#FFFFFF'),
                 dict(d=f'M{n(x-3.2)} .6C{n(x-1.6)} -1.9 {n(x+1.6)} -1.9 {n(x+3.2)} .6', s='#3A2230', w=1.2)]
    face += [dict(d='M-1.5 7.4C-.7 8.7 .7 8.7 1.5 7.4', s='#A83E4E', w=.9)]
    bangs = [ink('M-14 3C-17 -12 -8 -18.5 0 -18.5C8 -18.5 17 -12 14 3C12 0 10.8 -3 10.2 -6C9 -3.6 7 -2.2 4.8 -1.8C5.4 -4 5.2 -6 4.6 -8C2.6 -4 -1.6 -1.8 -5 -1.6C-4 -3.4 -4 -5 -4.2 -6.8C-6 -2.4 -10 .6 -11 .8C-11.6 4 -12 7 -11.6 9.4C-13 8 -13.8 5.6 -14 3zM14 3C13.8 5.6 13 8 11.6 9.4C12 7 11.8 4 11 .4z', hair, line, 1),
             dict(d='M-9 -9.6C-5 -13.4 4 -14 8.6 -10.4', s=shine, w=1.5, o=.65)]
    return list(behind) + back + face + bangs + list(front)
def hands(): return [ink(el(-7.6, 0, 3, 2.5), SKIN, SKINLINE, .8), ink(el(7.6, 0, 3, 2.5), SKIN, SKINLINE, .8), dict(d='M-8.4 .6L-8.4 2M-6.8 .6L-6.8 2M6.8 .6L6.8 2M8.4 .6L8.4 2', s=SKINLINE, w=.5)]
def bow(c, line, w=1): return [ink('M0 0C-5 -7 -12 -7 -12 0C-12 7 -5 7 0 0zM0 0C5 -7 12 -7 12 0C12 7 5 7 0 0z', c, line, w), dict(d='M-3 0L-8 -2M-3 1L-8 2.6M3 0L8 -2M3 1L8 2.6', s=line, w=.7, o=.7), ink(el(0, 0, 3, 3.4), c, line, w)]
def blossom(x, y, r, c=('#FFE3EE', '#FF9FC4'), line='#C24F84', a=0):
    pet = ''.join(put([dict(d=f'M0 0C-{n(r*.62)} -{n(r*.35)} -{n(r*.5)} -{n(r)} -{n(r*.16)} -{n(r)}L0 -{n(r*.8)}L{n(r*.16)} -{n(r)}C{n(r*.5)} -{n(r)} {n(r*.62)} -{n(r*.35)} 0 0z')], x, y, 1, a + i * 72)[0]['d'] for i in range(5))
    return [ink(pet, list(c), line, .7), dict(d=el(x, y, r * .2), f='#D94A7F')]
def petal(x, y, size, turn, c='#FFA9C9'): return put([ink('M0 5C-5 1 -4 -5 -1 -5L0 -3.6L1 -5C4 -5 5 1 0 5z', c, '#D9648F', .5)], x, y, size, turn)
def bat(x, y, size, turn=0, c=('#4A3B78', '#1C1636'), line='#0C0818', eyes='#FF5C7A', p=0):
    wing = 'M0 -2C4 -9 10 -11 17 -9C14 -6 14 -3 15 0C12 -2 10 -1 8.6 2C7 0 4 .6 2 4z'; out = []
    for f in (True, False): out += put([ink(wing, list(c), line, 1)], x, y, size, turn, f, m='flap', q=[x, y, turn], p=p)
    return out + put([ink('M-3 -3L-3.4 -7.4L-1 -5L1 -5L3.4 -7.4L3 -3C4.4 1 2 5 0 6.4C-2 5 -4.4 1 -3 -3z', list(c), line, 1), dict(d=el(-1.2, -1.8, .7) + el(1.2, -1.8, .7), f=eyes)], x, y, size, turn)

def sakuragirl():
    clip = blossom(-9, -11, 6)
    branch = [dict(d='M3 66C8 82 20 93 40 97M12 82C8 84 4 84 0 82', s='#6B3E2E', w=2.6), dict(d='M3 66C8 82 20 93 40 97M12 82C8 84 4 84 0 82', s='#9A6148', w=1.2)]
    fl = [l for x, y, r, a in ((6, 71, 6, 0), (14, 84, 7.4, 30), (26, 92, 6.6, 10), (38, 96.6, 4.6, 50), (1, 82, 4, 20)) for l in blossom(x, y, r, a=a)]
    air = [l for i, (x, y, z, t) in enumerate(((8, 22, .8, 30), (26, 7, .6, -40), (95, 62, .8, 60), (84, 84, .7, 10), (60, 98, .55, 80))) for l in move(petal(x, y, z, t), 'bob', i * .2)]
    return branch + fl + air + put(girl(['#FFB3D1', '#F0689F'], '#93345F', ('#7CE0A8', '#1F8F63'), front=clip), 73, 16.5, 1, 14) + put(hands(), 67, 30.6, 1, 22)

def magicgirl():
    tie = put(bow(['#8FE3FF', '#4C8DF6'], '#234C9A'), 0, -17.5, .74) + [ink(star((0, -17.5), 5), '#FFE27A', '#B9791A', .7)]
    wand = [dict(d='M0 6L0 34', s='#8A3E78', w=3.6), dict(d='M0 6L0 34', s='#FFD9F0', w=2), ink(el(0, 34.6, 2.4), '#FFE27A', '#B9791A', .8), ink('M-3 3C-10 -2 -13 3 -11 8C-8 6 -5 6 -3 7zM3 3C10 -2 13 3 11 8C8 6 5 6 3 7z', '#FFFFFF', '#9AA6D6', .8),
            ink(poly([pt(k * 36, 10 if k % 2 == 0 else 4.8, (0, -4)) for k in range(10)]), ['#FFF3B0', '#FFC43D'], '#B9791A', 1.1), ink('M0 0C-5 -3.4 -4 -7.4 -1.8 -7.4C-.6 -7.4 0 -6.4 0 -5.8C0 -6.4 .6 -7.4 1.8 -7.4C4 -7.4 5 -3.4 0 0z', '#FF6FAE', '#A82A66', .7)]
    ribbon = [dict(d='M34 95C52 103 72 97 82 86C88 79 96 82 98 74', s='#A82A66', w=4.4), dict(d='M34 95C52 103 72 97 82 86C88 79 96 82 98 74', s=['#FFB3E0', '#C58BFF'], w=2.8)]
    h = [l for i, (x, y, z) in enumerate(((5, 40, .5), (97, 52, .5), (14, 22, .4))) for l in move(put([ink(HEART, ['#FF9CCB', '#F0509A'], '#A82A66', .9)], x, y, z), 'bob', i * .3)]
    return ribbon + h + sparkles([(30, 5, 4), (95, 64, 3.4), (4, 58, 3), (58, 99, 3)], '#FFF0A8') + put(wand, 16, 74, .82, -34) + put(girl(['#FFE9A0', '#F5B83D'], '#8F5A12', ('#8FD3FF', '#2F6BE0'), front=tie, wink=True), 72, 17, 1, 12) + put(hands(), 66.6, 31, 1, 20)

def catgirl():
    ear = ('M-6 3C-7 -4 -4 -10 -1 -13C4 -10 8 -5 8 1z', 'M-3 1C-3 -3 -2 -6 -.6 -8C2 -6 4 -3 4.6 0z')
    e = [l for f in (True, False) for l in put([ink(ear[0], ['#4B4470', '#262140'], '#120E22', 1.1), dict(d=ear[1], f='#FF9CC4')], -9 if f else 9, -13.5, 1, -20 if f else 20, f)]
    bell = [dict(d='M-8 12.6C-4 15 4 15 8 12.6', s='#E0456F', w=2.4), ink(el(0, 15, 2.4), '#FFD75A', '#8F5A12', .8), dict(d='M-1.4 15.4L1.4 15.4', s='#8F5A12', w=.6)]
    prints = [l for i, (x, y, z, t) in enumerate(((10, 78, .52, -30), (22, 91, .6, -8), (37, 97, .46, 16), (4, 62, .4, -40))) for l in put([dict(d=el(0, 3, 4.6, 3.8) + el(-6, -2.4, 2) + el(-2.2, -5.4, 2.1) + el(2.2, -5.4, 2.1) + el(6, -2.4, 2), f='#C9A6FF', m='glow', p=i * .25)], x, y, z, t)]
    tail = [{**l, 'm': 'sway', 'q': [88, 44], 'p': 0} for l in [dict(d='M88 44C98 48 102 60 95 68C91 72 87 68 90 64', s='#120E22', w=6), dict(d='M88 44C98 48 102 60 95 68C91 72 87 68 90 64', s='#4B4470', w=3.8)]]
    return tail + prints + put(girl(['#5A5288', '#2C2648'], '#120E22', ('#FFC1F0', '#A03EE0'), tails='bob', shine='#B7A6FF', behind=e, front=bell), 71, 18, 1.04, 12) + put(hands(), 65.4, 32.4, 1.02, 20)

def foxspirit():
    fur, line = ['#FFFFFF', '#E9E4F2'], '#5B4A6B'
    tail = 'M0 0C-3 -8 -12 -10 -13 -20C-14 -28 -7 -32 -4 -36C0 -30 6 -25 5 -14C4.6 -8 3 -4 0 0z'
    t = [l for i, a in enumerate((62, 88, 114)) for l in put([ink(tail, fur, line, 1.1), ink('M-12.6 -23C-12 -29 -7 -32 -4 -36C0 -31 4 -27 4.6 -21C0 -25 -7 -26 -12.6 -23z', ['#FF7A66', '#D92B3A'], line, .8)], 71, 79, 1.05, a, m='sway', q=[71, 79], p=i * .33)]
    mask = [ink('M-13 -2C-15 -10 -13 -17 -11 -20C-7 -17 -5 -14 -4 -12L4 -12C5 -14 7 -17 11 -20C13 -17 15 -10 13 -2C11 6 5 12 0 14C-5 12 -11 6 -13 -2z', fur, line, 1.2), dict(d='M-11.4 -9C-11.6 -13 -11 -15.4 -10.4 -17C-8.6 -15.4 -7.4 -13 -7 -11zM11.4 -9C11.6 -13 11 -15.4 10.4 -17C8.6 -15.4 7.4 -13 7 -11zM0 -10C-2 -7 -1.4 -4 0 -2C1.4 -4 2 -7 0 -10z', f='#D92B3A'),
            dict(d='M-9.6 -1C-7 -4.4 -4 -3 -2.6 .6C-5 1.2 -8 1 -9.6 -1zM9.6 -1C7 -4.4 4 -3 2.6 .6C5 1.2 8 1 9.6 -1z', f='#2A1B33'), dict(d='M-10 3C-8 4.4 -6 4.8 -4.4 4.4M-8.6 6C-7 7 -5.6 7.2 -4.4 6.8M10 3C8 4.4 6 4.8 4.4 4.4M8.6 6C7 7 5.6 7.2 4.4 6.8', s='#D92B3A', w=1), dict(d='M-1.6 8.6L1.6 8.6L0 10.4z', f='#2A1B33')]
    cord = [dict(d='M66 32C70 38 78 40 84 38M86 30C92 36 92 44 89 50', s='#D92B3A', w=1.5), ink(el(89, 51.6, 2.2), '#FFC93D', '#8F5A12', .7), dict(d='M88 53.6L87 58M89 53.8L89 59M90 53.6L91 58', s='#D92B3A', w=.9)]
    fire = [l for i, (x, y, r) in enumerate(((9, 38, 3.4), (16, 20, 2.6), (8, 60, 2.8), (34, 5, 2.4))) for l in ({'d': f'M{n(x-r)} {y}C{n(x-r*1.3)} {n(y-r)} {n(x-r*.2)} {n(y-r*1.4)} {x} {n(y-r*2.6)}C{n(x+r*.3)} {n(y-r*1.5)} {n(x+r*1.3)} {n(y-r)} {n(x+r)} {y}C{n(x+r*.6)} {n(y+r)} {n(x-r*.6)} {n(y+r)} {n(x-r)} {y}z', 'f': ['#BFF3FF', '#4C9DFF'], 'm': 'glow', 'p': i * .25}, {'d': el(x, y - .4, r * .45, r * .7), 'f': '#FFFFFF', 'o': .85})]
    return t + [dict(d=ring(41), s=['#FF7A66', '#D92B3A'], w=1.8)] + fire + cord + put(mask, 74, 17, .84, 18)

def manga():
    k = '#141414'; rays = ''.join(poly([pt(a - 1.3 - (i % 3) * .5, 53 - (i % 2) * 3), pt(a, 40.6 + (i % 4) * .8), pt(a + 1.3 + (i % 3) * .5, 53 - (i % 2) * 3)]) for i, a in enumerate(range(0, 360, 8)) if not 18 < a < 72 and not 196 < a < 250)
    burst = poly([pt(i * 22.5, 17 if i % 2 == 0 else 11.5 + (i % 3)) if False else pt(i * 22.5 + 6, 16.5 if i % 2 == 0 else 11.4, (0, 0)) for i in range(16)])
    bang = 'M-6.4 -8.6L-1.4 -9.4L-2.4 2.4L-5 2.8zM-3.6 4.4L-1.4 5L-1.8 7.6L-4.6 7.4zM2.8 -9.6L7.6 -8.6L5 2.4L2.6 2.2zM2.4 4.2L4.8 4.4L4.4 7.2L1.8 6.8z'
    vein = 'M-5 -1.4C-2 -1.4 -1.4 -2 -1.4 -5M1.4 -5C1.4 -2 2 -1.4 5 -1.4M5 1.4C2 1.4 1.4 2 1.4 5M-1.4 5C-1.4 2 -2 1.4 -5 1.4'
    return [dict(d=rays, f='#FFFFFF', s='#FFFFFF', w=1.6), dict(d=rays, f=k), dict(d=ring(40.6), s=k, w=2.4)] + put([dict(d=burst, f=k, s=k, w=3.4), dict(d=burst, f='#FFFFFF'), dict(d=bang, f='#F0304A', s=k, w=1)], 80, 17, 1, 10, m='bob', p=0) \
        + put([dict(d=vein, s='#FFFFFF', w=4), dict(d=vein, s='#F0304A', w=2.4)], 16, 82, 1.3, 8, m='glow', p=0) + sparkles([(26, 92, 5), (8, 70, 3.6)], '#FFD23D')

def katana():
    steel, line = ['#FFFFFF', '#A9B7CC'], '#2B3247'
    sword = [ink('M-2 -58C2 -66 5 -70 7 -72C7 -60 5 -40 2.6 -8L-2.6 -8C-2.6 -30 -3 -46 -2 -58z', steel, line, 1), dict(d='M1.4 -58C2.4 -44 1 -26 .6 -9', s='#8494B0', w=.8), ink(el(0, -6.6, 7, 2.6), ['#FFE08A', '#C98A1C'], '#5E3A08', 1), ink('M-2.8 -4L2.8 -4L3 20C2 22 -2 22 -3 20z', ['#C22A3F', '#7A1024'], '#2E0610', 1), dict(d='M-2.6 -1L2.6 4L-2.6 9L2.6 14L-2.6 19M2.6 -1L-2.6 4L2.6 9L-2.6 14L2.6 19', s='#FFE9C9', w=.8)]
    tassel = [{**l, 'm': 'sway', 'q': [9, 88], 'p': 0} for l in [dict(d='M9 88C4 92 4 96 7 100M9 88C10 94 12 97 14 101', s='#C22A3F', w=1.6), ink(el(9, 88, 1.8), '#FFC93D', '#5E3A08', .6)]]
    air = [l for i, (x, y, z, t) in enumerate(((84, 78, .9, 30), (92, 62, .7, -20), (70, 92, .8, 70), (12, 30, .7, 40), (28, 9, .8, -30))) for l in move(petal(x, y, z, t, '#FF7F92'), 'bob', i * .2)]
    sun = [dict(d=circle((80, 20), 12), f=['#FF6A5C', '#C4162B'], o=.95), dict(d='M66 24L80 24M84 27L96 27M72 20L78 20', s='#FFD0C4', w=1.3, o=.8)]
    # along the lower edge of the picture, not over a face
    return sun + [dict(d=ring(41), s=['#C22A3F', '#3A0E1A'], w=2)] + put(sword, 24, 89.5, .92, 78) + tassel + air

def moongirl():
    pin = [ink('M-13 -17C-18 -15 -19 -8 -14 -5C-15.6 -9 -13 -12 -8.6 -11.4C-9 -14 -10.4 -16.4 -13 -17z', '#FFE9A0', '#8F6A1C', .8), dict(d=star((-10.6, -8), 2.6), f='#FFFFFF')]
    cloud = fluff([(10, 86, 5), (17, 83, 6), (26, 87, 6.4), (35, 90, 5), (22, 91, 6)], '#3B3563', '#14102A', 1)
    return [dict(d=arc(210, 330, 42), s=['#8E7BFF', '#2B2560'], w=1.6)] + bat(14, 24, .5, -16, p=0) + bat(28, 6, .38, 12, p=.4) + bat(95, 60, .46, 20, p=.7) + cloud + sparkles([(6, 50, 3.4), (90, 82, 4), (56, 98, 2.8), (40, 80, 2.4)], '#CFC2FF') \
        + put(girl(['#F1F0FF', '#A9A3D9'], '#3B3563', ('#FF8FA8', '#B3123E'), tails='twin', behind=[], front=pin), 72, 16.5, 1, 13) + put(hands(), 66.4, 30.4, 1, 20)

def rose(x, y, r, c=('#A81838', '#3A0614'), line='#16020A', hi='#E0526E'):
    q = r / 10
    return put([ink('M-10 0C-11 -7 -5 -11 0 -10C6 -11 11 -6 10 0C11 6 5 10 0 10C-6 10 -11 6 -10 0z', list(c), line, 1.1), dict(d='M-10 0C-5 5 5 5 10 0M-6 -6C-7 2 6 3 7 -4M-3 -5C-3 0 4 0 3 -4C2 -7 -2 -7 -3 -5M-4 7C-1 5 4 5 6 6', s=line, w=.9), dict(d='M-8 -3C-7 -7 -4 -8 -2 -8M4 -8C6 -7 8 -5 8 -3', s=hi, w=1, o=.8)], x, y, q)
def blackrose():
    vine = [dict(d=arc(100, 292, 43) + arc(10, 72, 43), s='#0E1512', w=4), dict(d=arc(100, 292, 43) + arc(10, 72, 43), s='#3C5A4A', w=1.9)]
    thorns = ''.join(poly([pt(a - 2, 43 + d), pt(a + 1.6, 43 + d * 5), pt(a + 2, 43 + d)]) for i, a in enumerate((104, 118, 134, 150, 236, 252, 268, 284, 16, 30, 62)) for d in ((1,) if i % 2 else (-1,)))
    leaves = ''.join(leaf(pt(a, 43), a + t, 11, 4) for a, t in ((196, 100), (214, 60), (228, -70), (172, -100), (34, 70), (60, -60), (52, 10)))
    return vine + [dict(d=thorns, f='#3C5A4A', s='#0E1512', w=.7), ink(leaves, ['#3F6B52', '#16291F'], '#0A120E', .8)] + rose(16, 82, 11) + rose(30, 93, 7.4) + rose(6.5, 67, 6.4) + rose(82, 17, 10) + rose(93, 31, 6) + sparkles([(68, 6, 3), (90, 74, 3.4), (76, 90, 2.6)], '#FF6F8C', 'glow')

def batnight():
    moon = [dict(d=circle((80, 19), 17), f='#B7A6FF', o=.22), ink(circle((80, 19), 13), ['#F7F1D0', '#CDBE8C'], '#5A4F36', .9), dict(d=el(76, 15, 2.6, 2) + el(85, 22, 3, 2.4) + el(78, 25, 1.6, 1.2), f='#B3A472', o=.6)]
    ground = 'M8.6 72C14 70 15 74 17 78C18 73 20 72 22 74C22 80 25 82 28 82C28 78 31 77 33 79C34 85 39 87 44 86C46 83 48 83 50 86C56 88 62 86 67 82C68 79 71 79 72 81C77 79 80 76 83 71C86 69 89 70 91.4 72C84 88 68 97 50 97C32 97 16 88 8.6 72z'
    tomb = lambda x, y, z, t: put([ink('M-4.6 6L-4.6 -3C-4.6 -9 4.6 -9 4.6 -3L4.6 6z', ['#8C93AE', '#4A4F68'], '#14141F', .9), dict(d='M-2 -2L2 -2M-2 .6L2 .6', s='#2A2D3F', w=.8)], x, y, z, t)
    return [dict(d=ring(41), s=['#6A5AA8', '#1C1636'], w=2)] + moon + [ink(ground, ['#3A3060', '#14102A'], '#0C0818', .8)] + tomb(33, 90, .8, -10) + tomb(58, 92, .95, 6) + bat(72, 24, .8, -10) + bat(14, 32, .62, 14, p=.35) + bat(34, 8, .48, -12, p=.7) + bat(94, 50, .5, 10, p=.5) \
        + [dict(d=el(44, 91, 1, 1.3) + el(47, 91, 1, 1.3) + el(72, 86.4, .8, 1.1) + el(74.6, 86, .8, 1.1), f='#FFE45C', m='glow', p=.3)]

def ghosts():
    def g(x, y, z, t, mood, p, c=('#FFFFFF', '#CFD3F5')):
        b = [ink('M-9 9C-10 -2 -8 -12 0 -12C8 -12 10 -2 9 9C7.6 12 6 8 4.4 9C2.8 12 1.4 8 0 9C-1.6 12 -3 8 -4.4 9C-6 12 -7.6 8 -9 9z', list(c), '#4A4675', 1.1), dict(d=el(-5.6, .6, 1.5, .9) + el(5.6, .6, 1.5, .9), f='#FF9CB8', o=.8)]
        b += {'o': [dict(d=el(-3.2, -3, 1.5, 2) + el(3.2, -3, 1.5, 2) + el(0, 2, 1.4, 1.9), f='#2A2545'), dict(d=el(-3.7, -3.8, .5) + el(2.7, -3.8, .5), f='#FFFFFF')], 'smile': [dict(d='M-5 -3C-4 -5 -2.4 -5 -1.6 -3M1.6 -3C2.4 -5 4 -5 5 -3M-2 .6C-1 2.6 1 2.6 2 .6', s='#2A2545', w=1.1)], 'tongue': [dict(d=el(-3.2, -3, 1.5, 2) + el(3.2, -3, 1.5, 2), f='#2A2545'), dict(d='M-2.6 .6L2.6 .6', s='#2A2545', w=1), dict(d='M0 .8L2.4 .8C2.4 4 0 4 0 .8z', f='#FF6F91')]}[mood]
        return move(put(b, x, y, z, t), 'bob', p)
    hatp = [ink('M-9 0C-4 -2 4 -2 9 0C10 2 6 3 0 3C-6 3 -10 2 -9 0zM-5 -.6L1.4 -13C3 -14 4 -12 3 -11L5 -.6C2 .4 -2 .4 -5 -.6z', ['#6A4FC4', '#33206E'], '#160C38', 1), dict(d='M-4.6 -1.4C-2 -.6 2 -.6 4.8 -1.4', s='#FFB23D', w=1.6)]
    pump = [ink(el(-4.4, 0, 4.6, 5.4) + el(4.4, 0, 4.6, 5.4), ['#FFB04D', '#E8641C'], '#6B2606', 1), ink(el(0, 0, 4.2, 5.8), ['#FFB04D', '#E8641C'], '#6B2606', 1), dict(d='M0 -5.6C0 -8 1 -9 3 -9', s='#4F8A3C', w=1.8), dict(d='M-5 -1.6L-3 -3.6L-1.4 -1zM5 -1.6L3 -3.6L1.4 -1zM-5 1.6C-3 4.6 3 4.6 5 1.6L3 2L2 3L.6 2L-1 3L-2.4 2z', f='#FFF08A', s='#6B2606', w=.4)]
    return g(77, 17, 1.12, 12, 'o', 0) + move(put(hatp, 81.6, 3.4, .92, 18), 'bob', 0) + g(12, 40, .62, -14, 'smile', .4) + put(pump, 34, 92.5, .8, 8) + g(17, 80, .98, -10, 'tongue', .7) + sparkles([(38, 4, 3), (95, 46, 3.4), (92, 70, 2.4), (62, 98, 2.8)], '#C9C2FF')

def shapla():
    def lily(x, y, z):
        out = [ink('M0 0C-8 -3 -16 -1 -19 -6C-13 -8 -6 -6 0 0zM0 0C8 -3 16 -1 19 -6C13 -8 6 -6 0 0z', ['#FFFFFF', '#FFC4DC'], '#B8527F', .9)]
        for a, l in ((-62, 17), (62, 17), (-40, 19), (40, 19), (-20, 20), (20, 20), (0, 21)): out += put([ink(f'M0 0C-5 -{n(l*.35)} -4 -{n(l*.75)} 0 -{l}C4 -{n(l*.75)} 5 -{n(l*.35)} 0 0z', ['#FFFFFF', '#FF9CC4'], '#B8527F', .8)], 0, 1, .92, a)
        return put(out + [ink('M-4 1C-4 -5 4 -5 4 1C2 2 -2 2 -4 1z', '#FFD23D', '#A86A0C', .7), dict(d='M-2 -2.6L-2 0M0 -3L0 0M2 -2.6L2 0', s='#A86A0C', w=.6)], x, y, z)
    def pad(x, y, z, t): return put([ink('M0 0L10 -4C14 0 12 5 0 5.6C-13 5 -14 -3 -4 -5C0 -5.6 4 -5.4 7 -5z', ['#5CC47C', '#1C7A4A'], '#0E4529', .9), dict(d='M0 0L-9 0M0 0L-4 -3.6M0 0L-3 4M0 0L6 3.6', s='#A6E8B4', w=.6, o=.7)], x, y, z, t)
    water = [dict(d='M10 92C16 89 22 95 28 92C34 89 40 95 46 92C52 89 58 95 64 92C70 89 76 95 82 92C86 90 90 92 92 92', s='#4CB8E0', w=1.6, m='bob', p=0), dict(d='M24 98C30 95 36 100 42 98C48 95 54 100 60 98C66 95 72 100 78 98', s='#8FDCF5', w=1.2, m='bob', p=.4)]
    bud = put([dict(d='M0 0C2 10 -2 18 2 28', s='#2F8A55', w=1.8), ink('M0 2C-5 -2 -4 -9 0 -13C4 -9 5 -2 0 2z', ['#FFFFFF', '#FF9CC4'], '#B8527F', .9), ink('M0 2.4C-4 1 -5 -3 -4 -6C-2 -3 -1 -1 0 2.4C1 -1 2 -3 4 -6C5 -3 4 1 0 2.4z', '#4CB06C', '#0E4529', .7)], 92, 62, .84, 8, m='sway', q=[92, 84], p=0)
    drag = put([dict(d='M-2 0L10 0', s='#1C6E8F', w=1.5), dict(d=el(-3, 0, 1.6), f='#1C6E8F')], 24, 13, .9, -24) + [l for f in (1, -1) for l in put([ink(el(2, -5.6 * f, 1.8, 5.6) + el(5, -4.8 * f, 1.5, 4.8), '#C9F3FF', '#3B9DBF', .6)], 24, 13, .9, -24, m='glow', p=.3)]
    return [dict(d=ring(41), s=['#8FDCF5', '#2F8A55'], w=1.8)] + bud + water + pad(80, 87, 1.1, -8) + pad(46, 95, .9, 4) + pad(12, 78, .8, 10) + lily(24, 88, .98) + lily(66, 95, .62) + drag

def doyel():
    branch = [dict(d='M30 12C46 3 66 6 80 18C88 25 93 34 95 46M80 18C86 15 92 14 97 16', s='#3E2415', w=3.6), dict(d='M30 12C46 3 66 6 80 18C88 25 93 34 95 46M80 18C86 15 92 14 97 16', s='#8A5A36', w=2)]
    lv = ink(''.join(leaf((x, y), a, l, 3.2) for x, y, a, l in ((32, 11, 235, 11), (39, 8, 330, 10), (92, 33, 60, 11), (94, 42, 200, 11), (97, 16, 40, 10), (87, 25, 215, 9))), ['#7FD07A', '#23864A'], '#0F4A26', .8)
    bird = [ink('M10 4C17 1 24 -4 29 -10C25 -2 20 5 12 9z', ['#2C3550', '#10131F'], '#05070D', 1), dict(d='M13 6.6C18 4 22 .6 25 -3.4', s='#FFFFFF', w=1.6), ink('M-12 -8C-11 -15 -2 -16 1 -9C3 -4 10 -2 13 4C13 11 4 15 -3 12C-9 9 -12 0 -12 -8z', ['#2C3550', '#10131F'], '#05070D', 1.1), dict(d='M-7.6 4C-4 1 4 3 9 9C5 13 0 13.4 -3 12C-5.6 10.4 -7 7.6 -7.6 4z', f='#FFFFFF'),
            ink('M-3 -1C3 -2 10 1 13 6C6 8 -1 6 -3 -1z', ['#1D2338', '#05070D'], '#05070D', .8), dict(d='M0 1.4C4 1.6 8 3.4 10 5.4', s='#FFFFFF', w=1.8), ink('M-11.6 -10L-18 -8.6L-11.6 -6.8z', '#4A4F60', '#05070D', .7), dict(d=el(-6.6, -9.6, 1.7), f='#FFFFFF'), dict(d=el(-6.8, -9.6, 1), f='#05070D'), dict(d='M-1 12.6L-1.6 17M3 13L3.4 17', s='#4A3A30', w=1.2)]
    flowers = []
    for x, y, r in ((18, 84, 8), (31, 92.6, 6.4), (8.4, 71, 5.4)):   # shiuli: white petals, an orange middle
        flowers += [ink(flower((x, y), r, 6, 8, .62), ['#FFFFFF', '#FFF0E0'], '#D98A5A', .8), ink(el(x, y, r * .24), '#FF7A2A', '#B8480C', .6)]
    note = lambda x, y, z, p: move(put([dict(d='M-2 4L-2 -6L4 -7.6L4 2.4', s='#FFD23D', w=1.4), dict(d=el(-3.8, 4, 2, 1.5) + el(2.2, 2.4, 2, 1.5), f='#FFD23D')], x, y, z, -8), 'bob', p)
    return [dict(d=ring(41), s=['#5CC47C', '#0B7A4B'], w=1.6)] + branch + [lv, ink(leaf((14, 88), 215, 9, 3) + leaf((26, 95), 165, 8, 2.8), ['#7FD07A', '#23864A'], '#0F4A26', .7)] + flowers + put(bird, 62, -.5, .72, 6) + note(28, 0, .7, 0) + note(18, 16, .56, .4)

def boishakh():
    owl = [ink('M-14 13C-17 0 -16 -12 -13 -19C-8 -17 -4 -15 0 -15C4 -15 8 -17 13 -19C16 -12 17 0 14 13C6 18 -6 18 -14 13z', ['#FFD23D', '#F59A1C'], '#6B1E0A', 1.3), dict(d='M-13 -19C-9 -15 -4 -14 0 -9C4 -14 9 -15 13 -19C15 -13 15 -10 15 -8C10 -13 4 -10 0 -5C-4 -10 -10 -13 -15 -8C-15 -10 -15 -13 -13 -19z', f='#D9203A'),
           ink(el(-6.6, -2, 6, 6) + el(6.6, -2, 6, 6), '#FFFFFF', '#6B1E0A', 1), dict(d=el(-6.6, -2, 4, 4) + el(6.6, -2, 4, 4), f='#0B7A4B'), dict(d=el(-6.6, -2, 2.4) + el(6.6, -2, 2.4), f='#16110E'), dict(d=el(-7.4, -3, .8) + el(5.8, -3, .8), f='#FFFFFF'),
           ink('M0 0L3 5L0 9L-3 5z', '#F0601C', '#6B1E0A', .9), dict(d='M-11 9C-9 11 -7 11 -5 9.6M11 9C9 11 7 11 5 9.6M-4 13C-2 11.6 2 11.6 4 13', s='#D9203A', w=1.4), dict(d=el(-11.6, 5.6, 1) + el(11.6, 5.6, 1) + el(0, -12, 1.1), f='#FFFFFF')]
    colors = ['#D9203A', '#FFD23D', '#0B7A4B', '#F0601C', '#1C7FD0', '#E0388A']
    alpona = [dict(d=ring(43), s='#8E1428', w=7.4), dict(d=''.join(circle(pt(a, 45.4), .8) for a in range(0, 360, 9)), f='#FFF6E0')] + [dict(d=''.join(leaf(pt(a, 40.6), a, 5, 1.7) for a in range(k * 12, 360, 36)), f=c) for k, c in enumerate(('#FFD23D', '#FFF6E0', '#FF7A9C'))]
    fan = [ink(poly([pt(a, 14 if a % 30 else 15.6, (0, -6)) for a in range(0, 360, 15)]), ['#FF6A5C', '#C4162B'], '#5B0818', 1), dict(d=el(0, -6, 10.4), f='#FFD23D'), dict(d=''.join(leaf((0, -6), a, 9.6, 2.4) for a in range(0, 360, 45)), f='#0B7A4B'), ink(el(0, -6, 2.8), '#D9203A', '#5B0818', .6), dict(d='M0 9L0 24', s='#5B3410', w=3.4), dict(d='M0 9L0 24', s='#C98A4A', w=1.9)]
    return alpona + put(fan, 20, 82, .74, -132, m='sway', q=[29, 88], p=0) + put(owl, 77, 17, .86, 14)

def rickshawart():
    cols = ['#E0338A', '#FFC93D', '#1C8FD0', '#F0602C', '#1FA36A', '#8E54E9']
    hood = []
    for i in range(8):
        a, b = -84 + i * 21, -63 + i * 21
        A_, B_, C_, D_ = pt(a, 39.4), pt(a, 52), pt(b, 52), pt(b, 39.4); m1, m2 = pt((a + b) / 2, 54.6), pt((a + b) / 2, 36.6)
        hood.append(ink(f'M{P(A_)}L{P(B_)}Q{P(m1)} {P(C_)}L{P(D_)}Q{P(m2)} {P(A_)}z', cols[i % 6], '#3A1030', 1))
        mid = pt((a + b) / 2, 45.6); hood += [dict(d=flower(mid, 3.6, 6, a), f='#FFFFFF' if i % 2 else '#FFE9A0'), dict(d=circle(mid, 1.3), f='#D9203A')]
    trim = [dict(d=''.join(circle(pt(a, 39), 1.1) for a in range(-82, 84, 6)), f='#FFE27A', s='#8F5A12', w=.4)]
    tass = [l for x, c, p in ((5.4, '#E0338A', 0), (94.6, '#1C8FD0', .5)) for l in ({**k, 'm': 'sway', 'q': [x, 46], 'p': p} for k in [dict(d=f'M{x} 46L{x} 52', s='#FFC93D', w=1.4), ink(el(x, 53, 2.4), '#FFC93D', '#8F5A12', .7), ink(f'M{n(x-2)} 54.6L{n(x+2)} 54.6L{n(x+3.4)} 64L{n(x+1.2)} 62.4L{x} 65L{n(x-1.2)} 62.4L{n(x-3.4)} 64z', c, '#3A1030', .8)])]
    pea = [ink('M4 2C12 -2 20 0 26 6C20 7 12 10 4 8z', ['#1FB58A', '#0B6B8F'], '#083A4A', .9)] + [dict(d=el(x, y, 2.1, 1.7), f='#FFD23D', s='#083A4A', w=.5) for x, y in ((11, 2.6), (17, 3), (22, 5), (13, 6.6))] + [dict(d=el(x, y, .9), f='#1C4FD0') for x, y in ((11, 2.6), (17, 3), (22, 5), (13, 6.6))] + [ink('M-6 -14C-2 -15 0 -12 -1 -8C-1 -4 7 -2 7 4C7 10 -1 12 -5 8C-9 4 -5 -4 -6 -8L-10 -9.6L-7.4 -11.4C-7.4 -12.8 -7 -13.6 -6 -14z', ['#3FA8FF', '#1540B8'], '#081E5B', 1), dict(d=el(-4.6, -10.6, .9), f='#FFFFFF'), dict(d='M-4 -14.4L-5 -18M-3 -14.4L-2 -18M-3.4 -14.6L-3.4 -19', s='#1540B8', w=.8), dict(d=el(-5, -18.4, .9) + el(-2, -18.4, .9) + el(-3.4, -19.4, .9), f='#FFD23D')]
    base = [dict(d=arc(100, 260, 42), s='#3A1030', w=5), dict(d=arc(100, 260, 42), s=['#FFC93D', '#E0338A'], w=3)]
    lotus = lambda x, y, z: put([ink(''.join(put([dict(d='M0 0C-4 -4 -3 -9 0 -12C3 -9 4 -4 0 0z')], 0, 0, 1, a)[0]['d'] for a in (-70, 70, -35, 35, 0)), ['#FFB3D1', '#E0338A'], '#6B0F40', .8), ink(leaf((0, 0), 90, 10, 2.6) + leaf((0, 0), 270, 10, 2.6), '#1FA36A', '#083A25', .7)], x, y, z)
    return base + hood + trim + tass + lotus(76, 90, .9) + lotus(50, 98, .72) + put(pea, 22, 86, .8, -8)

def bijoy():
    pole = [dict(d='M78 44L78 0', s='#5B3410', w=3), dict(d='M78 44L78 0', s='#D9A35A', w=1.6), ink(el(78, -1, 2), '#FFD23D', '#8F5A12', .7)]
    flag = [ink('M78 2C70 -3 62 6 54 2C50 0 47 0 44 1L44 21C47 20 50 20 54 22C62 26 70 17 78 22z', ['#0E9A6C', '#006A4E'], '#003827', 1.1), dict(d=el(62.4, 12, 6.2), f='#F42A41'), dict(d='M73 1.4C71 6 71 14 73 19.4M53 2C51 8 51 15 53 21', s='#003827', w=.9, o=.35)]
    flag = [{**l, 'm': 'sway', 'q': [78, 12], 'p': 0} for l in flag]
    ribbon = [dict(d=arc(118, 246, 42.4), s='#003827', w=7.4), dict(d=arc(118, 246, 42.4), s='#0E8A60', w=5.6), dict(d=arc(118, 246, 42.4), s='#F42A41', w=2)]
    ends = [ink('M0 0L14 4L10 8L13 13L-2 7z', ['#0E9A6C', '#006A4E'], '#003827', 1)]
    lotus = []
    for a, l in ((-75, 12), (75, 12), (-50, 14), (50, 14), (-25, 15), (25, 15), (0, 16)): lotus += put([ink(f'M0 0C-4 -{n(l*.35)} -3.4 -{n(l*.75)} 0 -{l}C3.4 -{n(l*.75)} 4 -{n(l*.35)} 0 0z', ['#FF7A85', '#D9203A'], '#5B0818', .8)], 0, 0, 1, a)
    birds = ''.join(f'M{x-r} {y}Q{x-r/2} {y-r*.8} {x} {y}Q{x+r/2} {y-r*.8} {x+r} {y}' for x, y, r in ((14, 20, 5), (24, 10, 4), (8, 34, 3.4)))
    return ribbon + put(ends, 84, 71, .7, 60) + put(ends, 16, 70, .7, 120, True) + [dict(d=birds, s='#0E9A6C', w=1.6, m='bob', p=0)] + put(lotus, 50, 99, .9) + flag + pole + sparkles([(93, 30, 3.6), (95, 56, 2.6), (34, 3, 3)], '#FFD23D')

def ilish():
    fish = [ink('M20 0C26 -8 32 -11 36 -11C33 -4 33 4 37 10C31 9 25 6 20 1z', ['#C9D6E8', '#6F86A8'], '#22344F', 1), ink('M-2 -9C2 -15 8 -14 11 -7z', ['#C9D6E8', '#6F86A8'], '#22344F', .9), ink('M-26 1C-18 -10 0 -13 21 -1.4L21 2C6 12 -16 12 -26 1z', ['#FFFFFF', '#9DB4D2'], '#22344F', 1.2), dict(d='M-22 -2C-14 -9 2 -10.6 18 -2C4 -5 -12 -6 -22 -2z', f='#3F6FA8', o=.75),
            dict(d='M-15 -5.6C-12 -2 -12 4 -15 7', s='#22344F', w=1), dict(d='M-9 -3C-7 -1 -7 2 -9 4M-4 -4C-2 -1.6 -2 2.4 -4 5M1 -4C3 -1.6 3 2.4 1 5M6 -3.4C8 -1.4 8 2 6 4.4M11 -2C12.6 -.6 12.6 1.6 11 3', s='#7F98BC', w=.9), dict(d=el(-19.4, -.6, 2), f='#FFD23D', s='#22344F', w=.7), dict(d=el(-19.4, -.6, .9), f='#0E1626'), ink('M-6 7C-4 12 1 13 3 8z', '#F59AA8', '#22344F', .8)]
    def wavey(y, x0, x1, c, w, p): return dict(d=f'M{x0} {y}' + ''.join(f'Q{x+4} {y-5} {x+8} {y}Q{x+12} {y+4} {x+16} {y}' for x in range(x0, x1, 16)), s=c, w=w, m='bob', p=p)
    drops = [ink(f'M{x} {n(y-r*1.8)}C{n(x+r)} {y} {n(x+r)} {n(y+r)} {x} {n(y+r)}C{n(x-r)} {n(y+r)} {n(x-r)} {y} {x} {n(y-r*1.8)}z', ['#D6F4FF', '#4CB8E0'], '#1C6E9F', .6) for x, y, r in ((38, 16, 2.2), (96, 40, 2.4), (30, 8, 1.6), (92, 50, 1.7))]
    boat = [ink('M-15 0C-8 5 8 5 15 0C18 -3 20 -6 21 -9C16 -5 10 -3.6 0 -3.6C-10 -3.6 -16 -5 -21 -9C-20 -6 -18 -3 -15 0z', ['#A8652C', '#5B3410'], '#2A1504', 1), ink('M-6 -4C-6 -11 6 -11 6 -4z', ['#E8C27A', '#B8843A'], '#2A1504', .9), dict(d='M-3 -9L-3 -4M0 -9.6L0 -4M3 -9L3 -4', s='#7A5220', w=.7)]
    return [dict(d=ring(41), s=['#8FDCF5', '#1C6E9F'], w=1.8)] + move(put(boat, 24, 85, .8, 8), 'bob', .3) + [wavey(92, 8, 88, '#1C8FC4', 2.6, 0), wavey(97, 20, 76, '#8FDCF5', 1.8, .4)] + drops + put(fish, 72, 15, .84, 34, m='bob', p=.5)

# ---- Palestine (update 122), free
def palestine():
    """Only the flag, in the upper right corner: soft round corners, one gentle wave, no stick."""
    w, h, r, size, slant = 37, 25, 7, .92, math.radians(8)
    def at(q):                   # a spot on the flat flag, waved, turned and put in its corner
        u, v = q; v += 1.7 * math.sin(u / w * math.tau * .92 + .35)
        return 65 + size * (u * math.cos(slant) - v * math.sin(slant)), 4 + size * (u * math.sin(slant) + v * math.cos(slant))
    f2 = lambda q: f'{q[0]:.2f} {q[1]:.2f}'
    line = lambda a, b, k=14: [(a[0] + (b[0] - a[0]) * i / k, a[1] + (b[1] - a[1]) * i / k) for i in range(k + 1)]
    turn = lambda x, y, a0: [(x + r * math.cos(math.radians(a0 + i * 9)), y + r * math.sin(math.radians(a0 + i * 9))) for i in range(11)]
    shape = lambda pts: 'M' + 'L'.join(f2(at(q)) for q in pts) + 'z'
    top = turn(r, r, 180) + line((r, 0), (w - r, 0)) + turn(w - r, r, -90)
    low = turn(w - r, h - r, 0) + line((w - r, h), (r, h)) + turn(r, h - r, 90)
    # the outline as true curves: evenly spaced spots with a smooth line through them
    far = [0]; loop = [at(q) for q in top + low + top[:1]]
    for a, b in zip(loop, loop[1:]): far.append(far[-1] + math.dist(a, b))
    def spot(d):
        k = next(i for i in range(1, len(far)) if far[i] >= d - 1e-9); t = (d - far[k - 1]) / ((far[k] - far[k - 1]) or 1)
        return tuple(loop[k - 1][c] + (loop[k][c] - loop[k - 1][c]) * t for c in (0, 1))
    c = [spot(far[-1] * i / 36) for i in range(36)]
    bend = lambda a, b, d: (b[0] + (d[0] - a[0]) / 6, b[1] + (d[1] - a[1]) / 6)
    round_ = f'M{f2(c[0])}' + ''.join(f'C{f2(bend(c[i - 1], c[i], c[(i + 1) % 36]))} {f2(bend(c[(i + 2) % 36], c[(i + 1) % 36], c[i]))} {f2(c[(i + 1) % 36])}' for i in range(36)) + 'z'
    black, green = top + line((w, h / 3), (0, h / 3), 20), low + line((0, h * 2 / 3), (w, h * 2 / 3), 20)
    tip = 14; red = [q for q in turn(r, h - r, 90) + turn(r, r, 180) if abs(q[1] - h / 2) <= h / 2 * (1 - q[0] / tip)]
    red += [(tip - 1.9 + 1.2 * math.cos(math.radians(a)), h / 2 + 1.4 * math.sin(math.radians(a))) for a in range(-60, 61, 15)]
    # one soft light across the cloth: the colours run from corner to corner of the picture, so it needs many small steps
    def silk(dark, base, light):
        mix = lambda a, b, t: '#' + ''.join(f'{round(int(a[k:k+2], 16) * (1 - t) + int(b[k:k+2], 16) * t):02X}' for k in (1, 3, 5))
        waves = [math.sin((i / 40 - .36) * math.tau / .24) for i in range(41)]
        return [mix(base, light, v * .9) if v > 0 else mix(base, dark, -v * .8) for v in waves]
    flag = [dict(d=round_, s='#000000', w=3.3, o=.15), dict(d=round_, f=silk('#D9DEE4', '#F6F8FA', '#FFFFFF')), dict(d=shape(black), f=silk('#101012', '#1F1F23', '#3C3C44')),
            dict(d=shape(green), f=silk('#067A41', '#0E9F57', '#2FBF78')), dict(d=shape(red), f=silk('#C9201F', '#E8342F', '#FA5C52')), dict(d=round_, s='#FFFFFF', w=1.5)]
    return move(flag, 'bob', 0)

SETS = {'Anime': dict(sakuragirl=sakuragirl, magicgirl=magicgirl, catgirl=catgirl, foxspirit=foxspirit, manga=manga, katana=katana),
        'Dark': dict(moongirl=moongirl, blackrose=blackrose, batnight=batnight, ghosts=ghosts),
        'Bangladesh': dict(shapla=shapla, doyel=doyel, boishakh=boishakh, rickshawart=rickshawart, bijoy=bijoy, ilish=ilish)}

# ---- cover effects with a drawing (update 115): each thing that falls, floats or flies is drawn from the layers with the
# same g (0, 1, 2...). How they move is the item's style: petals (fall and turn), drift (fall, swinging), rise, fly (across, wings flapping), hover (swing in one place).
def pieces(*groups): return [{**l, **({'g': i} if i else {})} for i, g in enumerate(groups) for l in g]
def flakes():
    def flake(r, w): return [dict(d=''.join(put([dict(d=f'M0 0L0 -{r}M0 -{n(r*.55)}L-{n(r*.28)} -{n(r*.8)}M0 -{n(r*.55)}L{n(r*.28)} -{n(r*.8)}')], 50, 50, 1, a)[0]['d'] for a in range(0, 360, 60)), s='#FFFFFF', w=w)]
    return pieces(flake(44, 7), [dict(d=el(50, 50, 22), f='#FFFFFF', o=.85)], flake(34, 6))
def kite(a, b):
    return [dict(d='M50 74C44 82 56 88 48 98', s='#FFF6E0', w=2.4), dict(d='M42 84L52 82L46 90zM54 92L44 94L52 100z', f=b), ink('M50 2L88 40L50 76L12 40z', a, '#2A1A10', 3), dict(d='M50 2L69 21L50 40L31 21zM50 40L69 58L50 76L31 58z', f=b), dict(d='M50 2L50 76M12 40L88 40', s='#2A1A10', w=2)]
def sakurafx(): return pieces(petal(50, 50, 8, 20), petal(50, 50, 6.4, -50, '#FFD0E0'), blossom(50, 50, 42))
def heartsfx(): return pieces(*[put([ink(HEART, [a, b], '#A82A66', .5), dict(d='M-5 -4.6C-4.6 -6.4 -3.4 -6.8 -2.4 -6.6', s='#FFFFFF', w=1, o=.8)], 50, 56, 6) for a, b in (('#FF9CCB', '#F0509A'), ('#E3B5FF', '#A45BEA'))], [dict(d=star((50, 50), 40), f='#FFF0A8')])
def batsfx():
    b = [{k: v for k, v in l.items() if k not in 'mpq'} for l in bat(50, 54, 2.8, 0, ('#A08CF0', '#5A49B0'), '#1D1440', '#FFD75A')]
    return pieces(b)
def shaplafx():
    pet = put([ink('M0 14C-8 6 -7 -8 0 -15C7 -8 8 6 0 14z', ['#FFFFFF', '#FF9CC4'], '#B8527F', .6)], 50, 50, 2.8)
    lily = []
    for a, l in ((-72, 34), (72, 34), (-45, 40), (45, 40), (-20, 42), (20, 42), (0, 44)): lily += put([ink(f'M0 0C-11 -{n(l*.35)} -9 -{n(l*.75)} 0 -{l}C9 -{n(l*.75)} 11 -{n(l*.35)} 0 0z', ['#FFFFFF', '#FF9CC4'], '#B8527F', 1.8)], 50, 74, 1, a)
    return pieces(pet, lily, put(pet, 100, 0, .8, 90))
def krishnafx():
    p1 = put([ink('M0 14C-13 6 -13 -8 -5 -14C-2 -12 2 -12 5 -14C13 -8 13 6 0 14z', ['#FF7A3D', '#D91E2B'], '#7A0E14', .6), dict(d='M0 11L0 -8M0 6L-5 -4M0 6L5 -4', s='#FFC94D', w=.8)], 50, 50, 2.7)
    return pieces(p1, [ink(leaf((50, 92), 0, 84, 17), ['#A8E063', '#2F9A4A'], '#1D6230', 2), dict(d='M50 88L50 16', s='#1D6230', w=1.6)], put(p1, 10, 10, .8, 0))
def kitesfx(): return pieces(kite('#F0304A', '#FFD23D'), kite('#0E9A6C', '#FFF6E0'), kite('#8E54E9', '#FF9CCB'))
# ---- update 121: cool and neutral effects. Four new movements: glide (straight across), dash (fast streaks, down to the left),
# flash (pops up in place) and drop (straight down).
def px(rows, colors, size=None):
    """Pixel art: one letter per square, one path per colour."""
    h, w = len(rows), max(map(len, rows)); q = size or 92 / max(h, w); x0, y0 = 50 - w * q / 2, 50 - h * q / 2
    return [dict(d=''.join(f'M{n(x0 + x * q)} {n(y0 + y * q)}h{n(q + .3)}v{n(q + .3)}h-{n(q + .3)}z' for y, r in enumerate(rows) for x, c in enumerate(r) if c == k), f=v) for k, v in colors.items()]
def flame(a, b, inner):
    return [ink('M50 96C22 96 14 74 24 56C30 45 36 42 36 24C50 32 52 42 52 50C58 46 60 38 59 30C76 44 88 62 80 80C76 90 66 96 50 96z', [a, b], b, 1), dict(d='M50 94C36 94 33 80 40 70C45 63 48 62 48 54C58 62 68 74 63 85C61 91 56 94 50 94z', f=inner)]
def spark(c): return [dict(d='M50 14C58 34 62 40 62 52A12 12 0 0 1 38 52C38 40 42 34 50 14z', f=c), dict(d=el(50, 54, 5), f='#FFFFFF', o=.8)]
def embersfx(): return pieces(flame('#FFC23D', '#F0421A', '#FFF0A0'), spark('#FF8A2A'), spark('#FFC94D'))
def bluefirefx(): return pieces(flame('#5CE1FF', '#2B4BFF', '#E6FBFF'), spark('#4DA8FF'), spark('#9BE8FF'))
def bolt(a, b, d='M60 2L22 54L46 54L34 98L80 38L54 38L70 2z'): return [dict(d=d, s=a, w=12, o=.28), ink(d, ['#FFFFFF', a], b, 3)]
def lightningfx(): return pieces(bolt('#FFE14D', '#E08A00'), bolt('#7FD8FF', '#2467D8', 'M44 2L62 34L48 40L70 66L54 70L60 98L36 64L50 58L30 38L44 32z'), bolt('#C9A6FF', '#6A3FE0'))
def meteorfx():
    def m(a, b, r, tail): return [dict(d=f'M{n(24-r*.7)} {n(76-r*.7)}L{tail} {100-tail}L{n(24+r*.7)} {n(76+r*.7)}z', f=[b, a, '#FFFFFF'], o=.55), dict(d=f'M24 76L{tail-14} {114-tail}', s='#FFFFFF', w=2.4, o=.9), dict(d=el(24, 76, r + 5), f=a, o=.35), dict(d=el(24, 76, r), f='#FFFFFF')]
    return pieces(m('#8FD0FF', '#2B4BFF', 7, 96), m('#FFB06A', '#E0421A', 9, 88), m('#D9C2FF', '#6A3FE0', 6, 94))
def spacefx():
    saturn = [dict(d='M8 62C2 72 40 62 66 46C92 30 102 14 88 18', s='#8A5A2B', w=1), ink(el(50, 50, 27), ['#FFD08A', '#D9793A'], '#5E3210', 2.4), dict(d='M26 42C40 50 60 46 74 36M25 56C42 63 62 58 76 46', s='#B85E24', w=4, o=.6), dict(d='M25 60C2 78 12 80 42 66C76 50 100 26 76 32', s='#3B2412', w=8), dict(d='M25 60C2 78 12 80 42 66C76 50 100 26 76 32', s='#FFE7B8', w=5)]
    earth = [ink(el(50, 50, 32), ['#7FD8FF', '#2467D8'], '#123A7A', 2.4), dict(d='M30 32C38 22 50 24 52 32C52 40 42 38 40 46C36 52 26 46 30 32zM58 50C66 42 80 46 78 56C76 66 66 74 60 70C54 64 60 58 58 50zM36 64C42 62 48 68 44 74C38 76 34 70 36 64z', f='#4FC46A'), dict(d='M28 38C32 28 40 22 48 21', s='#FFFFFF', w=3, o=.6)]
    ufo = [dict(d='M34 62L18 98L82 98L66 62z', f=['#B7FFCB', '#3DF5A0'], o=.35), ink('M32 44C32 18 68 18 68 44z', ['#E6FBFF', '#7FD8FF'], '#1C3A5E', 2.4), ink(el(50, 50, 40, 14), ['#C9D2E3', '#6B7690'], '#232B3E', 2.4), dict(d=el(26, 51, 4) + el(42, 56, 4) + el(58, 56, 4) + el(74, 51, 4), f='#FFE14D')]
    moon = [ink('M62 14A38 38 0 1 0 88 66A30 30 0 0 1 62 14z', ['#FFF6D0', '#D9C27A'], '#7A6530', 2.4), dict(d=el(36, 58, 5) + el(50, 74, 4) + el(38, 38, 3), f='#B89F58', o=.7)]
    return pieces(saturn, ufo, earth, moon)
def rocketfx():
    # flying to the right
    r = [ink('M20 40L2 50L20 60z', ['#FFF0A0', '#F0421A'], '#B33A0A', 1.6), dict(d='M20 45L9 50L20 55z', f='#FFFFFF'), ink('M36 36L20 18L48 30zM36 64L20 82L48 70z', ['#FF5A4D', '#B3122E'], '#5A0A18', 2.4), ink('M20 38C44 26 74 30 96 50C74 70 44 74 20 62z', ['#FFFFFF', '#AEB8CC'], '#2A3348', 2.6), ink('M76 34C84 38 90 44 96 50C90 56 84 62 76 66C80 56 80 44 76 34z', ['#FF5A4D', '#C4162B'], '#5A0A18', 2), ink(el(60, 50, 8), ['#BFF0FF', '#2B8BD9'], '#2A3348', 2.6), dict(d='M30 50L42 50', s='#5A0A18', w=4)]
    return pieces(r)
def racefx():
    def car(a, b, line):
        return [dict(d='M2 40L16 40M-6 54L12 54M0 66L10 66', s='#FFFFFF', w=2.4, o=.55), ink('M10 34L22 34L24 46L16 48z', a, line, 2), ink('M14 62C14 48 26 46 38 44L52 32C64 30 72 36 76 46C88 48 98 52 98 62z', [a, b], line, 2.6), ink('M44 44L54 35C62 34 67 38 70 45z', ['#D8F4FF', '#4A8BB8'], line, 1.8), dict(d='M24 54L92 54', s='#FFFFFF', w=3), *[l for x in (32, 78) for l in (ink(el(x, 63, 10), '#1A1D26', '#05070C', 2), dict(d=el(x, 63, 4.4), f='#C9D2E3'))]]
    return pieces(car('#FF4D3D', '#B3122E', '#3A0610'), car('#3D9BFF', '#1C3FB8', '#0A1640'), car('#FFD23D', '#E08A00', '#4A2A00'))
def codefx():
    zero, one = [' ### ', '#   #', '#  ##', '# # #', '##  #', '#   #', ' ### '], ['  #  ', ' ##  ', '# #  ', '  #  ', '  #  ', '  #  ', '#####']
    a, b, c = [' #  ', '#   ', '#   ', '#   ', ' #  '], ['####', '   #', '  # ', ' #  ', ' #  '], ['# # ', '####', '# # ', '####', '# # ']
    g = lambda rows, col, o=1: [dict(l, o=o) for l in px(rows, {'#': col}, 12)]
    return pieces(g(zero, '#3DF58A'), g(one, '#B7FFD2'), g(b, '#1FB65E', .85), g(one, '#1FB65E', .8), g(c, '#3DF58A', .9), g(zero, '#0F8A45', .9))
def pixelfx():
    heart = px([' oo oo ', 'orrorro', 'owrrrro', 'orrrrro', ' orrro ', '  oro  ', '   o   '], dict(o='#3A0610', r='#F0304A', w='#FFFFFF'))
    coin = px(['  oooo  ', ' oyyyyo ', 'oywyyyyo', 'oywyydyo', 'oywyydyo', 'oyyyydyo', ' oyddyo ', '  oooo  '], dict(o='#5A3200', y='#FFD23D', w='#FFF6C8', d='#E08A00'))
    sword = px(['       ooo', '      obwo', '     obwo ', '    obwo  ', ' o obwo   ', ' oobwo    ', '  ogo     ', ' obogo    ', 'obo  oo   ', 'oo        '], dict(o='#101828', b='#5CC8FF', w='#E6FBFF', g='#FFD23D'))
    gem = px(['  ooooo  ', ' owbbbdo ', 'owbbbbbdo', 'obbbbbddo', ' obbbddo ', '  obddo  ', '   odo   ', '    o    '], dict(o='#0A3A2E', w='#FFFFFF', b='#3DF5B0', d='#12A878'))
    return pieces(heart, sword, coin, gem)
def slashfx():
    def cut(a, b, flip=False):
        d = 'M96 4C76 40 44 72 4 96C36 78 80 46 96 4z' if not flip else 'M4 4C24 40 56 72 96 96C64 78 20 46 4 4z'
        return [dict(d=d, s=a, w=9, o=.35), dict(d=d, f=['#FFFFFF', b], s=a, w=2.4), dict(d='M66 58L74 66M40 70L46 80M74 34L84 38' if not flip else 'M34 58L26 66M60 70L54 80M26 34L16 38', s='#FFFFFF', w=2.6)]
    return pieces(cut('#FF3D55', '#FFC2C8'), cut('#5CC8FF', '#D8F4FF', True), cut('#B58CFF', '#EDE2FF'))
def dragonfx():
    # flying to the right; the wings are what makes the flapping show
    d = [ink('M34 60C22 66 14 60 4 68C10 56 20 54 30 52z', ['#3FBF8A', '#0E5A44'], '#052A20', 2), ink('M46 52C40 30 26 14 8 8C14 18 14 24 12 30C18 30 22 34 22 40C28 38 34 42 36 48z', ['#7CF0B8', '#127A58'], '#052A20', 2.2), ink('M28 54C40 46 56 48 66 44C70 36 78 32 86 36L96 44C94 50 86 50 80 50C76 58 66 68 50 68C40 68 30 62 28 54z', ['#5CDDA0', '#0E6A50'], '#052A20', 2.4), ink('M56 50C54 28 62 12 78 4C74 14 78 20 78 26C72 28 70 34 70 42z', ['#9BFFD0', '#1A9A70'], '#052A20', 2.2), ink('M76 34L70 22L82 32z', '#FFE7A8', '#052A20', 1.6), dict(d=el(85, 41, 2.4), f='#FFE14D'), dict(d='M46 62C54 64 64 60 70 54', s='#FFE7A8', w=3.4)]
    return pieces(d, [dict(l, **({'f': {'#7CF0B8': ['#FF9A6A', '#B3122E'], '#5CDDA0': ['#FF6A4D', '#8A0E1E'], '#9BFFD0': ['#FFC28A', '#D9381E'], '#3FBF8A': ['#E0421A', '#6A0A14']}.get(l['f'][0], l['f'])} if isinstance(l.get('f'), list) else {}), **({'s': '#2A0408'} if l.get('s') == '#052A20' else {})) for l in d])
def ravenfx():
    r = [ink('M20 58L2 62L8 68L4 74L24 68z', '#171B26', '#6B7690', 1.4), ink('M48 54C40 30 28 16 10 10C16 18 14 22 18 28C16 32 22 36 22 42C28 44 30 52 38 58z', ['#39425A', '#0C0F18'], '#7A86A3', 1.6), ink('M18 62C32 50 54 50 68 46C72 38 84 38 88 44L99 49L88 52C82 62 62 72 44 72C32 72 24 68 18 62z', ['#2A3144', '#080A10'], '#7A86A3', 1.6), ink('M50 54C48 32 58 16 76 6C74 14 78 18 76 24C80 30 72 36 72 44C66 50 58 56 50 54z', ['#4A556F', '#10141F'], '#7A86A3', 1.6), dict(d=el(83, 45, 2.4), f='#FF3D55')]
    return pieces(r)
def skullfx():
    def sk(a, b, eye): return [ink('M50 8C22 8 12 28 14 48C15 58 24 62 26 68L28 84L72 84L74 68C76 62 85 58 86 48C88 28 78 8 50 8z', [a, b], '#1B1626', 3), dict(d=el(34, 48, 10, 11) + el(66, 48, 10, 11), f='#1B1626'), dict(d=el(35, 49, 4) + el(65, 49, 4), f=eye), dict(d='M50 58L44 68L56 68z', f='#1B1626'), dict(d='M40 74L40 84M50 74L50 84M60 74L60 84', s='#1B1626', w=3)]
    return pieces(sk('#FFFFFF', '#B9BED0', '#FF3D55'), sk('#EDE6FF', '#9C8FC8', '#7FE3FF'))
def cricketfx():
    ball = [ink(el(50, 50, 30), ['#FF5A4D', '#8A0E1E'], '#3A0610', 3), dict(d='M36 24C48 40 48 60 36 76M44 22C56 40 56 60 44 78', s='#FFE7D6', w=2.4), dict(d='M37 34L45 31M42 46L51 45M42 56L51 57M36 68L45 70', s='#FFE7D6', w=2)]
    bat = put([ink('M-3.4 -44L3.4 -44L3.4 -16L-3.4 -16z', '#1FA36A', '#06301E', 2.4), ink('M-9 -16C-9 -20 9 -20 9 -16L10 36C10 46 -10 46 -10 36z', ['#FFE3B0', '#C98A3D'], '#5A3410', 2.6), dict(d='M0 -12L0 38', s='#A86A28', w=2), dict(d='M-3.4 -36L3.4 -34M-3.4 -28L3.4 -26', s='#FFFFFF', w=1.6)], 50, 50, 1, 32)
    stumps = [ink('M24 24L32 24L32 94L24 94zM46 24L54 24L54 94L46 94zM68 24L76 24L76 94L68 94z', ['#FFE3B0', '#C98A3D'], '#5A3410', 2.4), ink('M22 16L48 16L48 23L22 23zM52 16L78 16L78 23L52 23z', '#F0304A', '#5A0A18', 2)]
    return pieces(ball, bat, stumps)
def footballfx():
    pent = lambda c, r, t=0: poly([pt(a + t, r, c) for a in range(0, 360, 72)])
    ball = [ink(el(50, 50, 40), ['#FFFFFF', '#C3CAD8'], '#141824', 3.4), dict(d=pent((50, 50), 14), f='#141824'), dict(d=''.join('M' + P(pt(a, 14)) + 'L' + P(pt(a, 28)) for a in range(0, 360, 72)), s='#141824', w=3), dict(d=''.join(f'M{P(pt(a - 13, 39))}L{P(pt(a - 11, 30))}L{P(pt(a, 26))}L{P(pt(a + 11, 30))}L{P(pt(a + 13, 39))}A40 40 0 0 0 {P(pt(a - 13, 39))}z' for a in range(0, 360, 72)), f='#141824')]
    return pieces(ball)
def musicfx():
    def note(a, b, line): return [ink('M40 22L82 12L82 66A13 10 0 1 1 74 57L74 32L48 38L48 78A13 10 0 1 1 40 69z', [a, b], line, 2.6)]
    one = [ink('M46 10C52 26 74 26 74 46C74 54 70 58 68 62C70 46 58 42 54 40L54 78A15 12 0 1 1 46 68z', ['#7FF0E0', '#1C9AA8'], '#0A4048', 2.6)]
    return pieces(note('#FFE14D', '#F07A12', '#5A2A00'), one, note('#C9A6FF', '#6A3FE0', '#24104F'))
def planesfx():
    def plane(a, b, line): return [dict(d='M-8 74C6 80 12 66 22 62', s='#FFFFFF', w=2, o=.5), ink('M98 34L14 40L40 56z', a, line, 2.2), ink('M98 34L40 56L46 82L58 63z', b, line, 2.2), ink('M98 34L58 63L78 74z', a, line, 2.2)]
    return pieces(plane('#FFFFFF', '#B9C6DD', '#3A4866'), plane('#BFE9FF', '#5CA8E0', '#17406A'), plane('#FFE9A8', '#E8B04A', '#6A4608'))
def leaffx():
    maple = 'M50 6L57 22L68 16L66 34L84 30L79 42L94 50L74 60L78 70L56 68L50 78L44 68L22 70L26 60L6 50L21 42L16 30L34 34L32 16L43 22z'
    def lf(a, b, line): return [ink(maple, [a, b], line, 2.6), dict(d='M50 20L50 96M50 60L30 44M50 60L70 44', s=line, w=2.6)]
    return pieces(lf('#FFC23D', '#E0561A', '#6A2408'), lf('#FF7A3D', '#B3202E', '#4F0A12'), lf('#FFE07A', '#D9931E', '#6A4208'))
def bubblefx():
    def bb(r, a, b): return [dict(d=el(50, 50, r), f=[a, b], o=.22), dict(d=el(50, 50, r), s=['#FFFFFF', a, b], w=3.4), dict(d=f'M{n(50 - r * .62)} {n(50 - r * .16)}A{n(r * .7)} {n(r * .7)} 0 0 1 {n(50 - r * .1)} {n(50 - r * .66)}', s='#FFFFFF', w=5), dict(d=el(50 + r * .4, 50 + r * .45, r * .1), f='#FFFFFF', o=.8)]
    return pieces(bb(42, '#8FE8FF', '#C9A6FF'), bb(28, '#B7FFD2', '#7FD8FF'), bb(34, '#FFD0E0', '#8FE8FF'))
def glitchfx():
    def gl(bars): return [dict(d=''.join(f'M{x} {y}h{w}v{h}h-{w}z' for x, y, w, h in b), f=c, o=o) for c, o, b in bars]
    return pieces(gl([('#FF2E63', .9, [(4, 20, 60, 8), (30, 62, 58, 6)]), ('#22E5F0', .9, [(16, 28, 72, 7), (8, 68, 50, 8)]), ('#FFFFFF', .95, [(12, 40, 78, 10)])]), gl([('#22E5F0', .9, [(10, 34, 30, 30)]), ('#FF2E63', .9, [(18, 40, 30, 30)]), ('#FFFFFF', .95, [(52, 30, 34, 7), (58, 60, 24, 5)])]), gl([('#7CF56A', .9, [(0, 48, 96, 5)]), ('#FFFFFF', .9, [(20, 38, 40, 6)]), ('#B58CFF', .9, [(40, 58, 52, 7)])]))
def tigerfx():
    # three claw marks that light up
    def claws(a, b): return [dict(d=''.join(f'M{26 + x} {10 + y}C{34 + x} {36 + y} {30 + x} {62 + y} {14 + x} {88 + y}C{22 + x} {62 + y} {22 + x} {36 + y} {26 + x} {10 + y}z' for x, y in ((0, 6), (24, 0), (48, 6))), f=['#FFFFFF', a], s=b, w=3)]
    return pieces(claws('#FF9A2A', '#B3400A'), claws('#FF4D5E', '#7A0A18'))
COOL = dict(embers=embersfx, bluefire=bluefirefx, lightning=lightningfx, meteors=meteorfx, spacetrip=spacefx, rockets=rocketfx, racing=racefx, coderain=codefx, pixelquest=pixelfx, slashes=slashfx,
            dragons=dragonfx, ravens=ravenfx, skulls=skullfx, claws=tigerfx, glitchfx=glitchfx, cricketrain=cricketfx, football=footballfx, music=musicfx, paperplanes=planesfx, autumn=leaffx, bubbles=bubblefx)
EFFECTS = dict(sakurafall=sakurafx, magichearts=heartsfx, batflight=batsfx, snowfall=flakes, kites=kitesfx, shaplafall=shaplafx, krishnafall=krishnafx, **COOL)

FRAMES = dict(sunrise=sunrise, river=river, leaf=leaf_frame, shiuli=shiuli, krishnachura=krishnachura, nakshi=nakshi, aurora=aurora, firefly=firefly, bloom=bloom, ember=ember, neon=neon)
# name in the shop, price, and the two colours apps from before update 111 draw instead (a plain ring)
SHOP = dict(santahat=('Santa hat', 180, '#FF6B6B,#C4162B'), sleepycat=('Sleepy cat', 240, '#FFD9A6,#E8812A'), crown=('Crown', 300, '#FFE27A,#D98A12'),
            headset=('Gamer cat', 260, '#8E7BFF,#3DF5E0'), kitty=('Kitty', 220, '#FFD3E4,#F58BB4'), tiger=('Tiger', 260, '#FFC04D,#F07A12'), bunny=('Bunny', 200, '#D9CCFF,#A48BEA'),
            strawberry=('Strawberries', 200, '#FF7A85,#2F9A4A'), moonlit=('Moonlight', 240, '#FFF3B8,#6C7BFF'), butterfly=('Butterflies', 260, '#C9B6FF,#6FD6E8'),
            party=('Party', 160, '#FFD84D,#FF6FAE'), angel=('Angel', 280, '#FFFFFF,#B9CCFF'), devil=('Little devil', 280, '#FF6A5C,#B3122E'), cricket=('Cricket', 180, '#1FA36A,#F0304A'))
# (id, kind, name in the shop, price, style, colours) by collection; frames take theirs from SETS, effects from EFFECTS
MORE = {
'Anime': [('sakuragirl', 'frame', 'Sakura girl', 300, 'ring', '#FFB3D1,#F0689F'), ('magicgirl', 'frame', 'Magic girl', 320, 'ring', '#FFE9A0,#C58BFF'), ('catgirl', 'frame', 'Cat girl', 320, 'ring', '#4B4470,#C9A6FF'),
  ('foxspirit', 'frame', 'Fox spirit', 280, 'ring', '#FF7A66,#D92B3A'), ('manga', 'frame', 'Manga', 200, 'ring', '#141414,#FFFFFF'), ('katana', 'frame', 'Katana', 260, 'ring', '#C22A3F,#3A0E1A'),
  ('mangafont', 'font', 'Manga', 100, 'bangers', ''), ('cherryfont', 'font', 'Cherry', 100, 'cherrybomb', ''), ('jellyfont', 'font', 'Jelly', 100, 'chicle', ''),
  ('sakurapink', 'name', 'Sakura', 120, 'gradient', '#C2266E,#9C3FC4,#FF9CC9,#FFD6E8'), ('magicalname', 'name', 'Magical', 200, 'shine', '#C2266E,#6A3FE0,#1565D8,#FFA6D6,#D3B5FF,#9FE3FF'), ('neoncity', 'name', 'Neon city', 200, 'shine', '#B0128F,#1257C9,#FF5FC4,#3DF5F5'),
  ('cherrysky', 'profile', 'Cherry sky', 150, '', '#FF8FC0,#7FB8FF'), ('neonnight', 'profile', 'Neon night', 150, '', '#FF2E9A,#1FB6F9'), ('magicdream', 'profile', 'Magic dream', 150, '', '#A56BFF,#FF8FD6'),
  ('sakurafall', 'effect', 'Sakura', 240, 'petals', '#FFB3D1,#FF8CBF,#FFE0EC'), ('magichearts', 'effect', 'Magic hearts', 240, 'rise', '#FF9CCB,#C58BFF'),
  ('sakurachat', 'theme', 'Sakura', 50, '', '#D9508A,#8F55CF'), ('neonchat', 'theme', 'Neon city', 50, '', '#C4268F,#2467D8')],
'Dark': [('moongirl', 'frame', 'Moon girl', 320, 'ring', '#8E7BFF,#2B2560'), ('blackrose', 'frame', 'Black rose', 260, 'ring', '#A81838,#16291F'), ('batnight', 'frame', 'Bat night', 280, 'ring', '#6A5AA8,#1C1636'), ('ghosts', 'frame', 'Little ghosts', 240, 'ring', '#FFFFFF,#8E7BFF'),
  ('gothicfont', 'font', 'Gothic', 100, 'grenze', ''), ('fangfont', 'font', 'Fang', 100, 'newrocker', ''), ('glitchfont', 'font', 'Glitch', 120, 'rubikglitch', ''),
  ('smoke', 'name', 'Smoke', 120, 'gradient', '#2B2F36,#7A828E,#8D96A3,#F1F3F5'), ('bloodmoon', 'name', 'Blood moon', 200, 'shine', '#5C0A14,#C2182B,#FF4D5E,#FFB0A0'), ('voidname', 'name', 'Void', 200, 'shine', '#2A1B4D,#6A3FE0,#8E6BFF,#E0D4FF'),
  ('midnight', 'profile', 'Midnight', 150, '', '#1C2350,#3A1C5A'), ('darkrose', 'profile', 'Dark rose', 150, '', '#4A0A1E,#8A1538'), ('fog', 'profile', 'Fog', 150, '', '#39424F,#69768A'),
  ('batflight', 'effect', 'Bats', 240, 'fly', '#A08CF0,#5A49B0'), ('wisps', 'effect', 'Wisps', 220, 'bugs', '#B79BFF,#7FE3FF,#FF8CBF'),
  ('midnightchat', 'theme', 'Midnight', 50, '', '#3A4480,#1D2040'), ('darkrosechat', 'theme', 'Dark rose', 50, '', '#8A1A3E,#3A0A1C'), ('smokechat', 'theme', 'Smoke', 50, '', '#555C6B,#2C303A')],
'Bangladesh': [('shapla', 'frame', 'Shapla', 260, 'ring', '#FF9CC4,#2F8A55'), ('doyel', 'frame', 'Doyel', 260, 'ring', '#5CC47C,#0B7A4B'), ('boishakh', 'frame', 'Boishakh', 280, 'ring', '#D9203A,#FFD23D'), ('rickshawart', 'frame', 'Rickshaw art', 300, 'ring', '#E0338A,#FFC93D'), ('bijoy', 'frame', 'Bijoy', 200, 'ring', '#006A4E,#F42A41'), ('ilish', 'frame', 'Ilish', 240, 'ring', '#8FDCF5,#1C6E9F'),
  ('galadafont', 'font', 'Baul', 120, 'galada', ''), ('atmafont', 'font', 'Adda', 120, 'atma', ''),
  ('redgreen', 'name', 'Red and green', 120, 'gradient', '#006A4E,#D81F35,#3FD69B,#FF7384'), ('sonarbangla', 'name', 'Sonar Bangla', 200, 'shine', '#8A5A00,#0B7A4B,#FFD75A,#7FE8A8'), ('riksha', 'name', 'Rickshaw', 200, 'shine', '#C2266E,#C2560C,#1565D8,#FF7EC0,#FFC44D,#6CC8FF'),
  ('bijoytheme', 'profile', 'Bijoy', 150, '', '#006A4E,#E02A40'), ('sundarban', 'profile', 'Sundarban', 150, '', '#1F6B3E,#C79A2E'), ('shaplapond', 'profile', 'Shapla pond', 150, '', '#E86AA6,#1E8F8A'), ('jamdani', 'profile', 'Jamdani', 150, '', '#8A1538,#D9A441'),
  ('kites', 'effect', 'Kites', 240, 'hover', '#F0304A,#FFD23D'), ('shaplafall', 'effect', 'Shapla petals', 240, 'drift', '#FF9CC4,#FFFFFF'), ('krishnafall', 'effect', 'Krishnachura', 240, 'petals', '#FF5A2A,#D91E2B,#8FD05A'),
  ('bijoychat', 'theme', 'Bijoy', 50, '', '#00734F,#B8243A'), ('sundarbanchat', 'theme', 'Sundarban', 50, '', '#2F7A45,#7A5A1A'), ('jamdanichat', 'theme', 'Jamdani', 50, '', '#9A1F48,#A8711C')],
'Fun': [('pixelfont', 'font', 'Pixelated', 100, 'pixelify', ''), ('arcadefont', 'font', 'Arcade', 120, 'pressstart', ''), ('modernfont', 'font', 'Modern', 100, 'museo', ''), ('neonfont', 'font', 'Neon sign', 120, 'monoton', ''),
  ('snowfall', 'effect', 'Snowfall', 220, 'drift', '#FFFFFF')]}
ALL = {**FRAMES, **THINGS, **{k: v for x in SETS.values() for k, v in x.items()}}

def svg(layers):
    out, defs = '', ''
    for i, l in enumerate(layers):
        def col(v, k):
            nonlocal defs
            if not isinstance(v, list): return v
            defs += f'<linearGradient id="{k}{i}" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="100" y2="100">' + ''.join(f'<stop offset="{j/(len(v)-1)}" stop-color="{c}"/>' for j, c in enumerate(v)) + '</linearGradient>'
            return f'url(#{k}{i})'
        out += f'<path d="{l["d"]}" fill="{col(l["f"], "f") if "f" in l else "none"}"' + (f' stroke="{col(l["s"], "s")}" stroke-width="{l["w"]}" stroke-linecap="{"butt" if l.get("c") == 0 else "round"}" stroke-linejoin="round"' if 's' in l else '') + f' opacity="{l.get("o", 1)}"/>'
    return defs, out

# update 121 (--effects): (id, name in the shop, price, style, colours), by collection and place
PALESTINE = ('palestine', 'Palestine', '#0B9A54,#E5322D')   # update 122, free (--palestine)
FX121 = {
('Cool', -500): [('lightning', 'Lightning', 280, 'flash', '#FFE14D,#7FD8FF'), ('dragons', 'Dragons', 320, 'fly', '#5CDDA0,#FF6A4D'), ('meteors', 'Meteor shower', 280, 'dash', '#8FD0FF,#FFB06A'), ('embers', 'Fire', 240, 'rise', '#FFC23D,#F0421A'),
  ('coderain', 'Code rain', 260, 'drop', '#3DF58A,#1FB65E'), ('slashes', 'Blade cuts', 280, 'flash', '#FF3D55,#5CC8FF'), ('racing', 'Street race', 280, 'glide', '#FF4D3D,#3D9BFF'), ('pixelquest', 'Pixel quest', 260, 'rise', '#F0304A,#5CC8FF'),
  ('spacetrip', 'Space trip', 260, 'hover', '#FFD08A,#7FD8FF'), ('rockets', 'Rockets', 260, 'glide', '#FFFFFF,#FF5A4D'), ('bluefire', 'Blue fire', 260, 'rise', '#5CE1FF,#2B4BFF'), ('claws', 'Tiger claws', 260, 'flash', '#FF9A2A,#FF4D5E'), ('glitchfx', 'Glitch', 240, 'flash', '#FF2E63,#22E5F0')],
('Dark', -283): [('ravens', 'Ravens', 260, 'fly', '#39425A,#0C0F18'), ('skulls', 'Skulls', 240, 'rise', '#FFFFFF,#9C8FC8')],
('Fun', -50): [('cricketrain', 'Cricket fever', 240, 'petals', '#FF5A4D,#1FA36A'), ('football', 'Football', 220, 'petals', '#FFFFFF,#141824'), ('music', 'Music', 220, 'rise', '#FFE14D,#1C9AA8'), ('paperplanes', 'Paper planes', 220, 'glide', '#FFFFFF,#5CA8E0'),
  ('autumn', 'Autumn leaves', 220, 'petals', '#FFC23D,#B3202E'), ('bubbles', 'Bubbles', 220, 'rise', '#8FE8FF,#C9A6FF')]}

if __name__ == '__main__':
    if sys.argv[1:] == ['--palestine']:
        id, title, colors = PALESTINE
        print(f"insert into public.shop_items (id, kind, name, price, style, colors, sort, pack) values ('{id}', 'frame', '{title}', 0, 'ring', '{{{colors}}}', -600, 'Palestine') on conflict (id) do nothing;")
        print(f"update public.shop_items set art = '{json.dumps(palestine(), separators=(',', ':'))}' where id = '{id}';")
        sys.exit()
    if sys.argv[1:] == ['--effects']:
        for (pack, at), rows in FX121.items():
            for i, (id, title, price, style, colors) in enumerate(rows):
                print(f"insert into public.shop_items (id, kind, name, price, style, colors, sort, pack) values ('{id}', 'effect', '{title}', {price}, '{style}', '{{{colors}}}', {at + i}, '{pack}') on conflict (id) do nothing;")
                print(f"update public.shop_items set art = '{json.dumps(COOL[id](), separators=(',', ':'))}' where id = '{id}' and kind = 'effect';")
        sys.exit()
    if len(sys.argv) > 2 and sys.argv[1] == '--svg':
        for name, make in {**ALL, **EFFECTS}.items():
            defs, out = svg(make())
            open(f'{sys.argv[2]}/{name}.svg', 'w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><defs>{defs.replace("id=" + chr(34), "id=" + chr(34) + name)}</defs>{out.replace("url(#", "url(#" + name)}</svg>')
    elif len(sys.argv) > 1 and sys.argv[1] == '--more':
        at = {'Anime': -400, 'Dark': -300, 'Bangladesh': -200, 'Fun': -60}
        art = {**ALL, **EFFECTS}
        for pack, rows in MORE.items():
            for i, (id, kind, title, price, style, colors) in enumerate(rows):
                print(f"insert into public.shop_items (id, kind, name, price, style, colors, sort) values ('{id}', '{kind}', '{title}', {price}, '{style}', '{{{colors}}}', {at[pack] + i}) on conflict (id) do nothing;")
                if id in art: print(f"update public.shop_items set art = '{json.dumps(art[id](), separators=(',', ':'))}' where id = '{id}';")
            print(f"update public.shop_items set pack = '{pack}' where id in ({', '.join(repr(r[0]) for r in rows)});")
    elif len(sys.argv) > 1 and sys.argv[1] == '--new':
        for i, (name, make) in enumerate(THINGS.items()):
            title, price, colors = SHOP[name]
            print(f"insert into public.shop_items (id, kind, name, price, style, colors, sort) values ('{name}', 'frame', '{title}', {price}, 'ring', '{{{colors}}}', {i - len(THINGS)}) on conflict (id) do nothing;")
            print(f"update public.shop_items set art = '{json.dumps(make(), separators=(',', ':'))}' where id = '{name}';")
    else:
        for name, make in ALL.items():
            print(f"update public.shop_items set art = '{json.dumps(make(), separators=(',', ':'))}' where id = '{name}';")
