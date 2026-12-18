#!/usr/bin/env python3
"""Draw the two pictures Google Play asks for besides screenshots, from the app icon. Needs macOS (qlmanage, sips).

Writes store/icon-512.png (full square, Google rounds the corners) and store/feature-graphic.png (1024 x 500, no transparency).
"""
import re
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
STORE = ROOT / "store"
paths = "".join(re.findall(r"<path [^>]*/>", (ROOT / "icons" / "concept_d.svg").read_text(encoding="utf-8")))


def render(svg, out, width, height):
    with tempfile.TemporaryDirectory() as folder:
        source = Path(folder) / "picture.svg"
        source.write_text(svg, encoding="utf-8")
        side = max(width, height)
        subprocess.run(["qlmanage", "-t", "-s", str(side), "-o", folder, str(source)], check=True, capture_output=True)
        flat = Path(folder) / "flat.jpg"  # JPEG has no transparency, so the PNG made from it has none either.
        subprocess.run(["sips", "-s", "format", "jpeg", "-s", "formatOptions", "100", "-c", str(height), str(width),
                        str(source) + ".png", "--out", str(flat)], check=True, capture_output=True)
        subprocess.run(["sips", "-s", "format", "png", str(flat), "--out", str(out)], check=True, capture_output=True)


render(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="512" height="512">'
       f'<rect x="18" y="18" width="72" height="72" fill="#fff"/>{paths}</svg>', STORE / "icon-512.png", 512, 512)

# A square canvas whose middle 500 rows are kept.
render(f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024" width="1024" height="1024">
<rect width="1024" height="1024" fill="#EEF6F1"/>
<g transform="translate(432 154) scale(5.9)"><path d="M33,-30 L75,-30 L75,2 L33,2 Z" fill="#0B8A5E"/>{paths}</g>
<text x="96" y="520" font-family="Avenir Next, Helvetica Neue, sans-serif" font-weight="700" font-size="132" fill="#10241C">Taza</text>
<text x="102" y="588" font-family="Avenir Next, Helvetica Neue, sans-serif" font-weight="500" font-size="44" fill="#0B6B4A">Halal checker</text>
</svg>''', STORE / "feature-graphic.png", 1024, 500)
