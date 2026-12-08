#!/usr/bin/env python3
"""生成「机房」装饰方块的贴图（16x16）。

四个方块：
  server_rack   服务器机柜 —— 前面是网格通风板 + 一排状态灯，顶面有走线槽
  workstation   工作站   —— 前面是显示器（亮/暗两版）+ 键盘托盘
  ups           电源柜   —— 前面是 LCD 小屏 + 一对散热格栅
  blast_door_t2 重型防爆门 —— 面板上的斜纹、中央把手、四颗大螺栓

为什么用脚本画：四块要共用同一套钢板底（颜色、锈点、边框明暗），
手绘四遍必然对不齐；写成函数之后"同一个底"是代码保证的，不是靠眼。

纯 stdlib（struct + zlib），不依赖 Pillow。
"""

import math
import os
import struct
import zlib

OUT = os.path.join(
    os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))),
    "src/main/resources/assets/rsaudio/textures/blocks")

# ── 调色（和 dfc 传感器那套钢板一脉相承，放在机房里不违和）
BASE = (44, 48, 54)
BASE_HI = (58, 63, 70)
BASE_LO = (32, 35, 40)
EDGE_L = (96, 102, 112)
EDGE_D = (24, 26, 30)
RIVET = (104, 110, 120)
RIVET_D = (30, 32, 36)
SLOT = (20, 22, 26)
GLOW_G = (86, 210, 130)
GLOW_A = (245, 165, 36)
GLOW_C = (53, 198, 232)
GLOW_R = (224, 74, 74)
SCREEN = (26, 34, 44)
SCREEN_HI = (58, 84, 110)
WARN = (214, 160, 48)


def img_new(fill=(0, 0, 0)):
    return [[fill for _ in range(16)] for _ in range(16)]


def plate(img, hi=True):
    """钢板底：斜角边框 + 四角铆钉 + 一点点噪点让它不那么塑料"""
    for y in range(16):
        for x in range(16):
            v = BASE
            # 斜角：左上亮、右下暗
            if x == 0 or y == 0:
                v = EDGE_L
            elif x == 15 or y == 15:
                v = EDGE_D
            elif x == 1 or y == 1:
                v = BASE_HI
            elif x == 14 or y == 14:
                v = BASE_LO
            else:
                # 很轻的噪点：固定像素位置，保证每次生成一样
                if (x * 7 + y * 13) % 23 == 0:
                    v = BASE_HI
                elif (x * 11 + y * 5) % 29 == 0:
                    v = BASE_LO
            img[y][x] = v
    if hi:
        for (rx, ry) in ((2, 2), (13, 2), (2, 13), (13, 13)):
            img[ry][rx] = RIVET
            img[ry][rx + 1] = RIVET_D
    return img


def put(img, x, y, c):
    if 0 <= x < 16 and 0 <= y < 16:
        img[y][x] = c


def rect(img, x0, y0, x1, y1, c):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            put(img, x, y, c)


# ─────────────────────────────────────────── 服务器机柜
def server_front(lit=True):
    im = plate(img_new())
    # 前面板凹进去：内框来一圈深色，视觉上有厚度
    rect(im, 2, 2, 13, 13, SLOT)
    rect(im, 3, 3, 12, 12, (36, 40, 46))
    # 网格通风：3 条横槽 + 竖分隔（每格中间留亮一点，像冲压孔）
    for i, y in enumerate((4, 6, 8)):
        for yy in (y, y + 1):
            for x in range(4, 9):
                put(im, x, yy, (26, 29, 34) if (x + yy) % 2 else (40, 44, 50))
    # 硬盘位：右侧六格
    for i in range(6):
        y = 4 + i * 1
        for x in range(10, 13):
            put(im, x, y, (48, 53, 60) if (x + y) % 2 else (30, 34, 39))
    # 状态灯：一绿一琥珀一青，亮/暗两套
    lights = [(4, 11, GLOW_G), (6, 11, GLOW_A), (8, 11, GLOW_C)]
    for (lx, ly, c) in lights:
        if lit:
            put(im, lx, ly, c)
            put(im, lx, ly - 1, tuple(min(255, int(v * 0.55)) for v in c))
        else:
            put(im, lx, ly, (58, 62, 68))
    # 底部散热缝
    for x in range(3, 13):
        put(im, x, 13, (22, 24, 28) if x % 2 else (44, 48, 54))
    return im


def server_top():
    im = plate(img_new())
    # 顶面：两道走线槽 + 中间的格栅
    rect(im, 2, 3, 13, 4, (30, 33, 38))
    rect(im, 2, 11, 13, 12, (30, 33, 38))
    for x in range(3, 13, 2):
        for y in range(6, 10):
            put(im, x, y, (38, 42, 48))
    # 线槽里塞几根线
    for x in (5, 6, 9, 10):
        put(im, x, 3, GLOW_C if x % 3 else GLOW_G)
        put(im, x, 12, GLOW_A if x % 2 else (120, 126, 136))
    return im


def server_side():
    im = plate(img_new())
    # 侧面：三道加强筋
    for y in (3, 7, 11):
        for x in range(2, 14):
            put(im, x, y, (52, 57, 64))
            put(im, x, y + 1, (28, 31, 36))
    return im


