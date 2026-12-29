"""Run with python3 supabase/tools/after_hours.py > supabase/migrations/172_after_hours.sql.
Uses the 100-unit layer format from shop_frames.py. Keep all mechanics in the existing shop.
"""
import json
from math import cos, radians, sin

WHITE = '#FFFCED'
GOLD = ['#AA652F', '#FFF3B2', '#D58C43', '#FFF1A4', '#995120']
ICE = ['#826EFF', '#B6FFFF', '#439AF4', '#EEFDFF']
ROSE = ['#FFBFA4', '#FF536C', '#AE123F', '#FF9072']


def point(angle, radius, x=50, y=50):
    a = radians(angle)
    return f'{x + radius*cos(a):.1f} {y + radius*sin(a):.1f}'


def circle(x, y, r):
    return f'M{x-r} {y}a{r} {r} 0 1 0 {2*r} 0a{r} {r} 0 1 0 {-2*r} 0Z'


def line(d, s, w, **attrs):
    return dict(d=d, s=s, w=w, **attrs)


def fill(d, f, **attrs):
    return dict(d=d, f=f, **attrs)


def arc(a, span, r):
    return f'M{point(a,r)}A{r} {r} 0 0 1 {point(a+span,r)}'


def star(x, y, r):
    return (f'M{x} {y-r}Q{x+1} {y-1} {x+r*.72} {y}Q{x+1} {y+1} {x} {y+r}'
            f'Q{x-1} {y+1} {x-r*.72} {y}Q{x-1} {y-1} {x} {y-r}Z')


def rim(metal, base):
    return [line(circle(50, 50, 41), base, 4), line(circle(50, 50, 41), metal, 2.3),
            line(circle(50, 50, 44), metal, .6)]


def meridian():
    ticks = ''.join(f'M{point(a,45)}L{point(a,48 if a%30 == 0 else 46)}' for a in range(0,360,6))
    return rim(GOLD, '#392239') + [
        line(ticks, GOLD, .78, m='back'),
        line(arc(32, 98, 48)+arc(212, 98, 48), GOLD, 1, m='spin'),
        fill(circle(98, 50, 2)+circle(2, 50, 2), WHITE, m='spin'),
        fill('M23 3C-2 1 -5 34 22 33C10 27 10 10 23 3Z', GOLD, s='#673C30', w=.55),
        fill('M14 6Q-3 21 17 31Q-4 23 14 6Z', WHITE, m='glow'),
        fill(star(22, 16, 9), WHITE, m='twinkle'),
        fill(star(89, 79, 13)+star(78, 88, 6), GOLD, m='twinkle', p=.5),
        fill(star(89, 79, 6), WHITE, m='glow')]


def glacier():
    art = rim(ICE, '#192253')
    for a in (40, 220):
        for j, length in [(-14, 56), (13, 54), (0, 64)]:
            b = a+j
            tip, root = point(b+4, length), point(b, 38)
            art += [fill(f'M{root}L{point(b-8,46)}L{tip}L{point(b+8,46)}Z',
                         ICE, s='#325890', w=.7),
                    fill(f'M{root}L{tip}L{point(b+8,46)}Z', '#3631B3', o=.64),
                    line(f'M{root}L{tip}L{point(b-8,46)}', '#D6FFFF', .85, m='glow', p=(j+14)/32)]
    return art + [
        line(arc(84, 69, 46)+arc(264, 69, 46), '#79F6FF', 2, m='back'),
        line(arc(84, 19, 46)+arc(264, 19, 46), WHITE, 1, m='back'),
        fill(star(15, 16, 9), WHITE, m='twinkle'),
        fill(star(91, 73, 8), WHITE, m='twinkle', p=.5)]


def lily(x, y, radius):
    petals = ''
    veins = ''
    for a in range(0, 360, 45):
        def at(t, r):
            return point(a+t, r*radius, x, y)
        petals += f'M{x} {y}Q{at(-25,.85)} {at(25,1)}Q{at(4,.68)} {x} {y}Z'
        veins += f'M{x} {y}Q{at(30,.5)} {at(40,.8)}'
    return [fill(petals, ROSE, s='#FF8691', w=.6),
            line(veins, '#FFD3A1', .6), fill(circle(x, y, radius*.17), GOLD)]


def lacquer():
    return rim(ROSE, '#491329') + [
        line(arc(15, 135, 46)+arc(195, 135, 46), GOLD, .9, m='spin'),
        fill('M4 76Q-2 61 6 49Q4 63 11 71Q11 57 19 52Q18 71 4 76Z', ROSE, m='sway', q=[8,75]),
        fill('M9 79Q21 98 45 97Q30 93 26 87Q39 91 46 86Q22 82 9 79Z', ROSE, m='sway', q=[10,80]),
        line('M86 23Q94 30 98 48M84 21Q90 35 91 43', GOLD, .9),
        fill('M98 43L101 49L98 55L95 49Z M91 39L93 44L91 49L89 44Z', GOLD, m='bob'),
        *lily(84, 17, 14), *lily(16, 81, 18),
        fill(star(16,81,9), WHITE, m='twinkle'), fill(star(84,17,7), WHITE, m='twinkle', p=.5)]


