"""The app icon: Pip's face in lights. Writes the adaptive icon layers and a preview."""
import os, sys, numpy as np
from PIL import Image, ImageDraw
R = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../app/src/main/res/drawable-nodpi/')
S, N = 432, 18                     # canvas, lights across the visible part
cell = S * .70 / N; o = (S - N * cell) / 2
sat = lambda v: max(0., min(1., v))
def rr(x, y, w, h, r): dx, dy = abs(x) - w + r, abs(y) - h + r; return sat(.55 - (np.hypot(max(dx, 0), max(dy, 0)) + min(max(dx, dy), 0) - r))
def light(i, j):
    x, y = i - (N - 1) / 2, j - (N - 1) / 2; v = max(rr(x + 3.5, y + 2, 1.5, 2.6, 1.2), rr(x - 3.5, y + 2, 1.5, 2.6, 1.2)); u = x / 3.6
    if abs(u) < 1.2: v = max(v, sat(1.02 - abs(y - 4.6 - 1.5 * (.5 - u * u))) * sat((1.16 - abs(u)) * 3.6))
    return v
fg = Image.new('RGBA', (S * 2, S * 2)); bg = Image.new('RGB', (S * 2, S * 2), '#FFD60A'); a, b = ImageDraw.Draw(fg), ImageDraw.Draw(bg)
def dot(d, x, y, r, c): d.rounded_rectangle([x * 2 - r, y * 2 - r, x * 2 + r, y * 2 + r], r * .44, fill=c)
for j in range(N):
    for i in range(N):
        if (v := light(i, j)) > .12: dot(a, o + (i + .5) * cell, o + (j + .5) * cell, cell * .92 * v, '#0D0D10')
k = int(S / cell) + 2
for j in range(-k, k):
    for i in range(-k, k): x, y = o + (i + .5) * cell, o + (j + .5) * cell; 0 <= x < S and 0 <= y < S and light(i, j) <= .12 and dot(b, x, y, cell * .20, '#D9B200')
fg = fg.resize((S, S), 1); bg = bg.resize((S, S), 1); fg.save(R + 'icon_fg.png'); bg.save(R + 'icon_bg.png')
p = bg.convert('RGBA'); p.alpha_composite(fg); m = Image.new('L', (S, S)); ImageDraw.Draw(m).ellipse([72, 72, S - 72, S - 72], fill=255); q = Image.new('RGBA', (S, S), '#808080'); q.paste(p, (0, 0), m)
q = q.crop((60, 60, S - 60, S - 60)); z = Image.new('RGB', (420, 330), '#808080'); z.paste(q.convert('RGB'), (8, 9)); z.paste(q.resize((72, 72), 1).convert('RGB'), (336, 60)); z.paste(q.resize((44, 44), 1).convert('RGB'), (350, 180)); z.save(sys.argv[1])
