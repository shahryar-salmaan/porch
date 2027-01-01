"""Makes the games' sounds (app/src/main/res/raw/game_*.ogg). They are Porch's own, worked out from how
struck wood and glass ring, with a small room round them:
nothing is taken from anywhere. Needs numpy and ffmpeg.   python3 android/tools/game_sounds.py"""
import os, subprocess, tempfile, wave
import numpy as np
R = 44100
OUT = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'res', 'raw')
rng = np.random.default_rng(7)

def t(sec): return np.arange(int(R * sec)) / R
def noise(sec, fall, low, high):
    x = t(sec); s = np.fft.rfft(rng.normal(size=len(x))); f = np.fft.rfftfreq(len(x), 1 / R)
    s *= np.exp(-((np.log2(np.maximum(f, 1)) - np.log2((low * high) ** .5)) / (np.log2(high / low) / 2)) ** 2)
    n = np.fft.irfft(s, len(x)); return n / np.abs(n).max() * np.exp(-x / fall)
def mix(sec, *parts):
    out = np.zeros(int(R * sec))
    for at, s in parts:
        i = int(at * R); s = s[:len(out) - i]; out[i:i + len(s)] += s
    return out

# what a thing sounds like when it is struck: how high each of its own notes is, how loud, how long it rings
WOOD = ((1, 1.0, 1.0), (2.43, .42, .6), (4.1, .2, .35), (6.3, .09, .2))
BOX = ((1, 1.0, 1.0), (1.52, .5, .8), (2.31, .3, .5), (3.7, .16, .3))
MARIMBA = ((1, 1.0, 1.0), (3.93, .22, .28), (9.2, .05, .1))
GLASS = ((1, 1.0, 1.0), (2.76, .28, .55), (5.4, .1, .3), (8.9, .03, .15))
def hit(f, parts, ring, sec=None, soft=.0015):
    """Something struck once. soft: how round the blow is (a finger is rounder than a dice)."""
    sec = sec or min(ring * 6, 1.6); x = t(sec)
    return sum(a * np.sin(2 * np.pi * f * k * x + .3 * k) * np.exp(-x / (ring * r)) for k, a, r in parts) * (1 - np.exp(-x / soft))
def knock(f, loud=1.0, ring=.03):
    """A small wooden piece set down on a board: the piece, the board under it, and the touch itself."""
    return loud * mix(.26, (0, hit(f, WOOD, ring, .2)), (0, .55 * hit(f * .47, BOX, ring * 1.5, .25, .003)), (0, .3 * noise(.03, .004, 1500, 7000)))
def room(s, wet=.16, size=.09, sec=.22):
    """A small warm room round it."""
    tail = noise(sec, size, 250, 3200); tail[:int(.006 * R)] = 0
    w = np.fft.irfft(np.fft.rfft(s, len(s) + len(tail)) * np.fft.rfft(tail, len(s) + len(tail)), len(s) + len(tail))
    out = np.concatenate([s, np.zeros(len(tail))]); return out + wet * w / max(np.abs(w).max(), 1e-9) * np.abs(s).max()
def note(f, loud=1.0, ring=.22): return loud * hit(f, GLASS, ring, ring * 5, .002)
def mar(f, loud=1.0, ring=.12): return loud * hit(f, MARIMBA, ring, ring * 5, .002)
def sweep(a, b, sec, fall):
    x = t(sec); f = a * (b / a) ** (x / sec); return np.sin(2 * np.pi * np.cumsum(f) / R) * np.sin(np.pi * np.minimum(x / sec, 1)) ** .6 * np.exp(-x / fall)
N = dict(D4=293.66, E4=329.63, F4=349.23, G4=392.0, A4=440.0, C5=523.25, D5=587.33, E5=659.25, G5=783.99, A5=880.0, C6=1046.5, D6=1174.66, E6=1318.5, G6=1567.98)

def rattle(sec, n):
    """A dice shaken in a hand: many light knocks, never two alike."""
    at = np.sort(rng.uniform(0, sec, n)); return [(a, knock(rng.uniform(950, 1750), rng.uniform(.25, .6), .012)) for a in at]
