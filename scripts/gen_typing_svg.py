#!/usr/bin/env python3
"""Writes docs/assets/typing.svg, the animated README banner (no third-party service).

Run from anywhere: python3 scripts/gen_typing_svg.py
"""
from html import escape
from pathlib import Path

LINES = ["Kotatsu Next", "Your manga universe, FOSS & free", "About 1,000 sources | Material You"]
W, H, FONT, COLOR = 640, 64, 24, "#C792EA"
CHAR = FONT * 0.6  # monospace advance
PHASE = 3.6  # seconds per line
FAMILY = "'Fira Code', 'DejaVu Sans Mono', Consolas, monospace"


def f(v):
    return ("%.4f" % v).rstrip("0").rstrip(".")


def block(i, text, n):
    total = PHASE * n
    start = i / n
    width = len(text) * CHAR
    x = (W - width) / 2
    # type in, hold, erase inside this line's slice of the loop; clamp to keep keyTimes ascending
    t = [0.0, start, start + 0.4 / n, start + 0.9 / n, start + 1.0 / n, 1.0]
    if i == 0:
        t = [0.0, 0.0, 0.4 / n, 0.9 / n, 1.0 / n, 1.0]
    if i == n - 1:
        t = [0.0, start, start + 0.4 / n, start + 0.9 / n, 1.0, 1.0]
    kt = ";".join(f(v) for v in t)
    wv = ";".join(f(v) for v in [0, 0, width, width, 0, 0])
    xv = ";".join(f(v) for v in [x, x, x + width, x + width, x, x])
    vis_t = [0.0, start, (i + 1) / n] if i else [0.0, 0.0001, 1.0 / n]
    vis_v = ["hidden", "visible", "hidden"] if i else ["visible", "visible", "hidden"]
    if i == n - 1:
        vis_t[2] = 1.0
    d = f"{total:g}s"
    return (
        f'<defs><clipPath id="c{i}"><rect x="{f(x)}" y="0" height="{H}" width="0">\n'
        f'<animate attributeName="width" dur="{d}" repeatCount="indefinite" keyTimes="{kt}" values="{wv}"/></rect></clipPath></defs>\n'
        f'<g visibility="hidden">\n'
        f'<animate attributeName="visibility" dur="{d}" repeatCount="indefinite" calcMode="discrete" '
        f'keyTimes="{";".join(f(v) for v in vis_t)}" values="{";".join(vis_v)}"/>\n'
        f'<text x="{f(x)}" y="{H // 2}" clip-path="url(#c{i})" fill="{COLOR}" font-family="{FAMILY}" font-size="{FONT}" '
        f'font-weight="600" dominant-baseline="central">{escape(text)}</text>\n'
        f'<rect y="18" width="2" height="28" fill="{COLOR}">\n'
        f'<animate attributeName="x" dur="{d}" repeatCount="indefinite" keyTimes="{kt}" values="{xv}"/>\n'
        f'<animate attributeName="opacity" dur="0.9s" repeatCount="indefinite" calcMode="discrete" keyTimes="0;0.5" values="1;0"/></rect>\n'
        f'</g>\n'
    )


def main():
    n = len(LINES)
    label = escape(" - ".join(LINES))
    out = (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" role="img" aria-label="{label}">\n'
        f"<title>{escape(LINES[0])}</title>\n"
        + "".join(block(i, t, n) for i, t in enumerate(LINES))
        + "</svg>\n"
    )
    path = Path(__file__).resolve().parent.parent / "docs" / "assets" / "typing.svg"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(out, encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
