"""Makes the sounds of a call (app/src/main/res/raw/call_*.ogg). Porch's own, drawn from sine waves; the website makes
the same ones itself (src/lib/callTones.js). Needs numpy and ffmpeg.   python3 android/tools/call_sounds.py"""
import os, subprocess, tempfile, wave
import numpy as np
R = 44100
OUT = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'res', 'raw')

def note(f, sec, rise, fall):
    x = np.arange(int(R * sec)) / R
    # soft in and soft out, so nothing clicks
    shape = np.minimum(1, x / rise) * np.minimum(1, (sec - x) / fall)
    return (np.sin(2 * np.pi * f * x) + .12 * np.sin(4 * np.pi * f * x)) * shape ** 2
def mix(sec, *parts):
    out = np.zeros(int(R * sec))
    for at, s in parts: i = int(at * R); out[i:i + len(s)] += s
    return out
def ring(sec):
    x = np.arange(int(R * sec)) / R
    return (note(440, sec, .06, .25) + .8 * note(554.37, sec, .06, .25)) * (.82 + .18 * np.sin(2 * np.pi * 16 * x))

S = {   # name: (sound, how loud). The first two go round and round: a quiet moment first, silence at the end.
    'wait': (mix(2.0, (.15, note(523.25, .13, .02, .09)), (.33, note(659.26, .2, .02, .16))), .3),   # looking for their phone
    'rings': (mix(4.0, (.15, ring(1.5))), .45),                                                       # it rings there
    'end': (mix(.6, (.02, note(554.37, .16, .015, .12)), (.18, note(415.3, .3, .015, .25))), .4),
}
for name, (s, loud) in S.items():
    s = s / np.abs(s).max() * loud
    with tempfile.TemporaryDirectory() as d:
        w = os.path.join(d, 'a.wav')
        with wave.open(w, 'wb') as f: f.setparams((1, 2, R, 0, 'NONE', '')); f.writeframes((s * 32767).astype('<i2').tobytes())
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', w, '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', '-c:a', 'libvorbis', '-q:a', '3', os.path.join(OUT, f'call_{name}.ogg')], check=True)
    print(f'{name}: {len(s) / R:.2f}s, biggest step {np.abs(np.diff(s)).max():.3f}, {os.path.getsize(os.path.join(OUT, f"call_{name}.ogg"))} bytes')
