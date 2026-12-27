"""Draws Porch's profile badges: one set of flat, colourful pictures for both apps.

Our own drawings (never someone else's). Run it from the repo's top folder after changing a drawing:
    python3 android/tools/badges.py
It writes android/app/src/main/res/drawable/badge_<name>.xml and src/lib/badgeArt.js. Every picture is 64 by 64.
"""
import json, math, os

def n(v): return f'{round(v, 2):g}'
def fill(d, color): return dict(d=d, fill=color)
def line(d, color, w): return dict(d=d, stroke=color, w=w)
def poly(points, color, r=0, turn=0):
    """r: how round the corners are. turn: degrees around the middle."""
    a = math.radians(turn); c, s = math.cos(a), math.sin(a)
    p = [(32 + (x - 32) * c - (y - 32) * s, 32 + (x - 32) * s + (y - 32) * c) for x, y in points]
    out = dict(d='M' + 'L'.join(f'{n(x)} {n(y)}' for x, y in p) + 'Z', fill=color)
    if r: out.update(stroke=color, w=r)
    return out
def oval(x, y, rx, ry, color): return fill(f'M{n(x - rx)} {n(y)}a{n(rx)} {n(ry)} 0 1 0 {n(2 * rx)} 0a{n(rx)} {n(ry)} 0 1 0 {n(-2 * rx)} 0Z', color)
def dot(x, y, r, color): return oval(x, y, r, r, color)
def box(x, y, w, h, r, color):
    return fill(f'M{n(x + r)} {n(y)}h{n(w - 2 * r)}a{r} {r} 0 0 1 {r} {r}v{n(h - 2 * r)}a{r} {r} 0 0 1 -{r} {r}h{n(2 * r - w)}a{r} {r} 0 0 1 -{r} -{r}v{n(2 * r - h)}a{r} {r} 0 0 1 {r} -{r}Z', color)
def star(x, y, big, small, color, points=5, r=0):
    ps = []
    for i in range(points * 2):
        q = big if i % 2 == 0 else small; a = math.pi * i / points - math.pi / 2
        ps.append((x + q * math.cos(a), y + q * math.sin(a)))
    return poly(ps, color, r)
def twinkle(x, y, r, color): return fill(f'M{n(x)} {n(y - r)}Q{n(x + r * .16)} {n(y - r * .16)} {n(x + r)} {n(y)}Q{n(x + r * .16)} {n(y + r * .16)} {n(x)} {n(y + r)}Q{n(x - r * .16)} {n(y + r * .16)} {n(x - r)} {n(y)}Q{n(x - r * .16)} {n(y - r * .16)} {n(x)} {n(y - r)}Z', color)
def leaf(x, y, angle, size, color):
    a = math.radians(angle); f = lambda u, v: f'{n(x + u * math.cos(a) - v * math.sin(a))} {n(y + u * math.sin(a) + v * math.cos(a))}'
    return fill(f'M{f(0, 0)}Q{f(size * .5, -size * .5)} {f(size, 0)}Q{f(size * .5, size * .5)} {f(0, 0)}Z', color)

