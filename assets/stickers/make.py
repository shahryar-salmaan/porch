"""Draws Porch's own sticker packs (original characters) as SVG, one pose each.
Run: python3 assets/stickers/make.py, then node assets/stickers/render.mjs <Fredoka 700 .woff2>
(the lettering is Fredoka, SIL Open Font License; render.mjs writes the WebP files everywhere they're used).

Everything is built from a few parts: a head with a face, a body, and arms, legs and tails drawn as
thick outlined lines (limb), so each sticker can have its own pose."""
import math, os
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'svg'); os.makedirs(OUT, exist_ok=True)
INK = '#3A2418'
W = 9   # outline

def g(inner, x=0, y=0, r=0, s=1):
    return f'<g transform="translate({x},{y}) rotate({r}) scale({s})">{inner}</g>'
def path(d, fill='none', stroke=INK, w=W, extra=''):
    return f'<path d="{d}" fill="{fill}" stroke="{stroke}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round" {extra}/>'
def limb(d, color, w=34):
    return path(d, stroke=INK, w=w + 2 * W) + path(d, stroke=color, w=w)
def ell(x, y, rx, ry, fill, stroke='none', w=0, extra=''):
    return f'<ellipse cx="{x}" cy="{y}" rx="{rx}" ry="{ry}" fill="{fill}" stroke="{stroke}" stroke-width="{w}" {extra}/>'
def heart(x, y, s=1, c='#F0425C', r=0):
    return g(path('M0,34 C-62,-8 -42,-58 0,-28 C42,-58 62,-8 0,34 Z', c, w=W / s) + path('M-27,-22 q-10,6 -6,18', stroke='#fff', w=7, extra='opacity=".75"'), x, y, r, s)
def spark(x, y, s=1, c='#FFD23F'):
    return g(path('M0,-28 Q5,-5 28,0 Q5,5 0,28 Q-5,5 -28,0 Q-5,-5 0,-28 Z', c, w=6 / s), x, y, 0, s)
def drop(x, y, s=1, r=0):
    return g(path('M0,-24 Q20,6 0,20 Q-20,6 0,-24 Z', '#6CC8FF', w=5 / s), x, y, r, s)
def confetti(seed):
    pts = [(48, 90, '#2BB673', 20), (462, 80, '#3B82F6', -25), (36, 250, '#F0425C', 40), (478, 236, '#FFD23F', -10), (110, 34, '#F59E42', 60),
           (404, 30, '#EC4899', 30), (70, 380, '#8B5CF6', 15), (452, 372, '#2BB673', -40)]
    return ''.join(g(f'<rect x="-8" y="-14" width="16" height="28" rx="6" fill="{c}"/>', x, y, r + seed) for x, y, c, r in pts)
def words(text, color, y=478, size=74, bend=0):
    """Chunky lettering with a dark outline (the sticker's white edge goes round it)."""
    size = min(size, 860 / max(len(text), 1) + 6)
    d = f'M20,{y} Q256,{y - bend} 492,{y}'
    t = lambda extra: f'<text font-family="Fredoka" font-weight="700" font-size="{size:.0f}" text-anchor="middle" {extra}><textPath href="#line" startOffset="50%">{text}</textPath></text>'
    return f'<path id="line" d="{d}" fill="none"/>' + t(f'fill="{INK}" stroke="{INK}" stroke-width="20" stroke-linejoin="round"') + t(f'fill="{color}"')

