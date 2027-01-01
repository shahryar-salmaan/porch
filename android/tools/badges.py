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

# The three tests (180): what someone's result looks like among their badges. Each test has a shape of its own.
def crest(light, dark, edge):
    """Personality: a crest, one colour for each of the four families."""
    out = 'M32 3L56 13V33C56 47 45 56 32 61C19 56 8 47 8 33V13Z'
    return [fill(out, edge), fill('M32 8L51.500 16V33C51.500 44 43 52 32 56.200C21 52 12.500 44 12.500 33V16Z', light), fill('M32 8L51.500 16V33C51.500 44 43 52 32 56.200Z', dark)]
def medal(light, dark, edge):
    """Brain test: a round medal with a cogged edge."""
    return [star(32, 32, 29, 25.5, edge, 14, 3), dot(32, 32, 23, light), fill('M32 9A23 23 0 0 1 32 55Z', dark)]
def love(light, dark):
    """EQ test: a heart."""
    return [fill('M32 60C10 45 3 34 3 22C3 11 11 5 19 5C25 5 29.500 8 32 13C34.500 8 39 5 45 5C53 5 61 11 61 22C61 34 54 45 32 60Z', dark),
            fill('M32 54C13 41 7.500 32 7.500 22C7.500 14 13 9.500 19.500 9.500C26 9.500 30 14 32 20C34 14 38 9.500 44.500 9.500C51 9.500 56.500 14 56.500 22C56.500 32 51 41 32 54Z', light)]
