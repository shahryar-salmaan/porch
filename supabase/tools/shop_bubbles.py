"""Chat bubbles for the coin shop (update 138), drawn here.

A bubble is a box that grows with the words. What it looks like:
  colors  [top, bottom, words, edge]            the fill (a gradient), the words' colour, the line around it ('' = none)
  style   "T B L R W|tl 40 -8 -18|<br 34 6 4"   first the room it needs in dp: above, below, extra inside left and right,
          and the least width. Then one place for each drawing: the corner it belongs to, its size, and how far it is
          moved from that corner (right and down). "<" in front: behind the bubble.
  art     the drawings' layers on a 100 x 100 square, as in shop_frames.py; g says which place a layer belongs to.
Both apps draw it: ChatBubbleArt.kt and src/components/WornBubble.jsx.

Run it to print the SQL for a migration, or with --html FILE to look at them.
"""
import json, math, sys
sys.path.insert(0, __file__.rsplit('/', 1)[0])
from shop_frames import circle, star, flower, leaf, poly, n, pt

def el(x, y, a, b): return f'M{n(x-a)} {n(y)}a{n(a)} {n(b)} 0 1 0 {n(2*a)} 0a{n(a)} {n(b)} 0 1 0 {n(-2*a)} 0z'
def c(x, y, r): return circle((x, y), r)
def L(d, f=None, s=None, w=0, o=None):
    out = dict(d=d)
    if f: out['f'] = f
    if s: out['s'] = s; out['w'] = w
    if o: out['o'] = o
    return out

def eyes(x1, x2, y, r=5.5, ink='#2A1A14'):
    return [L(c(x1, y, r) + c(x2, y, r), ink), L(c(x1 + r*.35, y - r*.4, r*.38) + c(x2 + r*.35, y - r*.4, r*.38), '#FFFFFF')]
def mouth(x, y, w=7, ink='#2A1A14'): return L(f'M{n(x-w)} {n(y)}Q{n(x-w/2)} {n(y+6)} {n(x)} {n(y)}Q{n(x+w/2)} {n(y+6)} {n(x+w)} {n(y)}', None, ink, 3)
def cheeks(x1, x2, y, k='#FF8F8F'): return L(el(x1, y, 7, 4.5) + el(x2, y, 7, 4.5), k, o=.6)
def paws(f, s, inner=None):
    out = [L(el(28, 60, 20, 24) + el(72, 60, 20, 24), f, s, 4)]
    out.append(L('M22 66L22 80M34 66L34 80M66 66L66 80M78 66L78 80', None, s, 3))
    return out

B = []
def bubble(id, name, price, pack, colors, room, places, art, sort=[0]):
    sort[0] += 1
    layers = []
    for g, group in enumerate(art):
        for l in group: layers.append(dict(l, g=g) if g else l)
    B.append(dict(id=id, name=name, price=price, pack=pack, colors=colors, style='|'.join([room] + places), art=layers, sort=-900 + sort[0]))

# ---- animals: the bubble is the body
ink = '#7A3A0E'
cat_head = [L('M14 44L16 6L44 26zM86 44L84 6L56 26z', ['#FFB45C', '#F08A24'], ink, 4), L('M22 32L23 16L35 26zM78 32L77 16L65 26z', '#FFC9B5'),
    L(el(50, 56, 40, 34), ['#FFB45C', '#F08A24'], ink, 4), L('M42 24L44 36M50 22L50 37M58 24L56 36', None, '#C9630F', 5), L(el(50, 72, 20, 13), '#FFF3E0'),
    *eyes(33, 67, 55), L('M45 65L55 65L50 70z', '#E8597A'), mouth(50, 71, 7, ink), cheeks(22, 78, 67)]