# ------------------------------------------------------------------ faces (drawn round 0,0)
def eyes(kind, dx, y, dark=False):
    line = '#fff' if dark else '#241712'
    out = ''
    for s in (-1, 1):
        x = s * dx
        k = ('dot' if s < 0 else 'happy') if kind == 'wink' else kind
        if k in ('dot', 'big', 'up', 'side', 'wide'):
            rx, ry = {'big': (27, 31), 'wide': (15, 17)}.get(k, (20, 25))
            if dark: out += ell(x, y, rx + 11, ry + 9, '#fff')
            if k == 'wide' and not dark: out += ell(x, y, 30, 32, '#fff', '#241712', 6)
            ox, oy = {'up': (0, -5), 'side': (7, 0)}.get(k, (0, 0))
            out += ell(x + ox, y + oy, rx, ry, '#241712') + ell(x + ox + rx * .32, y + oy - ry * .36, rx * .36, ry * .32, '#fff') + ell(x + ox - rx * .34, y + oy + ry * .36, rx * .2, ry * .18, '#fff')
            if k == 'big': out += path(f'M{x-16},{y+20} q16,10 32,0', stroke='#8FD6FF', w=6)
        elif k == 'happy': out += path(f'M{x-23},{y+9} Q{x},{y-25} {x+23},{y+9}', stroke=line, w=11)
        elif k == 'closed': out += path(f'M{x-23},{y-3} Q{x},{y+20} {x+23},{y-3}', stroke=line, w=11)
        elif k == 'laugh': out += path(f'M{x+s*20},{y-17} L{x-s*18},{y} L{x+s*20},{y+17}', stroke=line, w=11)
        elif k == 'sad': out += (ell(x, y + 4, 30, 30, '#fff') if dark else '') + ell(x, y + 5, 19, 22, '#241712') + ell(x + 6, y - 2, 7, 7, '#fff') + path(f'M{x-s*20},{y-36} L{x+s*20},{y-26}', stroke=line, w=9)
        elif k == 'angry': out += (ell(x, y + 6, 27, 25, '#fff') if dark else '') + ell(x, y + 8, 17, 18, '#241712') + ell(x + 5, y + 2, 5, 5, '#fff') + path(f'M{x+s*28},{y-32} L{x-s*22},{y-10}', stroke=line, w=12)
        elif k == 'heart': out += heart(x, y, .72)
        elif k == 'star': out += spark(x, y, 1.15)
    return out

CAT, CAT2, CREAM, PINK = '#F9A84B', '#E8842C', '#FFF1DC', '#FF9FB0'
HEAD = 'M-134,10 C-140,-72 -82,-104 0,-104 C82,-104 140,-72 134,10 C129,76 72,100 0,100 C-72,100 -129,76 -134,10 Z'
def cat_head(eye='dot', mouth='w', blush=1, tilt=0, x=256, y=190, s=1, face=''):
    ears = ''.join(g(path('M-122,-34 C-134,-96 -128,-142 -112,-150 C-94,-154 -56,-122 -38,-96 Z', CAT) + path('M-108,-62 C-113,-100 -110,-118 -104,-120 C-94,-120 -76,-104 -64,-92 Z', PINK, 'none', 0), 0, 0, 0) if k < 0
                   else f'<g transform="scale(-1,1)">' + path('M-122,-34 C-134,-96 -128,-142 -112,-150 C-94,-154 -56,-122 -38,-96 Z', CAT) + path('M-108,-62 C-113,-100 -110,-118 -104,-120 C-94,-120 -76,-104 -64,-92 Z', PINK, 'none', 0) + '</g>' for k in (-1, 1))
    m = {'w': path('M-26,40 q13,17 26,0 q13,17 26,0', w=8),
         'open': path('M-30,38 q30,10 60,0 q-2,46 -30,46 q-28,0 -30,-46 Z', '#8E2B32', w=8) + path('M-16,70 q16,-14 32,0 q-6,13 -16,13 q-10,0 -16,-13 Z', '#FF8A9A', 'none', 0),
         'o': ell(0, 56, 15, 19, '#8E2B32', INK, 8), 'sad': path('M-22,58 q22,-22 44,0', w=8), 'small': path('M-10,44 q10,9 20,0', w=8),
         'cry': path('M-32,66 q32,-44 64,0 q-32,16 -64,0 Z', '#8E2B32', w=8), 'yum': path('M-26,40 q13,17 26,0 q13,17 26,0', w=8) + path('M4,50 q4,24 20,18 q12,-6 4,-20', '#FF8A9A', w=7)}[mouth]
    clip = '<clipPath id="h"><path d="' + HEAD + '"/></clipPath>'
    fur = f'<g clip-path="url(#h)">' + path(HEAD, CAT, 'none', 0) + '<path d="M-150,30 C-100,110 100,110 150,30 L150,130 L-150,130 Z" fill="' + CAT2 + '" opacity=".28"/>' \
        + ''.join(path(d, stroke=CAT2, w=15) for d in ('M0,-108 v44', 'M-36,-106 q0,20 6,32', 'M36,-106 q0,20 -6,32', 'M-138,6 h28', 'M138,6 h-28', 'M-134,34 l26,-5', 'M134,34 l-26,-5')) \
        + ell(-21, 46, 36, 27, CREAM) + ell(21, 46, 36, 27, CREAM) + ell(0, 74, 34, 22, CREAM) + '</g>'
    c = (ell(-92, 44, 22, 14, '#FF7F96', extra=f'opacity="{.6*blush}"') + ell(92, 44, 22, 14, '#FF7F96', extra=f'opacity="{.6*blush}"')) if blush else ''
    return g(clip + ears + fur + path(HEAD) + c + eyes(eye, 62, 4) + m + path('M-11,22 h22 q-4,13 -11,13 q-7,0 -11,-13 Z', '#E85D75', w=4) + face, x, y, tilt, s)