W, CREAM, GOLD, INK = '#FFFFFF', '#FFF3C4', '#FFD02E', '#23265C'
MIND, SOUL, HOME, PLAY = ('#8B86FF', '#6C63F2', '#3F36B8'), ('#4CCB85', '#2BAF69', '#127345'), ('#57A8FF', '#2F86EE', '#1557B0'), ('#FFA14D', '#F5822A', '#B4500C')
ART.update({
    'test_intj': crest(*MIND) + [poly([(17, 23), (27, 19), (27, 41), (17, 45)], W, 1.5), poly([(27, 19), (37, 23), (37, 45), (27, 41)], '#D9D6FF', 1.5), poly([(37, 23), (47, 19), (47, 41), (37, 45)], W, 1.5),
                                 line('M21 38L25 33L31 35L35 29', '#FF7A59', 2.6), line('M39.500 24L44.500 29M44.500 24L39.500 29', '#E63A72', 2.8)],
    'test_intp': crest(*MIND) + [box(19, 24, 22, 22, 3, W), dot(30, 21.5, 5, W), dot(43.5, 35, 5, W), dot(19, 35, 4.6, '#8B86FF'), dot(30, 46, 4.6, '#776FF6'), dot(36, 29, 1.8, GOLD)],
    'test_entj': crest(*MIND) + [dot(32, 19, 4.2, W), dot(32, 19, 1.8, '#6C63F2'), line('M32 23V46', W, 4), line('M24.500 28H39.500', W, 3.6), line('M18.500 35C19 43 25 47 32 47S45 43 45.500 35', W, 4), poly([(14.5, 37), (18, 31.5), (22, 37)], W, 1.5), poly([(42, 37), (46, 31.5), (49.5, 37)], W, 1.5)],
    'test_entp': crest(*MIND) + [dot(32, 28, 11, GOLD), box(26.5, 36, 11, 5, 1, GOLD), fill('M32 17A11 11 0 0 1 32 39Z', '#FFB01F'), line('M28.500 28L32 31.500L35.500 28M32 31.500V38', '#8A4B00', 2), box(27, 41, 10, 3, 1.5, W), box(28.5, 45, 7, 3, 1.5, W),
                                 line('M17 27H15M47 27H49M20 17L18.500 15.500M44 17L45.500 15.500', CREAM, 2.4)],
    'test_infj': crest(*SOUL) + [line('M26 20C26 13 38 13 38 20', W, 2.6), box(24, 19, 16, 4.5, 2, W), box(22, 24, 20, 17, 5, CREAM), box(24, 42, 16, 4.5, 2, W), fill('M32 26C35 29.500 37 31.500 37 34.500A5 5 0 0 1 27 34.500C27 31.500 29.500 30 32 26Z', '#FF9F1C'), line('M32 47V51', GOLD, 2.6)],
    'test_infp': crest(*SOUL) + [fill('M36 17A15 15 0 1 0 47 38A12.500 12.500 0 0 1 36 17Z', CREAM), twinkle(43, 24, 6, GOLD), twinkle(37, 33, 3.5, W)],
    'test_enfj': crest(*SOUL) + [dot(32, 32, 15.5, W), dot(32, 32, 12, '#127345'), poly([(32, 21), (36, 32), (28, 32)], '#FF5277', 1, 38), poly([(28, 32), (36, 32), (32, 43)], W, 1, 38), dot(32, 32, 2, INK)],
    'test_enfp': crest(*SOUL) + [poly([(35, 13), (46, 23), (33, 40), (23, 26)], '#FF6F91', 1.5), poly([(35, 13), (46, 23), (33, 40)], '#FFB01F', 1.5), line('M35 13L33 40M23 26L46 23', W, 1.8), line('M33 40C29 43 34 45 30 48C27 50 24 47 21 49', W, 2.2), dot(30.5, 47.5, 2, GOLD)],
    'test_istj': crest(*HOME) + [dot(32, 23, 9, GOLD), dot(32, 21.5, 3.4, '#2F86EE'), line('M32 32V48', GOLD, 4.6), line('M33 40H39M33 47H38', GOLD, 4), fill('M32 14A9 9 0 0 1 32 32Z', '#FFB01F'), dot(32, 21.5, 3.4, '#1557B0')],
    'test_isfj': crest(*HOME) + [fill('M15 33C15 22 22 17 32 17S49 22 49 33C46.500 30 43 30 40.500 33C38 30 34.500 30 32 33C29.500 30 26 30 23.500 33C21 30 17.500 30 15 33Z', '#FF6F91'), fill('M32 17C27 21 24 26 23.500 33C26 30 29.500 30 32 33C34.500 30 38 30 40.500 33C40 26 37 21 32 17Z', W),
                                 line('M32 17V14M32 33V44C32 48.500 26 48.500 26 44.500', W, 2.8)],
    'test_estj': crest(*HOME) + [box(20, 18, 24, 30, 4, '#A0663B'), box(22.5, 21, 19, 24.5, 2, W), box(27, 15, 10, 6.5, 2.5, GOLD), line('M25.500 28L27 29.500L30 26.500M25.500 35L27 36.500L30 33.500', '#2BAF69', 2.2), line('M33 28.500H38.500M33 35.500H38.500M26 41H38.500', '#9FB6D6', 2.2)],
    'test_esfj': crest(*HOME) + [line('M44 28C50 27 50 38 42 38', W, 3.2), line('M21 36L14.500 27', W, 4.4), fill('M20 32C20 26 25 24 32 24S44 26 44 32C44 41 39 45 32 45S20 41 20 32Z', W), fill('M32 24C39 24 44 26 44 32C44 41 39 45 32 45Z', '#D6E6FA'), dot(32, 21, 2.6, GOLD), fill('M32 40C27 36.500 26 34.500 26 32.800C26 29.500 30.500 29 32 31.800C33.500 29 38 29.500 38 32.800C38 34.500 37 36.500 32 40Z', '#FF5C8D')],
    'test_istp': crest(*PLAY) + [poly([(29, 28), (35, 28), (35, 50), (29, 50)], W, 2, 40), dot(39.5, 23, 8.5, W), poly([(29.2, 12), (34.8, 12), (34.8, 22), (29.2, 22)], '#F5822A', 1, 40), dot(20.8, 45.3, 1.8, '#B4500C')],
    'test_isfp': crest(*PLAY) + [fill('M32 17C42 17 49 23.500 49 32C49 38 44 38.500 40.500 38.500C36 38.500 38 42.500 37 45C36 47.500 33.500 47.500 31 47.500C22 47.500 15 41 15 32.500S22 17 32 17Z', W), dot(24, 29, 3.2, '#FF5277'), dot(31, 23.5, 3.2, GOLD), dot(39.5, 25.5, 3.2, '#2BAF69'), dot(43, 32.5, 2.6, '#2F86EE'), dot(23, 37.5, 3.2, '#6C63F2')],
    'test_estp': crest(*PLAY) + [fill('M16 34C16 23 23 16 32.500 16C42 16 48 23 48 32V40C48 45 45 48 40.500 48H28C20.500 48 16 42 16 34Z', '#E6344C'), fill('M16 34C16 23 23 16 32.500 16C24 20 21 27 21 34C21 41 24 46 28 48C20.500 48 16 42 16 34Z', '#B71F38'),
                                 fill('M31 25H46.500C48 28.500 48.500 32 48 36H31C26.500 36 26.500 25 31 25Z', INK), line('M34 29H42', '#8FD3FF', 2.4), line('M38 42.500H44', W, 2.6), line('M28 20.500C30 19.300 33 19 35 19.200', '#FF9AA8', 2.4)],
    'test_esfp': crest(*PLAY) + [star(32, 32, 18, 12, GOLD, 10, 2), dot(32, 32, 11, CREAM), dot(28, 30.5, 1.7, '#8A4B00'), dot(36, 30.5, 1.7, '#8A4B00'), line('M27.500 35Q32 39 36.500 35', '#8A4B00', 2.2)],
    'test_brain_18': medal('#FFD75E', '#F9B51B', '#D98200') + [line('M22 24H18C18 31 20 33 24 34M42 24H46C46 31 44 33 40 34', W, 3), fill('M22 19H42V30C42 36 38 39 32 39S22 36 22 30Z', W), box(30, 38, 4, 6, 1, W), box(24, 43, 16, 4.5, 2, W), star(32, 28, 6, 2.8, '#F59F0B', r=1)],
    'test_brain_15': medal('#B99BFF', '#9A72F5', '#5F37BE') + [dot(25, 27, 7, '#FF9CC4'), dot(23, 35, 6.5, '#FF9CC4'), dot(28, 40, 6, '#FF9CC4'), dot(39, 27, 7, '#FF7DB1'), dot(41, 35, 6.5, '#FF7DB1'), dot(36, 40, 6, '#FF7DB1'), box(26, 23, 6, 20, 1, '#FF9CC4'), box(32, 23, 6, 20, 1, '#FF7DB1'),
                                 line('M32 21V45M27 28C24 28 23 30 23 32M27 38C27 35 25 35 24 35.500M37 28C40 28 41 30 41 32M37 38C37 35 39 35 40 35.500', '#C2367B', 2)],
    'test_brain_11': medal('#5FC3FF', '#2FA0EF', '#1465AE') + [dot(31, 33, 13.5, W), dot(31, 33, 9.5, '#FF5277'), dot(31, 33, 5.5, W), dot(31, 33, 2.4, '#FF5277'), line('M31 33L43 21', INK, 2.4), poly([(41, 18), (42, 22), (46, 23), (49, 19.5), (45.5, 18.5), (44.5, 15)], GOLD, 1)],
    'test_brain_7': medal('#59D6BE', '#2DB99F', '#12776A') + [poly([(35, 14), (21, 34), (31, 34), (28, 50), (44, 28), (34, 28)], GOLD, 2.5), poly([(44, 28), (28, 50), (31, 34), (36, 28)], '#FFB01F', 1)],
    'test_brain_0': medal('#A9DB62', '#86C23C', '#4D8415') + [line('M32 46V32', W, 3.6), fill('M32 35C23 35 18 29 18 21C27 21 32 26 32 35Z', W), fill('M32 31C32 23 37 18 46 18C46 26 41 31 32 31Z', '#EAF8D2'), line('M23 47H41', W, 3.6)],
    'test_feelings_self': love('#B48BFF', '#6A3FC0') + [box(29.8, 36, 4.4, 12, 2, W), oval(32, 27, 9.5, 12, W), oval(32, 27, 6.5, 9, '#CFF1FF'), line('M29 27L33 22M30.500 31.500L35.500 25.500', W, 2)],
    'test_feelings_calm': love('#6CC6F5', '#1F6FA8') + [line('M16 24C20 19 24 19 28 23S36 27 40 23S46 20 48 22', W, 4), line('M19 33C22 29 26 29 29 32S36 35.500 39 32S43 30 45 31', '#DDF3FF', 4), line('M26 41.500C28 39.500 30 39.500 32 41S36 42 38 40.500', W, 4)],
    'test_feelings_read': love('#5FD493', '#17804A') + [oval(23.5, 26, 7.5, 9, W), oval(40.5, 26, 7.5, 9, W), dot(26, 28, 3.8, INK), dot(43, 28, 3.8, INK), dot(27.3, 26.5, 1.3, W), dot(44.3, 26.5, 1.3, W), line('M27 41Q32 44.500 37 41', W, 3)],
    'test_feelings_care': love('#FFB04A', '#D26A08') + [fill('M32 44C22 37 19 32 19 27C19 18 29 17 32 24C35 17 45 18 45 27C45 32 42 37 32 44Z', '#FF5C7A'), oval(25, 25, 2.6, 2, '#FFD0DA')],
    'test_feelings_bond': love('#FF85B0', '#C2366B') + [line('M15 32C20 22 27 19 32 19S44 22 49 32', W, 4), line('M13.500 33H50.500', W, 4.4), line('M23 24V32M32 20V32M41 24V32', W, 2.8), line('M22 40C25 38 27 38 30 40S35 42 38 40S41 39 42 39.500', '#FFE0EC', 3)],
})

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
