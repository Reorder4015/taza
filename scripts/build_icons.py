#!/usr/bin/env python3
"""Draw the launcher icon concepts.

    python3 scripts/build_icons.py        # SVG previews only, into icons/
    python3 scripts/build_icons.py d      # also install concept d as the app icon

Everything sits on the 108x108 adaptive icon grid. Launchers crop to the middle 72,
and only the central circle of 66 is guaranteed visible, so glyphs stay inside it.
"""
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"


def stroke(d, width, color, cap="butt", join="miter"):
    return dict(d=d, width=width, color=color, cap=cap, join=join)


def kufic(x, y, u, color):
    """Square Kufic on an 11x11 grid, one-unit strokes and one-unit gaps. Reads right to left:
    Hah folded like an S, Lam, Alef joined on the baseline, then a separate final Lam."""
    def p(c, r):
        return f"{x + (c + .5) * u:.2f},{y + (r + .5) * u:.2f}"
    h = u / 2
    def end(c, r, dx=0, dy=0):  # stretch a stroke end to the cell edge
        return f"{x + (c + .5) * u + dx * h:.2f},{y + (r + .5) * u + dy * h:.2f}"
    hah_lam_alef = (f"M{end(8, 0, dx=-1)} L{p(10, 0)} L{p(10, 5)} L{p(8, 5)} L{p(8, 10)} M{end(10, 10, dx=1)} "
                    f"L{p(4, 10)} L{end(4, 0, dy=-1)} M{end(6, 0, dy=-1)} L{p(6, 10)}")
    final_lam = f"M{end(2, 0, dy=-1)} L{p(2, 10)} L{p(0, 10)} L{end(0, 6, dy=-1)}"
    return [stroke(hah_lam_alef, u, color), stroke(final_lam, u, color)]


def fit(d, scale, dx, dy):
    """Scale absolute path coordinates around the canvas centre, then shift."""
    return re.sub(r"(-?[\d.]+),(-?[\d.]+)", lambda m: (
        f"{54 + (float(m[1]) - 54) * scale + dx:.2f},{54 + (float(m[2]) - 54) * scale + dy:.2f}"), d)


def script(color):
    """Monoline script. The final Lam is drawn as a checkmark: its stem is the long arm,
    its bowl is the short one."""
    # The head of Hah must stay clear of the Lam. If they touch, it reads as Tah (a different word).
    hah_lam = "M77.5,48.6 C80,43.4 84.8,42.8 88.6,47 L96.2,56.4 C97.8,58.8 96.6,60.6 93.8,60.6 L62.4,60.6"
    lam_alef = "M68,30 L63.6,55.5 C62.4,62.6 58.8,67 53.8,67 C48.8,67 46.6,62.6 47.8,55.5 L50.4,40"
    final_lam = "M43,30 L30.6,68 L18.6,56.6"
    return [stroke(fit(d, .71, -2.4, 3.6), 5.1, color, "round", "round") for d in (hah_lam, lam_alef, final_lam)]


def star(cx, cy, radius):
    """Outline of two overlapped squares (Rub el Hizb)."""
    inner = radius * math.cos(math.pi / 4) / math.cos(math.pi / 8)
    pts = [(cx + (radius if i % 2 == 0 else inner) * math.sin(i * math.pi / 8),
            cy - (radius if i % 2 == 0 else inner) * math.cos(i * math.pi / 8)) for i in range(16)]
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in pts) + " Z"


def crescent(cx, cy, r, color):
    """Filled crescent opening up and to the right."""
    a0, a1 = math.radians(-78), math.radians(18)   # horns
    x0, y0 = cx + r * math.cos(a0), cy + r * math.sin(a0)
    x1, y1 = cx + r * math.cos(a1), cy + r * math.sin(a1)
    ri = r * 0.84
    return dict(d=f"M{x0:.2f},{y0:.2f} A{r},{r} 0 1 0 {x1:.2f},{y1:.2f} A{ri:.2f},{ri:.2f} 0 1 1 {x0:.2f},{y0:.2f} Z",
                fill=color)


def star_concept(color):
    return [
        stroke(star(54, 54, 29.5), 4, color, "butt", "round"),
        crescent(53, 55, 14, color),
        stroke("M50.6,52.8 L55.8,58 L65.6,46.2", 4.8, color, "round", "round"),
    ]


