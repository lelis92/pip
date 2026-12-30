"""Every sound in the app, made from scratch. No samples. Usage: make_audio.py  (needs numpy and ffmpeg)
Loops are written circularly: tails and reverb wrap round to the start, so they repeat without a seam."""
import os, subprocess, wave, tempfile, numpy as np
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../app/src/main/res/raw/'); os.makedirs(OUT, exist_ok=True)
rng = np.random.default_rng(11)
def hz(m): return 440 * 2 ** ((m - 69) / 12)
def T(d, sr): return np.arange(int(d * sr)) / sr
def band(x, sr, lo=0, hi=None, soft=.35):
    """Smooth band filter in the frequency domain; circular, so safe for loops."""
    f = np.fft.rfftfreq(len(x), 1 / sr) + 1e-6; g = np.ones_like(f)
    if lo: g *= 1 / (1 + (lo / f) ** (2 / soft))
    if hi: g *= 1 / (1 + (f / hi) ** (2 / soft))
    return np.fft.irfft(np.fft.rfft(x) * g, len(x))
def noise(n): return rng.standard_normal(n)
def room(n, sr, secs, dark):
    k = min(int(sr * secs), n); t = np.arange(k) / sr; o = np.zeros((2, n))
    for c in range(2): o[c, :k] = band(noise(k), sr, 180, dark) * np.exp(-t * 6.9 / secs) * np.minimum(1, t / .012)
    return o / np.sqrt((o ** 2).sum(1, keepdims=True))
def wet(st, sr, secs, dark, amt):
    ir = room(st.shape[1], sr, secs, dark); return st + amt * np.fft.irfft(np.fft.rfft(st) * np.fft.rfft(ir), st.shape[1])
def save(name, x, sr, peak, fmt):
    x = np.atleast_2d(x); x = x / np.abs(x).max() * peak
    f = tempfile.mktemp('.wav')
    with wave.open(f, 'wb') as w: w.setnchannels(len(x)); w.setsampwidth(2); w.setframerate(sr); w.writeframes((x.T * 32767).astype('<i2').tobytes())
    a = ['-c:a', 'flac', '-compression_level', '12'] if fmt == 'flac' else ['-c:a', 'libvorbis', '-q:a', '5']
    subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-i', f, *a, OUT + name + '.' + fmt], check=True); os.remove(f)

# ---------------------------------------------------------------- loops
LS = 32000
class Loop:
    def __init__(s, secs): s.n = int(secs * LS); s.b = np.zeros((2, s.n))
    def add(s, x, at, pan=0., g=1.):
        i = (int(at * LS) + np.arange(len(x))) % s.n; a = (pan + 1) * np.pi / 4
        np.add.at(s.b[0], i, x * g * np.cos(a)); np.add.at(s.b[1], i, x * g * np.sin(a))
def pad(f, d, att, rel, bright=1.7, det=.0025):
    t = T(d + rel, LS); e = np.minimum(1, t / att) ** 1.5 * np.where(t > d, np.cos(np.clip((t - d) / rel, 0, 1) * np.pi / 2) ** 2, 1); o = 0
    for q in (-det, 0, det * 1.3):
        ph = rng.random() * 6.28; vib = .0016 * np.sin(2 * np.pi * (.17 + rng.random() * .1) * t + ph)
        for k in range(1, 7):
            if f * k < 5200: o = o + np.sin(2 * np.pi * f * k * (1 + q) * t + vib * f * k * 4 + ph * k) / k ** bright
    return o * e
def choir(f, d, att, rel):
    t = T(d + rel, LS); e = np.minimum(1, t / att) ** 2 * np.where(t > d, np.cos(np.clip((t - d) / rel, 0, 1) * np.pi / 2) ** 2, 1); o = 0
    for v in range(4):
        ph = rng.random() * 6.28; w = f * (1 + (rng.random() - .5) * .007); p = 2 * np.pi * w * t + .9 * np.sin(2 * np.pi * (4.6 + rng.random()) * t + ph) * np.minimum(1, t / 3)
        for k in range(1, 9):
            h = f * k; a = np.exp(-((h - 640) / 260) ** 2) + .6 * np.exp(-((h - 1080) / 240) ** 2) + .1 * np.exp(-((h - 2600) / 500) ** 2) + .12 / k
            o = o + a * np.sin(p * k + ph * k)
    return o * e
