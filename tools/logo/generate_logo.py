#!/usr/bin/env python3
"""Generate Paper Sudoku's logo and launcher artwork.

The digits are rendered with the same Patrick Hand TTF bundled in the app.
Run from the repository root:

    python3 tools/logo/generate_logo.py

Outputs:
  * high-resolution source art in tools/logo/
  * legacy launcher icons in app/src/main/res/mipmap-*/
  * adaptive-icon foreground/monochrome layers
  * a transparent logo mark used inside the app
"""

from __future__ import annotations

import math
import random
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app" / "src" / "main" / "res"
FONT_PATH = RES / "font" / "patrick_hand_regular.ttf"
OUT = Path(__file__).resolve().parent

PAPER = (250, 247, 239, 255)
PAPER_ELEVATED = (255, 253, 248, 255)
INK = (48, 61, 80, 255)
INK_SOFT = (111, 122, 135, 255)
LINE_THIN = (154, 166, 178, 255)
SAGE = (79, 143, 107, 255)
CORAL = (217, 122, 122, 255)
GOLD = (217, 154, 61, 255)
BLUE = (74, 130, 197, 255)
PENCIL_BODY = (231, 195, 107, 255)
PENCIL_LIGHT = (244, 218, 145, 255)
PENCIL_SHADE = (207, 168, 78, 255)
WOOD = (235, 205, 166, 255)
FERRULE = (200, 205, 211, 255)
ERASER = (232, 165, 160, 255)
ERASER_LIGHT = (244, 195, 191, 255)

BASE = 1024


def with_alpha(colour, alpha: int):
    return colour[:3] + (max(0, min(255, alpha)),)


def s(value: float) -> int:
    """Scale a 1024-unit coordinate to the working image."""
    return int(round(value * SCALE))


SCALE = 2  # artwork is produced at 2048px


def box(values):
    return [s(v) for v in values]


def draw_round_rect(draw, values, radius, fill=None, outline=None, width=0):
    draw.rounded_rectangle(
        box(values), radius=s(radius), fill=fill, outline=outline, width=s(width)
    )


def draw_polyline(draw, points, fill, width, closed=False, joint="curve"):
    draw.line([(s(x), s(y)) for x, y in points], fill=fill, width=s(width),
              joint=joint)
    if closed:
        draw.line([(s(points[-1][0]), s(points[-1][1])),
                   (s(points[0][0]), s(points[0][1]))],
                  fill=fill, width=s(width), joint=joint)
    radius = width / 2
    for x, y in points:
        draw.ellipse([s(x - radius), s(y - radius), s(x + radius), s(y + radius)],
                     fill=fill)


def paper_texture(size: int) -> Image.Image:
    """Very light ruled lines and dots, matching the app's paperTexture()."""
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(layer)
    width = s(1.0)
    for y in range(s(36), size, s(36)):
        draw.line([(0, y), (size, y)], fill=with_alpha(INK, 7), width=max(1, width))
    rng = random.Random(7)
    dot = s(0.9)
    y = s(27) / 2
    row = 0
    while y < size:
        x = s(27) / 2 if row % 2 == 0 else s(27)
        while x < size:
            draw.ellipse([x - dot, y - dot, x + dot, y + dot], fill=with_alpha(INK, 12))
            x += s(27)
        y += s(27)
        row += 1
    return layer


def draw_grid(draw: ImageDraw.ImageDraw, gx=172, gy=166, g=680, monochrome=False):
    cell = g / 3
    if not monochrome:
        draw_round_rect(draw, [gx, gy, gx + g, gy + g], 34, fill=PAPER_ELEVATED)
    # Tiny hand-drawn wobble on each line.
    rng = random.Random(19)
    for i in range(4):
        thick = i in (0, 3)
        colour = INK if (thick or monochrome) else LINE_THIN
        width = 9.0 if thick else (6.0 if monochrome else 4.2)
        pos = i * cell
        vertical = []
        horizontal = []
        for step in range(21):
            t = step / 20
            wobble = math.sin(t * math.pi * 2 + i) * 0.7 + (rng.random() - 0.5) * 0.5
            vertical.append((gx + pos + wobble, gy + t * g))
            horizontal.append((gx + t * g, gy + pos - wobble))
        draw_polyline(draw, vertical, colour, width)
        draw_polyline(draw, horizontal, colour, width)
    # A second, very light inner edge gives the page a little weight.
    if not monochrome:
        draw_round_rect(draw, [gx + 5, gy + 5, gx + g - 5, gy + g - 5], 29,
                        outline=with_alpha(INK, 26), width=1.2)


