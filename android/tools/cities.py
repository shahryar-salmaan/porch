#!/usr/bin/env python3
"""Makes the list of the world's cities for Prayer times, the same file for the Android app and the website.

  curl -O https://download.geonames.org/export/dump/cities15000.zip
  curl -O https://download.geonames.org/export/dump/countryInfo.txt
  python3 -I cities.py cities15000.zip countryInfo.txt ../app/src/main/assets/cities.tsv ../../src/lib/apps/cities.txt

Lines: "#..." a note; "@zone zone ..." the time zones; "=MA<tab>Morocco" a country, then its cities, biggest first:
name, latitude, longitude, number of the time zone, other names (Arabic, French...). Data: GeoNames (geonames.org), CC BY 4.0.
"""
import json, re, subprocess, sys, unicodedata, zipfile

# Here smaller towns are listed too (most people are Muslims, or many asked).
MORE = set('AE AF AL AZ BA BD BF BH BN DJ DZ EG EH ER ET GM GN ID IQ IR JO KG KM KW KZ LB LY MA ML MR MV MY NE NG OM PK PS QA SA SD SG SL SN SO SY TD TJ TM TN TR UZ XK YE'.split())
# Older phones don't know the newest names of time zones; every phone knows these.
ZONES = {'Europe/Kyiv': 'Europe/Kiev', 'America/Nuuk': 'America/Godthab', 'America/Ciudad_Juarez': 'America/Ojinaga', 'Asia/Qostanay': 'Asia/Almaty',
         'America/Punta_Arenas': 'America/Argentina/Buenos_Aires', 'America/Coyhaique': 'America/Argentina/Buenos_Aires', 'Pacific/Kanton': 'Pacific/Enderbury'}
COUNTRIES = {'Palestinian Territory': 'Palestine', 'Ivory Coast': "Côte d'Ivoire"}
NAMES = {('SA', 'Mecca'): 'Makkah', ('SA', 'Medina'): 'Madinah', ('BD', 'Comilla'): 'Cumilla', ('BD', 'Jessore'): 'Jashore'}

flat = lambda s: ''.join(c for c in unicodedata.normalize('NFKD', s) if not unicodedata.combining(c)).lower()
plain = lambda s: re.sub(r'[^a-z]', '', flat(s))

def others(name, alt, people, more):
    arabic, latin, seen = [], [], {plain(name)}
    for a in alt:
        if re.fullmatch(r'[\u0621-\u064a ]{3,22}', a) and a not in arabic: arabic.append(a)
        elif re.fullmatch(r"[A-Za-zÀ-ÿ' -]{4,22}", a) and not a.isupper():
            k = plain(a)
            if k not in seen and re.search('[aeiouy]', k): seen.add(k); latin.append(flat(a))
    latin = [a for a in latin if not any(k != plain(a) and k.startswith(plain(a)) for k in seen)]   # a longer one says the same
    return arabic[:2] + sorted(latin, key=lambda a: (a[:2] != flat(name)[:2], len(a)))[:(12 if more else 5) if people >= 300_000 else 2]

def show(name, cc):
    """Khān Yūnis is Khan Yunis; letters a country really writes stay (Muğla, Đà Nẵng)."""
    if cc in ('VN', 'LV', 'LT', 'NZ', 'JP'): return name
    s = unicodedata.normalize('NFD', name)
    return unicodedata.normalize('NFC', re.sub('[\u0304\u0323\u0331\u0332\u02bf\u02be\u2018\u02bb]', '', s).replace('\u2019', "'"))

def in_other_languages(codes):
    """Morocco is also المغرب, maroc and মরক্কো (from the language data inside node)."""
    js = 'const o={};for(const c of JSON.parse(process.argv[1]))o[c]=["ar","fr","bn"].map(l=>new Intl.DisplayNames(l,{type:"region"}).of(c));console.log(JSON.stringify(o))'
    return json.loads(subprocess.run(['node', '-e', js, json.dumps(codes)], capture_output=True, text=True, check=True).stdout)

def main(cities, info, *out):
    country = {}
    for line in open(info, encoding='utf-8'):
        f = line.split('\t')
        if not line.startswith('#') and len(f) > 8: country[f[0]] = COUNTRIES.get(f[4], f[4])
    rows = {}
    with zipfile.ZipFile(cities) as z:
        for line in z.read('cities15000.txt').decode('utf-8').splitlines():
            f = line.split('\t'); cc, kind, people = f[8], f[7], int(f[14] or 0)
            if kind in ('PPLX', 'PPLH', 'PPLQ', 'PPLW') or cc not in country: continue
            rows.setdefault(cc, []).append((people, kind == 'PPLC', f))
    zones, lines, count = [], [], 0
    foreign = in_other_languages(sorted(rows))
    for cc in sorted(rows, key=lambda c: flat(country[c])):
        lines.append(f'={cc}\t{country[cc]}\t' + ','.join(flat(n) if n.isascii() or n[0] < '\u0370' else n for n in foreign[cc] if flat(n) != flat(country[cc]))); seen = set()
        for n, (people, capital, f) in enumerate(sorted(rows[cc], key=lambda r: (-r[0], r[2][1]))):
            if people < (25_000 if cc in MORE else 100_000) and not capital and n >= 5: continue
            name = show(NAMES.get((cc, f[1]), f[1]), cc); k = flat(name)
            if k in seen: continue
            seen.add(k); zone = ZONES.get(f[17], f[17])
            if zone not in zones: zones.append(zone)
            alt = others(name, f[3].split(',') + ([f[1]] if name != f[1] else []), people, cc in MORE)
            lines.append('\t'.join([name, f'{float(f[4]):.3f}', f'{float(f[5]):.3f}', str(zones.index(zone)), ','.join(alt)]).rstrip()); count += 1
    text = '\n'.join(['# Cities from GeoNames (geonames.org), CC BY 4.0. Made by android/tools/cities.py', '@' + ' '.join(zones), *lines]) + '\n'
    for p in out: open(p, 'w', encoding='utf-8').write(text)
    print(count, 'cities,', len(rows), 'countries,', len(zones), 'time zones,', len(text.encode()) // 1024, 'KB')

main(*sys.argv[1:])