def lyre(f, d=4.5, sr=LS, hard=1.):
    t = T(d, sr); o = 0
    for k in range(1, 12):
        w = f * k * np.sqrt(1 + .00012 * k * k)
        if w < sr * .45: o = o + np.sin(2 * np.pi * w * t) * np.sin(np.pi * k * .21) / k ** (1.35 / hard) * np.exp(-t * (.75 + .55 * k) * (f / 300) ** .35)
    return o * np.minimum(1, t / .003)

def sky_music():
    L = Loop(80.); bar = 10.                     # eight slow chords in D, open and bright
    ch = [(38, 57, 62, 66, 69), (43, 59, 62, 66, 69), (35, 57, 61, 62, 66), (45, 57, 59, 62, 64), (42, 57, 62, 64, 69), (43, 59, 61, 66, 71), (40, 55, 59, 62, 66), (45, 57, 61, 62, 64)]
    for i, c in enumerate(ch):
        L.add(pad(hz(c[0] + 12), bar - 1, 3.2, 4.5, 1.5), i * bar, 0, .20)
        for j, m in enumerate(c[1:]): L.add(pad(hz(m), bar - 1.5, 3.6, 5), i * bar + j * .25, (-.6, .5, -.25, .7)[j], .10)
        L.add(choir(hz(c[3]), bar - 2.5, 4, 4.5), i * bar + 1.2, -.3 if i % 2 else .3, .05)
    # one lyre phrase, answered and varied; long rests are part of it
    ph = [[(0, 74), (1.2, 78), (2.4, 81), (5.2, 76)], [(1.0, 74), (2.2, 71), (4.8, 69)], [(0, 73), (1.2, 78), (2.4, 81), (3.6, 85), (6.4, 83)], [(1.4, 76), (3.8, 74)],
          [(0, 74), (1.2, 78), (2.4, 81), (4.8, 86)], [(1.0, 83), (2.2, 81), (3.4, 78), (6.4, 73)], [(.6, 71), (1.8, 74), (3.0, 78), (5.6, 76)], [(1.4, 73), (3.4, 69)]]
    for i, p in enumerate(ph):
        for t, m in p: L.add(lyre(hz(m)), i * bar + .6 + t + rng.random() * .05, rng.uniform(-.45, .45), rng.uniform(.17, .24)); L.add(lyre(hz(m - 12)), i * bar + .64 + t, 0, .05)
    b = wet(L.b, LS, 5.5, 3800, .75); return np.array([band(x, LS, 70, 6500) for x in b])