def digit_tile(digit: str, colour, angle: float, size: int = 285) -> Image.Image:
    font = ImageFont.truetype(str(FONT_PATH), s(size))
    tile_size = s(size * 1.55)
    tile = Image.new("RGBA", (tile_size, tile_size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(tile)
    stroke = max(1, s(0.8))
    bbox = draw.textbbox((0, 0), digit, font=font, stroke_width=stroke)
    w = bbox[2] - bbox[0]
    h = bbox[3] - bbox[1]
    x = (tile_size - w) / 2 - bbox[0]
    y = (tile_size - h) / 2 - bbox[1]
    draw.text((x, y), digit, font=font, fill=colour,
              stroke_width=stroke, stroke_fill=colour)
    return tile.rotate(angle, resample=Image.BICUBIC, expand=True)


def draw_digits(image: Image.Image):
    gx, gy, g = 172, 166, 680
    cell = g / 3
    specs = [
        (0, 0, "3", SAGE, -5.0),
        (0, 1, "7", CORAL, 3.0),
        (1, 0, "8", BLUE, -3.0),
        (1, 1, "5", GOLD, 2.0),
        (2, 0, "2", INK, 4.0),
    ]
    # Soft golden wash behind the selected centre digit.
    wash = Image.new("RGBA", image.size, (0, 0, 0, 0))
    wd = ImageDraw.Draw(wash)
    inset = 7
    cx = gx + cell
    cy = gy + cell
    draw_round_rect(wd, [cx + inset, cy + inset, cx + cell - inset,
                         cy + cell - inset], 24, fill=(251, 239, 216, 150))
    image.alpha_composite(wash)
    for row, col, digit, colour, angle in specs:
        tile = digit_tile(digit, colour, angle)
        px = gx + col * cell + cell / 2
        py = gy + row * cell + cell / 2
        image.alpha_composite(tile, (int(px * SCALE - tile.width / 2),
                                     int(py * SCALE - tile.height / 2)))
    return image


def pencil_shapes(draw, centre=(0, 0), length=500, width=62,
                  fill_body=True, monochrome=None):
    """Draw a horizontal pencil around a local centre, tip pointing left."""
    cx, cy = centre
    half = length / 2
    hw = width / 2
    tip = 82
    graphite = 24
    ferrule = 22
    eraser = 48
    body_start = -half + tip
    body_end = half - eraser - ferrule
    outline = monochrome or INK
    ow = 4.0

    def fill(colour):
        return monochrome or colour

    # Wooden cone.
    cone = [(-half + cx, cy), (body_start + cx, cy - hw),
            (body_start + cx, cy + hw)]
    draw.polygon([(s(x), s(y)) for x, y in cone],
                 fill=outline if monochrome else WOOD)
    draw_polyline(draw, cone, outline, 4.0, closed=True)
    # Graphite point.
    point = [(-half + cx, cy), (-half + graphite + cx, cy - hw * 0.27),
             (-half + graphite + cx, cy + hw * 0.27)]
    draw.polygon([(s(x), s(y)) for x, y in point], fill=INK)
    draw_polyline(draw, point, outline, 2.0, closed=True)

    # Body.
    draw_round_rect(draw, [body_start + cx, cy - hw, body_end + cx, cy + hw],
                    hw * 0.42, fill=fill(PENCIL_BODY))
    if not monochrome:
        # Facet / highlight and shade.
        draw.line([(s(body_start + cx + 8), s(cy - hw * 0.38)),
                   (s(body_end + cx - 8), s(cy - hw * 0.38))],
                  fill=with_alpha(PENCIL_LIGHT, 210), width=s(5.5))
        draw.line([(s(body_start + cx + 8), s(cy + hw * 0.54)),
                   (s(body_end + cx - 8), s(cy + hw * 0.54))],
                  fill=with_alpha(PENCIL_SHADE, 180), width=s(4.0))
    draw_round_rect(draw, [body_start + cx, cy - hw, body_end + cx, cy + hw],
                    hw * 0.42, outline=outline, width=ow)

    # Metal ferrule.
    draw_round_rect(draw, [body_end + cx, cy - hw, body_end + ferrule + cx,
                           cy + hw], hw * 0.18,
                    fill=fill(FERRULE), outline=outline, width=ow)
    if not monochrome:
        for offset in (6, 14):
            draw.line([(s(body_end + offset + cx), s(cy - hw * 0.8)),
                       (s(body_end + offset + cx), s(cy + hw * 0.8))],
                      fill=with_alpha(INK, 80), width=s(2.0))

    # Eraser.
    draw_round_rect(draw, [body_end + ferrule + cx, cy - hw, half + cx, cy + hw],
                    hw * 0.42, fill=fill(ERASER), outline=outline, width=ow)
    if not monochrome:
        draw.line([(s(body_end + ferrule + 8 + cx), s(cy - hw * 0.48)),
                   (s(half - 8 + cx), s(cy - hw * 0.48))],
                  fill=with_alpha(ERASER_LIGHT, 210), width=s(5.0))
        # Small wood grain strokes in the cone.
        draw.line([(s(-half + 30 + cx), s(cy - 2)),
                   (s(body_start - 8 + cx), s(cy - hw * 0.5))],
                  fill=(190, 156, 113, 120), width=s(2.0))
        draw.line([(s(-half + 30 + cx), s(cy + 6)),
                   (s(body_start - 8 + cx), s(cy + hw * 0.38))],
                  fill=(190, 156, 113, 100), width=s(2.0))


def pencil_layer(monochrome=None) -> Image.Image:
    size = BASE * SCALE
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(layer)
    pencil_shapes(draw, centre=(BASE / 2, BASE / 2), length=500, width=62,
                  monochrome=monochrome)
    return layer


def rotated_pencil(monochrome=None) -> Image.Image:
    layer = pencil_layer(monochrome)
    return layer.rotate(48, resample=Image.BICUBIC, center=(
        layer.width / 2, layer.height / 2))


def pencil_shadow() -> Image.Image:
    size = BASE * SCALE
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(layer)
    pencil_shapes(draw, centre=(BASE / 2 + 9, BASE / 2 + 16),
                  length=500, width=62, monochrome=INK)
    layer = layer.filter(ImageFilter.GaussianBlur(s(10)))
    alpha = layer.getchannel("A").point(lambda a: int(a * 0.22))
    layer.putalpha(alpha)
    return layer.rotate(48, resample=Image.BICUBIC,
                        center=(layer.width / 2, layer.height / 2))


def compose_mark(monochrome=False) -> Image.Image:
    size = BASE * SCALE
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    if not monochrome:
        # Shadow under the grid.
        shadow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        sd = ImageDraw.Draw(shadow)
        draw_round_rect(sd, [176, 184, 868, 876], 36, fill=with_alpha(INK, 60))
        shadow = shadow.filter(ImageFilter.GaussianBlur(s(14)))
        image.alpha_composite(shadow)

    grid = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    gd = ImageDraw.Draw(grid)
    draw_grid(gd, monochrome=monochrome)
    image.alpha_composite(grid)

    # Place the pencil to the right of the grid so it crosses the outer
    # cells without hiding the handwritten digits.
    offset = (int((700 - BASE / 2) * SCALE), int((460 - BASE / 2) * SCALE))
    if not monochrome:
        image.alpha_composite(pencil_shadow(), offset)
    image.alpha_composite(rotated_pencil(INK if monochrome else None), offset)
    if monochrome:
        draw_digits_mono(image)
    else:
        draw_digits(image)
    return image

def draw_digits_mono(image: Image.Image):
    gx, gy, g = 172, 166, 680
    cell = g / 3
    for row, col, digit, angle in [
        (0, 0, "3", -5.0), (0, 1, "7", 3.0), (1, 0, "8", -3.0),
        (1, 1, "5", 2.0), (2, 0, "2", 4.0),
    ]:
        tile = digit_tile(digit, INK, angle)
        px = gx + col * cell + cell / 2
        py = gy + row * cell + cell / 2
        image.alpha_composite(tile, (int(px * SCALE - tile.width / 2),
                                     int(py * SCALE - tile.height / 2)))


def compose_launcher(round_icon=False) -> Image.Image:
    size = BASE * SCALE
    icon = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    bg = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    bd = ImageDraw.Draw(bg)
    if round_icon:
        bd.ellipse([0, 0, size - 1, size - 1], fill=PAPER)
    else:
        draw_round_rect(bd, [0, 0, BASE, BASE], 192, fill=PAPER)
    # A warm gradient wash, kept very restrained.
    wash = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    wd = ImageDraw.Draw(wash)
    for y in range(size):
        t = y / max(1, size - 1)
        colour = (247 + int(4 * t), 243 + int(4 * t), 232 + int(6 * t), 90)
        wd.line([(0, y), (size, y)], fill=colour)
    mask = Image.new("L", (size, size), 0)
    md = ImageDraw.Draw(mask)
    if round_icon:
        md.ellipse([0, 0, size - 1, size - 1], fill=255)
    else:
        draw_round_rect(md, [0, 0, BASE, BASE], 192, fill=255)
    bg.paste(wash, (0, 0), mask)
    bg.alpha_composite(paper_texture(size))
    # Subtle inner rim.
    if round_icon:
        bd.ellipse([s(8), s(8), s(BASE - 8), s(BASE - 8)], outline=with_alpha(INK, 18),
                   width=s(1.5))
    else:
        draw_round_rect(bd, [8, 8, BASE - 8, BASE - 8], 184,
                        outline=with_alpha(INK, 18), width=1.5)
    icon.alpha_composite(bg)
    icon.alpha_composite(compose_mark())
    return icon


def save_png(image: Image.Image, path: Path, size: int):
    path.parent.mkdir(parents=True, exist_ok=True)
    image.resize((size, size), Image.LANCZOS).save(path, optimize=True)
    print(f"{path.relative_to(ROOT)}  {size}x{size}")


def save_foreground(mark: Image.Image, path: Path, size: int, fill: float = 0.62):
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    target = max(1, int(size * fill))
    scaled = mark.resize((target, target), Image.LANCZOS)
    canvas.alpha_composite(scaled, ((size - target) // 2, (size - target) // 2))
    path.parent.mkdir(parents=True, exist_ok=True)
    canvas.save(path, optimize=True)
    print(f"{path.relative_to(ROOT)}  {size}x{size}")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    mark = compose_mark()
    mark_mono = compose_mark(monochrome=True)
    icon = compose_launcher()
    icon_round = compose_launcher(round_icon=True)

    save_png(icon, OUT / "paper_logo_source.png", 2048)
    save_png(mark, OUT / "paper_logo_mark_source.png", 2048)
    save_png(mark, RES / "drawable-nodpi" / "paper_logo_mark.png", 512)

    densities = {
        "mdpi": 48,
        "hdpi": 72,
        "xhdpi": 96,
        "xxhdpi": 144,
        "xxxhdpi": 192,
    }
    for density, px in densities.items():
        save_png(icon, RES / f"mipmap-{density}" / "ic_launcher.png", px)
        save_png(icon_round, RES / f"mipmap-{density}" / "ic_launcher_round.png", px)
        # 108dp adaptive-icon canvas.
        adaptive_px = round(px * 108 / 48)
        # Adaptive icons are rendered through a launcher mask. Keep the full
        # mark, including the diagonal pencil, inside the conservative 66dp
        # safe zone of the 108dp adaptive canvas.
        save_foreground(mark, RES / f"mipmap-{density}" / "ic_launcher_foreground.png",
                        adaptive_px)
        save_foreground(mark_mono, RES / f"mipmap-{density}" /
                        "ic_launcher_monochrome.png", adaptive_px)

    print("done")


if __name__ == "__main__":
    main()