# The word in the Kufi Standard GK font that comes with macOS (by Diwan Software), with overlaps removed.
KUFI_WORD = (
    "M450.2,0 Q450.2,81.5 390.1,141.1 Q330.1,200.7 248.5,200.7 Q169.9,200.7 112.3,156.2 Q49.8,108.4 49.8,32.2 "
    "Q49.8,-63 110.8,-86.9 Q117.7,-41.5 124,3.9 Q133.3,48.8 156.2,69.8 Q184.1,95.2 240.7,95.2 Q282.7,95.2 314.5,74.2 "
    "Q350.1,50.3 350.1,9.8 L350.1,-540 Q350.1,-567.9 359.4,-581.1 Q360.4,-582.5 390.1,-609.9 L450.2,-666 Z "
    "M727.1,-182.1 L627,-182.1 L627,-664.1 Q667,-630.9 722.2,-571.8 Q727.1,-564 727.1,-538.1 Z "
    "M950.2,0 L950.2,35.2 Q950.2,96.7 899.9,148.4 Q849.6,200.2 788.1,200.2 Q726.6,200.2 676.8,148.7 Q627,97.2 627,35.2 "
    "L627,-117.2 L727.1,-117.2 L727.1,0 Q727.1,32.7 741.2,57.1 Q757.8,86.9 788.1,86.9 Q817.9,86.9 835.4,57.1 "
    "Q850.1,32.2 850.1,0 L850.1,-549.8 Q850.1,-590.3 882.8,-619.6 Q916.5,-642.6 950.2,-666 L950.2,-117.2 L1320.3,-117.2 "
    "Q1271.5,-153.8 1262.5,-176.5 Q1253.4,-199.2 1245.1,-222.2 Q1230.5,-251.5 1209.5,-251.5 Q1176.8,-251.5 1160.2,-221.2 "
    "L1160.2,-325.2 Q1190.4,-370.1 1230.5,-370.1 Q1263.7,-370.1 1294.4,-333.5 Q1305.2,-320.3 1336.4,-269 "
    "Q1347.2,-241.2 1376.5,-189 Q1387.7,-173.8 1416.3,-149.4 Q1444.8,-125 1460.4,-117.2 L1460.4,-49.8 "
    "Q1460.4,-28.3 1441.7,-14.2 Q1422.9,0 1400.4,0 Z")


def falling_word(top, height):
    """The word turned a quarter left, so it starts with Hah at the top and reads downwards."""
    k = height / 1410.6
    return re.sub(r"(-?[\d.]+),(-?[\d.]+)", lambda m: (
        f"{54 + (float(m[2]) + 232.65) * k:.2f},{top + (1460.4 - float(m[1])) * k:.2f}"), KUFI_WORD)


def pouring(green, bowl, inside):
    """A straight green stream with the word running down it, falling into a bowl.
    Returns the colored shapes and the one-color version, where the word is a hole in the stream."""
    half, left, right = 21, 33, 75
    rim, rx, ry = 66.6, 28, 5
    word = falling_word(24.6, 40.5)
    stream = f"M{left},0 L{right},0 L{right},{rim + ry + 1} L{left},{rim + ry + 1} Z"
    body = (f"M{54 - rx},{rim} A{rx},{ry} 0 0 0 {54 + rx},{rim} C{54 + rx},{rim + 12:.1f} 69,{rim + 18:.1f} 54,{rim + 18:.1f} "
            f"C39,{rim + 18:.1f} {54 - rx},{rim + 12:.1f} {54 - rx},{rim} Z")
    # The inside of the bowl reaches a little under the front, or a thin white line shows between them.
    opening = f"M{54 - rx},{rim} A{rx},{ry} 0 0 1 {54 + rx},{rim} A{rx},{ry + 1.5} 0 0 1 {54 - rx},{rim} Z"
    # In one color the stream has to stop short of the bowl, along the same curve as the front edge.
    stop = rim + ry * math.sqrt(1 - (half / rx) ** 2) - 2.6
    short = f"M{right},0 L{left},0 L{left},{stop:.2f} A{rx},{ry} 0 0 0 {right},{stop:.2f} Z"
    return ([dict(d=opening, fill=inside), dict(d=stream, fill=green), dict(d=word, fill="#FFFFFF"), dict(d=body, fill=bowl)],
            [dict(d=f"{short} {word}", fill="#FFFFFF", cut=True), dict(d=body, fill="#FFFFFF")])