def signal_music():
    B = .8; bars = 24; L = Loop(B * 4 * bars)    # 75 beats a minute, rounded keys and a thumb piano, in F
    def keys(m, d, v):
        t = T(d + 1.4, LS); f = hz(m); wob = .004 * np.sin(2 * np.pi * .8 * t)
        e = np.minimum(1, t / .012) * np.exp(-t * 1.05) * np.where(t > d, np.exp(-(t - d) * 5), 1)
        return v * e * (np.sin(2 * np.pi * f * t + wob * f / 8 + (.9 * v * np.exp(-t * 3)) * np.sin(2 * np.pi * f * t)) + .10 * np.exp(-t * 7) * np.sin(2 * np.pi * f * 4 * t)) * (1 + .12 * np.sin(2 * np.pi * 3.2 * t))
    def thumb(m, v):
        t = T(2.2, LS); f = hz(m); return v * np.minimum(1, t / .002) * (np.sin(2 * np.pi * f * t) * np.exp(-t * 2.6) + .22 * np.sin(2 * np.pi * f * 2.0 * t) * np.exp(-t * 6) + .10 * np.sin(2 * np.pi * f * 5.4 * t) * np.exp(-t * 22))
    def bass(m, d):
        t = T(d + .3, LS); f = hz(m); return np.minimum(1, t / .02) * np.where(t > d, np.exp(-(t - d) * 14), 1) * np.exp(-t * .5) * (np.sin(2 * np.pi * f * t) + .45 * np.sin(4 * np.pi * f * t) + .16 * np.sin(6 * np.pi * f * t))
    F, A, D, Bb, C, G = (41, [57, 60, 64, 67]), (45, [55, 60, 64, 67]), (38, [53, 57, 60, 64]), (46, [53, 57, 62, 65]), (36, [55, 58, 62, 64]), (43, [53, 58, 62, 65])
    prog = [F, A, D, Bb, F, A, Bb, C] * 2 + [D, Bb, F, C, D, Bb, G, C]
    a1 = [(0, 81), (1.5, 79), (2, 76), (3.5, 72)]; a2 = [(.5, 79), (1.5, 76), (3, 74)]; a3 = [(0, 77), (1, 76), (1.5, 74), (3, 72)]; a4 = [(1, 74), (2.5, 77)]
    b1 = [(0, 84), (1, 81), (2.5, 77)]; b2 = [(.5, 82), (1.5, 81), (2, 77), (3.5, 74)]; b3 = [(0, 76), (1.5, 79), (2.5, 81)]; b4 = [(1, 79), (3, 76)]
    tune = [a1, a2, a3, a4, a1, a2, [(0, 77), (1.5, 81), (3, 84)], [(1, 82), (2.5, 79)]] + [a1, a2, a3, a4, [(0, 72), (.5, 76), (1, 79), (2.5, 81)], a2, a3, [(1, 76)]] + [b1, b2, b3, b4, b1, b2, [(0, 82), (1.5, 77), (3, 74)], [(1.5, 72)]]
    sw = lambda x: x + (.09 if x % 1 else 0)
    for i, (r, c) in enumerate(prog):
        t0 = i * 4 * B; r2 = r + 12
        L.add(bass(r2, B * 1.6), t0, 0, .26); L.add(bass(r2 + (7 if i % 2 else 0), B * .9), t0 + sw(2.5) * B, 0, .17)
        for j, m in enumerate(c):
            L.add(keys(m, B * 2.2, .8), t0 + j * .018, (-.4, -.1, .2, .45)[j], .13); L.add(keys(m, B * 1.0, .55), t0 + sw(2.5) * B + j * .012, (.4, .1, -.2, -.45)[j], .09)
        for t, m in tune[i]:
            L.add(thumb(m, 1), t0 + sw(t) * B + rng.random() * .012, .25, .17); L.add(thumb(m, 1), t0 + (sw(t) + .75) * B, -.55, .04)
        for q in range(8):                          # brushed shaker and a heartbeat, both barely there
            n = int(.09 * LS); L.add(band(noise(n), LS, 4200) * np.exp(-np.arange(n) / LS * 48), t0 + sw(q / 2) * B, .3, .012 if q % 2 else .006)
        for q in (0, 2): t = T(.25, LS); L.add(np.sin(2 * np.pi * (62 * t + 9 * (1 - np.exp(-t * 34)))) * np.exp(-t * 17), t0 + q * B, 0, .16)
    b = wet(L.b, LS, 2.2, 3600, .33); return np.array([band(x, LS, 55, 7000) for x in b])

def rain(secs=24):
    n = secs * LS; o = np.array([band(noise(n), LS, 900, 5200) * .5 + band(noise(n), LS, 250, 900) * .5 for _ in range(2)]); t = np.arange(n) / n
    o *= 1 + .18 * np.sin(2 * np.pi * 3 * t) + .1 * np.sin(2 * np.pi * 7 * t + 1)
    L = Loop(secs); L.b = o * .11
    for _ in range(2600):                         # single drops, near and far
        k = int(rng.uniform(.006, .02) * LS); tt = np.arange(k) / LS; L.add(np.sin(2 * np.pi * rng.uniform(1500, 5200) * tt) * np.exp(-tt * 420), rng.random() * secs, rng.uniform(-1, 1), rng.uniform(.01, .06))
    low = np.array([band(noise(n), LS, 60, 240) for _ in range(2)]); return L.b + low * (.5 + .5 * np.sin(2 * np.pi * 2 * t - 1)) ** 2 * .45