def cat_body(x=256, y=270, s=1, r=0):
    d = 'M-62,0 C-90,60 -92,128 -56,140 Q0,152 56,140 C92,128 90,60 62,0 Z'
    return g(path(d, CAT) + ell(0, 88, 46, 48, CREAM), x, y, r, s)
arm = lambda d: limb(d, CAT, 36)
paw = lambda x, y, r=0: g(ell(0, 0, 25, 23, CREAM, INK, W) + path('M-7,-20 v9 M7,-20 v9', w=5), x, y, r)
tail = lambda d='M322,390 C400,400 430,340 404,290': limb(d, CAT, 28) + ''
feet = ell(206, 416, 38, 24, CREAM, INK, W) + ell(306, 416, 38, 24, CREAM, INK, W)
steam = lambda x, y: ''.join(path(f'M{x+i},{y} q-13,-18 0,-34 q13,-16 0,-32', stroke='#B9C0CC', w=8) for i in (-24, 0, 24))
def glass(x, y, s=1):  # a little glass of milk tea
    return g(path('M-38,-50 h76 l-9,96 q-29,12 -58,0 Z', '#fff') + path('M-33,-22 h66 l-6,64 q-27,9 -54,0 Z', '#C98246', 'none', 0) + path('M-38,-50 h76 l-9,96 q-29,12 -58,0 Z'), x, y, 0, s)

M = {}
M['hi'] = tail() + feet + cat_body() + arm('M200,300 Q164,340 186,372') + arm('M312,306 Q392,300 404,214') + cat_head('happy', 'open', tilt=-8, x=236) + paw(406, 204, 18) \
    + path('M446,160 q20,14 18,40 M464,132 q34,24 30,66', stroke='#F59E42', w=10)
M['love'] = tail() + feet + cat_body() + cat_head('heart', 'open', y=214) + g(heart(0, 0, 1.75), 256, 72) + arm('M196,316 Q92,270 160,108') + arm('M316,316 Q420,270 352,108') + paw(168, 96, -20) + paw(344, 96, 20) + heart(64, 180, .6, '#FF8FA3', -18) + heart(454, 200, .5, '#FF8FA3', 16)
# on its back, kicking with laughter
M['laugh'] = limb('M390,372 C470,390 480,320 440,300', CAT, 28) + g(cat_body(0, 0), 230, 356, -98, 1.0) + arm('M330,330 Q356,268 392,262') + arm('M296,320 Q300,250 336,226') + paw(398, 256, 40) + paw(338, 216, 15) \
    + arm('M240,352 Q262,400 300,392') + cat_head('laugh', 'open', tilt=-34, x=172, y=270) + paw(304, 392, 80) + drop(48, 170, 1, -50) + drop(300, 150, 1, 50) + g('<text font-family="Fredoka" font-weight="700" font-size="60" fill="#F0425C" stroke="#3A2418" stroke-width="14" paint-order="stroke" stroke-linejoin="round">ha ha</text>', 296, 96, 10)
M['cry'] = path('M60,430 q-20,-40 60,-38 q136,-26 276,0 q76,4 54,40 q-40,34 -196,32 q-160,2 -194,-34 Z', '#8FD6FF') + feet + cat_body() + cat_head('laugh', 'cry', blush=0) \
    + ''.join(path(f'M{x},208 C{x+s*34},250 {x+s*44},310 {x+s*30},400 q{-s*24},12 {-s*44},0 C{x-s*4},330 {x-s*2},260 {x-s*22},214 Z', '#6CC8FF', w=6) for x, s in ((190, -1), (322, 1))) + arm('M206,316 Q150,330 160,372') + arm('M306,316 Q362,330 352,372')