# Each row is frame, effect, name, profile and bubble. Name stops are split by display mode.
def collection(pack, index, frame, effect, name, profile, bubble):
    def add(kind, title, price, style, colors, art=None):
        key = title.lower().replace(' ', '')
        assert key.isalpha() and len(key) <= 20
        data = "'" + json.dumps(art, separators=(',', ':')) + "'::jsonb" if art else 'null'
        return (f"('{key}', '{kind}', '{title}', {price}, '{style}', "
                f"'{{{','.join(colors)}}}', {index-1200}, '{pack}', {data})")

    return [add('frame', frame[0], 300, 'ring', profile[1], frame[1]),
            add('effect', effect[0], 180, effect[1], profile[1], effect[2]),
            add('name', name[0], 150, 'shine', name[1]),
            add('profile', profile[0], 150, 'aura', profile[1]),
            add('bubble', bubble[0], 220, '5 5 17 17 76|tl 24 -5 -6|br 20 4 5', bubble[1], bubble[2])]


def rows():
    yield from collection('After Hours', 0, ('Meridian', meridian()),
        ('Meteor Veil', 'dash', [
            fill('M8 84L99 1L16 92Z', GOLD, o=.6), line('M12 88L78 22', WHITE, 2),
            fill(star(12,88,12), WHITE), fill(star(45,62,6), '#FFCA73'),
            fill('M22 73L93 7L27 78Z', WHITE, g=1), fill(star(24,75,9), '#FFE09E', g=1)]),
        ('Burnished', ['#703716','#995208','#552033','#FFBB72','#FFF2B8','#F79962']),
        ('Observatory', ['#604181','#DA8747']),
        ('Gilt Edge', ['#362440','#191727','#FFF0CF','#BC8B54'], [
            fill('M81 11C-6 2 -4 101 83 90C39 78 39 26 81 11Z', GOLD),
            fill(star(73,48,28), WHITE), fill(star(46,48,44), GOLD, g=1)]))
    yield from collection('Polar Glass', 1, ('Icefall', glacier()),
        ('Refraction', 'rise', [
            fill('M50 5L77 44L50 95L22 44Z', ICE, o=.84),
            fill('M50 5V95L77 44Z', '#A8FFFF', o=.8), line('M50 5L22 44H77', WHITE, 3),
            fill(star(50,50,29), '#CDFBFF', g=1), fill(star(67,37,12), WHITE, g=1),
            fill('M47 26L58 50L47 75L36 50Z', ICE, g=2)]),
        ('Ion Blue', ['#154B99','#006775','#45309E','#76ADFF','#BCFFFF','#B29EFF']),
        ('Blue Hour', ['#384ED0','#21BECA']),
        ('Cut Glass', ['#162C54','#222047','#DFFAFF','#5EBAD7'], [
            fill('M42 3L91 49L42 95L9 49Z', ICE), fill('M42 3L42 95L91 49Z','#766BE4'),
            line('M42 3L9 49H91',WHITE,4), fill(star(55,51,42),'#B3FFFF',g=1)]))
    yield from collection('Red Silk', 2, ('Lacquer', lacquer()),
        ('Silk Rain', 'drift', [
            fill('M12 91Q8 26 84 11Q79 77 12 91Z', ROSE),
            fill('M12 91Q50 78 84 11Q79 77 12 91Z','#FFB2AB'),
            fill('M70 76Q27 69 38 15Q73 43 70 76Z', ROSE, g=1),
            fill(star(50,50,24), GOLD, g=2)]),
        ('Rose Ink', ['#932044','#AD3138','#731054','#FF94A3','#FFE1C2','#FA87AF']),
        ('Mulberry', ['#AA2153','#E37D69']),
        ('Camellia', ['#521C37','#2A1229','#FFEADC','#C96976'], [
            *lily(50,50,48), fill('M92 10Q85 86 8 90Q31 24 92 10Z', ROSE, g=1)]))


if __name__ == '__main__':
    print('-- Original shop art. Regenerate with supabase/tools/after_hours.py. Preserve owner prices and visibility.')
    print('insert into public.shop_items (id, kind, name, price, style, colors, sort, pack, art) values')
    print(',\n'.join(rows()))
    print('on conflict (id) do update set art = excluded.art, colors = excluded.colors, style = excluded.style')
    print('where shop_items.pack = excluded.pack and shop_items.kind = excluded.kind;')
