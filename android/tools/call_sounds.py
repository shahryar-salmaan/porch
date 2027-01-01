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
def soft(f, sec):
    """A soft wooden note that dies away by itself: no shaking, nothing high (the owner found the old ringing annoying)."""
    x = np.arange(int(R * sec)) / R
    return sum(v * np.sin(2 * np.pi * f * m * x) * np.exp(-k * x) for m, v, k in ((1, 1, 3.2), (2, .16, 6), (4, .05, 16))) * np.minimum(1, x / .012) * np.minimum(1, (sec - x) / .2)

S = {   # name: (sound, how loud). The first two go round and round: a quiet moment first, silence at the end.
    # 'end' must stay under 0.65 seconds: CallSound.end() stops it then.
    'wait': (mix(2.6, (.15, soft(392, .9))), .2),   # looking for their phone
    'rings': (mix(4.0, (.15, soft(329.63, 1.9)), (.45, soft(392, 1.9)), (.75, soft(523.25, 2.2))), .3),                                                       # it rings there
    'end': (mix(.6, (.02, soft(392, .4)), (.17, soft(329.63, .42))), .28),
}
for name, (s, loud) in S.items():
    s = s / np.abs(s).max() * loud
    with tempfile.TemporaryDirectory() as d:
        w = os.path.join(d, 'a.wav')
        with wave.open(w, 'wb') as f: f.setparams((1, 2, R, 0, 'NONE', '')); f.writeframes((s * 32767).astype('<i2').tobytes())
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', w, '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', '-c:a', 'libvorbis', '-q:a', '3', os.path.join(OUT, f'call_{name}.ogg')], check=True)
    print(f'{name}: {len(s) / R:.2f}s, biggest step {np.abs(np.diff(s)).max():.3f}, {os.path.getsize(os.path.join(OUT, f"call_{name}.ogg"))} bytes')