M['angry'] = tail('M322,390 C420,410 446,320 404,264 l26,-26') + feet + cat_body() + cat_head('angry', 'sad', blush=1.5, y=196) + arm('M196,318 Q230,376 318,348') + arm('M316,318 Q282,370 194,350') \
    + ''.join(g(path('M0,0 q-30,-12 -18,-34 q-8,-30 24,-28 q22,-20 38,4 q30,4 18,30 q2,26 -26,24 Z', '#fff'), x, y, r, .9) for x, y, r in ((70, 90, -20), (396, 78, 14))) + g(path('M-22,-6 q16,0 16,-16 M6,-22 q0,16 16,16 M22,6 q-16,0 -16,16 M-6,22 q0,-16 -16,-16', stroke='#E3263F', w=11), 330, 116)
# asleep on a pillow under a blanket
M['sleepy'] = path('M40,330 q-14,70 20,96 q196,30 392,0 q34,-26 20,-96 q-216,-44 -432,0 Z', '#fff') + cat_head('closed', 'small', tilt=-12, x=190, y=262) \
    + path('M196,372 C240,268 420,262 462,330 Q492,392 462,436 Q330,462 200,440 Q176,410 196,372 Z', '#7C8CF8') + path('M200,376 Q320,318 466,340', stroke='#fff', w=20) + ''.join(ell(x, y, 11, 11, '#C9D0FF') for x, y in ((280, 400), (350, 384), (420, 404), (320, 428), (390, 432))) + paw(214, 376, -10) \
    + ''.join(g(f'<text font-family="Fredoka" font-weight="700" font-size="{z}" fill="#7C8CF8" stroke="{INK}" stroke-width="14" paint-order="stroke" stroke-linejoin="round">z</text>', x, y, 10) for x, y, z in ((330, 190, 66), (384, 134, 84), (440, 66, 100)))
M['tea'] = tail() + feet + cat_body() + cat_head('closed', 'w', y=186, tilt=5) + steam(256, 292) + glass(256, 352, 1.12) + arm('M196,312 Q150,368 206,366') + arm('M316,312 Q362,368 306,366') + paw(212, 366, 80) + paw(300, 366, -80)
M['ok'] = tail('M190,390 C112,400 82,340 108,290') + feet + cat_body() + arm('M200,306 Q160,350 196,380') + cat_head('wink', 'open', tilt=7, x=246) + arm('M314,318 Q372,360 410,322') \
    + g(path('M-32,4 q-4,-26 22,-26 l0,-40 q2,-24 24,-18 q16,8 10,58 q26,2 22,28 q-2,42 -40,42 q-36,-2 -38,-44 Z', CREAM) + path('M8,2 h32 M8,22 h28', w=6), 416, 280, 0, 1.1) + spark(470, 176, .8) + spark(388, 160, .5)
M['wow'] = feet + cat_body() + cat_head('wide', 'o', blush=1, y=206) + arm('M200,322 Q120,330 142,262') + arm('M312,322 Q392,330 370,262') + paw(144, 250, -14) + paw(368, 250, 14) \
    + ''.join(path(d, stroke='#FFB020', w=13) for d in ('M256,14 v36', 'M150,30 l14,32', 'M362,30 l-14,32', 'M60,96 l28,20', 'M452,96 l-28,20'))
M['party'] = confetti(0) + limb('M316,330 C400,350 430,300 410,250', CAT, 28) + limb('M222,372 Q176,392 150,436', CAT, 40) + limb('M290,372 Q336,392 362,436', CAT, 40) + cat_body(256, 246, .95) + arm('M202,280 Q124,262 92,186') + arm('M312,280 Q388,262 420,186') + paw(88, 176, -24) + paw(424, 176, 24) \
    + g(path('M-54,0 L0,-116 L54,0 Q0,18 -54,0 Z', '#8B5CF6') + path('M-38,-26 q38,16 76,-2 M-22,-62 q22,10 44,0', stroke='#FFD23F', w=11) + ell(0, -118, 17, 17, '#FFD23F', INK, 8), 262, 122, 6, .86) + cat_head('happy', 'open', y=208, tilt=3)
