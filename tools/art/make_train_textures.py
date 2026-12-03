#!/usr/bin/env python3
"""生成列车车体贴图（64x64）。

旧的一批是 16x16 的"一块贴图糊满整节车厢"，站在旁边看就是一节贴了花纹的集装箱。
这里把细节做到 64x64：车顶走道、侧板拼缝、铆钉、腰线、车门、转向架轮对、
风挡、贯通道、尾灯、车内壁板、终端屏幕，各画各的一张。

渲染器（TrainRenderer）对这些贴图的用法是"整幅铺在一个面上"，
所以**比例按实际面来画**：侧板是 3.8×2.4 格，纵向留出腰线和裙板的位置。

    python tools/art/make_train_textures.py
"""

import os
import random
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
TEX = os.path.join(ROOT, "src/main/resources/assets/rsaudio/textures/blocks")

N = 64
rnd = random.Random(20261203)


def clamp(v):
    return 0 if v < 0 else (255 if v > 255 else int(v))


def new_img(base):
    return [[(base[0], base[1], base[2]) for _ in range(N)] for _ in range(N)]


def px(img, x, y, c):
    if 0 <= x < N and 0 <= y < N:
        img[y][x] = (clamp(c[0]), clamp(c[1]), clamp(c[2]))


def rect(img, x0, y0, x1, y1, c):
    for y in range(y0, y1):
        for x in range(x0, x1):
            px(img, x, y, c)


def shade(c, f):
    return (c[0] * f, c[1] * f, c[2] * f)


def vgrad(img, y0, y1, top, bottom):
    span = max(1, y1 - y0 - 1)
    for y in range(y0, y1):
        t = (y - y0) / span
        c = (top[0] + (bottom[0] - top[0]) * t,
             top[1] + (bottom[1] - top[1]) * t,
             top[2] + (bottom[2] - top[2]) * t)
        for x in range(N):
            px(img, x, y, c)


def speckle(img, x0, y0, x1, y1, amount, dark=0.88, light=1.08):
    for y in range(y0, y1):
        for x in range(x0, x1):
            r = rnd.random()
            if r < amount:
                c = img[y][x]
                f = dark if r < amount * 0.55 else light
                px(img, x, y, (c[0] * f, c[1] * f, c[2] * f))


def rivets(img, y, xs, c_light, c_dark):
    for x in xs:
        px(img, x, y, c_light)
        px(img, x + 1, y + 1, c_dark)


def circle(img, cx, cy, r, ring, fill, hub=None):
    for y in range(int(cy - r - 1), int(cy + r + 2)):
        for x in range(int(cx - r - 1), int(cx + r + 2)):
            d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
            if d <= r - 1.6:
                px(img, x, y, hub if (hub and d <= r * 0.34) else fill)
            elif d <= r:
                px(img, x, y, ring)