bubble('mishti', 'Mishti cat', 260, 'Animals', ['#FFC27A', '#F7A145', '#4A230A', '#7A3A0E'], '18 5 22 4 92', ['tl 44 -8 -20', '<br 40 16 -2', 'bl 26 26 8', 'br 26 -22 8'],
    [cat_head, [L('M10 78C52 88 78 62 66 34C62 22 76 14 84 26C96 52 72 100 12 98z', ['#F7A145', '#E8801A'], ink, 4), L('M66 34C62 22 76 14 84 26L84 38z', '#FFF3E0', ink, 3)], paws('#FFF3E0', ink), paws('#FFF3E0', ink)])

ink = '#4A1E06'
tiger = [L(c(20, 28, 15) + c(80, 28, 15), ['#FF9F3D', '#EE6F12'], ink, 4), L(c(20, 28, 7) + c(80, 28, 7), '#FFE3C2'),
    L(el(50, 56, 41, 36), ['#FFA94A', '#F07A18'], ink, 4), L('M50 20L44 36L56 36zM34 23L34 36L41 38zM66 23L66 36L59 38zM10 52L26 56L11 62zM90 52L74 56L89 62z', ink),
    L(el(50, 72, 23, 15), '#FFF6EA'), *eyes(33, 67, 54, 5.5, '#1D0E06'), L('M42 64L58 64L50 71z', '#2B1208'), mouth(50, 72, 8, ink), L('M42 78L45 86L48 79zM52 79L55 86L58 78z', '#FFFFFF', ink, 1.6)]
stripes = [L('M10 0L22 0L15 46zM40 0L50 0L46 34zM72 0L82 0L76 26z', '#4A1E06', o=.85)]
bubble('bengaltiger', 'Bengal tiger', 320, 'Animals', ['#FFA94A', '#F07A18', '#2B1005', '#4A1E06'], '18 5 24 4 104', ['tl 46 -8 -20', '<br 40 16 -4', 'tr 20 -18 1', 'bl 26 26 8', 'br 26 -22 8'],
    [tiger, [L('M10 78C52 88 78 62 66 34C62 22 76 14 84 26C96 52 72 100 12 98z', ['#FFA94A', '#EE6F12'], ink, 4), L('M66 34C62 22 76 14 84 26L85 40zM88 50L70 54L85 64z', ink)], [dict(stripes[0], o=.8)], paws('#FFF6EA', ink), paws('#FFF6EA', ink)])

ink = '#17181C'
panda = [L(c(20, 24, 16) + c(80, 24, 16), '#23252B', ink, 3), L(el(50, 54, 42, 38), ['#FFFFFF', '#E6E9EF'], ink, 4),
    L('M22 50C22 38 40 36 42 50C43 62 24 70 22 50zM78 50C78 38 60 36 58 50C57 62 76 70 78 50z', '#23252B'), L(c(34, 51, 6) + c(66, 51, 6), '#FFFFFF'), L(c(35, 52, 3.6) + c(65, 52, 3.6), '#111318'),
    L(el(50, 66, 6, 4), '#23252B'), mouth(50, 71, 6, ink), cheeks(22, 78, 70, '#FF9DB0')]
bamboo = [L('M40 100L46 6L56 6L52 100z', ['#9BE06A', '#3E9A3A'], '#1E5A22', 3), L('M42 70L54 70M44 38L55 38', None, '#1E5A22', 3), L('M52 38C66 22 82 22 94 30C84 42 66 46 52 38zM44 66C30 50 16 52 6 62C18 72 32 74 44 66z', ['#7ED957', '#2F8A34'], '#1E5A22', 3)]
bubble('panda', 'Panda', 260, 'Animals', ['#FFFFFF', '#E9ECF2', '#17181C', '#17181C'], '19 5 22 22 108', ['tl 44 -8 -21', 'br 44 10 2', 'bl 26 24 8'], [panda, bamboo, paws('#23252B', ink)])