M['shy'] = tail() + feet + cat_body() + cat_head('up', 'small', blush=1.7, tilt=8, x=262) + arm('M202,318 Q176,300 212,254') + arm('M312,322 Q330,300 296,258') + paw(218, 246, 24) + paw(292, 250, -20) + heart(420, 90, .55, '#FF8FA3', 12) + path('M150,212 l10,-15 M166,216 l10,-15 M340,240 l10,-15 M356,242 l10,-15', stroke='#E0476A', w=6)
M['hug'] = tail() + feet + cat_body() + arm('M202,306 Q110,320 62,246') + arm('M310,306 Q402,320 450,246') + cat_head('happy', 'open', y=188) + paw(58, 236, -40) + paw(454, 236, 40) + heart(256, 350, .95) + heart(84, 120, .6, '#FF8FA3', -14) + heart(432, 118, .7, '#FF8FA3', 14)
M['please'] = tail() + feet + cat_body() + cat_head('big', 'small', blush=1.3, y=192) + arm('M198,318 Q190,378 244,344') + arm('M314,318 Q322,378 268,344') + paw(242, 336, 8) + paw(270, 336, -8) + spark(74, 110, .8) + spark(440, 104, .9) + spark(462, 230, .5)
M['hungry'] = tail() + feet + cat_body() + cat_head('star', 'yum', y=176) + path('M112,372 h288 q-18,84 -144,84 q-126,0 -144,-84 Z', '#3FA7D6') + path('M128,372 q18,-56 64,-44 q30,-34 74,-8 q42,-24 66,12 q46,-6 54,40 Z', '#FFD98A') + ''.join(ell(x, y, 15, 11, c, INK, 5) for x, y, c in ((190, 350, '#B5602C'), (256, 340, '#B5602C'), (322, 352, '#B5602C'))) + path('M222,356 l12,-8 M288,362 l12,-8', stroke='#3FA06A', w=8) + path('M100,372 h312', w=11) \
    + arm('M196,300 Q110,296 92,236') + g(path('M0,60 V-14', w=22) + path('M0,60 V-14', stroke='#C9D0DB', w=8) + ell(0, -36, 22, 30, '#C9D0DB', INK, 8), 84, 170, -10) + paw(92, 226, -10) + steam(290, 316)
M['work'] = cat_body(256, 262) + cat_head('side', 'small', blush=.8, tilt=-4, y=184) + path('M176,192 h52 m56,0 h52 M228,192 q28,-14 56,0', stroke='none', w=0) + g(''.join(f'<rect x="{x}" y="-30" width="66" height="54" rx="22" fill="#fff" fill-opacity=".25" stroke="{INK}" stroke-width="9"/>' for x in (-97, 31)) + path('M-31,-6 q31,-14 62,0'), 256, 188, -4) \
    + arm('M196,316 Q140,340 164,392') + arm('M316,316 Q372,340 348,392') + path('M136,300 h240 q16,0 16,16 v116 h-272 v-116 q0,-16 16,-16 Z', '#C9D0DB') + heart(256, 370, .6, '#fff') + path('M82,432 h348 l-14,28 h-320 Z', '#9AA4B5') + drop(420, 110, .9, 20)

# ------------------------------------------------------------------ Doel, the magpie-robin
NAVY, NAVY2, WHITE, BEAK = '#2C3554', '#46548A', '#FFFFFF', '#FFA62B'
wing = lambda d: limb(d, NAVY, 40)
def feather(d, stripe):  # a wing with its white bar
    return path(d, NAVY) + path(stripe, stroke='#fff', w=15)