S = {   # name: (sound, how loud, how much room)
    'move': (mix(.26, (0, knock(520, 1)), (.012, .25 * noise(.05, .015, 400, 2500))), .6, .12),
    'take': (mix(.36, (0, knock(760, .7)), (.05, knock(330, 1.2, .045)), (.05, .35 * noise(.1, .02, 200, 1500)), (.15, knock(620, .25))), .75, .16),
    'mark': (mix(.2, (0, .8 * sweep(380, 820, .07, .05)), (.01, mar(660, .6, .05))), .45, .1),
    'drop': (mix(.42, (0, knock(300, 1.1, .045)), (0, .3 * noise(.06, .012, 200, 1200)), (.17, knock(330, .5, .035)), (.26, knock(350, .22, .03))), .65, .14),
    'dice': (mix(.55, *rattle(.45, 15)), .5, .1),
    'land': (mix(.5, (0, knock(820, 1.0, .022)), (0, .5 * hit(190, BOX, .05, .3, .003)), (.17, knock(980, .5, .018)), (.26, knock(1060, .25, .015))), .65, .14),
    'six': (mix(.9, (0, knock(820, .9, .022)), (.17, knock(980, .4, .018)), (.12, mar(N['C5'], .55)), (.2, mar(N['G5'], .6)), (.28, mar(N['E6'], .6, .16)), (.28, note(N['E6'], .22, .18))), .65, .2),
    'out': (mix(.5, (0, .5 * sweep(320, 900, .16, .2)), (.0, mar(N['G4'], .5, .06)), (.3, knock(600, .9, .03)), (.3, mar(N['D5'], .5, .08))), .55, .16),
    'hop': (mix(.16, (0, mar(N['A4'] * 1.19, .9, .035)), (0, knock(640, .45, .014))), .45, .08),
    'back': (mix(.95, (0, knock(300, 1.1, .05)), (0, .5 * noise(.09, .02, 250, 2500)), (.06, .5 * sweep(1150, 260, .44, .6)), (.52, knock(420, .7, .03)), (.6, knock(460, .3, .025))), .65, .16),
    'home': (mix(1.3, *[(i * .075, mar(N[n], .7, .14)) for i, n in enumerate(('C5', 'E5', 'G5', 'C6'))], *[(.3 + i * .05, note(N[n], .3, .2)) for i, n in enumerate(('E6', 'G6'))]), .6, .24),
    'check': (mix(.55, (0, mar(N['A4'], .9, .09)), (.0, knock(500, .6)), (.13, mar(N['D5'], .9, .12)), (.13, note(N['D6'], .2, .1))), .55, .18),
    'turn': (mix(.6, (0, mar(N['G5'], .7, .09)), (.11, mar(N['C6'], .75, .13))), .4, .2),
    'win': (mix(2.3, *[(i * .1, mar(N[n], .7, .16)) for i, n in enumerate(('C5', 'E5', 'G5'))], *[(.34, mar(N[n], .6, .3)) for n in ('C5', 'E5', 'G5', 'C6')], (.34, note(N['C6'], .4, .4)),
                *[(.55 + i * .07, note(N[n], .22, .22)) for i, n in enumerate(('E6', 'G6', 'D6', 'E6', 'G6'))]), .7, .28),
    'lose': (mix(1.5, (0, mar(N['G4'], .8, .2)), (.2, mar(N['E4'], .8, .2)), (.42, mar(N['D4'], .9, .32)), (.42, .4 * hit(N['D4'] / 2, BOX, .2, .9, .01))), .5, .24),
    'draw': (mix(1.1, (0, mar(N['D5'], .7, .16)), (.2, mar(N['D5'], .7, .22)), (.2, mar(N['A4'], .6, .22))), .5, .22),
}
for name, (s, loud, wet) in S.items():
    s = room(s, wet)
    s = s / np.abs(s).max() * loud
    end = int(R * .02); s[-end:] *= np.linspace(1, 0, end); s[:40] *= np.linspace(0, 1, 40)
    with tempfile.TemporaryDirectory() as d:
        w = os.path.join(d, 'a.wav')
        with wave.open(w, 'wb') as f: f.setparams((1, 2, R, 0, 'NONE', '')); f.writeframes((s * 32767).astype('<i2').tobytes())
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', w, '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', '-c:a', 'libvorbis', '-q:a', '3', os.path.join(OUT, f'game_{name}.ogg')], check=True)
    print(f'{name}: {len(s) / R:.2f}s, peak {np.abs(s).max():.2f}, {os.path.getsize(os.path.join(OUT, f"game_{name}.ogg"))} bytes')
