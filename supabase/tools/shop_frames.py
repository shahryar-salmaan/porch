#!/usr/bin/env python3
"""Draws the shop's picture frames as data the apps can show (shop_items.art, update 111).

A frame is a list of layers on a 100 x 100 square; the picture is a circle in the middle with radius 40.
  d  an SVG path          f  fill colour, or a list for a diagonal gradient
  s  line colour(s)       w  line width        o  opacity
  c  0: line ends cut straight
  m  how it moves: spin, back (the other way), twinkle, glow, sway (rocks around q), bob (up and down)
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
    a = math.radians(turn); out = []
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

FRAMES = dict(sunrise=sunrise, river=river, leaf=leaf_frame, shiuli=shiuli, krishnachura=krishnachura, nakshi=nakshi, aurora=aurora, firefly=firefly, bloom=bloom, ember=ember, neon=neon)
# name in the shop, price, and the two colours apps from before update 111 draw instead (a plain ring)
SHOP = dict(santahat=('Santa hat', 180, '#FF6B6B,#C4162B'), sleepycat=('Sleepy cat', 240, '#FFD9A6,#E8812A'), crown=('Crown', 300, '#FFE27A,#D98A12'),
            headset=('Gamer cat', 260, '#8E7BFF,#3DF5E0'), kitty=('Kitty', 220, '#FFD3E4,#F58BB4'), tiger=('Tiger', 260, '#FFC04D,#F07A12'), bunny=('Bunny', 200, '#D9CCFF,#A48BEA'),
            strawberry=('Strawberries', 200, '#FF7A85,#2F9A4A'), moonlit=('Moonlight', 240, '#FFF3B8,#6C7BFF'), butterfly=('Butterflies', 260, '#C9B6FF,#6FD6E8'),
            party=('Party', 160, '#FFD84D,#FF6FAE'), angel=('Angel', 280, '#FFFFFF,#B9CCFF'), devil=('Little devil', 280, '#FF6A5C,#B3122E'), cricket=('Cricket', 180, '#1FA36A,#F0304A'))
ALL = {**FRAMES, **THINGS}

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

if __name__ == '__main__':
    if len(sys.argv) > 2 and sys.argv[1] == '--svg':
        for name, make in ALL.items():
            defs, out = svg(make())
            open(f'{sys.argv[2]}/{name}.svg', 'w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><defs>{defs.replace("id=" + chr(34), "id=" + chr(34) + name)}</defs>{out.replace("url(#", "url(#" + name)}</svg>')
    elif len(sys.argv) > 1 and sys.argv[1] == '--new':
        for i, (name, make) in enumerate(THINGS.items()):
            title, price, colors = SHOP[name]
            print(f"insert into public.shop_items (id, kind, name, price, style, colors, sort) values ('{name}', 'frame', '{title}', {price}, 'ring', '{{{colors}}}', {i - len(THINGS)}) on conflict (id) do nothing;")
            print(f"update public.shop_items set art = '{json.dumps(make(), separators=(',', ':'))}' where id = '{name}';")
    else:
        for name, make in ALL.items():
            print(f"update public.shop_items set art = '{json.dumps(make(), separators=(',', ':'))}' where id = '{name}';")
