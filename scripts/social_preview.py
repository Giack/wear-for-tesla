"""GitHub social preview (1280x640): title, the watch home screen and the project's own car render.

Run from the repository root (needs Pillow; the font path is macOS):
    python scripts/social_preview.py . design/social/social-preview.png
Then upload the PNG in Settings > General > Social preview: GitHub has no API for it.
"""
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

repo, out = Path(sys.argv[1]), Path(sys.argv[2])
W, H = 1280, 640
img = Image.new("RGB", (W, H), (10, 10, 12))
d = ImageDraw.Draw(img)
font = "/System/Library/Fonts/HelveticaNeue.ttc"
bold = ImageFont.truetype(font, 76, index=1)
reg = ImageFont.truetype(font, 32, index=0)
small = ImageFont.truetype(font, 24, index=0)

# Car render behind the watch, bottom right.
car = Image.open(repo / "docs/assets/cars/model-y.png").convert("RGBA")
car = car.resize((560, int(560 * car.height / car.width)), Image.LANCZOS)
img.paste(car, (690, 360), car)

# Watch: round screenshot with a bezel ring.
cx, cy, r = 880, 205, 160
d.ellipse((cx - r - 14, cy - r - 14, cx + r + 14, cy + r + 14), fill=(38, 38, 42))
scr = Image.open(repo / "docs/assets/screens/home-model-y.png").convert("RGB").resize((2 * r, 2 * r), Image.LANCZOS)
mask = Image.new("L", scr.size, 0)
ImageDraw.Draw(mask).ellipse((0, 0, 2 * r, 2 * r), fill=255)
img.paste(scr, (cx - r, cy - r), mask)

x = 72
d.text((x, 150), "Wear for Tesla", font=bold, fill=(255, 255, 255))
d.rectangle((x, 250, x + 90, 256), fill=(232, 33, 39))
lines = ["Your car on your wrist.", "Bluetooth first, no server,", "hold to confirm."]
for i, t in enumerate(lines):
    d.text((x, 290 + i * 44), t, font=reg, fill=(210, 210, 215))
d.text((x, 470), "Free and open source · Wear OS 4+", font=small, fill=(150, 150, 158))
d.text((x, 506), "github.com/Giack/wear-for-tesla", font=small, fill=(150, 150, 158))
d.text((x, 580), "Not affiliated with Tesla, Inc. or Google LLC.", font=ImageFont.truetype(font, 18), fill=(110, 110, 118))
img.save(out, optimize=True)
print(out, out.stat().st_size // 1024, "KB")