ink = '#7A4A8C'
bunny = [L('M30 44C12 34 14 2 24 2C36 2 42 24 42 42zM70 44C88 34 86 2 76 2C64 2 58 24 58 42z', ['#FFFFFF', '#EBDCFF'], ink, 4), L('M30 36C21 26 22 10 25 10C31 10 35 24 36 36zM70 36C79 26 78 10 75 10C69 10 65 24 64 36z', '#FFB7D2'),
    L(el(50, 66, 36, 30), ['#FFFFFF', '#EBDCFF'], ink, 4), *eyes(36, 64, 64, 5, '#3A1F48'), L(el(50, 73, 4.5, 3.4), '#FF7FA8'), mouth(50, 77, 6, ink), cheeks(25, 75, 75, '#FF9DC0')]
bubble('lilacbunny', 'Lilac bunny', 240, 'Animals', ['#E9DAFF', '#CDB3F7', '#3A1F48', '#7A4A8C'], '24 4 20 4 88', ['tl 46 -6 -26', '<br 24 10 -10', 'bl 24 24 7', 'br 24 -20 7'], [bunny, [L(c(50, 50, 40), ['#FFFFFF', '#EBDCFF'], ink, 5)], paws('#FFFFFF', ink), paws('#FFFFFF', ink)])

ink = '#0E4A2C'
croc = [L('M4 66C2 50 20 44 34 44C34 26 62 26 64 44C84 44 98 54 98 72C98 90 80 92 60 92L22 92C10 92 5 82 4 66z', ['#7BE08A', '#2FA35A'], ink, 4),
    L(c(48, 40, 13), '#FFFFFF', ink, 3.5), L(c(45, 41, 6), '#10241A'), L(c(47, 38.5, 2.2), '#FFFFFF'), L(c(14, 58, 2.6) + c(22, 55, 2.6), ink), L('M6 74C30 80 60 78 84 74', None, ink, 4), L('M16 76L21 86L26 77zM36 78L41 88L46 78zM56 78L61 87L66 77z', '#FFFFFF', ink, 2)]
spikes = [L('M0 100L14 40L30 100zM32 100L48 30L64 100zM66 100L82 40L98 100z', ['#FFD166', '#F29A2E'], ink, 4)]
bubble('crocodile', 'Sleepy croc', 280, 'Animals', ['#5CC97A', '#2E9A58', '#FFFFFF', '#0E4A2C'], '14 5 30 4 116', ['tl 50 -12 -10', '<tr 34 -40 -24', '<tr 28 -14 -20', '<br 34 20 2', 'bl 22 34 8', 'br 22 -20 8'],
    [croc, spikes, spikes, [L('M0 30C40 36 70 62 100 98C60 104 20 96 0 90z', ['#5CC97A', '#2E9A58'], ink, 5)], paws('#5CC97A', ink), paws('#5CC97A', ink)])

# ---- Bangladesh
ink = '#0D1A33'
doel = [L('M58 62C74 66 88 58 99 38C98 66 84 82 62 84z', ['#22407A', '#0D1A33'], ink, 3), L('M14 40C14 22 30 14 44 18C62 22 74 40 72 60C70 82 50 92 34 88C18 82 14 62 14 40z', ['#2B4C8C', '#101F3F'], ink, 4),
    L('M26 58C40 50 62 60 60 74C54 88 38 90 30 84C24 78 22 66 26 58z', '#FFFFFF'), L('M48 48C62 48 72 58 74 72C60 74 48 66 48 48z', ['#3E66B0', '#16294F'], ink, 3), L('M54 56L68 66', None, '#FFFFFF', 4), L('M15 38L0 42L15 47z', '#FFC23D', '#8A5200', 2.5), *eyes(27, 27, 36, 5.5, '#05080F'), L('M38 88L36 99M48 88L50 99', None, '#8A5200', 4)]
branch = [L('M0 64C30 54 66 56 100 40', None, '#8A5A2B', 7), L(leaf((40, 56), 20, 40, 11) + leaf((66, 52), 160, 38, 11) + leaf((20, 60), 150, 30, 9), ['#7ED957', '#2F8A34'], '#1E5A22', 2.5)]
bubble('doelbird', 'Doel', 260, 'Bangladesh', ['#D9F2FF', '#A9D9F5', '#0D2A4A', '#2B6A9A'], '26 9 4 8 92', ['tr 40 -2 -31', 'bl 38 -12 20'], [doel, branch])

