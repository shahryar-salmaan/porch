#!/usr/bin/env python3
"""Makes the puzzles of the brain test: Porch's own, made by rules, never taken from another test.
Writes the same file for both apps. Every puzzle is checked: one right answer, all answers different.
  python3 android/tools/brain.py
Four kinds, five levels, EACH puzzles for every pair; a test takes one of each pair, easy ones first (20 in all).
 pattern: eight cells and a hole; a cell is [shape, how many, filled, turned]
 number:  a row of numbers, what comes next
 turn:    a shape of squares; which one is the same shape, only turned (the others are mirrored or changed)
 logic:   who stands where, worked out from a few sentences
"""
import itertools, json, random
from pathlib import Path
EACH = 8
R = random.Random(20261231)
ROOT = Path(__file__).resolve().parents[2]


def options(right, wrong, n):
    """the right one among n, in a random place"""
    out = []
    for w in wrong:
        if w != right and w not in out: out.append(w)
        if len(out) == n - 1: break
    assert len(out) == n - 1, (right, out)
    out.append(right); R.shuffle(out)
    assert len({json.dumps(o) for o in out}) == n
    return {"options": out, "right": out.index(right)}


# ---- pattern. shapes: 0 circle, 1 square, 2 triangle, 3 diamond, 4 arrow (only the arrow is ever turned)
def pattern(level):
    def rule(kind, values):
        v = R.sample(values, 3)
        if kind == "column": return lambda r, c: v[c]
        if kind == "row": return lambda r, c: v[r]
        s = R.choice([1, 2]); return lambda r, c: v[(r * s + c) % 3]      # each once in every row and column
    kinds = {1: ["column"], 2: ["column", "row"], 3: ["latin", "column"], 4: ["latin", "latin"], 5: ["latin", "latin", "latin"]}[level]
    parts = R.sample(["shape", "count", "fill", "turn"], len(kinds))
    if "turn" in parts and "shape" in parts: parts = [p for p in parts if p != "turn"] + [p for p in ("count", "fill") if p not in parts][:1]
    fixed = {"shape": 4 if "turn" in parts else R.randrange(4), "count": R.choice([1, 2]), "fill": R.choice([0, 1, 2]), "turn": 0}
    vals = {"shape": [0, 1, 2, 3], "count": [1, 2, 3], "fill": [0, 1, 2], "turn": [0, 90, 180, 270]}
    rules = {}
    for p, k in zip(parts, kinds):
        rules[p] = rule(k, vals[p])
        if p == "count" and k != "latin":
            rules[p] = (lambda r, c: c + 1) if k == "column" else (lambda r, c: r + 1)
    cell = lambda r, c: [rules[p](r, c) if p in rules else fixed[p] for p in ("shape", "count", "fill", "turn")]
    cells = [cell(r, c) for r in range(3) for c in range(3)]
    right = cells.pop()
    names = ("shape", "count", "fill", "turn")
    near, far = [], []
    can = parts + [p for p in ("fill", "count") if p not in parts]
    for a in itertools.product(*[vals[p] if p in can else [fixed[p]] for p in names]):
        a = list(a); d = sum(x != y for x, y in zip(a, right))
        inside = all(a[names.index(p)] == right[names.index(p)] for p in names if p not in parts)
        if d: (near if inside else far).append((d, R.random(), a))
    wrong = [a for _, _, a in sorted(near)] + [a for _, _, a in sorted(far)]
    return {"cells": cells, **options(right, wrong, 6)}