# Title, background gradient, colored shapes, and the one-color version if it differs.
CONCEPTS = {
    "a": ("Square Kufic", ("#12805C", "#0A4F3B"), kufic(54 - 22.55, 54 - 22.55, 4.1, "#F4E3B2")),
    "b": ("Script checkmark", ("#17946A", "#0B5A43"), script("#FFFFFF")),
    "c": ("Eight-point star", ("#0C5A43", "#06352A"), star_concept("#E2B94F")),
    "d": ("Pouring into a yellow bowl", ("#FFFFFF", "#FFFFFF"), *pouring("#0B8A5E", "#FFCB3D", "#E0A012")),
}


def svg_shape(s):
    if "fill" in s:
        rule = ' fill-rule="evenodd"' if s.get("cut") else ""
        return f'<path d="{s["d"]}" fill="{s["fill"]}"{rule}/>'
    return (f'<path d="{s["d"]}" fill="none" stroke="{s["color"]}" stroke-width="{s["width"]}" '
            f'stroke-linecap="{s["cap"]}" stroke-linejoin="{s["join"]}"/>')


def svg(name, title, gradient, shapes):
    body = "\n    ".join(svg_shape(s) for s in shapes)
    return f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="512" height="512" role="img" aria-label="{title}">
  <defs><linearGradient id="{name}" x1="0" y1="0" x2="0.6" y2="1"><stop offset="0" stop-color="{gradient[0]}"/><stop offset="1" stop-color="{gradient[1]}"/></linearGradient></defs>
  <rect x="18" y="18" width="72" height="72" rx="16.5" fill="url(#{name})"/>
  <g>
    {body}
  </g>
</svg>
'''


def vector(shapes, ink=None):
    """[ink] repaints everything in one color."""
    out = ['<vector xmlns:android="http://schemas.android.com/apk/res/android"',
           '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">']
    for s in shapes:
        color = ink or s.get("color") or s.get("fill")
        if "fill" in s:
            rule = ' android:fillType="evenOdd"' if s.get("cut") else ""
            out.append(f'    <path android:fillColor="{color}"{rule} android:pathData="{s["d"]}" />')
        else:
            out.append(f'    <path android:strokeColor="{color}" android:strokeWidth="{s["width"]}" '
                       f'android:strokeLineCap="{s["cap"]}" android:strokeLineJoin="{s["join"]}" android:pathData="{s["d"]}" />')
    return "\n".join(out + ["</vector>", ""])


def background(gradient):
    return f'''<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr name="android:fillColor">
            <gradient android:type="linear" android:startX="18" android:startY="18" android:endX="61" android:endY="90"
                android:startColor="{gradient[0]}" android:endColor="{gradient[1]}" />
        </aapt:attr>
    </path>
</vector>
'''


ADAPTIVE = '''<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
'''


def main():
    (ROOT / "icons").mkdir(exist_ok=True)
    for name, (title, gradient, shapes, *_) in CONCEPTS.items():
        (ROOT / f"icons/concept_{name}.svg").write_text(svg(name, title, gradient, shapes))
    if len(sys.argv) > 1:
        title, gradient, shapes, *mono = CONCEPTS[sys.argv[1]]
        for folder in ("drawable", "mipmap-anydpi-v26"):
            (RES / folder).mkdir(parents=True, exist_ok=True)
        (RES / "drawable/ic_launcher_foreground.xml").write_text(vector(shapes))
        (RES / "drawable/ic_launcher_monochrome.xml").write_text(vector(mono[0] if mono else shapes, "#FFFFFF"))
        (RES / "drawable/ic_launcher_background.xml").write_text(background(gradient))
        (RES / "mipmap-anydpi-v26/ic_launcher.xml").write_text(ADAPTIVE)
        print(f"Installed concept {sys.argv[1]}: {title}")


if __name__ == "__main__":
    main()