ink = '#3A0A1E'
def folk(x, y, r, a, b): return [L(flower((x, y), r, 8, 0, .6), a, ink, 2.5), L(flower((x, y), r*.62, 8, 22, .6), b), L(c(x, y, r*.24), '#FFD84D', ink, 2)]
peacock_eye = [L('M8 92C2 50 26 8 92 8C70 26 66 40 68 62C48 58 30 70 8 92z', ['#1FA36A', '#0B6B52'], ink, 3), L('M30 66C34 44 50 28 74 20C62 34 58 46 58 56C46 54 38 58 30 66z', ['#FFD84D', '#FF9A2A'], ink, 2.5), *folk(38, 58, 25, '#F0304A', '#FF9DB0')]
bubble('rickshawbubble', 'Rickshaw art', 300, 'Bangladesh', ['#FFE36E', '#FFB52E', '#4A0A1E', '#D6224A'], '8 7 12 16 98', ['tl 46 -10 -14', 'br 46 10 14', 'tr 22 6 -8', 'bl 22 -6 8'],
    [peacock_eye, [dict(l) for l in ([L('M92 8C98 50 74 92 8 92C30 74 34 60 32 38C52 42 70 30 92 8z', ['#1B7FD6', '#113E9A'], ink, 3), L('M70 34C66 56 50 72 26 80C38 66 42 54 42 44C54 46 62 42 70 34z', ['#FFD84D', '#FF9A2A'], ink, 2.5)] + folk(62, 42, 25, '#FF5FA2', '#FFE0EE'))], folk(50, 50, 44, '#1B7FD6', '#BFE4FF'), folk(50, 50, 44, '#1FA36A', '#C6F5DC')])

ink = '#5A2A10'
cup = [L('M30 40C24 30 36 26 30 14M50 40C44 30 56 26 50 12M70 40C64 30 76 26 70 14', None, '#FFFFFF', 5, .85), L('M80 54C100 50 100 80 76 78', None, ink, 11), L('M80 54C97 51 97 77 76 75', None, '#FFF6EA', 5),
    L('M14 46L86 46C86 74 76 92 62 92L38 92C24 92 14 74 14 46z', ['#FFFFFF', '#F4DCC2'], ink, 4), L(el(50, 47, 35, 8), ['#D98A4A', '#A85A22'], ink, 3), L('M18 62C36 70 64 70 82 62L80 70C62 78 38 78 20 70z', '#D6224A')]
biscuit = [L(c(50, 50, 38), ['#F7CF8E', '#D99A48'], ink, 5), L(c(36, 38, 4) + c(60, 34, 4) + c(66, 56, 4) + c(44, 62, 4) + c(50, 48, 4), '#A8682A')]
bubble('chatime', 'Cha time', 220, 'Bangladesh', ['#C98048', '#9A5424', '#FFFFFF', '#5A2A10'], '20 6 6 22 96', ['tr 44 8 -24', 'br 24 -30 10'], [cup, biscuit])

ink = '#C25A1A'
def shiuli(x, y, r, t): return [L(flower((x, y), r, 6, t, .5), ['#FFFFFF', '#FFF0E0'], '#E8A878', 2.2), L(c(x, y, r*.27), '#FF7A2A', ink, 1.5)]
bubble('shiulibloom', 'Shiuli', 220, 'Bangladesh', ['#0F6B4C', '#0A4A3A', '#F2FFF8', ''], '10 8 10 17 90', ['tl 48 -14 -16', 'br 44 12 14'],
    [[L(leaf((48, 50), 100, 50, 16) + leaf((44, 52), 200, 46, 15), ['#6CCB6A', '#2A8A4A'], '#0A4A2A', 2.5), *shiuli(38, 40, 32, 0), *shiuli(76, 28, 20, 20), *shiuli(24, 78, 18, 40)],
     [L(leaf((52, 52), 285, 46, 15) + leaf((56, 48), 20, 44, 14), ['#6CCB6A', '#2A8A4A'], '#0A4A2A', 2.5), *shiuli(60, 58, 32, 15), *shiuli(24, 76, 20, 0)]])