def wind(secs=20):
    n = secs * LS; t = np.arange(n) / n; o = np.zeros((2, n))
    for c in range(2):
        for k, (lo, hi) in enumerate([(180, 420), (420, 800), (750, 1300)]): o[c] += band(noise(n), LS, lo, hi) * (.5 + .5 * np.sin(2 * np.pi * (k + 1) * t + k * 2 + c * .7)) ** 1.5 / (k + 1)
    return o
def waiting():
    L = Loop(9.6)                                 # two soft notes that ask and never resolve
    for i in range(6):
        for m, d, g in ((60, 0, .5), (67, .2, .35)):
            t = T(1.5, LS); L.add(np.sin(2 * np.pi * hz(m) * t) * np.minimum(1, t / .01) * np.exp(-t * 4.2) + .2 * np.sin(4 * np.pi * hz(m) * t) * np.exp(-t * 9) * np.minimum(1, t / .01), i * 1.6 + d, .3 * (-1) ** i, g)
    return wet(L.b, LS, 1.6, 2600, .4)

# ---------------------------------------------------------------- one-shot sounds
S = 44100
def fin(x, sr=S, rel=.02): k = int(rel * sr); x = x.copy(); x[-k:] *= np.linspace(1, 0, k); return x
def mono_wet(x, secs, dark, amt, tail=None):
    n = int((tail or secs) * S); y = np.concatenate([x, np.zeros(n)]); return fin(wet(np.vstack([y, y]), S, secs, dark, amt)[0], rel=.2)
def thunder(d, crack, bright, seed, swell=.05, dec=1.1):
    global rng; rng = np.random.default_rng(seed); n = int(d * S); t = np.arange(n) / S
    slow = np.interp(t, np.linspace(0, d, int(d * 7)), rng.random(int(d * 7)) ** 1.6 * 1.5 + .18)
    fast = np.interp(t, np.linspace(0, d, int(d * 28)), rng.random(int(d * 28)) * .8 + .5)
    body = band(noise(n), S, 45, bright) * 2.2 + band(noise(n), S, 160, bright * 2.4) * .8 * np.exp(-t * 1.5)
    o = body / body.std() * slow * fast * np.minimum(1, t / swell) * np.exp(-t * dec) * .5
    if crack:
        for k in range(9):
            at = 0 if k == 0 else rng.random() ** 2 * .42; m = int(.3 * S); q = np.arange(m) / S; i = int(at * S)
            o[i:i + m] += band(noise(m), S, 500, 9000) * np.exp(-q * rng.uniform(22, 70)) * crack * (1.6 if k == 0 else rng.uniform(.3, .9))
    return fin(np.tanh(o * 1.15), rel=.5)
def swept(d, f0, f1, env, width=.5, seed=3):
    """Noise whose colour glides from f0 to f1: wind, whooshes, wings."""
    r = np.random.default_rng(seed); n = int(d * S); t = np.arange(n) / n; o = np.zeros(n); ks = 14
    for k in range(ks): c = f0 * (f1 / f0) ** (k / (ks - 1)); o += band(r.standard_normal(n), S, c * (1 - width / 2), c * (1 + width / 2), .5) * np.exp(-((t - k / (ks - 1)) * ks / 1.7) ** 2)
    return fin(o * env(t))
def voice(notes, wave='round', glide=0.):
    """The signal face's own voice: short pitched syllables. notes = (start, length, from midi, to midi, loudness)."""
    n = int((max(a + b for a, b, *_ in notes) + .12) * S); o = np.zeros(n)
    for a, l, m0, m1, g in notes:
        t = T(l + .08, S); u = np.clip(t / l, 0, 1); m = m0 + (m1 - m0) * u ** .8; ph = 2 * np.pi * np.cumsum(hz(m)) / S
        s = np.sin(ph) + .30 * np.sin(2 * ph) + .16 * np.sin(3 * ph) * (1 - u) if wave == 'round' else np.sin(ph) + .33 * np.sin(3 * ph) * np.exp(-t * 6) + .12 * np.sin(5 * ph) * np.exp(-t * 12)
        e = np.minimum(1, t / .008) * np.where(t > l, np.exp(-(t - l) * 60), 1) * (1 - .35 * u); i = int(a * S); s = s * e * g; o[i:i + len(s)] += s[:n - i]
    return fin(o)