def write_png(path, img):
    raw = bytearray()
    for row in img:
        raw.append(0)
        for p in row:
            raw += bytes((p[0], p[1], p[2]))

    def chunk(tag, data):
        return (struct.pack(">I", len(data)) + tag + data
                + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", N, N, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    png += chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)


# ---------------------------------------------------------------- 板件基色
BODY_TOP = (38, 86, 76)
BODY_BOT = (20, 48, 41)
SKIRT = (15, 33, 29)
STRIPE = (214, 168, 44)
STRIPE_DARK = (150, 114, 26)
SEAM = (14, 34, 29)
SEAM_LIGHT = (58, 108, 96)
GLASS_DARK = (30, 48, 56)
GLASS_MID = (92, 128, 138)
GLASS_HI = (170, 205, 210)
FRAME = (26, 30, 32)
METAL = (62, 68, 74)
METAL_DARK = (34, 38, 42)


def body_panel():
    img = new_img(BODY_TOP)
    vgrad(img, 0, 44, BODY_TOP, BODY_BOT)
    # 侧板拼缝（竖向）
    for x in (7, 15, 23, 31, 39, 47, 55):
        for y in range(0, 44):
            px(img, x, y, SEAM)
        for y in range(0, 44):
            px(img, x + 1, y, shade(img[y][x + 1], 0.92))
    # 上沿高光 / 下沿阴影
    for x in range(N):
        px(img, x, 0, shade(BODY_TOP, 1.35))
        px(img, x, 1, shade(BODY_TOP, 1.15))
    # 腰线
    rect(img, 0, 44, N, 49, STRIPE)
    for x in range(N):
        px(img, x, 44, shade(STRIPE, 1.25))
        px(img, x, 48, STRIPE_DARK)
    # 裙板
    rect(img, 0, 49, N, N, SKIRT)
    for x in (7, 23, 39, 55):
        for y in range(49, N):
            px(img, x, y, shade(SKIRT, 0.75))
    for y in range(52, N):
        px(img, 12, y, shade(SKIRT, 0.8))
    # 铆钉
    for y in (6, 22, 38):
        rivets(img, y, range(3, N, 8), shade(BODY_TOP, 1.5), shade(BODY_TOP, 0.65))
    speckle(img, 0, 0, N, 44, 0.05, 0.93, 1.06)
    # 底部积灰
    for y in range(56, N):
        f = 0.72 + 0.28 * (N - y) / 8.0
        for x in range(N):
            px(img, x, y, shade(img[y][x], f))
    return img


def side():
    # ★ 侧窗<b>不画在贴图上</b>：渲染器会给每扇窗补真实的窗框和玻璃
    #   （drawSideWindows）。贴图再画一遍的话，两套窗户的位置对不上，
    #   从外面看就是"窗框里套着另一扇窗"的鬼影。
    #   这里只留板面 + 腰线 + 裙板。
    return body_panel()


def door():
    img = new_img(BODY_TOP)
    vgrad(img, 0, 44, shade(BODY_TOP, 1.05), BODY_BOT)
    # 门板中缝
    for y in range(0, N):
        px(img, 31, y, SEAM)
        px(img, 32, y, shade(BODY_TOP, 1.2))
    # 门边
    for y in range(N):
        px(img, 0, y, shade(BODY_TOP, 0.6))
        px(img, N - 1, y, shade(BODY_TOP, 0.6))
    # 门上的窗
    rect(img, 9, 8, 55, 34, FRAME)
    rect(img, 11, 10, 53, 32, GLASS_DARK)
    for i in range(18):
        px(img, 12 + i, 11 + i, GLASS_MID)
        px(img, 13 + i, 11 + i, GLASS_HI)
    rect(img, 11, 28, 53, 32, shade(GLASS_MID, 0.65))
    # 腰线 + 裙板
    rect(img, 0, 44, N, 49, STRIPE)
    rect(img, 0, 49, N, N, SKIRT)
    # 门把手
    rect(img, 44, 36, 52, 42, (188, 192, 196))
    rect(img, 44, 41, 52, 43, (108, 112, 118))
    speckle(img, 0, 0, N, 44, 0.06, 0.92, 1.07)
    return img


def roof():
    img = new_img((136, 141, 139))
    vgrad(img, 0, N, (150, 155, 152), (118, 123, 121))
    # 纵向板缝
    for x in range(0, N, 8):
        for y in range(N):
            px(img, x, y, (96, 101, 99))
        for y in range(N):
            px(img, x + 1, y, (160, 165, 162))
    # 中央走道
    rect(img, 26, 0, 38, N, (112, 117, 114))
    for x in (26, 37):
        for y in range(N):
            px(img, x, y, (88, 93, 91))
    # 通风口（百叶）
    for y0 in (6, 26, 46):
        rect(img, 4, y0, 22, y0 + 10, METAL_DARK)
        for i in range(5):
            rect(img, 5, y0 + 1 + i * 2, 21, y0 + 2 + i * 2, (96, 102, 100))
    # 检修盖板 + 螺栓
    rect(img, 42, 14, 60, 50, (126, 131, 128))
    for x, y in ((43, 15), (58, 15), (43, 48), (58, 48)):
        px(img, x, y, (78, 82, 80))
    speckle(img, 0, 0, N, N, 0.05, 0.93, 1.05)
    return img


def nose():
    img = new_img(BODY_TOP)
    vgrad(img, 0, 44, shade(BODY_TOP, 1.1), BODY_BOT)
    # 目的地牌
    rect(img, 12, 3, 52, 11, (16, 20, 22))
    rect(img, 14, 5, 50, 9, (24, 40, 34))
    for x in range(16, 48, 3):
        px(img, x, 6, (240, 190, 70))
        px(img, x + 1, 6, (240, 190, 70))
        px(img, x, 7, (240, 190, 70))
    # 风挡（两片）
    rect(img, 5, 13, 59, 33, FRAME)
    for x0, x1 in ((7, 30), (34, 57)):
        rect(img, x0, 15, x1, 31, GLASS_DARK)
        for i in range(12):
            px(img, x0 + 2 + i, 16 + i, GLASS_MID)
            px(img, x0 + 3 + i, 16 + i, GLASS_HI)
        rect(img, x0, 27, x1, 31, shade(GLASS_MID, 0.6))
    # 腰线 / 裙板
    rect(img, 0, 38, N, 43, STRIPE)
    rect(img, 0, 43, N, N, SKIRT)
    # 前照灯
    circle(img, 12, 50, 5, (40, 40, 40), (250, 240, 205), (255, 255, 255))
    circle(img, 52, 50, 5, (40, 40, 40), (250, 240, 205), (255, 255, 255))
    # 排障器斜纹
    for i in range(0, N, 8):
        for y in range(56, N):
            px(img, i + (y - 56), y, (196, 160, 40))
    speckle(img, 0, 0, N, 38, 0.04, 0.94, 1.05)
    return img


def end():
    img = new_img(BODY_TOP)
    vgrad(img, 0, 44, BODY_TOP, BODY_BOT)
    # 贯通道（风挡）
    rect(img, 17, 10, 47, 50, (22, 24, 26))
    rect(img, 19, 12, 45, 48, (34, 36, 38))
    for x in range(21, 45, 4):
        for y in range(13, 47):
            px(img, x, y, (52, 54, 56))
    # 尾灯
    circle(img, 9, 16, 4, (30, 30, 30), (200, 30, 26), (255, 90, 80))
    circle(img, 55, 16, 4, (30, 30, 30), (200, 30, 26), (255, 90, 80))
    # 腰线 / 裙板
    rect(img, 0, 44, N, 49, STRIPE)
    rect(img, 0, 49, N, N, SKIRT)
    # 缓冲器
    rect(img, 22, 52, 42, 60, (86, 90, 94))
    rect(img, 24, 54, 40, 58, (140, 144, 148))
    speckle(img, 0, 0, N, 44, 0.05, 0.92, 1.06)
    return img


def bogie():
    img = new_img((36, 40, 44))
    vgrad(img, 0, N, (44, 48, 52), (26, 29, 32))
    # 侧架
    rect(img, 0, 6, N, 12, (56, 61, 66))
    rect(img, 0, 52, N, 58, (52, 57, 62))
    # 轮对
    for cx in (16, 48):
        circle(img, cx, 34, 15, (22, 24, 26), (30, 33, 36), (86, 92, 98))
        circle(img, cx, 34, 8, (60, 66, 72), (24, 26, 29), (140, 146, 152))
        for a in range(0, 360, 45):
            import math
            x = cx + int(round(11 * math.cos(math.radians(a))))
            y = 34 + int(round(11 * math.sin(math.radians(a))))
            px(img, x, y, (74, 80, 86))
    # 弹簧
    for x in (28, 36):
        for y in range(14, 28, 2):
            px(img, x, y, (110, 116, 122))
            px(img, x + 1, y + 1, (70, 76, 82))
    # 制动杆
    rect(img, 26, 40, 38, 43, (96, 102, 108))
    speckle(img, 0, 0, N, N, 0.07, 0.9, 1.08)
    return img


def metal():
    img = new_img(METAL)
    vgrad(img, 0, N, (74, 80, 86), (44, 48, 54))
    for x in range(0, N, 16):
        for y in range(N):
            px(img, x, y, METAL_DARK)
        for y in range(N):
            px(img, x + 1, y, (92, 98, 104))
    for y in (8, 24, 40, 56):
        for x in range(0, N, 8):
            px(img, x + 3, y, (120, 126, 132))
    speckle(img, 0, 0, N, N, 0.08, 0.9, 1.07)
    return img


def window():
    img = new_img(GLASS_DARK)
    vgrad(img, 0, N, (86, 118, 128), (34, 54, 62))
    for i in range(N):
        px(img, i, i, GLASS_HI)
        px(img, i, i + 1, shade(GLASS_HI, 0.85))
        px(img, i, N - 1 - i, shade(GLASS_MID, 0.7))
    # 窗框
    for y in range(N):
        px(img, 0, y, FRAME)
        px(img, N - 1, y, FRAME)
        px(img, 1, y, (58, 62, 66))
    for x in range(N):
        px(img, x, 0, FRAME)
        px(img, x, N - 1, FRAME)
    return img


def interior():
    img = new_img((198, 190, 172))
    vgrad(img, 0, 40, (206, 198, 180), (176, 168, 150))
    for x in range(0, N, 16):
        for y in range(40):
            px(img, x, y, (168, 160, 142))
        for y in range(40):
            px(img, x + 1, y, (216, 208, 190))
    # 下裙（深色木纹）
    rect(img, 0, 40, N, N, (96, 88, 74))
    for x in range(0, N, 6):
        for y in range(42, N):
            px(img, x, y, (78, 71, 60))
    rect(img, 0, 40, N, 42, (140, 130, 112))
    speckle(img, 0, 0, N, 40, 0.05, 0.94, 1.05)
    return img


def terminal():
    img = new_img((26, 30, 34))
    rect(img, 2, 2, 62, 62, (38, 43, 48))
    rect(img, 4, 4, 60, 60, (10, 22, 26))
    # 屏幕内容：标题条 / 线路图 / 行
    rect(img, 6, 6, 58, 13, (18, 90, 88))
    for x in range(8, 56, 4):
        px(img, x, 8, (120, 240, 220))
        px(img, x + 1, 9, (120, 240, 220))
    for i in range(3):
        y = 20 + i * 9
        rect(img, 6, y, 40, y + 2, (70, 190, 180))
        px(img, 44, y, (240, 190, 70))
    # 站点折线
    pts = [(8, 48), (20, 44), (32, 47), (44, 41), (56, 45)]
    for i in range(len(pts) - 1):
        x0, y0 = pts[i]
        x1, y1 = pts[i + 1]
        steps = max(abs(x1 - x0), abs(y1 - y0))
        for s in range(steps + 1):
            x = x0 + (x1 - x0) * s // steps
            y = y0 + (y1 - y0) * s // steps
            px(img, x, y, (90, 230, 210))
    for x, y in pts:
        rect(img, x - 1, y - 1, x + 2, y + 2, (240, 200, 90))
    # 按键排
    for x in range(6, 58, 8):
        rect(img, x, 55, x + 6, 59, (120, 90, 40))
    return img


def main():
    os.makedirs(TEX, exist_ok=True)
    out = {
        "train_body_side": side(),
        "train_body_roof": roof(),
        "train_body_nose": nose(),
        "train_body_end": end(),
        "train_bogie": bogie(),
        "train_door": door(),
        "train_metal": metal(),
        "train_window": window(),
        "train_interior": interior(),
        "train_terminal": terminal(),
    }
    for name, img in out.items():
        path = os.path.join(TEX, name + ".png")
        write_png(path, img)
        print("wrote", os.path.relpath(path, ROOT))


if __name__ == "__main__":
    main()