# ---- cool
ink = '#2A0508'
dragon = [L('M30 34C22 20 24 8 36 0C36 14 44 22 52 26zM58 26C58 12 66 4 80 2C74 12 76 22 74 34z', ['#FFE7A8', '#D99A2E'], ink, 3), L('M4 70C0 58 14 52 26 48C28 30 48 20 66 26C86 30 98 46 96 66C94 86 78 94 60 92C44 92 34 88 24 86C10 86 6 80 4 70z', ['#FF5A4A', '#A3121E'], ink, 4),
    L('M44 46L66 40C66 54 50 58 44 46z', '#FFE14D', ink, 3), L('M56 42L58 53', None, ink, 4), L(c(12, 64, 2.8), ink), L('M6 74C24 78 40 78 56 72', None, ink, 4), L('M14 76L18 86L23 77zM32 78L37 87L41 77z', '#FFFFFF', ink, 2), L('M82 40L98 30L92 48L100 56L90 62z', ['#FFB23D', '#F0621A'], ink, 3)]
flame = [L('M50 98C22 98 12 74 26 54C32 44 38 40 38 20C54 30 56 42 54 52C62 46 64 36 62 26C82 42 92 64 82 82C76 94 64 98 50 98z', ['#FFC23D', '#F0421A'], '#A3121E', 3), L('M50 94C36 94 34 80 42 70C47 63 50 60 50 52C62 62 70 74 64 86C61 92 56 94 50 94z', '#FFF0A0')]
bubble('reddragon', 'Red dragon', 340, 'Cool', ['#C41E2A', '#6E0A16', '#FFF3E0', '#FFB23D'], '18 6 26 8 116', ['tl 48 -10 -20', '<tr 26 -36 -19', '<tr 22 -14 -16', '<br 40 20 2', 'br 28 -2 6'],
    [dragon, [L(spikes[0]['d'], ['#FFB23D', '#F0621A'], ink, 4)], [L(spikes[0]['d'], ['#FFB23D', '#F0621A'], ink, 4)], [L('M0 40C40 44 60 40 70 14L100 34L84 40C80 78 44 96 0 88z', ['#C41E2A', '#8A0E1A'], ink, 4)], flame])

bolt = 'M62 0L16 56L44 56L30 100L86 38L56 38z'
bubble('voltage', 'Voltage', 300, 'Cool', ['#1B2150', '#0A0D28', '#EAF6FF', '#FFE14D'], '10 6 12 15 88', ['tl 44 -12 -14', 'br 40 10 12', 'tr 18 4 -8'],
    [[L(bolt, None, '#FFE14D', 16, .3), L(bolt, ['#FFFFFF', '#FFD21E'], '#B36A00', 4)], [L(bolt, None, '#5CC8FF', 16, .3), L(bolt, ['#FFFFFF', '#5CC8FF'], '#1B4FB3', 4)], [L(star((50, 50), 46), '#FFFFFF')]])

bubble('neonsign', 'Neon', 280, 'Cool', ['#150A2E', '#0B0618', '#F4EAFF', '#FF3DCB'], '9 8 10 10 84', ['tl 40 -12 -13', 'br 40 12 13', 'tr 16 5 -7'],
    [[L('M50 86C8 58 8 20 32 18C44 18 50 28 50 34C50 28 56 18 68 18C92 20 92 58 50 86z', '#150A2E', '#FF3DCB', 14, .35), L('M50 86C8 58 8 20 32 18C44 18 50 28 50 34C50 28 56 18 68 18C92 20 92 58 50 86z', '#2A0A3E', '#FF7FE0', 6)],
     [L('M50 8L90 82L10 82z', '#0B0618', '#22E5F0', 14, .35), L('M50 8L90 82L10 82z', '#06222E', '#7FF6FF', 6)], [L(star((50, 50), 46), '#7FF6FF')]])