HEART = 'M32 56C12 42 6 32 6 22C6 13 13 8 20 8C25 8 29.500 10.500 32 15C34.500 10.500 39 8 44 8C51 8 58 13 58 22C58 32 52 42 32 56Z'
SHIELD = 'M32 5L54 12V30C54 44 45 54 32 59C19 54 10 44 10 30V12Z'
ART = {
    'crown': [poly([(9, 20), (21, 32), (32, 12), (43, 32), (55, 20), (51, 46), (13, 46)], '#FFC531', 3), poly([(32, 12), (43, 32), (55, 20), (51, 46), (32, 46)], '#F9A90B', 3), box(11, 45, 42, 10, 4, '#E58A00'),
              dot(9, 18, 4.5, '#FFE28F'), dot(32, 10, 4.5, '#FFE28F'), dot(55, 18, 4.5, '#FFE28F'), poly([(32, 28), (38, 35), (32, 42), (26, 35)], '#FF5277', 1)],
    'sprout': [line('M32 54V32', '#2C9A55', 5), fill('M32 38C14 38 7 26 7 13C24 13 32 22 32 38Z', '#5DDC83'), line('M15 20L31 36', '#36B865', 2.5), fill('M32 32C32 16 42 7 57 7C57 22 49 32 32 32Z', '#33C26A'),
               line('M48 15L34 30', '#1F9A50', 2.5), fill('M12 57C14 48 22 46 32 46S50 48 52 57Z', '#A0663B'), fill('M12 57C13.500 52 17 49 22 47.500C34 47 40 53 40 57Z', '#C08552')],
    'bot': [line('M32 20V11', '#4D5BD6', 4), dot(32, 9, 5, '#FFC531'), box(4, 30, 9, 14, 4, '#4D5BD6'), box(51, 30, 9, 14, 4, '#4D5BD6'), box(9, 18, 46, 36, 12, '#7D8BFF'), box(9, 36, 46, 18, 9, '#6573F2'),
            box(15, 26, 34, 20, 8, '#23265C'), dot(25, 34, 4, '#6BF5E1'), dot(39, 34, 4, '#6BF5E1'), line('M28 40.500Q32 43 36 40.500', '#6BF5E1', 2.5)],
    'award': [poly([(14, 5), (28, 5), (40, 30), (28, 34)], '#4E8CFF', 1), poly([(50, 5), (36, 5), (24, 30), (36, 34)], '#2C63DB', 1), dot(32, 42, 18, '#F5A00A'), dot(32, 41, 15, '#FFC83D'), star(32, 41, 9, 4.2, '#FFF3C4', r=2)],
    'trophy': [line('M17 14H8C8 26 13 31 21 31', '#F09A05', 5), line('M47 14H56C56 26 51 31 43 31', '#F09A05', 5), fill('M15 7H49V24C49 37 41 43 32 43S15 37 15 24Z', '#FFC531'), fill('M32 7H49V24C49 37 41 43 32 43Z', '#F9A90B'),
               box(28, 41, 8, 9, 1, '#D97F00'), box(17, 48, 30, 10, 4, '#8A5BE8'), box(17, 53, 30, 5, 2.5, '#6E3FD0'), star(32, 23, 9, 4.2, '#FFF3C4', r=2)],
    'zap': [poly([(37, 6), (13, 36), (29, 36), (25, 58), (51, 27), (35, 27)], '#FFD02E', 4), poly([(51, 27), (25, 58), (29, 36), (33, 36), (40, 27)], '#FF9F1C', 3)],
    'bug': [line('M14 24L22 30M12 38H21M15 52L23 45M50 24L42 30M52 38H43M49 52L41 45', '#1F8F4C', 4), line('M26 14L21 7M38 14L43 7', '#1F8F4C', 3.5), dot(32, 18, 9, '#1F8F4C'), oval(32, 38, 15, 19, '#4BD07C'),
            fill('M32 19C40 19 47 27 47 38S40 57 32 57Z', '#2FB463'), line('M32 20V56', '#1F8F4C', 2.5), dot(25, 33, 3, '#C9F7D9'), dot(25, 44, 2.5, '#C9F7D9'), dot(39, 33, 3, '#C9F7D9'), dot(39, 44, 2.5, '#C9F7D9')],
    'heart': [fill(HEART, '#FF5C8D'), fill('M32 56C12 42 6 32 6 22C6 19 7 16 8.500 14C9 30 20 42 40 50C37.500 52 35 54 32 56Z', '#E63A72'), oval(18, 19, 5.5, 4, '#FFC2D6')],
    'camera': [box(20, 9, 24, 14, 5, '#3A4270'), box(5, 16, 54, 40, 10, '#5A67A8'), box(5, 30, 54, 13, 1, '#FF7A59'), dot(32, 36, 15, '#E9ECFF'), dot(32, 36, 11, '#2B3160'), dot(32, 36, 7, '#5CC8FF'), dot(29, 33, 2.5, '#FFFFFF'), dot(50, 23, 3, '#FFD02E')],
    'pen': [poly([(24, 12), (40, 12), (40, 44), (24, 44)], '#FFC531', 0, 45), poly([(32, 12), (40, 12), (40, 44), (32, 44)], '#F59F0B', 0, 45), poly([(24, 3), (40, 3), (40, 9), (24, 9)], '#FF6F91', 3, 45), poly([(23, 9), (41, 9), (41, 14), (23, 14)], '#C9D2E8', 0, 45),
            poly([(24, 44), (40, 44), (32, 60)], '#FFE3C2', 0, 45), poly([(29, 54), (35, 54), (32, 60)], '#3A4270', 1, 45)],
    'music': [fill('M22 12L52 6V16L22 22Z', '#B06BFF'), line('M22 14V48', '#8A3FFC', 5), line('M52 8V42', '#8A3FFC', 5), oval(15.5, 48, 9, 7, '#FF6FB5'), oval(45.5, 42, 9, 7, '#FF6FB5'), oval(13, 46, 3, 2, '#FFD0E7'), oval(43, 40, 3, 2, '#FFD0E7')],
    'code': [box(26, 46, 12, 9, 1, '#2B8A5F'), box(17, 53, 30, 6, 3, '#1F6E4B'), box(5, 7, 54, 41, 8, '#38B67E'), box(10, 12, 44, 31, 5, '#0F3D2C'), line('M23 21L16.500 27.500L23 34M41 21L47.500 27.500L41 34', '#8CF7C0', 4), line('M35 19L29 36', '#FFD02E', 3.5)],
    'gamepad': [fill('M18 16H46C54 16 58 25 60 38C61.500 48 58 54 53 54C47 54 45 44 40 44H24C19 44 17 54 11 54C6 54 2.500 48 4 38C6 25 10 16 18 16Z', '#18AEFF'), fill('M4.500 35C5 46 9 48 12 48C17 47 19 39 24 39H40C45 39 47 47 52 48C55 48 59 46 59.500 35L60 38C61.500 48 58 54 53 54C47 54 45 44 40 44H24C19 44 17 54 11 54C6 54 2.500 48 4 38Z', '#0B86E0'),
                line('M20 24V34M15 29H25', '#0A3F78', 4.5), dot(44, 24, 2.8, '#FFD02E'), dot(49, 29, 2.8, '#FF6F91'), dot(44, 34, 2.8, '#7CF5B0'), dot(39, 29, 2.8, '#FFFFFF')],
    'sparkles': [twinkle(27, 35, 24, '#FFC531'), twinkle(27, 35, 12, '#FFF3C4'), twinkle(50, 14, 11, '#FF7AC6'), twinkle(51, 50, 8, '#7D8BFF')],
    'flame': [fill('M34 4C36 14 52 22 52 39C52 51 43 60 32 60S12 51 12 39C12 31 17 26 19 19C23 21 25 24 26 28C31 22 34 14 34 4Z', '#FF6B2C'), fill('M33 24C35 31 44 35 44 45C44 54 38 60 32 60S20 54 20 46C20 41 23 38 24 34C27 35 28 37 29 40C32 36 33 30 33 24Z', '#FFB01F'), fill('M32 42C34 46 38 48 38 53C38 57 35 60 32 60S26 57 26 53C26 48 31 47 32 42Z', '#FFF0B0')],
    'rocket': [poly([(26, 48), (38, 48), (32, 62)], '#FFB01F', 2, 45), poly([(29, 48), (35, 48), (32, 56)], '#FFF0B0', 1, 45), poly([(22, 30), (12, 44), (22, 46)], '#FF5277', 3, 45), poly([(42, 30), (52, 44), (42, 46)], '#D9305A', 3, 45),
               poly([(32, 2), (40, 12), (43, 24), (42, 46), (22, 46), (21, 24), (24, 12)], '#EEF1FF', 2, 45), poly([(32, 2), (40, 12), (43, 24), (42, 46), (32, 46)], '#C5CCF0', 2, 45), poly([(32, 2), (39, 12), (25, 12)], '#FF5277', 2, 45), dot(36.2, 27.8, 6.5, '#3A4270'), dot(36.2, 27.8, 4.3, '#5CC8FF')],
    'shield': [fill(SHIELD, '#FF8A3D'), fill('M32 5L54 12V30C54 44 45 54 32 59Z', '#F06A1A'), fill('M32 17L46 28V41C46 43 44.500 44.500 42.500 44.500H21.500C19.500 44.500 18 43 18 41V28Z', '#FFFFFF'), dot(25.5, 35, 2.4, '#F06A1A'), dot(32, 35, 2.4, '#F06A1A'), dot(38.5, 35, 2.4, '#F06A1A')],
    'verified': [star(32, 32, 27, 22, '#1D9BF0', 10, 5), star(32, 32, 19, 16, '#4DB6FF', 10, 4), line('M22 33L29 40L43 25', '#FFFFFF', 6)],
    'star': [star(32, 34, 26, 12.5, '#FFC531', r=5), poly([(32, 8), (39.3, 23.9), (56.7, 26), (43.9, 37.9), (47.3, 55), (32, 46.5)], '#F9A90B', 5), star(32, 34, 11, 5.5, '#FFF3C4', r=2)],
    'gem': [poly([(18, 9), (46, 9), (59, 25), (32, 57), (5, 25)], '#38CFFF', 3), poly([(46, 9), (59, 25), (43, 25)], '#1597E8', 2), poly([(18, 9), (5, 25), (21, 25)], '#9BEBFF', 2), poly([(32, 9), (43, 25), (21, 25)], '#C9F5FF'), poly([(43, 25), (59, 25), (32, 57)], '#147FD6', 1), poly([(21, 25), (43, 25), (32, 57)], '#28AEF5'), twinkle(50, 12, 8, '#FFFFFF')],
    'laurel': [line('M24 56C10 48 7 32 13 14M40 56C54 48 57 32 51 14', '#E0A512', 3.5)] + [leaf(*p, c) for p, c in zip(
        [(13, 16, -75, 14), (10, 26, -140, 13), (11, 26, -45, 13), (10, 37, -155, 12), (12, 37, -30, 13), (15, 47, 175, 13), (16, 46, -15, 12), (51, 16, -105, 14), (54, 26, -40, 13), (53, 26, -135, 13), (54, 37, -25, 12), (52, 37, -150, 13), (49, 47, 5, 13), (48, 46, -165, 12)],
        ['#FFD75E', '#FFC531', '#F9A90B'] * 5)] + [star(32, 32, 9, 4.2, '#FF6B2C', r=2)],
    'sword': [poly([(32, -4), (38, 6), (38, 42), (26, 42), (26, 6)], '#DCE6F7', 1, 45), poly([(32, -4), (38, 6), (38, 42), (32, 42)], '#A9BAD9', 1, 45), poly([(18, 42), (46, 42), (46, 47), (18, 47)], '#FFC531', 3, 45), poly([(29, 49), (35, 49), (35, 58), (29, 58)], '#8A5BE8', 1, 45), poly([(28, 60), (36, 60), (36, 64), (28, 64)], '#FFC531', 3, 45)],
    'hash': [dot(32, 32, 27, '#12B98F'), fill('M32 5A27 27 0 0 1 32 59A27 27 0 0 0 32 5Z', '#0E9C79'), line('M27 18L23 46M41 18L37 46M18 26H47M17 38H46', '#FFFFFF', 5)],
    'cake': [line('M32 20V12', '#5CC8FF', 5), fill('M32 1C35 5 36 6.500 36 8.500A4 4 0 0 1 28 8.500C28 6.500 29 5 32 1Z', '#FFB01F'), box(12, 20, 40, 18, 6, '#FF8FC0'), box(6, 34, 52, 24, 7, '#FFD9A0'), fill('M6 41C6 37 9 34 13 34H51C55 34 58 37 58 41V43C54 48 50 48 47 43C44 48 40 48 37 43C34 48 30 48 27 43C24 48 20 48 17 43C14 48 10 48 6 43Z', '#FF5C8D'), dot(20, 27, 2.2, '#FFF3C4'), dot(32, 29, 2.2, '#FFF3C4'), dot(44, 27, 2.2, '#FFF3C4')],
    'sun': [star(32, 32, 28, 19, '#FF9F1C', 12, 3), dot(32, 32, 17, '#FFD02E'), dot(26, 30, 2.3, '#8A4B00'), dot(38, 30, 2.3, '#8A4B00'), line('M26 37Q32 42 38 37', '#8A4B00', 2.8)],
    'moon': [fill('M41 7A26 26 0 1 0 57 41A22 22 0 0 1 41 7Z', '#8C83FF'), fill('M20 16A26 26 0 0 0 57 41A26 26 0 1 1 20 16Z', '#6A5CF0'), twinkle(48, 20, 9, '#FFD75E'), twinkle(36, 30, 5, '#FFF3C4')],
    'globe': [dot(32, 32, 27, '#28A8F5'), fill('M12 14C20 10 30 12 30 18S20 22 20 28S28 34 26 40S16 42 12 50A27 27 0 0 1 12 14Z', '#4BD07C'), fill('M42 7A27 27 0 0 1 58 38C52 40 50 34 44 34S36 28 40 22S40 14 42 7Z', '#4BD07C'), fill('M34 46C38 42 46 44 48 48A27 27 0 0 1 34 58.900C31 54 31 49 34 46Z', '#2FB463')],
    'book': [poly([(6, 14), (30, 18), (30, 56), (6, 50)], '#FF6F91', 3), poly([(58, 14), (34, 18), (34, 56), (58, 50)], '#E0466C', 3), poly([(11, 9), (32, 15), (32, 51), (11, 45)], '#FFFFFF', 2), poly([(53, 9), (32, 15), (32, 51), (53, 45)], '#DDE3F5', 2), line('M17 20L27 23M17 28L27 31M17 36L27 39M47 20L37 23M47 28L37 31', '#9AA7CC', 2.5)],
    'cat': [poly([(9, 8), (26, 17), (10, 31)], '#FF9F43', 4), poly([(55, 8), (38, 17), (54, 31)], '#FF9F43', 4), poly([(13, 14), (21, 18), (13, 24)], '#FF8FB0', 2), poly([(51, 14), (43, 18), (51, 24)], '#FF8FB0', 2), oval(32, 37, 25, 21, '#FFB45E'), line('M32 17V24M24 18L25 24M40 18L39 24', '#E57F1B', 3.5), oval(22, 35, 3.6, 4.6, '#33264D'), oval(42, 35, 3.6, 4.6, '#33264D'), dot(23.3, 33.3, 1.4, '#FFFFFF'), dot(43.3, 33.3, 1.4, '#FFFFFF'), poly([(30, 42), (34, 42), (32, 44)], '#E0466C', 2), line('M25 47Q28.500 50 32 46Q35.500 50 39 47', '#7A3E12', 2.5)],
    'ghost': [fill('M32 6C45 6 53 15 53 28V56C53 59 50 59.500 48 57.500L43 53L37.500 58C36 59.500 34 59.500 32.500 58L26.500 53L21 57.500C19 59.500 11 60 11 56V28C11 15 19 6 32 6Z', '#EDEBFF'), fill('M37 6.600C47 8.500 53 17 53 28V56C53 59 50 59.500 48 57.500L43 53C46 40 46 20 37 6.600Z', '#C9C3FF'), oval(24, 28, 4, 5.5, '#33264D'), oval(39, 28, 4, 5.5, '#33264D'), oval(31.500, 39, 3.5, 4.5, '#33264D'), oval(17.5, 36, 3, 2, '#FFB3D1'), oval(45, 36, 3, 2, '#FFB3D1')],
}

def android(parts):
    out = ['<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="64dp" android:height="64dp" android:viewportWidth="64" android:viewportHeight="64">']
    for p in parts:
        f = f' android:fillColor="{p["fill"]}"' if 'fill' in p else ''
        s = f' android:strokeColor="{p["stroke"]}" android:strokeWidth="{p["w"]}" android:strokeLineCap="round" android:strokeLineJoin="round"' if 'stroke' in p else ''
        out.append(f'    <path android:pathData="{p["d"]}"{f}{s} />')
    return '\n'.join(out + ['</vector>', ''])

if __name__ == '__main__':
    top = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
    for name, parts in ART.items():
        with open(os.path.join(top, 'android/app/src/main/res/drawable', f'badge_{name}.xml'), 'w') as f: f.write(android(parts))
    with open(os.path.join(top, 'src/lib/badgeArt.js'), 'w') as f:
        f.write("// Made by android/tools/badges.py: change the drawings there, not here. [path, fill, stroke, stroke width]\nexport const BADGE_ART = {\n")
        for name, parts in ART.items(): f.write(f'  {name}: {json.dumps([[p["d"], p.get("fill"), p.get("stroke"), p.get("w")] for p in parts])},\n')
        f.write('};\n')
    print(len(ART), 'badges')
