#!/usr/bin/env python3
"""Blue drop-down titles for the README.

GitHub drops text colors, so each <summary> title is a small blue PNG.
Usage: python3 tools/readme/make_titles.py <NotoSans-SemiBold.ttf> "Title one" "Title two" ...
Writes docs/images/titles/<slug>.png and prints the <summary> line for each title.
Font: Noto Sans SemiBold (SIL Open Font License), 32 px, color #2f81f7, transparent.
"""
import re
import sys

from PIL import Image, ImageDraw, ImageFont

font = ImageFont.truetype(sys.argv[1], 32)
ascent, descent = font.getmetrics()
height = ascent + descent
for title in sys.argv[2:]:
    slug = re.sub(r"[^a-z0-9]+", "-", title.lower()).strip("-")
    width = int(font.getlength(title)) + 4
    image = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    ImageDraw.Draw(image).text((2, 0), title, font=font, fill=(47, 129, 247, 255))
    path = f"docs/images/titles/{slug}.png"
    image.save(path, optimize=True)
    print(f'<summary><img align="absmiddle" src="{path}" height="{height // 2}" alt="{title}" /></summary>')
