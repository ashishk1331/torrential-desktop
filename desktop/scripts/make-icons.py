#!/usr/bin/env python3
"""Generate the wakko app mark and icons from one vector logo.

Writes:
  desktop/icons/icon.svg
  desktop/icons/wakko-w.svg
  desktop/src-tauri/icons/icon.png                  (512x512)
  desktop/src-tauri/icons/32x32.png
  desktop/src-tauri/icons/128x128.png
  desktop/src-tauri/icons/128x128@2x.png            (256x256)
  desktop/src-tauri/icons/icon.ico                  (16/32/48/64/128/256)
  desktop/src-tauri/icons/icon.icns                 (ic07..ic14 PNG chunks)

Requires Pillow only. Run from anywhere:
  python3 desktop/scripts/make-icons.py
"""

from __future__ import annotations

import re
import struct
import sys
from io import BytesIO
from pathlib import Path

from PIL import Image, ImageDraw

PAPER = "#14120f"
INK = "#f0e9dc"
RULE = "#3b3730"

VIEW = 200.0
CORNER_RADIUS = 44.0
BORDER_INSET = 0.75
BORDER_WIDTH = 1.5
TRANSLATE_X = -597.97058
TRANSLATE_Y = -48.588848

# The wakko W mark, in the 200x200 viewBox of the source logo. The source SVG is
# in the repository root as `.svg`.
LOGO_PATH = (
    "m 659.34819,188.77607 c -0.19382,-0.44702 -2.12655,-6.66476 -4.29498,-13.81719 "
    "-3.85867,-12.72762 -9.8284,-32.24138 -14.90222,-48.71219 -1.4485,-4.70212 "
    "-2.40695,-8.38976 -2.22732,-8.56942 0.39865,-0.39864 17.68925,-5.75363 "
    "18.57776,-5.75363 0.5102,0 0.86509,0.67182 1.57432,2.98019 0.50362,1.63908 "
    "3.30931,10.77974 6.23487,20.31255 4.80927,15.67074 5.34353,17.19451 "
    "5.57282,15.89428 0.13946,-0.79097 0.60716,-3.63261 1.03931,-6.31476 "
    "3.96448,-24.60562 13.12388,-37.20706 27.04406,-37.20706 13.46801,0 "
    "22.50412,12.03136 26.7234,35.5815 0.39156,2.18546 0.82837,5.16256 "
    "0.97071,6.61579 0.14235,1.45322 0.38766,2.50983 0.54514,2.34801 "
    "0.15748,-0.16181 0.77687,-1.95196 1.37644,-3.97812 3.05283,-10.31661 "
    "11.00626,-36.08183 11.20092,-36.28547 0.12288,-0.12848 4.53111,1.09839 "
    "9.79609,2.72651 8.50765,2.63089 9.55933,3.03869 9.45273,3.66544 "
    "-0.0659,0.38786 -2.04303,6.96357 -4.39346,14.61269 -2.35043,7.64912 "
    "-4.51398,14.72027 -4.80787,15.71365 -0.68392,2.31163 -9.64482,31.57391 "
    "-11.31086,36.93613 l -1.26264,4.06387 h -14.20822 -14.20824 "
    "l -0.22386,-8.57928 c -0.54632,-20.93638 -1.80171,-31.02905 "
    "-5.14845,-41.39119 -1.36587,-4.22896 -3.7461,-9.73257 -4.37815,-10.1232 "
    "-0.50884,-0.31448 -3.00151,4.89157 -4.57266,9.55021 -3.42874,10.1666 "
    "-5.25312,25.1568 -5.26109,43.22849 l -0.002,7.31497 h -14.27641 "
    "-14.27646 z"
)

SCRIPT_DIR = Path(__file__).resolve().parent
DESKTOP_DIR = SCRIPT_DIR.parent
SVG_PATH = DESKTOP_DIR / "icons" / "icon.svg"
W_SVG_PATH = DESKTOP_DIR / "icons" / "wakko-w.svg"
ICON_DIR = DESKTOP_DIR / "src-tauri" / "icons"

NUMBER = re.compile(r"-?(?:\d+\.\d*|\.\d+|\d+)(?:[eE][-+]?\d+)?")


def hex_to_rgb(value: str) -> tuple[int, int, int]:
    value = value.lstrip("#")
    return tuple(int(value[i : i + 2], 16) for i in (0, 2, 4))  # type: ignore[return-value]


def build_svg() -> str:
    return f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200" width="1024" height="1024" role="img" aria-label="wakko">
  <title>wakko</title>
  <rect x="{BORDER_INSET}" y="{BORDER_INSET}" width="{VIEW - 2 * BORDER_INSET}" height="{VIEW - 2 * BORDER_INSET}" rx="{CORNER_RADIUS - BORDER_INSET}" fill="{PAPER}" stroke="{RULE}" stroke-width="{BORDER_WIDTH}"/>
  <g transform="translate({TRANSLATE_X},{TRANSLATE_Y})">
    <path fill="{INK}" d="{LOGO_PATH}"/>
  </g>
