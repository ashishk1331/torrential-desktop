#!/usr/bin/env python3
"""Generate the torrential app mark and icons from the T logo.

Writes:
  desktop/icons/icon.svg
  desktop/icons/torrential-t.svg
  desktop/src-tauri/icons/icon.png                  (512x512)
  desktop/src-tauri/icons/32x32.png
  desktop/src-tauri/icons/128x128.png
  desktop/src-tauri/icons/128x128@2x.png            (256x256)
  desktop/src-tauri/icons/icon.ico                  (16/32/48/64/128/256)
  desktop/src-tauri/icons/icon.icns                 (ic07..ic14 PNG chunks)
  desktop/src-tauri/icons/tray.rgba                 (transparent tray mark, raw RGBA)

Requires Pillow only. Run from anywhere:
  python3 desktop/scripts/make-icons.py
"""

from __future__ import annotations

import re
import struct
from pathlib import Path

from PIL import Image, ImageDraw

PAPER = "#14120f"
INK = "#f0e9dc"
RULE = "#3b3730"

VIEW = 200.0
CORNER_RADIUS = 44.0
BORDER_INSET = 0.75
BORDER_WIDTH = 1.5
LOGO_VIEW_W = 31.75
LOGO_VIEW_H = 30.7
LOGO_BOX = 112.0
LOGO_X = (VIEW - LOGO_BOX) / 2
LOGO_H = LOGO_BOX * LOGO_VIEW_H / LOGO_VIEW_W
LOGO_Y = (VIEW - LOGO_H) / 2
LOG_SCALE = LOGO_BOX / LOGO_VIEW_W

SCRIPT_DIR = Path(__file__).resolve().parent
DESKTOP_DIR = SCRIPT_DIR.parent
SVG_PATH = DESKTOP_DIR / "icons" / "icon.svg"
T_SVG_PATH = DESKTOP_DIR / "icons" / "torrential-t.svg"
ICON_DIR = DESKTOP_DIR / "src-tauri" / "icons"

NUMBER = re.compile(r"-?\d*\.?\d+")


def hex_to_rgb(value: str) -> tuple[int, int, int]:
    value = value.lstrip("#")
    return tuple(int(value[i : i + 2], 16) for i in (0, 2, 4))  # type: ignore[return-value]


def build_svg() -> str:
    source = T_SVG_PATH.read_text()
    path = " ".join(re.search(r'\bd="([^"]+)"', source, re.S).group(1).split())
    return f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200" width="1024" height="1024" role="img" aria-label="torrential">
  <title>torrential</title>
  <rect x="{BORDER_INSET}" y="{BORDER_INSET}" width="{VIEW - 2 * BORDER_INSET}" height="{VIEW - 2 * BORDER_INSET}" rx="{CORNER_RADIUS - BORDER_INSET}" fill="{PAPER}" stroke="{RULE}" stroke-width="{BORDER_WIDTH}"/>
  <svg x="{LOGO_X}" y="{LOGO_Y}" width="{LOGO_BOX}" height="{LOGO_H}" viewBox="0 0 {LOGO_VIEW_W} {LOGO_VIEW_H}">
    <path fill="{INK}" fill-rule="evenodd" d="{path}"/>
  </svg>
</svg>
"""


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

    def rect(x0: float, y0: float, x1: float, y1: float, color: str) -> None:
        left = (LOGO_X + x0 * LOG_SCALE) * factor
        top = (LOGO_Y + y0 * LOG_SCALE) * factor
        right = (LOGO_X + x1 * LOG_SCALE) * factor
        bottom = (LOGO_Y + y1 * LOG_SCALE) * factor
        draw.rounded_rectangle([left, top, right, bottom], radius=1.5 * LOG_SCALE * factor, fill=hex_to_rgb(color) + (255,))

    # Outer T, then its T-shaped cutout.
    rect(0, 0, 31.75, 20.1, INK)
    rect(10.575, 20.1, 21.175, 30.7, INK)
    rect(1.6, 1.6, 30.15, 9.55, PAPER)
    rect(10.575, 9.55, 21.175, 20.1, PAPER)
    return image.resize((size, size), Image.Resampling.LANCZOS)


def render_tray(size: int) -> Image.Image:
    supersample = 4
    canvas = size * supersample
    margin = canvas * 0.03
    factor = (canvas - 2 * margin) / LOGO_VIEW_W
    image = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)

    def rect(x0: float, y0: float, x1: float, y1: float, color: tuple[int, int, int, int]) -> None:
        left = margin + x0 * factor
        top = margin + y0 * factor
        right = margin + x1 * factor
        bottom = margin + y1 * factor
        draw.rounded_rectangle([left, top, right, bottom], radius=1.5 * factor, fill=color)

    ink = hex_to_rgb(INK) + (255,)
    clear = (0, 0, 0, 0)
    rect(0, 0, 31.75, 20.1, ink)
    rect(10.575, 20.1, 21.175, 30.7, ink)
    rect(1.6, 1.6, 30.15, 9.55, clear)
    rect(10.575, 9.55, 21.175, 20.1, clear)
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
    for code, size in mapping.items():
        if size not in images:
            continue
        buffer = __import__("io").BytesIO()
        images[size].save(buffer, format="PNG")
        data = buffer.getvalue()
        chunks.append(code + struct.pack(">I", len(data) + 8) + data)
    payload = b"".join(chunks)
    path.write_bytes(b"icns" + struct.pack(">I", len(payload) + 8) + payload)


def main() -> None:
    SVG_PATH.write_text(build_svg())
    images = {size: render(size) for size in (16, 32, 48, 64, 128, 256, 512, 1024)}
    ICON_DIR.mkdir(parents=True, exist_ok=True)
    save_png(images[512], ICON_DIR / "icon.png")
    save_png(images[32], ICON_DIR / "32x32.png")
    save_png(images[128], ICON_DIR / "128x128.png")
    save_png(images[256], ICON_DIR / "128x128@2x.png")
    (ICON_DIR / "tray.rgba").write_bytes(render_tray(64).tobytes())
    images[256].save(ICON_DIR / "icon.ico", format="ICO", sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
    build_icns(ICON_DIR / "icon.icns", images)
    print(f"wrote {SVG_PATH}, {ICON_DIR / 'icon.png'}, icon.ico, icon.icns")


if __name__ == "__main__":
    main()
