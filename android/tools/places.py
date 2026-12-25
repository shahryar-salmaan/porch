#!/usr/bin/env python3
"""Makes app/src/main/assets/places_bd.tsv, the towns and stations the trip alarm knows without internet.

  curl -O https://download.geonames.org/export/dump/BD.zip
  python3 -I places.py BD.zip ../app/src/main/assets/places_bd.tsv

Data: GeoNames (geonames.org), licence CC BY 4.0.
"""
import math, os, re, sys, unicodedata, zipfile

NOW = {'Chittagong': 'Chattogram', 'Comilla': 'Cumilla', 'Jessore': 'Jashore', 'Bogra': 'Bogura', 'Barisal': 'Barishal', 'Maulvibazar': 'Moulvibazar',
       'Kishoregonj': 'Kishoreganj', 'Brahmanbaria': 'Brahmanbaria', 'Nilphamari Zila': 'Nilphamari', 'Lalmonirhat District': 'Lalmonirhat', 'Chapai Nababganj': 'Chapainawabganj'}

def flat(s):
    s = unicodedata.normalize('NFKD', s)
    return re.sub(r'\s+', ' ', ''.join(c for c in s if not unicodedata.combining(c)).replace('`', "'").replace('’', "'")).strip()

def tidy(s):
    s = flat(s)
    s = re.sub(r'\s+(Upazila Parishad|Upazila|Thana|Zila|District|Subdistrict)$', '', s)
    for old, new in NOW.items(): s = re.sub(r'\b%s\b' % old, new, s)
    return s

def far(a, b): return math.hypot((a[0] - b[0]) * 111.2, (a[1] - b[1]) * 111.2 * math.cos(math.radians(a[0])))
def key(s): return re.sub(r'[^a-z]', '', flat(s).lower())
def names(r): return {key(n) for n in [r['name'], *r['alt']]} - {''} | {key(tidy(n)) for n in [r['name'], *r['alt']]} - {''}

def bones(s):
    """Srimangal and Sreemangal are the same place: compare the consonants only."""
    s = key(tidy(s)).replace('ph', 'f').replace('v', 'b').replace('w', 'b').replace('z', 'j').replace('q', 'k').replace('c', 'k')
    return re.sub(r'(.)\1+', r'\1', re.sub(r'[aeiouyh]', '', s))

FOREIGN = re.compile(r'huyen|xian|distre[tc]t|distrito|eparchia|piirikunta|koan|jela|jila|jilla|zila|destrict|upajela|upajila|awbazyla|division|bibhag')

def others(r, shown):
    out = []
    old = [k for k, v in NOW.items() if v == shown]
    for n in sorted([r['name'], *r['alt']], key=lambda n: n.isascii()) + old:
        n = (n if n in old else tidy(n)).lower() if n.isascii() or not any('\u0980' <= c <= '\u09ff' for c in n) else unicodedata.normalize('NFC', re.sub(r'\s*(উপজেলা|জেলা|জিলা|থানা)$', '', n))
        if not (n.isascii() or all('\u0980' <= c <= '\u09ff' or c in ' -' for c in n)): continue
        if FOREIGN.search(n) and n not in old: continue
        if n and n != shown.lower() and n not in out and len(n) < 40: out.append(n)
    return ','.join(out[:6] + [o.lower() for o in old if o.lower() not in out[:6]])

def main(src, dst):
    rows = []
    for l in zipfile.ZipFile(src).read('BD.txt').decode().splitlines():
        f = l.split('\t')
        rows.append(dict(name=f[1], alt=[a for a in f[3].split(',') if a], at=(float(f[4]), float(f[5])), code=f[7], zila=f[11], people=int(f[14] or 0)))
    zila = {r['zila']: tidy(r['name']) for r in rows if r['code'] == 'ADM2'}
    towns = [r for r in rows if r['code'].startswith('PPL')]
    byname = {}
    for t in towns:
        for n in names(t): byname.setdefault(n, []).append(t)
    out = []
    def add(kind, name, area, at, r): out.append((kind, name, area, at, others(r, name)))

    def town_of(r, near):
        # the middle of a district or upazila is often a field: use the town of that name
        c = [t for n in names(r) for t in byname.get(n, []) if far(t['at'], r['at']) < near]
        if not c:
            b = {bones(n) for n in [r['name'], *r['alt']] if n.isascii()} - {''}
            c = [t for t in towns if far(t['at'], r['at']) < min(near, 12) and len(bones(t['name'])) > 2 and bones(t['name']) in b]
        return max(c, key=lambda t: (t['people'], t['code'] != 'PPL', -far(t['at'], r['at']))) if c else None

    for r in rows:
        if r['code'] == 'ADM2':
            t = town_of(r, 60)
            if not t: print('no town for district', r['name'])
            add('c', zila[r['zila']], 'District town' if t else 'Middle of the district', (t or r)['at'], dict(name=r['name'], alt=r['alt'] + (t['alt'] if t else [])))
    unsure = 0
    for r in rows:
        if r['code'] == 'ADM3':
            t = town_of(r, 15); unsure += not t
            n = tidy(r['name'])
            m = re.fullmatch(r'(.+) (?:Sadar|S\.)', n)   # "X Sadar" is the town itself
            if m and any(o[1] == m[1] for o in out): continue
            z = zila.get(r['zila'], '')
            if any(o[0] == 'c' and o[1] == n and far(o[3], (t or r)['at']) < 8 for o in out): continue
            add('d' if t else 'u', n, z if t else f'Middle of the upazila, {z}', (t or r)['at'], r)
    for r in rows:
        z = zila.get(r['zila'], '')
        if r['code'] == 'RSTN':
            n = re.sub(r'\s*(Railroad|Railway) Station$', '', tidy(r['name']))
            add('r', n + ' station', f'Railway, {z}', r['at'], r)
        elif r['code'] == 'AIRP' and any(re.fullmatch('[A-Z]{3}', a) for a in r['alt']): add('a', tidy(r['name']), f'Airport, {z}', r['at'], r)
        elif r['code'] in ('LDNG', 'FY') and 'erry' in r['name']: add('f', tidy(r['name']), f'Ferry, {z}', r['at'], r)
        elif r['code'] == 'PPLX' or r['code'].startswith('PPL') and r['people'] > 0:
            n = tidy(r['name'])
            if not any(o[0] in 'cdu' and far(o[3], r['at']) < 6 and (key(o[1]) == key(n) or key(n) in {key(x) for x in o[4].split(',')}) for o in out): add('p', n, z, r['at'], r)
    seen, lines = set(), []
    for kind, name, area, at, other in out:
        k = (name, area, round(at[0], 2), round(at[1], 2))
        if k in seen: continue
        seen.add(k); lines.append('\t'.join([name, area, kind, f'{at[0]:.4f}', f'{at[1]:.4f}', other]))
    open(dst, 'w').write('# Places from GeoNames (geonames.org), CC BY 4.0; bus terminals from OpenStreetMap, ODbL. Made by android/tools/places.py\n' + '\n'.join(lines) + '\n'
        + ''.join(l for l in open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'stops_bd.tsv')) if not l.startswith('#')))
    print(len(lines), 'places;', unsure, 'upazilas without a town of that name')

main(*sys.argv[1:3])