def px(rows, size=None):
    k = 100 / max(len(rows), max(map(len, rows))); out = {}
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            if ch != '.': out.setdefault(ch, []).append(f'M{n(x*k)} {n(y*k)}h{n(k+.4)}v{n(k+.4)}h{n(-k-.4)}z')
    return {ch: ''.join(v) for ch, v in out.items()}
heart = px(['.kk...kk.', 'krrk.krrk', 'krwrkrrrk', 'krrrrrrrk', '.krrrrrk.', '..krrrk..', '...krk...', '....k....'])
ghost = px(['..kkkkk..', '.kbbbbbk.', 'kbwwbwwbk', 'kbwkbwkbk', 'kbbbbbbbk', 'kbbbbbbbk', 'kbbbbbbbk', 'kbkbbbkbk', '.k.kkk.k.'])
coin = px(['.kkkk.', 'kyyyyk', 'kywoyk', 'kywoyk', 'kyyyyk', '.kkkk.'])
bubble('pixelgame', 'Pixel game', 260, 'Cool', ['#2A2F6B', '#1A1D45', '#E9F0FF', '#7CF56A'], '14 8 10 20 96', ['tl 34 -8 -15', 'br 36 8 10', 'br 20 -36 9'],
    [[L(heart['k'], '#12081E'), L(heart['r'], '#FF3D55'), L(heart['w'], '#FFFFFF')], [L(ghost['k'], '#12081E'), L(ghost['b'], '#5CE1FF'), L(ghost['w'], '#FFFFFF')], [L(coin['k'], '#12081E'), L(coin['y'], '#FFD21E'), L(coin['o'], '#D98A12'), L(coin['w'], '#FFF6C0')]])

saturn = [L('M8 66C-2 84 40 78 70 58C100 38 104 12 86 24', None, '#6A4AA8', 13), L(c(48, 48, 30), ['#FFD08A', '#E8678A'], '#4A2060', 4), L('M22 40C36 48 58 44 74 32M20 54C38 62 62 56 78 44', None, '#C24A78', 5, .6), L('M20 58C-2 82 26 86 62 62C98 38 104 14 78 28', None, '#2A1650', 11), L('M20 58C-2 82 26 86 62 62C98 38 104 14 78 28', None, '#D9C2FF', 6)]
rocket = [L('M34 66C18 68 10 82 8 96C24 94 36 86 38 72z', ['#FFD84D', '#F0421A'], '#A3300A', 3), L('M40 40L16 46L26 62zM60 60L54 84L38 74z', ['#FF5A7A', '#B3123E'], '#4A0A28', 3), L('M94 6C64 4 40 24 26 58L42 74C76 60 96 36 94 6z', ['#FFFFFF', '#C2CCE8'], '#2A2A58', 4), L(c(66, 34, 11), ['#BFF0FF', '#2B8BD9'], '#2A2A58', 4)]
bubble('outerspace', 'Outer space', 300, 'Cool', ['#2B1E6E', '#120A36', '#F0EAFF', '#8E7BFF'], '16 7 14 14 96', ['tl 48 -12 -20', 'br 40 10 12', 'tr 16 -8 -5'], [saturn, rocket, [L(star((50, 50), 48), '#FFF3B8')]])

