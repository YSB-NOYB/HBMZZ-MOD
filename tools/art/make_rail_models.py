#!/usr/bin/env python3
"""生成单轨（单梁）轨道的贴图、32 个方块模型（16 形状 × 落地/倒挂）与方块状态。

旧轨道是"一整块 16³ 的方块贴了张铁皮"，铺出来就是一排地板砖。
这里做成真正的单轨梁：

    ┌──────┐   ← 走行面（车轮压在这条宽翼缘上）
    │  ▓▓  │   ← 腹板
    └──────┘   ← 下翼缘
     ▲ 支座（落地） / 吊架（倒挂，整体贴着天花板）

形状仍然由邻居现算（{@code BlockTrainRail.SHAPE} 4 个 bit），
所以每个形状一份模型：中心一个 8×8 的节点 + 每个接上的方向一段梁。
倒挂版本整体上下镜像，并把支座换成贴天花板的吊板。

    python tools/art/make_rail_models.py
"""

import json
import os
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
TEX = os.path.join(ROOT, "src/main/resources/assets/rsaudio/textures/blocks")
MODELS = os.path.join(ROOT, "src/main/resources/assets/rsaudio/models/block")
STATES = os.path.join(ROOT, "src/main/resources/assets/rsaudio/blockstates")
ITEMS = os.path.join(ROOT, "src/main/resources/assets/rsaudio/models/item")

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


# ---------------------------------------------------------------- 贴图

def running_surface():
    """走行面：深灰钢 + 两条被车轮磨亮的轨面 + 螺栓。"""
    img = new_img((74, 78, 84))
    rect(img, 0, 0, N, N, (66, 70, 76))
    # 两条磨亮带（对应车轮位置，约 ±13px）
    for cx in (7, 24):
        rect(img, cx - 3, 0, cx + 3, N, (146, 152, 160))
        rect(img, cx - 1, 0, cx + 1, N, (182, 188, 196))
    # 纵向拼缝
    for x in (0, 15, 31):
        rect(img, x, 0, x + 1, N, (40, 43, 48))
    # 横向螺栓
    for y in range(2, N, 6):
        for x in (3, 12, 19, 28):
            px(img, x, y, (200, 204, 210))
            px(img, x + 1, y + 1, (38, 40, 44))
    # 锈迹
    for x, y in ((10, 8), (11, 9), (21, 25), (22, 26), (5, 29)):
        px(img, x, y, (96, 74, 50))
    return img


def beam_side():
    """腹板 / 翼缘侧面：钢梁 + 铆钉 + 一条黄黑警示线。"""
    img = new_img((72, 76, 82))
    for y in range(N):
        f = 1.06 - 0.20 * (y / (N - 1.0))
        rect(img, 0, y, N, y + 1, shade((72, 76, 82), f))
    # 上翼缘亮边 / 下翼缘暗边
    rect(img, 0, 0, N, 5, (118, 124, 132))
    rect(img, 0, 2, N, 4, (150, 156, 164))
    rect(img, 0, 26, N, N, (46, 49, 54))
    # 警示斜纹
    for i in range(N):
        if (i // 4) % 2 == 0:
            px(img, i, 20, (208, 166, 32))
            px(img, i, 21, (176, 138, 24))
    # 铆钉
    for y in (8, 14, 24):
        for x in range(2, N, 6):
            px(img, x, y, (186, 192, 200))
            px(img, x + 1, y + 1, (34, 36, 40))
    return img


# ---------------------------------------------------------------- 模型

TOP = "rsaudio:blocks/train_rail_top"
SIDE = "rsaudio:blocks/train_rail_beam"


def elem(x0, y0, z0, x1, y1, z1, top=True, side=True):
    faces = {}
    if top:
        faces["up"] = {"texture": "#top"}
        faces["down"] = {"texture": "#top"}
    if side:
        faces["north"] = {"texture": "#side"}
        faces["south"] = {"texture": "#side"}
        faces["east"] = {"texture": "#side"}
        faces["west"] = {"texture": "#side"}
    return {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces}


def beam_elements(hanging):
    """节点 + 四个方向的梁段。y 轴按 hanging 做镜像。"""
    def y(v):
        return 16 - v if hanging else v

    def box(x0, yy0, z0, x1, yy1, z1, top=True, side=True):
        a, b = y(yy0), y(yy1)
        return elem(x0, min(a, b), z0, x1, max(a, b), z1, top, side)

    out = []
    # 中心节点：上下翼缘 + 腹板（一个 8×8 的整体块，读起来像铸钢节点）
    out.append(box(4, 1, 4, 12, 6, 12))
    # 支座 / 吊板
    if hanging:
        out.append(box(4, 15, 4, 12, 16, 12, top=True, side=True))
    else:
        out.append(box(4, 0, 4, 12, 1, 12, top=True, side=True))
    # 四个方向梁段：翼缘 + 腹板 + 下翼缘
    arms = {
        "north": (3, 13, 0, 4),
        "south": (3, 13, 12, 16),
        "west": (0, 4, 3, 13),
        "east": (12, 16, 3, 13),
    }
    for x0, x1, z0, z1 in arms.values():
        # 上翼缘（走行面）
        out.append(box(x0, 5, z0, x1, 6, z1))
        # 腹板
        out.append(box(6, 2, z0, 10, 5, z1))
        # 下翼缘
        out.append(box(x0 + 1, 1, z0, x1 - 1, 2, z1))
    return out


def build_model(shape, hanging):
    names = {
        1: ["north"], 2: ["south"], 4: ["west"], 8: ["east"],
    }
    keep = []
    for bit, dirs in names.items():
        if shape & bit:
            keep.extend(dirs)
    elements = beam_elements(hanging)
    # 先只保留中心节点/支座（前两个），再按方向挑梁段
    core = elements[:2]
    arm_elems = elements[2:]
    order = ["north", "south", "west", "east"]
    picked = []
    for i, d in enumerate(order):
        if d in keep:
            picked.extend(arm_elems[i * 3:i * 3 + 3])
    return {
        "ambientocclusion": False,
        "textures": {"particle": TOP, "top": TOP, "side": SIDE},
        "elements": core + picked,
    }


def main():
    os.makedirs(TEX, exist_ok=True)
    os.makedirs(MODELS, exist_ok=True)
    os.makedirs(STATES, exist_ok=True)
    os.makedirs(ITEMS, exist_ok=True)

    write_png(os.path.join(TEX, "train_rail_top.png"), running_surface())
    write_png(os.path.join(TEX, "train_rail_beam.png"), beam_side())

    variants = {}
    for hanging in (False, True):
        for shape in range(16):
            name = "train_rail_%s%d" % ("h" if hanging else "s", shape)
            path = os.path.join(MODELS, name + ".json")
            with open(path, "w", encoding="utf-8", newline="\n") as f:
                json.dump(build_model(shape, hanging), f, ensure_ascii=False, indent=2)
                f.write("\n")
            variants["hanging=%s,shape=%d" % ("true" if hanging else "false", shape)] = {
                "model": "rsaudio:" + name
            }

    with open(os.path.join(STATES, "train_rail.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump({"variants": variants}, f, ensure_ascii=False, indent=2)
        f.write("\n")

    # 物品模型：一段直梁（落地版，shape=3 即南北贯通）
    with open(os.path.join(ITEMS, "train_rail.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump({"parent": "rsaudio:block/train_rail_s3"}, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote 32 rail models + blockstate + item model")


if __name__ == "__main__":
    main()
