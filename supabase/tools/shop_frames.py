#!/usr/bin/env python3
"""Draws the shop's picture frames as data the apps can show (shop_items.art, update 111).

A frame is a list of layers on a 100 x 100 square; the picture is a circle in the middle with radius 40.
  d  an SVG path          f  fill colour, or a list for a diagonal gradient
  s  line colour(s)       w  line width        o  opacity
  c  0: line ends cut straight
  m  how it moves: spin, back (the other way), twinkle, glow        p  0..1: where in the movement it starts
Run it to print the SQL for a migration, or with --svg FOLDER to write pictures to look at.
"""
import json, math, sys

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

FRAMES = dict(sunrise=sunrise, river=river, leaf=leaf_frame, shiuli=shiuli, krishnachura=krishnachura, nakshi=nakshi, aurora=aurora, firefly=firefly, bloom=bloom, ember=ember, neon=neon)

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
        for name, make in FRAMES.items():
            defs, out = svg(make())
            open(f'{sys.argv[2]}/{name}.svg', 'w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><defs>{defs.replace("id=" + chr(34), "id=" + chr(34) + name)}</defs>{out.replace("url(#", "url(#" + name)}</svg>')
    else:
        for name, make in FRAMES.items():
            print(f"update public.shop_items set art = '{json.dumps(make(), separators=(',', ':'))}' where id = '{name}';")
