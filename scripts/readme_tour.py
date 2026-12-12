"""README tour GIF from the watch screenshots in docs/assets/screens, with short crossfades.

Run from the repository root (needs Pillow):
    python scripts/readme_tour.py docs/assets/screens docs/assets/tour.gif
"""
import sys
from pathlib import Path
from PIL import Image

src, out = Path(sys.argv[1]), Path(sys.argv[2])
names = ["home-model-y", "tile", "confirm", "climate", "nearby-armed", "complication-battery"]
S = 320
frames = []
for n in names:
    im = Image.open(src / f"{n}.png").convert("RGB")
    if im.size != (S, S):
        im = im.resize((S, S), Image.LANCZOS)
    frames.append(im)

seq, durs = [], []
for i, f in enumerate(frames):
    nxt = frames[(i + 1) % len(frames)]
    seq.append(f); durs.append(1600)
    for k in range(1, 5):
        seq.append(Image.blend(f, nxt, k / 5)); durs.append(60)

# One shared palette keeps colours stable across frames and the file small.
sheet = Image.new("RGB", (S * len(frames), S))
for i, f in enumerate(frames):
    sheet.paste(f, (i * S, 0))
pal = sheet.quantize(colors=160, method=Image.Quantize.MEDIANCUT)
q = [s.quantize(palette=pal, dither=Image.Dither.NONE) for s in seq]
q[0].save(out, save_all=True, append_images=q[1:], duration=durs, loop=0, optimize=True, disposal=1)
print(out, out.stat().st_size // 1024, "KB")