def number(level):
    r = R.randint
    if level == 1: a, d = r(2, 30), r(3, 9); s = [a + d * i for i in range(6)]
    elif level == 2:
        if R.random() < .5: a, d, g = r(1, 12), r(1, 4), r(1, 3); s = [a + d * i + g * i * (i - 1) // 2 for i in range(6)]
        else: a, m = r(2, 7), r(2, 3); s = [a * m ** i for i in range(5)]
    elif level == 3:
        k = r(1, 9)
        if R.random() < .5: b = r(1, 4); s = [(i + b) ** 2 + k for i in range(6)]
        else: p, q, s = r(5, 9), r(2, 4), [r(2, 9)]; [s.append(s[-1] + (p if i % 2 == 0 else -q)) for i in range(7)]
    elif level == 4:
        if R.random() < .5: s = [r(1, 5), r(3, 8)]; [s.append(s[-1] + s[-2]) for _ in range(5)]
        else: a, b, x, y = r(1, 9), r(20, 40), r(2, 5), r(2, 6); s = [a + x * (i // 2) if i % 2 == 0 else b - y * (i // 2) for i in range(8)]
    else:
        if R.random() < .5: m, k, s = 2, r(1, 5) * R.choice([1, -1]), [r(6, 9)]; [s.append(s[-1] * m + k) for _ in range(5)]
        else: s, d = [r(1, 9)], r(2, 3); [s.append(s[-1] + d * 2 ** i) for i in range(5)]
    right = s.pop(); last = s[-1]
    wrong = [w for w in {right + d for d in (-10, -4, -3, -2, -1, 1, 2, 3, 4, 10)} | {last + (last - s[-2])} if w != right and w >= 0]
    R.shuffle(wrong)
    return {"row": s, **options(right, wrong, 5)}


def norm(p): x, y = min(a for a, _ in p), min(b for _, b in p); return tuple(sorted((a - x, b - y) for a, b in p))
def spin(p, n):
    for _ in range(n): p = [(-b, a) for a, b in p]
    return norm(p)
def spins(p): return {spin(p, n) for n in range(4)}
def flip(p): return norm([(-a, b) for a, b in p])
def grow(n):
    p = {(0, 0)}
    while len(p) < n:
        x, y = R.choice(sorted(p)); dx, dy = R.choice([(1, 0), (-1, 0), (0, 1), (0, -1)]); p.add((x + dx, y + dy))
    return norm(p)

def turn(level):
    n = {1: 4, 2: 5, 3: 5, 4: 6, 5: 7}[level]
    while True:
        p = grow(n)
        w, h = max(a for a, _ in p) + 1, max(b for _, b in p) + 1
        if max(w, h) > 4 or len(spins(p)) < 4 or flip(p) in spins(p): continue   # its mirror picture must be another shape
        right = spin(p, R.randint(1, 3)); mirrored = sorted(spins(flip(p))); R.shuffle(mirrored)
        other = []
        for _ in range(200):
            q = grow(n)
            if q not in spins(p) and q not in mirrored and len(set(q) & set(right)) >= n - 1 - (level == 1) and max(max(c) for c in q) < 4: other.append(q)
        if len(other) < 3: continue
        wrong = mirrored[:1] + other[:2] if level < 3 else mirrored[:2] + other[:1] if level < 5 else mirrored[:3]
        if len(set(wrong)) < 3: continue
        flat = lambda s: [list(c) for c in s]
        return {"shape": flat(p), **options(flat(right), [flat(x) for x in wrong], 4)}


NAMES = ["Mina", "Rafi", "Tuli", "Omar", "Lina"]
def logic(level):
    n = {1: 3, 2: 4, 3: 4, 4: 5, 5: 5}[level]
    while True:
        names = R.sample(NAMES, n); order = names[:]; R.shuffle(order); race = R.random() < .5
        words = {2: "Two", 3: "Three", 4: "Four", 5: "Five"}[n]
        start = f"{words} friends ran a race." if race else f"{words} friends stand in a line."
        verb, less, more = ("came in", "before", "after") if race else ("stands", "somewhere left of", "somewhere right of")
        clues = []
        for a, b in itertools.permutations(names, 2):
            i, j = order.index(a), order.index(b)
            if i < j: clues += [(f"{a} {verb} {less} {b}.", lambda o, a=a, b=b: o.index(a) < o.index(b)), (f"{b} {verb} {more} {a}.", lambda o, a=a, b=b: o.index(a) < o.index(b))]
            if level >= 4 and j == i + 1: clues.append((f"{b} {verb} right after {a}." if race else f"{b} stands directly right of {a}.", lambda o, a=a, b=b: o.index(b) == o.index(a) + 1))
        for a in names:
            i = order.index(a)
            if level >= 3 and i not in (0,): clues.append((f"{a} did not win." if race else f"{a} is not at the left end.", lambda o, a=a: o.index(a) != 0))
            if level >= 3 and i != n - 1: clues.append((f"{a} did not come last." if race else f"{a} is not at the right end.", lambda o, a=a: o.index(a) != n - 1))
            if level == 5 and i not in (0, n - 1): clues.append((f"{a} came neither first nor last." if race else f"{a} stands at neither end.", lambda o, a=a: o.index(a) not in (0, n - 1)))
        k = {1: 2, 2: 3, 3: 3, 4: 4, 5: 4}[level]
        pick = R.sample(clues, k)
        fits = [o for o in itertools.permutations(names) if all(t(o) for _, t in pick)]
        # every sentence is needed
        if len(fits) != 1 or any(len([o for o in itertools.permutations(names) if all(t(o) for x, t in pick if x != w)]) == 1 for w, _ in pick): continue
        at = R.randrange(n); place = "last" if at == n - 1 else ["first", "second", "third", "fourth"][at]
        ask = f"Who came {place}?" if race else "Who is at the left end?" if at == 0 else "Who is at the right end?" if at == n - 1 else f"Who is {place} from the left?"
        people = sorted(names)
        return {"text": " ".join([start] + [w for w, _ in pick]), "ask": ask, "options": people, "right": people.index(order[at])}


def main():
    bank, seen = [], set()
    for kind, make in (("pattern", pattern), ("number", number), ("turn", turn), ("logic", logic)):
        for level in range(1, 6):
            got = 0
            while got < EACH:
                q = make(level); key = json.dumps([q.get(k) for k in ("cells", "row", "shape", "text")])
                if key in seen: continue
                seen.add(key); got += 1; bank.append({"kind": kind, "level": level, **q})
    data = {"seconds": 60, "kinds": {"pattern": "Patterns", "number": "Numbers", "turn": "Shapes", "logic": "Logic"},
            "levels": [[18, "Brilliant mind", "🏆"], [15, "Puzzle master", "🧠"], [11, "Sharp thinker", "🎯"], [7, "Quick thinker", "💡"], [0, "Warming up", "🌱"]],
            "bank": bank}
    s = "{\n" + ",\n".join(f'"{k}": ' + (json.dumps(v, ensure_ascii=False) if k != "bank" else "[\n" + ",\n".join(json.dumps(q, ensure_ascii=False, separators=(",", ":")) for q in v) + "\n]") for k, v in data.items()) + "\n}\n"
    for p in ("src/lib/brain.json", "android/app/src/main/assets/brain.json"): (ROOT / p).write_text(s)
    print(len(bank), "puzzles,", len(s) // 1024, "KB")


main()
