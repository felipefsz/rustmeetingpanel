#!/usr/bin/env python3
"""Generate packaging/meetingpanel.ico (multi-size, 32bpp DIB entries).

Same bars/palette as packaging/meetingpanel.svg, build.rs and
src/icons.rs. Pure stdlib: the binary .ico is generated on demand
(NSIS installer) instead of travelling in the snapshot push.
Usage: python scripts/make-icon.py [output.ico]
"""
import struct
import sys
from pathlib import Path

BG = (0x17, 0x15, 0x12, 255)
BARS = [(0x2A, 0x6B, 0x77, 255), (0xAB, 0x78, 0x00, 255), (0x94, 0x29, 0x24, 255)]
SIZES = [16, 24, 32, 48, 64, 128, 256]


def pixel(u, v):
    inset, radius, bar_w = 0.22, 0.20, 0.13
    gap = (1.0 - 2 * inset - 3 * bar_w) / 2
    top, bottom = inset, 1.0 - inset
    cx = min(max(u, radius), 1.0 - radius)
    cy = min(max(v, radius), 1.0 - radius)
    px = BG if (u - cx) ** 2 + (v - cy) ** 2 <= radius**2 else (0, 0, 0, 0)
    if top <= v < bottom:
        for i, color in enumerate(BARS):
            left = inset + i * (bar_w + gap)
            cx = left + bar_w / 2
            cy = min(max(v, top + bar_w / 2), bottom - bar_w / 2)
            if left <= u < left + bar_w and (u - cx) ** 2 + (v - cy) ** 2 <= (bar_w / 2) ** 2:
                px = color
    return px


def dib(size):
    mask_row = ((size + 31) // 32) * 4
    image_size = size * size * 4 + mask_row * size
    out = struct.pack("<IiiHHIIiiII", 40, size, 2 * size, 1, 32, 0, image_size, 0, 0, 0, 0)
    for y in range(size - 1, -1, -1):
        for x in range(size):
            acc = [0, 0, 0, 0]
            for dy in range(2):
                for dx in range(2):
                    px = pixel((2 * x + dx) / (2 * size), (2 * y + dy) / (2 * size))
                    for i in range(4):
                        acc[i] += px[i]
            r, g, b, a = (c // 4 for c in acc)
            out += bytes([b, g, r, a])
    return out + bytes(mask_row * size)


def ico_bytes():
    images = [dib(size) for size in SIZES]
    out = struct.pack("<HHH", 0, 1, len(SIZES))
    offset = 6 + 16 * len(SIZES)
    for size, image in zip(SIZES, images):
        dim = 0 if size == 256 else size
        out += struct.pack("<BBBBHHII", dim, dim, 0, 0, 1, 32, len(image), offset)
        offset += len(image)
    return out + b"".join(images)


if __name__ == "__main__":
    target = Path(sys.argv[1]) if len(sys.argv) > 1 else (
        Path(__file__).resolve().parent.parent / "packaging" / "meetingpanel.ico")
    target.write_bytes(ico_bytes())
    print(target)
