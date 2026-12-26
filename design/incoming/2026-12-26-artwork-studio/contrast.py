"""contrast.py — the two WCAG numbers this round prints on a layer (FR-10.2), measured on the
stand-in pixels rather than guessed. Run with any Python that has Pillow:

    python3 -I contrast.py ../../ravilo/assets/bbb-backdrop-landscape.png

It maps the title layer's box from the 2:3 draft back onto the source frame the way frames.html
draws it (the 1920 x 1000 PNG laid `object-fit: cover` into a 16:9 box, the crop at CROP.x with
width CROP.w, the layer at y 15.5 % .. 24.5 % of the draft, 80 % of its width), averages the pixels,
and prints the ratio against each fill.
"""
import sys
from PIL import Image, ImageStat

def lin(c):
    c = c / 255.0
    return c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4

def lum(rgb):
    r, g, b = (lin(v) for v in rgb)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b

def ratio(a, b):
    la, lb = sorted((lum(a), lum(b)), reverse=True)
    return (la + 0.05) / (lb + 0.05)

img = Image.open(sys.argv[1]).convert('RGB')
W, H = img.size
scale = max(1920 / W, 1080 / H)          # cover into 1920 x 1080
sw, sh = W * scale, H * scale
ox, oy = (sw - 1920) / 2, (sh - 1080) / 2
CROP_X, CROP_W = 0.03, 0.375
lx0, lx1, ly0, ly1 = 0.10, 0.90, 0.155, 0.245   # layer box in draft fractions
def src(fx, fy):
    vx = (CROP_X + CROP_W * fx) * 1920
    vy = fy * 1080
    return (vx + ox) / scale, (vy + oy) / scale
x0, y0 = src(lx0, ly0)
x1, y1 = src(lx1, ly1)
avg = tuple(int(v) for v in ImageStat.Stat(img.crop((int(x0), int(y0), int(x1), int(y1)))).mean)
print('average under the layer', '#%02x%02x%02x' % avg)
for name, hexv in (('white fill', '#ffffff'), ('gradient worse stop #f2d48a', '#f2d48a')):
    rgb = tuple(int(hexv[i:i + 2], 16) for i in (1, 3, 5))
    print('%-30s %.2f : 1' % (name, ratio(rgb, avg)))
