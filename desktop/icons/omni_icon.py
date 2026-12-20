"""Draws Omni's app icon (icons/omni.ico, resources/omni.png) in the family look: one gradient across the whole shape,
strong blue at the bottom left to lilac at the top right, on a white rounded tile. Run from desktop/."""
from PIL import Image, ImageDraw

S = 2048
# Corners of the shape's box, sampled from the family's PC and Books artwork (assets/icons).
TL, TR, BL, BR = (0x5E, 0xAE, 0xFE), (0xC4, 0xAC, 0xFC), (0x1C, 0x60, 0xF8), (0x4A, 0xA0, 0xFB)


def gradient(box):
    x0, y0, x1, y1 = box
    small = Image.new("RGB", (64, 64))
    px = small.load()
    for y in range(64):
        for x in range(64):
            u, v = x / 63, y / 63
            px[x, y] = tuple(int(TL[i] * (1 - u) * (1 - v) + TR[i] * u * (1 - v) + BL[i] * (1 - u) * v + BR[i] * u * v) for i in range(3))
    g = Image.new("RGB", (S, S), (255, 255, 255))
    g.paste(small.resize((x1 - x0, y1 - y0), Image.BICUBIC), (x0, y0))
    return g


def shape():
    # Four tools in a box: three rounded squares and one circle, the one tool unlike the rest.
    m = Image.new("L", (S, S), 0)
    d = ImageDraw.Draw(m)
    side = int(S * 0.62)
    x0 = (S - side) // 2
    gap = int(side * 0.11)
    t = (side - gap) // 2
    r = int(t * 0.32)
    d.rounded_rectangle((x0, x0, x0 + t, x0 + t), r, fill=255)
    d.ellipse((x0 + t + gap, x0, x0 + side, x0 + t), fill=255)
    d.rounded_rectangle((x0, x0 + t + gap, x0 + t, x0 + side), r, fill=255)
    d.rounded_rectangle((x0 + t + gap, x0 + t + gap, x0 + side, x0 + side), r, fill=255)
    return m, (x0, x0, x0 + side, x0 + side)


m, box = shape()
tile = Image.new("RGBA", (S, S), (0, 0, 0, 0))
tm = Image.new("L", (S, S), 0)
ImageDraw.Draw(tm).rounded_rectangle((48, 48, S - 48, S - 48), 440, fill=255)
tile.paste((255, 255, 255, 255), (0, 0), tm)
tile.paste(gradient(box), (0, 0), m)
tile = tile.resize((1024, 1024), Image.LANCZOS)
tile.resize((256, 256), Image.LANCZOS).save("src/main/resources/omni.png")
tile.save("icons/omni.ico", sizes=[(16, 16), (20, 20), (24, 24), (32, 32), (40, 40), (48, 48), (64, 64), (256, 256)])
