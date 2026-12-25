#!/usr/bin/env python3
"""A focus mark on the TV hero — contrast of each mark against what is behind it, read from the PNGs.

For every frame that has dots it samples the mark's own pixels (the pill or the countdown's fill, the
countdown's track, the other dot, an arrow) and the scrim in two bands just above and below the dot
row, and prints the WCAG ratio of each mark against the *lightest* and the *darkest* scrim pixel
there — the worst and the best case on that picture. Positions follow hf-round.css.

  python3 -I contrast.py <png dir>      (Pillow; the PNGs come from scripts/render-design.sh)
"""
import sys, glob, os
from PIL import Image

def lum(c):
    def ch(v):
        v /= 255
        return v / 12.92 if v <= 0.03928 else ((v + 0.055) / 1.055) ** 2.4
    r, g, b = c[:3]
    return 0.2126 * ch(r) + 0.7152 * ch(g) + 0.0722 * ch(b)

def ratio(a, b):
    la, lb = sorted((lum(a), lum(b)), reverse=True)
    return (la + 0.05) / (lb + 0.05)

def geom(name):
    tz = '-tz-' in name
    y = 138 + 605 - 88 - 8 if tz else 605 - 88 - 8
    right = (96 + 1728 - 96) if tz else 1824
    if name.split('mark-')[1].startswith('e-'):
        right -= 44
    second = any(s in name for s in ('-03-grace', '-04-right'))
    return y, right, second

rows = []
for f in sorted(glob.glob(os.path.join(sys.argv[1], '*.png'))):
    n = os.path.basename(f)
    if '-05-one' in n:
        continue
    im = Image.open(f).convert('RGB')
    off = im.size[1] - 1080
    y, right, second = geom(n)
    px = lambda x, yy: im.getpixel((int(x), int(yy) + off))
    # dot row: [pill 56][16][dot 16] or [dot 16][16][pill 56]
    if second:
        dot_c, pill_l = right - 88 + 8, right - 56
    else:
        pill_l, dot_c = right - 88, right - 8
    awake = '-b-' in n and ('-01-' in n or '-03-' in n or '-04-' in n or '-06-' in n) or ('-a-' in n and '-06-still' in n)
    if awake:  # the group is 1.25x from its right edge
        dot_c = right - (right - dot_c) * 1.25
        pill_l = right - (right - pill_l) * 1.25
    bg = [px(x, yy) for x in range(int(right - 96), int(right), 2) for yy in (y - 16, y - 14, y + 14, y + 16)]
    hi = max(bg, key=lum); lo = min(bg, key=lum)
    marks = {'pill/fill': px(pill_l + 5, y), 'other dot': px(dot_c, y)}
    count = '-a-' in n and any(s in n for s in ('-01-arrival', '-03-grace', '-04-right')) and 'row' not in n
    if count:
        marks['track'] = px(pill_l + 48 * (1.25 if awake else 1), y)
    if n.split('mark-')[1].startswith('e-') and ('-01-' in n or '-03-' in n or '-04-' in n or '-06-' in n):
        marks['arrow (ink)'] = (0xf3, 0xf4, 0xfb)
    out = [n.replace('tv-hero-focus-mark-', '').replace('.png', '')]
    for k, c in marks.items():
        out.append('%s %.2f / %.2f' % (k, ratio(c, hi), ratio(c, lo)))
    rows.append(' · '.join(out))
print('frame · mark  vs lightest / darkest scrim pixel beside the dots')
print('\n'.join(rows))
