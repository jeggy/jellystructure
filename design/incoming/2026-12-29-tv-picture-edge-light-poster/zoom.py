# zoom.py — magnified corners of the focused picture, read from this round's own renders.
# Run with: python3 -I zoom.py  (from this directory). Writes png/tv-edge-light-<dir>-zoom.png.
# A row per theme: the near-white poster's top-left corner (frame 01) and the near-black poster's
# top-left corner (frame 06), each 120 x 120 px of the 1920 x 1080 still, shown at 3x, nearest-neighbour.
from PIL import Image, ImageDraw
import os
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'png')
TH = ['aurora', 'midnight', 'noir', 'graphite']
CROPS = [('01-home-poster-near-white', (755, 305)), ('06-film-last-column-near-black', (1465, 380))]
S, Z, PAD, HEAD = 120, 3, 24, 40
for d in ['ships', 'probe', 'shade', 'fixed']:
    W = PAD + len(CROPS) * (S * Z + PAD) + 140
    H = HEAD + len(TH) * (S * Z + PAD) + PAD
    out = Image.new('RGB', (W, H), (18, 20, 27))
    dr = ImageDraw.Draw(out)
    for j, (fr, _) in enumerate(CROPS):
        dr.text((PAD + 140 + j * (S * Z + PAD), 14), ['near-white poster (frame 1)', 'near-black poster (frame 6)'][j], fill=(220, 222, 230))
    for i, sk in enumerate(TH):
        y = HEAD + i * (S * Z + PAD)
        dr.text((PAD, y + S * Z // 2), sk, fill=(220, 222, 230))
        for j, (fr, (x0, y0)) in enumerate(CROPS):
            p = os.path.join(D, 'tv-edge-light-%s-%s-%s.png' % (d, sk, fr))
            if not os.path.exists(p):
                continue
            im = Image.open(p).convert('RGB').crop((x0, y0, x0 + S, y0 + S)).resize((S * Z, S * Z), Image.NEAREST)
            out.paste(im, (PAD + 140 + j * (S * Z + PAD), y))
    out.save(os.path.join(D, 'tv-edge-light-%s-zoom.png' % d))