WL = feather('M168,236 C96,262 86,346 128,392 C176,372 198,310 192,250 Z', 'M132,290 q-12,38 -2,72')
WR = feather('M344,236 C416,262 426,346 384,392 C336,372 314,310 320,250 Z', 'M380,290 q12,38 2,72')
UL = feather('M176,262 C110,252 50,196 42,112 C112,112 178,160 200,222 Z', 'M72,146 q28,54 78,80')
UR = feather('M336,262 C402,252 462,196 470,112 C400,112 334,160 312,222 Z', 'M440,146 q-28,54 -78,80')
BTAIL = path('M330,336 C396,330 440,250 446,112 q34,-10 44,14 C494,262 440,384 336,392 Z', NAVY) + path('M470,132 C470,250 424,346 350,374', stroke='#fff', w=13)
LEGS = path('M218,398 v34 m-20,6 l20,-8 l20,8 M294,398 v34 m-20,6 l20,-8 l20,8', w=17) + path('M218,398 v34 m-20,6 l20,-8 l20,8 M294,398 v34 m-20,6 l20,-8 l20,8', stroke=BEAK, w=7)
BODY = 'M0,-150 C84,-150 122,-78 122,4 C122,92 70,136 0,136 C-70,136 -122,92 -122,4 C-122,-78 -84,-150 0,-150 Z'
def bird(eye='dot', beak='closed', back='', front='', arms=None, label='', color='#fff', tilt=0, legs=True, y=270, s=1, tl=True, x=256, blush=1, lab_y=486):
    b = {'closed': path('M-22,-32 Q0,-46 22,-32 Q14,-6 0,0 Q-14,-6 -22,-32 Z', BEAK, w=7),
         'open': path('M-24,-34 Q0,-50 24,-34 Q12,-22 0,-20 Q-12,-22 -24,-34 Z', BEAK, w=7) + path('M-17,-22 Q0,-14 17,-22 Q12,8 0,10 Q-12,8 -17,-22 Z', '#8E2B32', w=7),
         'sad': path('M-20,-24 Q0,-46 20,-24 Q0,-14 -20,-24 Z', BEAK, w=7)}[beak]
    core = '<clipPath id="b"><path d="' + BODY + '"/></clipPath>' + path('M-8,-146 q-16,-34 12,-40 M8,-148 q4,-26 28,-24', w=11) \
        + '<g clip-path="url(#b)">' + path(BODY, NAVY, 'none', 0) + ell(-46, -104, 58, 34, NAVY2, extra='opacity=".55" transform="rotate(-24 -46 -104)"') + path('M-140,60 Q-60,14 0,36 Q60,14 140,60 V160 H-140 Z', WHITE, 'none', 0) + path('M-130,116 Q0,150 130,116 V160 H-130 Z', '#DCE3F0', 'none', 0) + '</g>' + path(BODY) \
        + (ell(-82, -26, 20, 12, '#FF7F96', extra=f'opacity="{.8*blush}"') + ell(82, -26, 20, 12, '#FF7F96', extra=f'opacity="{.8*blush}"') if blush else '') + eyes(eye, 52, -62, True) + b
    whole = (BTAIL if tl else '') + (LEGS if legs else '') + g(core, 256, 270) + (WL + WR if arms is None else arms)
    return back + f'<g transform="translate({x},{y}) rotate({tilt}) scale({s}) translate(-256,-270)">{whole}</g>' + front + (words(label, color, lab_y, bend=26) if label else '')

moon = lambda x, y, s=1, r=0: g(path('M20,-90 A92,92 0 1,0 90,34 A74,74 0 1,1 20,-90 Z', '#FFD96B', w=W / s), x, y, r, s)
def flower(x, y, s=1, c='#FF6F91', r=0):
    return g(path('M0,0 V96', w=18) + path('M0,0 V96', stroke='#3FA06A', w=8) + ''.join(ell(0, -24, 16, 22, c, INK, 6, f'transform="rotate({a})"') for a in range(0, 360, 60)) + ell(0, 0, 13, 13, '#FFD23F', INK, 6), x, y, r, s)