def bell(m, d=1.2, g=1): t = T(d, S); f = hz(m); return g * np.minimum(1, t / .002) * (np.sin(2 * np.pi * f * t) * np.exp(-t * 4) + .25 * np.sin(2 * np.pi * 2.76 * f * t) * np.exp(-t * 11))
def seq(ev, tail=.0):
    n = int((max(a * S + len(x) for a, x in ev)) + tail * S); o = np.zeros(n)
    for a, x in ev: i = int(a * S); o[i:i + len(x)] += x
    return fin(o)

def effects():
    hump = lambda a, b: (lambda t: np.minimum(1, t / a) ** 1.5 * np.minimum(1, (1 - t) / b) ** 1.5)
    gliss = seq([(i * .075, lyre(hz(m), 2.6, S) * (.5 + .06 * i)) for i, m in enumerate([62, 66, 69, 74, 78, 81, 86, 90])])
    th = thunder(4.6, .8, 420, 5); far = thunder(4.2, 0, 620, 8, .9, .7)
    y = {
     'sky_ask': (th, .92), 'sky_far': (far, .6), 'sky_small': (thunder(1.9, .22, 520, 21, .02, 2.2), .62), 'sky_roll': (thunder(5.2, .35, 460, 33, .25, .55), .92),
     'sky_yes': (mono_wet(seq([(0, thunder(2.6, 1., 600, 14, .01, 2.) * .75), (.55, gliss * .42)]), 3, 5000, .5), .85),
     'sky_tap': (mono_wet(lyre(hz(81), .9, S, 1.1), 1., 4000, .35), .34), 'sky_gust': (swept(2.1, 260, 900, hump(.5, .5)), .4), 'sky_breath': (swept(1.7, 700, 240, hump(.3, .7), .7, 9), .3),
     'sky_lull': (mono_wet(seq([(0, lyre(hz(74), 3, S) * .8), (.5, lyre(hz(69), 3, S) * .7), (1.1, lyre(hz(62), 3.5, S) * .8)]), 3, 3000, .6), .38),
     'sky_send': (swept(.55, 500, 2600, hump(.35, .55), .6, 4), .3), 'sky_morph': (seq([(0, swept(1.6, 300, 3000, hump(.6, .4), .7, 6) * .9), (.5, gliss * .16)]), .5),
     'sig_tap': (voice([(0, .035, 84, 86, 1)], 'reed'), .3), 'sig_key': (voice([(0, .022, 91, 91, 1)], 'reed'), .16), 'sig_send': (voice([(0, .05, 76, 79, .8), (.07, .09, 81, 88, 1)]), .36),
     'sig_look': (voice([(0, .07, 79, 82, 1)]), .13), 'sig_hum': (voice([(0, .16, 67, 69, .7), (.2, .22, 71, 70, .7)]), .2),
     'sig_poke': (voice([(0, .05, 74, 88, 1), (.06, .13, 90, 84, .9)]), .5), 'sig_glad': (seq([(i * .085, bell(m, 1.1, .8)) for i, m in enumerate([77, 81, 84, 89])] + [(.0, voice([(0, .1, 77, 81, .5), (.12, .2, 84, 90, .6)]))]), .48),
     'sig_no': (voice([(0, .12, 72, 71, 1), (.17, .2, 69, 65, .9)]), .42), 'sig_ask': (voice([(0, .1, 70, 71, .9), (.15, .2, 74, 81, 1)]), .55), 'sig_shy': (voice([(0, .07, 79, 80, .8), (.1, .07, 77, 78, .8), (.24, .26, 74, 70, .7)]), .42),
     'sig_think': (voice([(i * .13, .06, m, m + 1, .7) for i, m in enumerate([72, 76, 74, 79, 77, 81])]), .2), 'sig_yawn': (voice([(0, .5, 70, 78, .6), (.52, .75, 78, 60, .7)]), .34), 'sig_wake': (voice([(0, .09, 65, 74, .8), (.13, .14, 76, 84, 1)]), .4),
     'sig_wow': (voice([(0, .3, 70, 87, 1)]), .42), 'sig_grr': (voice([(i * .055, .045, 62 + (i % 2) * 1.5, 60, 1) for i in range(9)], 'reed'), .4), 'sig_sad': (voice([(0, .28, 74, 72, .8), (.32, .5, 70, 64, .8)]), .38), 'sig_wink': (voice([(0, .05, 81, 82, .8), (.1, .16, 86, 93, 1)]), .4),
    }
    t = T(2.3, S); wob = 70 + 9 * np.sin(2 * np.pi * (1.6 * t + 1.1 * t ** 2)) - 5 * t; ph = 2 * np.pi * np.cumsum(hz(wob)) / S
    y['sig_dizzy'] = (fin((np.sin(ph) + .3 * np.sin(2 * ph)) * np.minimum(1, t / .03) * np.exp(-t * .9), rel=.3), .42)
    t = T(.42, S); y['sig_bump'] = (seq([(0, np.sin(2 * np.pi * (150 * t + 20 * (1 - np.exp(-t * 30)))) * np.exp(-t * 15) + band(noise(len(t)), S, 300, 2200) * np.exp(-t * 90) * .5), (.05, voice([(0, .06, 72, 66, .5), (.09, .1, 64, 70, .45)]))]), .6)
    t = T(.75, S); ph = 2 * np.pi * np.cumsum(hz(66 + 22 * np.sin(np.pi * t / .75) ** 1.4)) / S; y['sig_flip'] = (fin((np.sin(ph) + .25 * np.sin(2 * ph)) * np.minimum(1, t / .02) * np.minimum(1, (.75 - t) / .12)), .42)
    y['sig_mail'] = (seq([(0, voice([(0, .05, 77, 77, .6), (.08, .05, 81, 81, .6), (.16, .12, 84, 86, .8)])), (.33, swept(.9, 600, 4200, hump(.3, .6), .6, 7) * .5 + 0), (.95, bell(93, .9, .5))]), .5)
    y['sig_key_ok'] = (seq([(0, voice([(0, .02, 60, 60, 1), (.07, .02, 67, 67, 1)], 'reed')), (.18, bell(79, 1, .8)), (.28, bell(84, 1.2, .9)), (.38, bell(91, 1.3, .7))]), .48)
    def toot(d): t = T(d, S); return sum(np.sin(2 * np.pi * f * t * (1 - .012 * np.exp(-t * 9)) + .4 * np.sin(2 * np.pi * 5 * t)) + .3 * np.sin(4 * np.pi * f * t) for f in (466, 554, 622, 740)) * np.minimum(1, t / .05) * np.minimum(1, (d - t) / .09) * .16 + band(noise(len(t)), S, 900, 3000) * .05 * np.minimum(1, (d - t) / .1)
    chuff = lambda g: band(noise(int(.13 * S)), S, 500, 3200) * np.exp(-np.arange(int(.13 * S)) / S * 24) * g; ct, x = [], 1.0
    for i in range(11): ct.append((x, chuff(.34 * (1 - i / 14)))); x += .20 * .9 ** i + .035
    y['sig_train'] = (seq([(0, toot(.22)), (.3, toot(.6))] + ct), .5)
    y['sig_heart'] = (seq([(0, bell(77, 1.5, .7)), (0, bell(81, 1.5, .5)), (.22, bell(84, 1.6, .7)), (.22, bell(89, 1.6, .5))]), .42)
    y['sig_morph'] = (seq([(i * .045, bell(m, .5, .5)) for i, m in enumerate([72, 77, 79, 84, 86, 89, 91, 96, 98, 101])]), .4)
    # held-button loops, pitched up live while the button fills
    n = S; z = np.zeros(n); r = np.random.default_rng(2)
    for _ in range(170): k = int(r.uniform(.002, .012) * S); i = (r.integers(n) + np.arange(k)) % n; z[i] += r.standard_normal(k) * np.exp(-np.arange(k) / k * 4) * r.uniform(.1, 1) ** 2
    t = np.arange(n) / S; y['sky_charge'] = (band(z, S, 900, 9000) + .12 * np.sign(np.sin(2 * np.pi * 100 * t)) * .4 + .1 * np.sin(2 * np.pi * 200 * t), .5)
    y['sig_charge'] = ((np.sin(2 * np.pi * 330 * t) + .3 * np.sin(2 * np.pi * 660 * t)) * (.62 + .38 * np.sin(2 * np.pi * 10 * t)), .3)
    y['note_sky'] = (seq([(0, thunder(2.8, .5, 460, 41, .02, 1.5) * .7), (.5, gliss * .5)]), .85)
    # speech: one small sound per vowel, shaped the way a mouth would shape it
    def syl(f1, f2, m0, m1, d):
        t = T(d + .05, S); u = np.clip(t / d, 0, 1); m = m0 + (m1 - m0) * np.sin(u * np.pi * .5); f = hz(m); ph = 2 * np.pi * np.cumsum(f) / S; s = 0
        for k in range(1, 15): s = s + np.sin(k * ph) * (np.exp(-((k * f - f1) / 210) ** 2) + .5 * np.exp(-((k * f - f2) / 330) ** 2) + .16 / k)
        return fin((s * .7 + .5 * np.sin(ph)) * np.minimum(1, t / .007) * np.where(t > d, np.exp(-(t - d) * 75), 1) * (1 - .3 * u))
    for v, a in dict(a=(850, 1500, 67, 70, .095), e=(520, 2100, 69, 71, .08), i=(320, 2700, 72, 74, .07), o=(480, 900, 65, 66, .1), u=(330, 720, 64, 63, .09)).items(): y['sig_say_' + v] = (syl(*a), .46)
    # the notification: he says his own name, the second beat lifting like a question
    def bubble(m, rise, d, g):
        """A bubble surfacing: a round tone that swoops up faster and faster, then pops."""
        t = T(d + .05, S); u = np.clip(t / d, 0, 1); ph = 2 * np.pi * np.cumsum(hz(m + rise * u ** 1.7)) / S
        return g * (np.sin(ph) + .12 * np.sin(2 * ph)) * np.sin(np.minimum(1, t / .012) * np.pi / 2) ** 2 * np.exp(-u * 1.1) * np.where(t > d, np.exp(-(t - d) * 110), 1)
    y['note_pip'] = (seq([(0, bubble(65, 8, .13, .8)), (.27, bubble(69, 12, .2, 1))], .08), .62)
    # the alarm: the same bubbles, rising in three, then a long breath. The phone repeats it.
    y['ring_pip'] = (np.concatenate([seq([(0, bubble(60, 9, .16, .9)), (.3, bubble(64, 9, .16, .95)), (.6, bubble(69, 12, .24, 1)), (.98, bubble(76, 7, .1, .35))], .08), np.zeros(int(1.5 * S))]), .85)
    # quirks: purring, eating, looking up, worrying
    t = T(1.6, S); y['sig_purr'] = (sum(np.sin(2 * np.pi * h * 26 * t + h) / h ** .35 for h in range(4, 30)) * (.35 + .65 * np.abs(np.sin(np.pi * t / .8)) ** .7) * (.7 + .3 * np.sin(2 * np.pi * 26 * t)), .34)
    crunch = lambda k, g: band(np.random.default_rng(k).standard_normal(int(.11 * S)), S, 700, 5200) * np.exp(-np.arange(int(.11 * S)) / S * 42) * g
    y['sig_munch'] = (seq([(0, voice([(0, .07, 74, 86, .5)]))] + [(.16 + i * .17, crunch(60 + i, .5 - i * .05)) for i in range(4)] + [(.16 + i * .17, voice([(0, .05, 66 - i % 2 * 3, 62, .4)])) for i in range(4)] + [(.95, voice([(0, .16, 60, 72, .7)]))]), .45)
    y['sig_lift'] = (voice([(0, .08, 72, 79, .7), (.12, .14, 79, 86, .8)]), .34)
    y['sig_worry'] = (voice([(0, .2, 74, 71, .7), (.26, .32, 72, 67, .7)]), .32)
    y['sig_giggle'] = (seq([(i * .125, syl(700 - i * 30, 2300, 74 - i + (i % 2) * 2, 77 - i, .07) * (1 - i * .1)) for i in range(5)]), .42)
    y['sig_sneeze'] = (seq([(0, voice([(0, .16, 66, 70, .5), (.24, .3, 70, 79, .7)])), (.74, band(np.random.default_rng(5).standard_normal(int(.2 * S)), S, 900, 5200) * np.exp(-np.arange(int(.2 * S)) / S * 20) * .55), (.75, voice([(0, .13, 82, 64, 1)])), (1.1, voice([(0, .08, 68, 70, .35)]))]), .46)
    y['sig_listen'] = (voice([(0, .05, 81, 84, .8)]), .3)
    return y