# ---- dreamy
moon = [L('M66 6C34 4 8 28 10 56C12 82 36 98 62 94C40 84 32 64 38 42C42 26 52 14 66 6z', ['#FFF6C8', '#FFC94D'], '#8A5A12', 3.5), L(el(26, 56, 3.4, 4.6), '#5A3A0A'), L('M22 70Q28 76 34 70', None, '#5A3A0A', 3), L(star((76, 34), 18), '#FFFFFF')]
cloud = [L('M20 84C2 84 0 60 18 56C18 36 44 30 54 46C68 36 88 46 84 62C102 64 100 84 84 84z', ['#FFFFFF', '#C9D6FF'], '#5B6BB8', 3.5)]
bubble('goodnight', 'Good night', 240, 'Dreamy', ['#5566C9', '#2C347F', '#FFFFFF', ''], '14 8 14 20 96', ['tl 46 -12 -19', 'br 46 10 12', 'tr 14 -14 -4'], [moon, cloud, [L(star((50, 50), 48), '#FFE9A0')]])

ink = '#8A1238'
berry = [L('M50 98C22 84 6 56 14 36C22 22 40 26 50 32C60 26 78 22 86 36C94 56 78 84 50 98z', ['#FF7A8C', '#E0284E'], ink, 4), L(el(32, 50, 2.6, 4) + el(50, 46, 2.6, 4) + el(68, 50, 2.6, 4) + el(40, 66, 2.6, 4) + el(60, 66, 2.6, 4) + el(50, 82, 2.6, 4), '#FFE9A0'), L('M50 32C36 40 24 34 18 24C30 20 36 20 42 22L36 8C46 10 50 14 50 20C50 14 56 8 66 8L58 22C66 18 74 20 82 24C76 34 64 40 50 32z', ['#7ED957', '#2F8A34'], '#1E5A22', 3)]
cream = [L('M0 0L100 0L100 34C96 56 82 56 78 38C74 24 66 30 64 46C60 74 40 74 38 48C36 30 28 30 24 42C20 56 4 52 0 34z', ['#FFFFFF', '#FFF0F4'])]
bubble('strawberrymilk', 'Strawberry milk', 240, 'Dreamy', ['#FFC2D4', '#FF9DBB', '#6A0F30', '#E0486E'], '18 8 12 20 94', ['tr 42 10 -20', 'br 24 -34 13'], [berry, berry])

ink = '#1E4E8A'
penguin = [L('M50 4C80 4 90 34 88 62C86 88 70 98 50 98C30 98 14 88 12 62C10 34 20 4 50 4z', ['#33507F', '#14233F'], '#0A1424', 4), L('M50 34C58 20 80 26 78 52C80 78 68 92 50 92C32 92 20 78 22 52C20 26 42 20 50 34z', '#FFFFFF'), *eyes(36, 64, 48, 5.5, '#0A1424'), L('M42 56L58 56L50 66z', ['#FFC23D', '#F08A1A'], '#8A4A00', 2.5), cheeks(28, 72, 62, '#FF9DB0'),
    L('M14 30C16 2 84 2 86 30C66 22 34 22 14 30z', ['#FF6A6A', '#D6224A'], '#7A0A22', 3.5), L(c(50, 5, 9), '#FFFFFF', '#9AB8D9', 2.5), L('M12 30C34 20 66 20 88 30L88 37C66 28 34 28 12 37z', '#FFFFFF', '#9AB8D9', 2.5)]
snow = [L('M0 70C6 50 24 48 32 58C40 40 66 42 70 58C80 50 96 56 100 70L100 100L0 100z', ['#FFFFFF', '#D8ECFF'], '#8FBFE8', 3)]
bubble('snowday', 'Snow day', 260, 'Dreamy', ['#BFE3FF', '#8CC4F5', '#0C2E57', '#4A8BC9'], '20 7 26 22 112', ['tl 46 -10 -22', 'br 46 8 8', 'tr 18 -10 -6'], [penguin, snow, [L('M50 4L50 96M10 27L90 73M10 73L90 27M38 12L50 24L62 12M38 88L50 76L62 88', None, '#FFFFFF', 7)]])