B = {}
S = .86
B['hi'] = bird('happy', 'open', arms=UL + WR, label='Hi!', color='#6FB6FF', tilt=-7, s=S, y=226, front=path('M60,40 q-26,12 -30,42', stroke='#6FB6FF', w=11))
B['thanks'] = bird('happy', 'closed', arms=wing('M160,276 Q170,340 236,330') + wing('M352,276 Q342,340 276,330') + heart(256, 330, .9), label='Thank you', color='#FFB25E', tilt=6, s=S, y=226, front=heart(70, 110, .6, '#FF8FA3', -14) + spark(110, 210, .5))
B['loveyou'] = bird('wink', 'closed', arms=WL + wing('M344,270 Q400,250 330,222'), label='Love you', color='#FF7F96', tilt=-4, s=S, x=216, y=226, front=heart(372, 196, .5, '#FF8FA3', 10) + heart(418, 142, .75, '#FF6F86', 14) + heart(440, 58, 1.05, '#F0425C', 10))
B['lol'] = bird('laugh', 'open', arms=UL + wing('M352,280 Q362,350 296,344'), label='LOL', color='#FFC93C', tilt=-14, s=S, y=226, front=drop(70, 236, .9, -40) + drop(404, 84, 1, 40))
B['ok'] = bird('wink', 'open', arms=WL, label='Okay!', color='#5BD68C', tilt=-5, s=S, y=226, x=220, front=g(ell(0, 0, 56, 56, '#2BB673', INK, W) + path('M-24,2 l16,18 l32,-38', stroke='#fff', w=15), 420, 260) + spark(456, 160, .7))
B['yay'] = bird('happy', 'open', back=''.join(path(d, stroke='#FFC93C', w=12) for d in ('M256,6 v22', 'M116,34 l12,22', 'M392,34 l-12,22')), arms=UL + UR, tl=False, label='Yay!', color='#FFC93C', legs=True, s=S, y=232, front=spark(52, 260, .8) + spark(462, 290, .7))
B['sorry'] = bird('sad', 'sad', arms=WL + wing('M346,280 Q390,320 410,290'), label='Sorry', color='#C3A6FF', tilt=9, s=S, x=226, y=228, front=flower(424, 170, 1.05, '#FF8FA3', 10) + drop(150, 210, .7))
B['missyou'] = bird('sad', 'sad', arms=wing('M160,280 Q176,346 238,336') + wing('M352,280 Q336,346 274,336') + g(f'<rect x="-34" y="-50" width="68" height="96" rx="12" fill="#fff" stroke="{INK}" stroke-width="9"/>' + heart(0, 0, .5), 256, 344), label='Miss you', color='#8FC7FF', s=S, y=236, front=g(path('M-92,24 q-38,-46 16,-60 q8,-44 58,-30 q50,-20 66,24 q54,8 32,66 Z', '#C9D6E8'), 116, 74, 0, .8) + drop(70, 140, .7) + drop(118, 154, .7) + drop(164, 138, .7))
B['goodnight'] = moon(236, 196, 1.75, 12) + bird('closed', 'closed', arms=WL + WR, tilt=-14, s=.6, x=284, y=214, legs=False) + g(path('M-60,10 Q-10,-86 74,-26 L52,20 Q0,-2 -60,10 Z', '#7C8CF8') + ell(80, -22, 16, 16, '#fff', INK, 8), 254, 128, -12, .95) + spark(424, 70, .9) + spark(462, 190, .5) + spark(56, 60, .5) + words('Good night', '#A9B4FF', 486, bend=20)
B['eid'] = bird('happy', 'open', back=moon(400, 92, .72, 0), arms=UL + WR, label='Eid Mubarak', color='#5BD68C', s=S, x=262, y=232, front=path('M196,112 q0,-46 66,-46 q66,0 66,46 q-66,18 -132,0 Z', '#fff') + path('M202,100 q60,16 120,0', stroke='#2BB673', w=8) + g(path('M0,-74 V-44', w=8) + path('M-30,-34 L0,-56 L30,-34 L22,34 h-44 Z', '#FFC93C') + path('M-12,-24 L0,-34 L12,-24 V22 h-24 Z', '#FFF3C4', w=6) + path('M-24,34 h48', w=12), 64, 116, 0, 1) + spark(462, 214, .5))
B['congrats'] = bird('star', 'open', back=confetti(10), arms=UL + UR, tl=False, label='Congrats!', color='#FF8AC4', s=S, y=250, front=g(path('M-46,-50 h92 q0,72 -46,76 q-46,-4 -46,-76 Z', '#FFD23F') + path('M-46,-38 q-34,0 -26,28 q6,22 34,20 M46,-38 q34,0 26,28 q-6,22 -34,20', w=9) + path('M0,26 v20 M-28,50 h56', w=14) + path('M-24,-34 q0,30 12,44', stroke='#fff', w=8), 256, 322, 0, .95))
B['getwell'] = path('M52,190 q0,-40 34,-40 h70 v250 h-104 Z', '#C98246') + path('M60,300 q100,-60 392,-10 q30,60 0,120 q-200,20 -392,0 Z', '#fff') + g(path('M-86,-40 q86,-30 172,0 q20,40 0,86 q-86,26 -172,0 q-18,-44 0,-86 Z', '#fff'), 178, 232, -6) + bird('sad', 'sad', arms='', tilt=-6, s=.74, x=230, y=232, legs=False, tl=False, blush=1.5) \
    + path('M112,330 Q250,268 456,308 Q486,366 456,420 Q280,440 112,420 Q92,370 112,330 Z', '#7FD3C4') + path('M116,334 Q250,280 458,316', stroke='#fff', w=18) + g(path('M0,0 L64,-26', w=26) + path('M0,0 L64,-26', stroke='#fff', w=10) + path('M0,0 L30,-12', stroke='#F0425C', w=8), 246, 236) + heart(420, 130, .8, '#FF8FA3', 12) + words('Get well soon', '#7FD3C4', 492, bend=12)
