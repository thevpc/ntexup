"""Composes a labelled grid of theme covers (thumbnails/cover.png per theme).

usage: python3 make-theme-gallery.py <ntexup-templates> <output.png>
"""
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ORDER = ["classic", "meridian", "lucid", "eniso", "atelier", "pleat", "orbit", "ibtihel"]
COLS, TILE_W, GAP, LABEL_H = 4, 480, 24, 44

repo, output = Path(sys.argv[1]), Path(sys.argv[2])
covers = []
for name in ORDER:
    found = sorted(repo.glob(f"{name}/*/thumbnails/cover.png"))
    if found:
        covers.append((name, Image.open(found[-1]).convert("RGB")))
if not covers:
    sys.exit("no thumbnails found: run 'nuts ntexup build-repo' first")
tile_h = round(TILE_W * covers[0][1].height / covers[0][1].width)
rows = (len(covers) + COLS - 1) // COLS
sheet = Image.new("RGB", (COLS * TILE_W + (COLS + 1) * GAP,
                          rows * (tile_h + LABEL_H) + (rows + 1) * GAP), "#f4f4f1")
draw = ImageDraw.Draw(sheet)
try:
    font = ImageFont.truetype("DejaVuSans-Bold.ttf", 22)
except OSError:
    font = ImageFont.load_default()
for i, (name, img) in enumerate(covers):
    x = GAP + (i % COLS) * (TILE_W + GAP)
    y = GAP + (i // COLS) * (tile_h + LABEL_H + GAP)
    sheet.paste(img.resize((TILE_W, tile_h), Image.LANCZOS), (x, y))
    draw.rectangle([x, y, x + TILE_W - 1, y + tile_h - 1], outline="#d0d0cc")
    draw.text((x + 4, y + tile_h + 10), name, fill="#222222", font=font)
sheet.save(output, optimize=True)
print(f"wrote {output} ({len(covers)} themes)")
