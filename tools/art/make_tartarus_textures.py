#!/usr/bin/env python3
"""生成塔塔鲁斯大门的物品图标贴图（32x32）。

为什么要单独一张：大门在世界上是 26x26 的多方块结构，可见部分完全由
`RenderTartarusGate`（TESR）画，方块模型 `models/block/tartarus_gate.json`
是**空模型**（只有 particle）。物品模型原来直接 parent 到那个空模型上 ——
于是物品栏 / 手上 / 掉落物都是"什么都没有"，玩家看到的就是"item 丢了"。

金库门早就是这么修的：物品用自己的 `vault_door_item.png` + `cube_all`。
这里照同一套做：一张从正上方看这扇平躺大门的图标。

    python tools/art/make_tartarus_textures.py
"""

import os
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
TEX = os.path.join(ROOT, "src/main/resources/assets/hbmzz/textures/blocks")

N = 32


def new_img(base):
    return [[base for _ in range(N)] for _ in range(N)]


def px(img, x, y, c):
    if 0 <= x < N and 0 <= y < N:
        img[y][x] = c


def rect(img, x0, y0, x1, y1, c):
    for y in range(y0, y1):
        for x in range(x0, x1):
            px(img, x, y, c)


def shade(c, f):
    return (max(0, min(255, int(c[0] * f))),
            max(0, min(255, int(c[1] * f))),
            max(0, min(255, int(c[2] * f))))


def circle(img, cx, cy, r, ring, fill, hub=None):
    for y in range(int(cy - r - 2), int(cy + r + 3)):
        for x in range(int(cx - r - 2), int(cx + r + 3)):
            d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
            if d <= r - 1.5:
                px(img, x, y, hub if (hub and d <= r * 0.4) else fill)
            elif d <= r:
                px(img, x, y, ring)


def write_png(path, img):
    raw = bytearray()
    for row in img:
        raw.append(0)
        for p in row:
            raw += bytes(p)

    def chunk(tag, data):
        return (struct.pack(">I", len(data)) + tag + data
                + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", N, N, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    png += chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)


def main():
    steel = (74, 78, 84)
    steel_dark = (44, 47, 52)
    steel_light = (112, 117, 124)
    hazard = (206, 166, 38)
    hazard_dark = (30, 30, 30)
    seal = (58, 62, 68)
    seal_ring = (150, 155, 162)

    img = new_img(steel)
    # 板面：四块拼板，带高光/阴影
    for i in range(4):
        x0 = 4 + (i % 2) * 12
        y0 = 4 + (i // 2) * 12
        rect(img, x0, y0, x0 + 12, y0 + 12, shade(steel, 1.0 if i % 2 == 0 else 0.94))
        rect(img, x0, y0, x0 + 12, y0 + 1, steel_light)
        rect(img, x0, y0 + 11, x0 + 12, y0 + 12, steel_dark)
        rect(img, x0, y0, x0 + 1, y0 + 12, shade(steel, 1.08))
        rect(img, x0 + 11, y0, x0 + 12, y0 + 12, steel_dark)
        # 螺栓
        for bx, by in ((x0 + 2, y0 + 2), (x0 + 9, y0 + 2), (x0 + 2, y0 + 9), (x0 + 9, y0 + 9)):
            px(img, bx, by, steel_light)
            px(img, bx + 1, by + 1, steel_dark)
    # 危险的黄黑边条
    for i in range(N):
        if (i // 4) % 2 == 0:
            px(img, i, 0, hazard)
            px(img, i, 1, shade(hazard, 0.85))
            px(img, i, N - 1, hazard)
            px(img, i, N - 2, shade(hazard, 0.85))
            px(img, 0, i, hazard)
            px(img, 1, i, shade(hazard, 0.85))
            px(img, N - 1, i, hazard)
            px(img, N - 2, i, shade(hazard, 0.85))
        else:
            px(img, i, 0, hazard_dark)
            px(img, i, 1, hazard_dark)
            px(img, i, N - 1, hazard_dark)
            px(img, i, N - 2, hazard_dark)
            px(img, 0, i, hazard_dark)
            px(img, 1, i, hazard_dark)
            px(img, N - 1, i, hazard_dark)
            px(img, N - 2, i, hazard_dark)
    # 中央円形密封盖
    circle(img, 15.5, 15.5, 8, steel_dark, seal, seal_ring)
    circle(img, 15.5, 15.5, 3, seal_ring, shade(seal, 1.2), (196, 200, 206))
    # 四个锁扣
    for dx, dy in ((0, -10), (0, 10), (-10, 0), (10, 0)):
        x = 15 + dx
        y = 15 + dy
        rect(img, x, y, x + 2, y + 2, steel_light)
        px(img, x + 1, y + 1, steel_dark)
    # 一点点锈迹
    for x, y in ((6, 26), (7, 25), (24, 6), (25, 7), (26, 24), (5, 6)):
        px(img, x, y, (92, 74, 52))

    os.makedirs(TEX, exist_ok=True)
    path = os.path.join(TEX, "tartarus_gate_item.png")
    write_png(path, img)
    print("wrote", os.path.relpath(path, ROOT))


if __name__ == "__main__":
    main()