</svg>
"""


def build_w_svg() -> str:
    return f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="38.4 57.5 123.2 85" width="123" height="85" role="img" aria-label="wakko">
  <title>wakko</title>
  <g transform="translate({TRANSLATE_X},{TRANSLATE_Y})">
    <path fill="{INK}" d="{LOGO_PATH}"/>
  </g>
</svg>
"""


def flatten_path(path: str, steps: int = 32) -> list[tuple[float, float]]:
    """Flattens the small relative SVG path subset the logo uses into one polygon."""
    tokens = re.findall(r"[a-zA-Z]|" + NUMBER.pattern, path)
    points: list[tuple[float, float]] = []
    index = 0
    command: str | None = None
    x = y = start_x = start_y = 0.0

    def number() -> float:
        nonlocal index
        value = float(tokens[index])
        index += 1
        return value

    while index < len(tokens):
        token = tokens[index]
        if token.isalpha():
            command = token
            index += 1
        if command in ("z", "Z"):
            x, y = start_x, start_y
            command = None
            continue
        if command in ("m", "M"):
            if command == "m":
                x += number()
                y += number()
            else:
                x = number()
                y = number()
            start_x, start_y = x, y
            points.append((x, y))
            command = "l" if command == "m" else "L"
        elif command in ("l", "L"):
            if command == "l":
                x += number()
                y += number()
            else:
                x = number()
                y = number()
            points.append((x, y))
        elif command in ("h", "H"):
            if command == "h":
                x += number()
            else:
                x = number()
            points.append((x, y))
        elif command in ("c", "C"):
            values = [number() for _ in range(6)]
            if command == "c":
                x1, y1 = x + values[0], y + values[1]
                x2, y2 = x + values[2], y + values[3]
                x3, y3 = x + values[4], y + values[5]
            else:
                x1, y1, x2, y2, x3, y3 = values
            for step in range(1, steps + 1):
                t = step / steps
                mt = 1.0 - t
                px = mt**3 * x + 3 * mt * mt * t * x1 + 3 * mt * t * t * x2 + t**3 * x3
                py = mt**3 * y + 3 * mt * mt * t * y1 + 3 * mt * t * t * y2 + t**3 * y3
                points.append((px, py))
            x, y = x3, y3
        else:
            raise ValueError(f"unsupported SVG path command: {command!r}")
    return points


def render(size: int) -> Image.Image:
    supersample = 4
    canvas = size * supersample
    factor = canvas / VIEW
    image = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)

    inset = BORDER_INSET * factor
    draw.rounded_rectangle(
        [inset, inset, canvas - inset, canvas - inset],
        radius=(CORNER_RADIUS - BORDER_INSET) * factor,
        fill=hex_to_rgb(PAPER) + (255,),
        outline=hex_to_rgb(RULE) + (255,),
        width=max(1, round(BORDER_WIDTH * factor)),
    )

    glyph = [((px + TRANSLATE_X) * factor, (py + TRANSLATE_Y) * factor) for px, py in flatten_path(LOGO_PATH)]
    draw.polygon(glyph, fill=hex_to_rgb(INK) + (255,))
    return image.resize((size, size), Image.Resampling.LANCZOS)


def save_png(image: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, format="PNG")


def build_icns(path: Path, images: dict[int, Image.Image]) -> None:
    chunks = []
    mapping = {
        b"ic07": 128,
        b"ic08": 256,
        b"ic09": 512,
        b"ic10": 1024,
        b"ic11": 32,
        b"ic12": 64,
        b"ic13": 256,
        b"ic14": 512,
    }
    for kind, size in mapping.items():
        buffer = BytesIO()
        images[size].save(buffer, format="PNG")
        payload = buffer.getvalue()
        chunks.append(kind + struct.pack(">I", len(payload) + 8) + payload)
    body = b"".join(chunks)
    path.write_bytes(b"icns" + struct.pack(">I", len(body) + 8) + body)


def main() -> int:
    SVG_PATH.parent.mkdir(parents=True, exist_ok=True)
    SVG_PATH.write_text(build_svg(), encoding="utf-8")
    W_SVG_PATH.write_text(build_w_svg(), encoding="utf-8")

    sizes = {
        32: "32x32.png",
        64: "64x64.png",
        128: "128x128.png",
        256: "128x128@2x.png",
        512: "icon.png",
        1024: "icon-1024.png",
    }
    images: dict[int, Image.Image] = {}
    for size, name in sizes.items():
        images[size] = render(size)
        if name not in ("icon-1024.png", "64x64.png"):
            save_png(images[size], ICON_DIR / name)

    ico_master = render(256)
    ico_path = ICON_DIR / "icon.ico"
    ico_master.save(
        ico_path,
        format="ICO",
        sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
    )

    build_icns(ICON_DIR / "icon.icns", images)

    print(f"wrote {SVG_PATH}")
    print(f"wrote {W_SVG_PATH}")
    for entry in sorted(ICON_DIR.iterdir()):
        print(f"wrote {entry} ({entry.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
