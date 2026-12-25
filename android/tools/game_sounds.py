"""Makes the games' sounds (app/src/main/res/raw/game_*.ogg). They are Porch's own, drawn from sine waves and noise:
nothing is taken from anywhere. Needs numpy and ffmpeg.   python3 android/tools/game_sounds.py"""
import os, subprocess, tempfile, wave
import numpy as np
R = 44100
OUT = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'res', 'raw')
rng = np.random.default_rng(7)

def t(sec): return np.arange(int(R * sec)) / R
def tone(f, sec, fall, parts=((1, 1.0),), bend=0.0):
    """A struck note: starts at once, fades with [fall] seconds. bend: how much higher it starts."""
    x = t(sec); ph = 2 * np.pi * np.cumsum(f * (1 + bend * np.exp(-x / 0.02))) / R
    return sum(a * np.sin(k * ph) * np.exp(-x * (1 + 0.6 * (k - 1)) / fall) for k, a in parts)
def noise(sec, fall, low, high):
    x = t(sec); s = np.fft.rfft(rng.normal(size=len(x))); f = np.fft.rfftfreq(len(x), 1 / R)
    s *= np.exp(-((np.log2(np.maximum(f, 1)) - np.log2((low * high) ** .5)) / (np.log2(high / low) / 2)) ** 2)
    n = np.fft.irfft(s, len(x)); return n / np.abs(n).max() * np.exp(-x / fall)
def mix(sec, *parts):
    out = np.zeros(int(R * sec))
    for at, s in parts:
        i = int(at * R); s = s[:len(out) - i]; out[i:i + len(s)] += s
    return out

WOOD = ((1, 1.0), (2.76, .35), (5.4, .12))
BELL = ((1, 1.0), (2, .35), (3, .12), (4.2, .06))
def wood(f, loud=1.0): return loud * mix(.16, (0, tone(f, .16, .035, WOOD, .25)), (0, .5 * noise(.16, .006, 900, 5000)))
def note(f, sec=.5, fall=.16): return tone(f, sec, fall, BELL)
N = dict(G4=392.0, A4=440.0, C5=523.25, D5=587.33, E5=659.25, G5=783.99, A5=880.0, C6=1046.5, E6=1318.5, F4=349.23, D4=293.66, E4=329.63)

dice = [(at + rng.uniform(-.008, .008), wood(f, a)) for at, f, a in
        ((.02, 900, .55), (.09, 1150, .6), (.16, 820, .5), (.235, 1300, .65), (.31, 980, .55), (.40, 760, .8), (.47, 1100, .35), (.52, 900, .25))]
S = {   # name: (sound, how loud)
    'move': (mix(.18, (0, wood(330)), (.004, .4 * wood(620))), .55),
    'take': (mix(.24, (0, wood(420)), (.055, 1.2 * wood(230)), (.055, .5 * noise(.12, .02, 300, 1800))), .7),
    'mark': (mix(.16, (0, tone(620, .16, .05, ((1, 1), (2, .2)), .5))), .45),
    'drop': (mix(.36, (0, .5 * wood(700)), (.11, wood(300)), (.20, .45 * wood(330)), (.26, .2 * wood(350))), .6),
    'dice': (mix(.68, *dice), .6),
    'hop': (mix(.09, (0, tone(740, .09, .022, ((1, 1), (2, .25)), .35))), .4),
    'back': (mix(.5, *[(i * .07, note(f, .3, .09)) for i, f in enumerate((N['A5'], N['E5'], N['C5'], N['F4']))]), .55),
    'home': (mix(.8, (0, note(N['E5'])), (.09, note(N['A5'])), (.18, note(N['E6'], .6, .2))), .5),
    'check': (mix(.42, (0, note(N['A5'], .3, .08)), (.12, note(N['A5'], .3, .1))), .5),
    'turn': (mix(.5, (0, .8 * note(N['G5'], .4, .1)), (.1, note(N['C6'], .4, .13))), .38),
    'win': (mix(1.7, *[(i * .11, note(N[n], .6, .2)) for i, n in enumerate(('C5', 'E5', 'G5'))], (.36, note(N['C6'], 1.3, .42)), (.36, .6 * note(N['E5'], 1.3, .42)), (.36, .6 * note(N['G5'], 1.3, .42)), (.52, .35 * note(N['E6'], 1.1, .35))), .65),
    'lose': (mix(1.2, (0, note(N['G4'], .6, .2)), (.17, note(N['E4'], .6, .2)), (.36, note(N['D4'], .8, .3))), .5),
    'draw': (mix(.9, (0, note(N['D5'], .5, .18)), (.18, note(N['D5'], .7, .25)), (.18, .6 * note(N['A4'], .7, .25))), .5),
}
for name, (s, loud) in S.items():
    s = s / np.abs(s).max() * loud
    end = int(R * .02); s[-end:] *= np.linspace(1, 0, end); s[:40] *= np.linspace(0, 1, 40)
    with tempfile.TemporaryDirectory() as d:
        w = os.path.join(d, 'a.wav')
        with wave.open(w, 'wb') as f: f.setparams((1, 2, R, 0, 'NONE', '')); f.writeframes((s * 32767).astype('<i2').tobytes())
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', w, '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', '-c:a', 'libvorbis', '-q:a', '3', os.path.join(OUT, f'game_{name}.ogg')], check=True)
    print(f'{name}: {len(s) / R:.2f}s, peak {np.abs(s).max():.2f}, {os.path.getsize(os.path.join(OUT, f"game_{name}.ogg"))} bytes')