def life_effects():
    """His scenes of his own (Life.kt): short beeps that each mean one thing. Made alone with: make_audio.py life"""
    def knock(f, g, d=.16):
        """A small stone set down: a bright tock over a soft thump, a click of noise at the start."""
        t = T(d, S); return g * (np.sin(2 * np.pi * f * t) * np.exp(-t * 55) + .55 * np.sin(2 * np.pi * f * .5 * t) * np.exp(-t * 30) + .25 * band(noise(len(t)), S, 1500, 7000) * np.exp(-t * 400))
    def chirp(f0, f1, d, g, curve=1.):
        t = T(d + .04, S); u = np.clip(t / d, 0, 1) ** curve; ph = 2 * np.pi * np.cumsum(f0 * (f1 / f0) ** u) / S
        return g * (np.sin(ph) + .18 * np.sin(2 * ph)) * np.minimum(1, t / .01) * np.where(t > d, np.exp(-(t - d) * 80), 1) * (1 - .3 * u)
    hump = lambda a, b: (lambda t: np.minimum(1, t / a) ** 1.5 * np.minimum(1, (1 - t) / b) ** 1.5)
    y = {
     'life_pebble': (fin(knock(1180, 1.)), .42),
     'life_oh': (voice([(0, .09, 79, 87, 1)]), .4),
     'life_wobble': (voice([(0, .06, 76, 78, .6), (.14, .06, 73, 74, .6), (.28, .06, 77, 79, .55), (.42, .07, 72, 73, .5)]), .3),
     'life_held': (seq([(0, voice([(0, .07, 79, 81, .7), (.1, .16, 84, 88, .8)])), (.16, bell(91, .9, .35))]), .4),
     'life_tumble': (seq([(0, knock(1100, .9)), (.09, knock(930, .7)), (.17, knock(780, .55)), (.27, knock(640, .45)), (.33, voice([(0, .12, 74, 69, .35)]))]), .45),
     'life_lens': (seq([(0, chirp(620, 1500, .22, 1.)), (.24, voice([(0, .03, 93, 93, .5)], 'reed'))]), .3),
     'life_focus': (seq([(0, voice([(0, .015, 96, 96, 1)], 'reed')), (.05, voice([(0, .015, 98, 98, .8)], 'reed'))]), .14),
     'life_page': (swept(.38, 1800, 4400, hump(.25, .6), .8, 12), .2),
     'life_night': (seq([(0, voice([(0, .22, 76, 74, .6)])), (.34, voice([(0, .4, 71, 66, .55)]))]), .26),
     'life_stretch': (seq([(0, voice([(0, .6, 62, 79, .7)])), (.62, voice([(0, .12, 81, 86, .6)]))]), .34),
    }
    return y

if __name__ == '__main__':
    import sys
    if sys.argv[1:] == ['life']:
        for k, (x, p) in life_effects().items(): save(k, x, S, p, 'ogg')
        sys.exit()
    for nme, x, p in (('mus_signal', signal_music(), .8), ('amb_wait', waiting(), .7)): save(nme, x, LS, p, 'flac')
    for k, (x, p) in life_effects().items(): save(k, x, S, p, 'ogg')
    for k, (x, p) in effects().items():
        if 'sky' not in k: save(k, x, S, p, 'ogg')
    print(len(os.listdir(OUT)), 'files', sum(os.path.getsize(OUT + f) for f in os.listdir(OUT)) // 1024, 'KB')