# ---- drawing them for a look (the same steps as in the apps)
def svg(b, w, h, words):
    seg = b['style'].split('|'); T, Bo, Li, R, W = map(float, seg[0].split())
    pad = 16; H = h + T + Bo + 2 * pad; W2 = w + 2 * pad; x0, y0 = pad, pad + T
    defs, out = '', {True: '', False: ''}; k = [0]
    def paint(v):
        nonlocal defs
        if not isinstance(v, list): return v or 'none'
        k[0] += 1; i = f"{b['id']}{k[0]}{int(w)}"
        defs += f'<linearGradient id="{i}" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="100" y2="100">' + ''.join(f'<stop offset="{j/(len(v)-1)}" stop-color="{q}"/>' for j, q in enumerate(v)) + '</linearGradient>'
        return f'url(#{i})'
    for g, p in enumerate(seg[1:]):
        behind = p[0] == '<'; at, size, dx, dy = p.lstrip('<').split(); size, dx, dy = float(size), float(dx), float(dy)
        x = x0 + dx if at[1] == 'l' else x0 + w - size + dx; y = y0 + dy if at[0] == 't' else y0 + h - size + dy
        out[behind] += f'<g transform="translate({x} {y}) scale({size/100})">' + ''.join(f'<path d="{l["d"]}" fill="{paint(l.get("f"))}" stroke="{paint(l.get("s"))}" stroke-width="{l.get("w",0)}" stroke-linecap="round" stroke-linejoin="round" opacity="{l.get("o",1)}"/>' for l in b['art'] if l.get('g', 0) == g) + '</g>'
    col = b['colors']
    lines = ''.join(f'<text x="{x0+13+Li}" y="{y0+24+i*21}" font-size="16" font-family="TikTok Sans" fill="{col[2]}">{t}</text>' for i, t in enumerate(words))
    return f'<svg width="{W2}" height="{H}"><defs><linearGradient id="f{b["id"]}{int(w)}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{col[0]}"/><stop offset="1" stop-color="{col[1]}"/></linearGradient>{defs}</defs>{out[True]}<rect x="{x0}" y="{y0}" width="{w}" height="{h}" rx="18" fill="url(#f{b["id"]}{int(w)})" stroke="{col[3] or "none"}" stroke-width="2"/>{lines}{out[False]}</svg>'

if __name__ == '__main__':
    if '--html' in sys.argv:
        cells = ''
        for b in B:
            _, _, Li, R, W = map(float, b['style'].split('|')[0].split())
            cells += f'<div><p>{b["name"]}</p>' + svg(b, max(W, 13*2+Li+R+20), 38, ['ok']) + '<br>' + svg(b, 13*2+Li+R+176, 59, ['Cha at 5? I will bring', 'the samosas']) + '</div>'
        open(sys.argv[sys.argv.index('--html') + 1], 'w').write(f'<style>@font-face{{font-family:"TikTok Sans";src:url(/home/user/porch/src/fonts/tiktok-sans.woff2)}}body{{background:#0c0c0d;margin:0;display:grid;grid-template-columns:repeat(4,1fr);font-family:"TikTok Sans";color:#aaa}}div{{padding:4px 10px}}p{{margin:4px 0}}div:nth-child(8n+5),div:nth-child(8n+6),div:nth-child(8n+7),div:nth-child(8n+8){{background:#fff}}</style>{cells}')
    else:
        for b in B:
            q = lambda s: "'" + s.replace("'", "''") + "'"
            print(f"insert into public.shop_items (id, kind, name, price, style, colors, sort, pack) values ({q(b['id'])}, 'bubble', {q(b['name'])}, {b['price']}, {q(b['style'])}, {q('{' + ','.join(x or 'none' for x in b['colors']) + '}')}, {b['sort']}, {q(b['pack'])}) on conflict (id) do update set style = excluded.style, colors = excluded.colors;")
            print(f"update public.shop_items set art = {q(json.dumps(b['art'], separators=(',', ':')))} where id = {q(b['id'])} and kind = 'bubble';")