B['birthday'] = bird('happy', 'open', back=confetti(-8), arms='', label='Happy birthday', color='#FFB25E', s=.8, y=206, front=g(path('M-40,0 L0,-84 L40,0 Q0,12 -40,0 Z', '#F0425C') + path('M-28,-22 q28,12 56,0', stroke='#fff', w=9) + ell(0, -84, 13, 13, '#FFD23F', INK, 7), 256, 96) + path('M132,316 h248 v94 q-124,22 -248,0 Z', '#FFB6C6') + path('M132,316 q124,-26 248,0 v26 q-20,28 -41,0 q-20,28 -42,0 q-20,28 -41,0 q-20,28 -42,0 q-20,28 -41,0 q-20,28 -41,0 Z', '#fff') + ''.join(path(f'M{x},304 v-44', w=20) + path(f'M{x},304 v-44', stroke=c, w=9) + path(f'M{x},252 q-13,-14 0,-32 q13,18 0,32 Z', '#FFC93C', w=6) for x, c in ((196, '#6FB6FF'), (256, '#5BD68C'), (316, '#C3A6FF'))))
B['morning'] = g(''.join(path('M0,-176 V-206', stroke='#FFC93C', w=20, extra=f'transform="rotate({a})"') for a in range(-90, 91, 30)), 256, 268) + path('M100,300 A156,156 0 0,1 412,300 Z', '#FFD96B') + bird('happy', 'open', arms=UL + UR, tl=False, s=.68, y=262, legs=False) + path('M40,338 q50,-46 100,-14 q50,-40 116,-6 q66,-34 116,6 q50,-32 100,14 q10,58 -40,58 h-352 q-50,0 -40,-58 Z', '#fff') + words('Good morning', '#FFC93C', 484, bend=10)
B['luck'] = bird('wink', 'open', arms=WL + wing('M344,280 Q396,300 406,250'), label='Good luck', color='#5BD68C', tilt=-4, s=S, x=218, y=228, front=g(path('M0,8 q6,50 -14,84', w=20) + path('M0,8 q6,50 -14,84', stroke='#2BB673', w=9) + ''.join(g(path('M0,-4 C-44,-22 -34,-66 0,-48 C34,-66 44,-22 0,-4 Z', '#3CCB7F'), 0, 0, a) for a in (0, 90, 180, 270)), 414, 148, 14, 1.05) + spark(476, 60, .6))
B['omw'] = path('M8,214 h64 M22,262 h44 M4,310 h56', stroke='#B9C6DA', w=13) + bird('happy', 'open', arms=wing('M320,268 Q372,300 398,268'), tilt=7, s=.72, x=226, y=196, legs=False) \
    + path('M110,318 h150 q24,64 72,60 l40,-124 h34', w=26) + path('M110,318 h150 q24,64 72,60 l40,-124 h34', stroke='#F0425C', w=9) + path('M96,300 h166 q20,0 26,30 l14,52 H130 q-46,-16 -34,-82 Z', '#F0425C') + path('M110,296 h140', w=24) + ''.join(ell(x, 390, 42, 42, '#4A5163', INK, W) + ell(x, 390, 17, 17, '#DCE3F0', INK, 6) for x in (150, 386)) + path('M386,390 L366,262', w=20) + path('M386,390 L366,262', stroke='#DCE3F0', w=7) + words('On my way!', '#FF8A7A', 494, bend=0, size=66)

def svg(inner):
    # a thick white sticker border around everything, then the drawing
    return f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="-26 -26 564 564" width="512" height="512">
<defs><filter id="edge" x="-10%" y="-10%" width="120%" height="120%"><feMorphology in="SourceAlpha" operator="dilate" radius="11" result="d"/><feGaussianBlur in="d" stdDeviation="2.2" result="e"/><feComponentTransfer in="e" result="r"><feFuncA type="linear" slope="6" intercept="-2.5"/></feComponentTransfer><feFlood flood-color="#fff"/><feComposite in2="r" operator="in" result="w"/>
<feGaussianBlur in="r" stdDeviation="5" result="b"/><feFlood flood-color="#000" flood-opacity=".22"/><feComposite in2="b" operator="in" result="s"/><feOffset dy="4" result="s2"/>
<feMerge><feMergeNode in="s2"/><feMergeNode in="w"/><feMergeNode in="SourceGraphic"/></feMerge></filter></defs>
<g filter="url(#edge)">{inner}</g></svg>'''

for old in os.listdir(OUT): os.remove(os.path.join(OUT, old))
for pack, items in (('mishti', M), ('doel', B)):
    for name, inner in items.items():
        open(os.path.join(OUT, f'{pack}-{name}.svg'), 'w').write(svg(inner))
print(len(M), 'Mishti,', len(B), 'Doel')