# ─────────────────────────────────────────── 工作站
def workstation_front(on=False):
    im = plate(img_new())
    rect(im, 2, 2, 13, 13, SLOT)
    # 显示器外框 + 屏幕
    rect(im, 3, 3, 12, 10, (30, 33, 38))
    rect(im, 4, 4, 11, 9, SCREEN if on else (18, 20, 24))
    if on:
        # 屏幕内容：几行"代码" + 一条琥珀光标
        for i, y in enumerate((5, 6, 7, 8)):
            for x in range(5, 5 + (7 - i)):
                put(im, x, y, SCREEN_HI if (x + y) % 3 else (86, 196, 150))
        put(im, 9, 8, GLOW_A)
    else:
        put(im, 4, 4, (34, 38, 44))
    # 底座
    rect(im, 7, 11, 8, 11, (52, 57, 64))
    rect(im, 5, 12, 10, 12, (44, 48, 54))
    # 键盘托盘
    rect(im, 4, 13, 11, 13, (36, 40, 46))
    return im


def workstation_side():
    im = plate(img_new())
    for y in range(3, 13, 3):
        put(im, 8, y, RIVET)
        put(im, 9, y, RIVET_D)
    return im


# ─────────────────────────────────────────── 电源柜
def ups_front(on=True):
    im = plate(img_new())
    rect(im, 2, 2, 13, 13, SLOT)
    # LCD 小屏
    rect(im, 3, 3, 9, 8, (24, 27, 32))
    rect(im, 4, 4, 8, 7, (30, 44, 40) if on else (22, 28, 30))
    if on:
        # 两道"负载条"
        rect(im, 4, 5, 7, 5, GLOW_G)
        rect(im, 4, 6, 5, 6, GLOW_A)
        put(im, 7, 6, (36, 40, 46))
    # 右侧一对散热格栅
    for y in (4, 6, 8, 10):
        for x in range(11, 13):
            put(im, x, y, (26, 29, 34))
            put(im, x, y + 1, (48, 53, 60))
    # 底部：电源开关 + 一排小灯
    rect(im, 3, 11, 5, 12, (38, 42, 48))
    put(im, 4, 11, GLOW_R if on else (70, 74, 80))
    for i, x in enumerate((7, 9, 11)):
        put(im, x, 12, (GLOW_G, GLOW_A, GLOW_C)[i] if on else (60, 64, 70))
    return im


# ─────────────────────────────────────────── 重型防爆门
def door_panel(part="mid"):
    im = plate(img_new((60, 65, 72)))
    # 门板本体：比周围亮一点，边缘压深，显得厚
    rect(im, 1, 1, 14, 14, (74, 80, 89))
    rect(im, 1, 1, 14, 1, (104, 111, 122))
    rect(im, 1, 1, 1, 14, (104, 111, 122))
    rect(im, 14, 1, 14, 14, (42, 46, 52))
    rect(im, 1, 14, 14, 14, (42, 46, 52))
    # 斜纹加强：每 5 像素一道细线（2px 间隔太密，看着像噪点），左侧高光 + 右侧阴影
    for k in range(-16, 17, 5):
        for t in range(16):
            x, y = t, t - k
            if 2 <= x <= 13 and 2 <= y <= 13:
                put(im, x, y, (96, 103, 114))
                if 2 <= y + 1 <= 13:
                    put(im, x, y + 1, (52, 57, 64))
    # 四颗大螺栓
    for (bx, by) in ((2, 2), (11, 2), (2, 11), (11, 11)):
        rect(im, bx, by, bx + 2, by + 2, (128, 136, 148))
        put(im, bx, by, (150, 158, 170))
        put(im, bx + 1, by + 1, (58, 63, 70))
    if part == "mid":
        # 中央把手：横杆 + 两端轴座
        rect(im, 5, 7, 10, 8, (120, 127, 138))
        rect(im, 5, 8, 10, 8, (54, 59, 66))
        put(im, 5, 7, (28, 31, 36))
        put(im, 10, 7, (28, 31, 36))
    elif part == "top":
        # 上梁：警示斜条（黄黑）
        for x in range(2, 14):
            put(im, x, 2, WARN if (x // 2) % 2 == 0 else (30, 30, 30))
            put(im, x, 3, WARN if (x // 2) % 2 else (30, 30, 30))
    elif part == "bottom":
        # 下梁：一行铰链
        for x in (3, 7, 11):
            rect(im, x, 12, x + 1, 13, (104, 110, 120))
            put(im, x + 1, 13, (34, 37, 42))
    return im


# ─────────────────────────────────────────── 写出

def write_png(path, img):
    raw = b""
    for row in img:
        raw += b"\x00" + b"".join(struct.pack("BBB", *px) for px in row)

    def chunk(tag, data):
        body = tag + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)


def main():
    os.makedirs(OUT, exist_ok=True)
    jobs = {
        "server_rack_front.png": server_front(True),
        "server_rack_front_off.png": server_front(False),
        "server_rack_top.png": server_top(),
        "server_rack_side.png": server_side(),
        "workstation_front.png": workstation_front(True),
        "workstation_front_off.png": workstation_front(False),
        "workstation_side.png": workstation_side(),
        "workstation_top.png": server_top(),
        "ups_front.png": ups_front(True),
        "ups_front_off.png": ups_front(False),
        "ups_side.png": server_side(),
        "blast_door_t2_panel.png": door_panel("mid"),
        "blast_door_t2_top.png": door_panel("top"),
        "blast_door_t2_bottom.png": door_panel("bottom"),
    }
    for name, im in jobs.items():
        path = os.path.join(OUT, name)
        write_png(path, im)
        print("%-32s %d B" % (name, os.path.getsize(path)))


if __name__ == "__main__":
    main()
