#!/usr/bin/env python3
"""fn のブロックモデル・ブロックの状態・アイテム・テクスチャ・ルートテーブル・タグを作る。
使い方: python3 fn/tools/gen_assets.py（リポのどこからでも）。PIL が要る。
見た目はレゴ: LegoColor の色、縁は隣の色を暗くした色（黒一色にしない）、角は丸め、上面にポッチ。"""
import json, os
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources')
A = os.path.join(ROOT, 'assets', 'legobuild')
D = os.path.join(ROOT, 'data')

def hx(h): return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))
WHITE, LGRAY, DGRAY, BLACK = hx('F4F4F4'), hx('A0A5A9'), hx('6C6E68'), hx('1B2A34')
RED, ORANGE, YELLOW, GOLD = hx('C91A09'), hx('FE8A18'), hx('F2CD37'), hx('D9A82E')
TAN, BROWN, DBROWN, WATER = hx('E4CD9E'), hx('582A12'), hx('352100'), hx('7DBFDD')

def cl(v): return max(0, min(255, int(round(v))))
def mul(c, f): return tuple(cl(x * f) for x in c)
def lit(c, f): return tuple(cl(x + (255 - x) * f) for x in c)
def mix(a, b, t): return tuple(cl(a[i] * (1 - t) + b[i] * t) for i in range(3))

class Tex:
    def __init__(self, w=16, h=16, fill=None):
        self.im = Image.new('RGBA', (w, h), (0, 0, 0, 0) if fill is None else fill + (255,))
        self.w, self.h = w, h
    def px(self, x, y, c, a=255):
        if 0 <= x < self.w and 0 <= y < self.h: self.im.putpixel((x, y), tuple(c) + (a,))
    def rect(self, x0, y0, x1, y1, c):  # 両端含む
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1): self.px(x, y, c)
    def get(self, x, y): return self.im.getpixel((x, y))[:3]
    def save(self, rel):
        p = os.path.join(A, 'textures', rel + '.png')
        os.makedirs(os.path.dirname(p), exist_ok=True)
        self.im.save(p)

def lego_face(base, edge=0.72, hi=0.16):
    """レゴの面: 中は base、縁 1px は base を暗く、左上の内側は少し明るく、角は丸めて（さらに暗く）。"""
    t = Tex(fill=base)
    e = mul(base, edge)
    for i in range(16):
        t.px(i, 0, e); t.px(i, 15, e); t.px(0, i, e); t.px(15, i, e)
    h = lit(base, hi)
    for i in range(1, 15):
        t.px(i, 1, h); t.px(1, i, h)
    s = mul(base, 0.86)
    for i in range(2, 15):
        t.px(i, 14, s); t.px(14, i, s)
    cr = mul(base, edge * 0.82)
    for (x, y) in [(0, 0), (15, 0), (0, 15), (15, 15)]: t.px(x, y, cr)
    for (x, y) in [(1, 1)]: t.px(x, y, lit(base, hi * 1.5))
    return t

def hline(t, y, x0, x1, c):
    for x in range(x0, x1 + 1): t.px(x, y, c)

def vline(t, x, y0, y1, c):
    for y in range(y0, y1 + 1): t.px(x, y, c)

def outline(t, x0, y0, x1, y1, c):
    hline(t, y0, x0, x1, c); hline(t, y1, x0, x1, c); vline(t, x0, y0, y1, c); vline(t, x1, y0, y1, c)

def stud_top(base):
    """ポッチの上面（ブロックの座標と同じ uv で貼るので、丸い明るい筋を世界の位置で描く）。"""
    t = Tex(fill=lit(base, 0.06))
    for y in range(16):
        for x in range(16):
            dx, dy = x + 0.5 - 8, y + 0.5 - 8
            r = (dx * dx + dy * dy) ** 0.5
            if 3.0 <= r <= 4.2 and dx + dy < -1.5: t.px(x, y, lit(base, 0.32))
            elif r > 4.4: t.px(x, y, mul(base, 0.86))
    return t

def stud_side(base):
    t = Tex(fill=base)
    hline(t, 0, 0, 15, lit(base, 0.2))
    for y in range(1, 16):
        for x in range(16):
            # 丸く見えるように左右の端を暗く
            f = abs(x + 0.5 - 8) / 8
            t.px(x, y, mul(base, 1.02 - 0.22 * f * f))
    return t

# ---------------- テクスチャ ----------------

def chest_textures():
    b = BROWN
    side = lego_face(b)
    seam = mul(b, 0.62)
    hline(side, 5, 1, 14, seam)
    hline(side, 6, 2, 13, lit(b, 0.1))
    for y in range(2, 5):
        for x in range(2, 14):
            side.px(x, y, lit(b, 0.06))
    side.save('block/lego_chest_side')
    front = lego_face(b)
    hline(front, 5, 1, 14, seam)
    hline(front, 6, 2, 13, lit(b, 0.1))
    for y in range(2, 5):
        for x in range(2, 14):
            front.px(x, y, lit(b, 0.06))
    # 金の留め金
    g = GOLD
    front.rect(6, 4, 9, 8, g)
    outline(front, 6, 4, 9, 8, mul(g, 0.62))
    hline(front, 5, 7, 8, lit(g, 0.35))
    front.px(7, 7, mul(g, 0.5)); front.px(8, 7, mul(g, 0.5))
    front.save('block/lego_chest_front')
    top = lego_face(b)
    outline(top, 3, 3, 12, 12, mul(b, 0.85))
    top.save('block/lego_chest_top')
    lego_face(mul(b, 0.8)).save('block/lego_chest_bottom')
    stud_top(b).save('block/lego_stud_brown')
    stud_side(b).save('block/lego_stud_brown_side')

def crafting_textures():
    t_, b = TAN, BROWN
    top = lego_face(t_)
    grid = mul(t_, 0.78)
    for k in (5, 10):
        hline(top, k, 2, 13, grid); vline(top, k, 2, 13, grid)
    top.save('block/lego_crafting_table_top')

    def side_base():
        s = lego_face(b)
        # 上の 4 段はベージュのプレート（継ぎ目は茶を暗く）
        for y in range(0, 4):
            for x in range(16):
                s.px(x, y, t_)
        hline(s, 0, 0, 15, mul(t_, 0.72)); s.px(0, 0, mul(t_, 0.6)); s.px(15, 0, mul(t_, 0.6))
        hline(s, 1, 1, 14, lit(t_, 0.2))
        vline(s, 0, 1, 3, mul(t_, 0.72)); vline(s, 15, 1, 3, mul(t_, 0.72))
        hline(s, 4, 0, 15, mul(b, 0.62))
        return s
    front = side_base()
    # のこぎり（明るい灰の刃・茶の柄）
    blade = LGRAY
    for i in range(6):
        vline(front, 3 + i, 7 + (i // 2), 10, blade)
    hline(front, 10, 3, 8, mul(blade, 0.72))
    for x in range(3, 9, 2): front.px(x, 11, mul(blade, 0.72))
    front.rect(9, 8, 10, 10, lit(b, 0.35))
    # かなづち（暗い灰の頭・ベージュの柄）
    front.rect(11, 6, 13, 7, DGRAY)
    hline(front, 6, 11, 13, lit(DGRAY, 0.2))
    vline(front, 12, 8, 12, t_)
    front.save('block/lego_crafting_table_front')
    side = side_base()
    # はさみ（灰）
    side.rect(5, 6, 6, 10, LGRAY); side.rect(9, 6, 10, 10, LGRAY)
    hline(side, 6, 5, 10, lit(LGRAY, 0.2))
    side.rect(4, 11, 6, 12, RED); side.rect(9, 11, 11, 12, RED)
    side.px(5, 12, mul(RED, 0.6)); side.px(10, 12, mul(RED, 0.6))
    side.save('block/lego_crafting_table_side')
    lego_face(mul(b, 0.8)).save('block/lego_crafting_table_bottom')
    stud_top(t_).save('block/lego_stud_tan')
    stud_side(t_).save('block/lego_stud_tan_side')

def furnace_textures():
    d, l = DGRAY, LGRAY
    side = lego_face(d)
    for y in (5, 10):
        hline(side, y, 1, 14, mul(d, 0.7))
        hline(side, y + 1, 2, 13, lit(d, 0.08))
    side.save('block/lego_furnace_side')

    def front(on):
        f = lego_face(d)
        # 上の通気口（すき間 3 本）
        for x in (5, 7, 9):
            vline(f, x, 3, 5, mul(d, 0.55)); vline(f, x + 1, 3, 5, lit(d, 0.1))
        # 火の入口
        f.rect(3, 8, 12, 13, BLACK if not on else mul(ORANGE, 0.55))
        outline(f, 2, 7, 13, 14, mul(d, 0.62))
        hline(f, 7, 3, 12, lit(d, 0.2))
        if on:
            for x in range(3, 13):
                h = 2 + ((x * 7) % 3)
                for y in range(13 - h, 14):
                    f.px(x, y, ORANGE)
                for y in range(13 - max(0, h - 2), 14):
                    f.px(x, y, YELLOW)
            hline(f, 8, 3, 12, mul(ORANGE, 0.45))
        else:
            hline(f, 13, 3, 12, mix(BLACK, d, 0.4))
            for x in (4, 7, 10): f.px(x, 12, mul(d, 0.45))
        return f
    front(False).save('block/lego_furnace_front')
    front(True).save('block/lego_furnace_front_on')
    top = lego_face(l)
    top.save('block/lego_furnace_top')
    lego_face(mul(d, 0.85)).save('block/lego_furnace_bottom')
    stud_top(l).save('block/lego_stud_light_gray')
    stud_side(l).save('block/lego_stud_light_gray_side')

def plain(base, rel, noise=0.0):
    t = Tex(fill=base)
    # なめらかなプラスチック。少しだけ上を明るく
    for y in range(16):
        for x in range(16):
            t.px(x, y, lit(base, 0.05) if y < 2 else base)
    t.save(rel)

def bed_textures():
    # アイテムの絵
    it = Tex()
    it.rect(1, 9, 14, 11, BROWN)
    hline(it, 11, 1, 14, mul(BROWN, 0.7))
    it.rect(1, 6, 2, 12, mul(BROWN, 0.9)); it.rect(13, 8, 14, 12, mul(BROWN, 0.9))
    it.rect(3, 7, 6, 8, WHITE)
    hline(it, 8, 3, 6, mul(WHITE, 0.82))
    it.rect(7, 7, 12, 8, RED)
    hline(it, 8, 7, 12, mul(RED, 0.72))
    it.px(1, 6, mul(BROWN, 0.7)); it.px(2, 6, mul(BROWN, 0.7))
    it.save('item/lego_bed')

def door_textures():
    b = lit(BROWN, 0.12)
    def base():
        t = Tex(fill=b)
        e = mul(b, 0.7)
        vline(t, 0, 0, 15, e); vline(t, 15, 0, 15, e)
        vline(t, 1, 0, 15, lit(b, 0.12)); vline(t, 14, 0, 15, mul(b, 0.85))
        return t
    top = base()
    hline(top, 0, 0, 15, mul(b, 0.7)); hline(top, 1, 1, 14, lit(b, 0.12))
    # 窓（水色のガラス、枠は茶を暗く）
    top.rect(3, 3, 12, 12, WATER)
    outline(top, 3, 3, 12, 12, mul(b, 0.62))
    vline(top, 7, 4, 11, mul(b, 0.75)); vline(top, 8, 4, 11, mul(b, 0.75))
    hline(top, 7, 4, 11, mul(b, 0.75)); hline(top, 8, 4, 11, mul(b, 0.75))
    for i in range(3):
        top.px(4 + i, 6 - i, lit(WATER, 0.5)); top.px(9 + i, 6 - i, lit(WATER, 0.5))
    top.save('block/lego_door_top')
    bot = base()
    hline(bot, 15, 0, 15, mul(b, 0.7)); hline(bot, 14, 1, 14, mul(b, 0.85))
    for (y0, y1) in ((2, 7), (9, 13)):
        bot.rect(3, y0, 12, y1, lit(b, 0.1))
        hline(bot, y0, 3, 12, lit(b, 0.25)); vline(bot, 3, y0, y1, lit(b, 0.25))
        hline(bot, y1, 3, 12, mul(b, 0.75)); vline(bot, 12, y0, y1, mul(b, 0.75))
    # 取っ手（金）
    bot.rect(12, 0, 13, 1, GOLD); bot.px(13, 1, mul(GOLD, 0.62)); bot.px(12, 0, lit(GOLD, 0.35))
    bot.save('block/lego_door_bottom')
    it = Tex()
    it.rect(4, 0, 11, 15, b)
    vline(it, 4, 0, 15, mul(b, 0.7)); vline(it, 11, 0, 15, mul(b, 0.7))
    hline(it, 0, 4, 11, mul(b, 0.7)); hline(it, 15, 4, 11, mul(b, 0.7))
    it.rect(6, 2, 9, 6, WATER); outline(it, 6, 2, 9, 6, mul(b, 0.62))
    it.px(6, 3, lit(WATER, 0.5))
    it.rect(6, 9, 9, 13, lit(b, 0.12)); hline(it, 13, 6, 9, mul(b, 0.75)); vline(it, 9, 9, 13, mul(b, 0.75))
    it.px(10, 8, GOLD)
    it.save('item/lego_door')

def torch_textures():
    t = Tex()
    st = lit(BROWN, 0.1)
    # 棒（0..1 列, 0..7 行）
    for y in range(8):
        t.px(0, y, lit(st, 0.15)); t.px(1, y, mul(st, 0.85))
    # 1x1 の丸いプレート（4..6 列, 0..2 行）
    t.rect(4, 0, 6, 2, st); hline(t, 0, 4, 6, lit(st, 0.25))
    # 炎（透明オレンジ）: 8..9 列, 0..2 行
    for y in range(3):
        t.px(8, y, YELLOW if y == 0 else ORANGE); t.px(9, y, lit(YELLOW, 0.3) if y == 0 else mul(ORANGE, 0.9))
    # 炎の先: 12 列 0..1 行
    t.px(12, 0, lit(YELLOW, 0.5)); t.px(12, 1, YELLOW)
    t.save('block/lego_torch')
    it = Tex()
    vline(it, 7, 7, 15, lit(st, 0.15)); vline(it, 8, 7, 15, mul(st, 0.85))
    hline(it, 6, 6, 9, st); hline(it, 7, 6, 9, mul(st, 0.85))
    it.rect(7, 3, 8, 5, ORANGE); it.px(7, 2, YELLOW); it.px(8, 2, YELLOW); it.px(8, 1, lit(YELLOW, 0.5))
    it.px(7, 5, mul(ORANGE, 0.85))
    it.save('item/lego_torch')

def rim_tex(base, w, h):
    """w×h の面に貼る絵: チェスト等の lego_face と同じ 1px の縁（隣の色を暗く）。短い辺（4px 未満）には縁を付けない。"""
    t = Tex(fill=base)
    e = mul(base, 0.72)
    if w >= 4:
        for y in range(h): t.px(0, y, e); t.px(w - 1, y, e)
    if h >= 4:
        for x in range(w): t.px(x, 0, e); t.px(x, h - 1, e)
    if w >= 6 and h >= 6:
        for i in range(1, w - 1): t.px(i, 1, lit(base, 0.16))
        for i in range(1, h - 1): t.px(1, i, lit(base, 0.16))
    if w >= 4 and h >= 4:
        for (x, y) in [(0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)]: t.px(x, y, mul(base, 0.6))
    return t

def rimify(e, mat, base, tx):
    """要素の各面に、面の大きさちょうどの縁つきの絵を貼る（どの面も縁の太さが 1px で揃う）。"""
    (x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
    for d, f in e["faces"].items():
        if d in ('north', 'south'): w, h = x1 - x0, y1 - y0
        elif d in ('east', 'west'): w, h = z1 - z0, y1 - y0
        else: w, h = x1 - x0, z1 - z0
        w, h = max(1, int(round(w))), max(1, int(round(h)))
        name = f"lego_bed_{mat}_{w}x{h}"
        rim_tex(base, w, h).save('block/' + name)
        tx[name] = "legobuild:block/" + name
        f["texture"] = "#" + name
        f["uv"] = [0, 0, w, h]

# ---------------- モデル ----------------

def wjson(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8') as f:
        json.dump(obj, f, ensure_ascii=False, indent=1)
        f.write('\n')

def model(name, obj): wjson(os.path.join(A, 'models', name + '.json'), obj)
def bstate(name, obj): wjson(os.path.join(A, 'blockstates', name + '.json'), obj)
def item_def(name, mdl): wjson(os.path.join(A, 'items', name + '.json'), {"model": {"type": "minecraft:model", "model": mdl}})

DIRS = ['north', 'south', 'east', 'west', 'up', 'down']

def face_uv(fr, to, d):
    """要素の大きさに合わせた uv（バニラの自動 uv と同じ考え）。"""
    x0, y0, z0 = fr; x1, y1, z1 = to
    if d in ('up', 'down'): return [x0, z0, x1, z1]
    if d in ('north', 'south'): return [x0, 16 - y1, x1, 16 - y0]
    return [z0, 16 - y1, z1, 16 - y0]

def el(fr, to, tex, cull=False, faces=DIRS, rot=None, uvs=None):
    fs = {}
    for d in faces:
        t = tex[d] if isinstance(tex, dict) else tex
        f = {"uv": (uvs[d] if uvs and d in uvs else face_uv(fr, to, d)), "texture": t}
        if cull: f["cullface"] = d
        fs[d] = f
    e = {"from": fr, "to": to, "faces": fs}
    if rot: e["rotation"] = rot
    return e

def studs(top_tex, side_tex, strips=8):
    """1x1 のポッチ（lego_cell と同じ半径 4.8・高さ 2.72 の円柱を、Z 方向の細い箱で近似。箱どうしは重ねない）。
    上面の uv は世界の位置なので、丸い明るい筋がつながって見える。"""
    h0, h1 = 16, 16 + 2.72
    rad = 4.8
    out = []
    for i in range(strips):
        za = -rad + 2 * rad * i / strips
        zb = -rad + 2 * rad * (i + 1) / strips
        zm = (za + zb) / 2
        hw = (rad * rad - zm * zm) ** 0.5
        x0, x1, z0, z1 = round(8 - hw, 3), round(8 + hw, 3), round(8 + za, 3), round(8 + zb, 3)
        uvs = {"up": [x0, z0, x1, z1], "north": [x0, 0, x1, 2.72], "south": [x0, 0, x1, 2.72],
               "east": [z0, 0, z1, 2.72], "west": [z0, 0, z1, 2.72]}
        tex = {"up": top_tex, "north": side_tex, "south": side_tex, "east": side_tex, "west": side_tex}
        out.append(el([x0, h0, z0], [x1, h1, z1], tex, faces=['up', 'north', 'south', 'east', 'west'], uvs=uvs))
    return out

def cube_with_studs(name, textures, face_map, stud):
    full = {d: [0, 0, 16, 16] for d in DIRS}
    body = el([0, 0, 0], [16, 16, 16], face_map, cull=True, uvs=full)
    model('block/' + name, {"parent": "minecraft:block/block", "textures": textures,
                            "elements": [body] + studs('#stud', '#stud_side')})

def gen_models():
    # チェスト（前は北）
    cube_with_studs('lego_chest', {
        "particle": "legobuild:block/lego_chest_side", "front": "legobuild:block/lego_chest_front",
        "side": "legobuild:block/lego_chest_side", "top": "legobuild:block/lego_chest_top",
        "bottom": "legobuild:block/lego_chest_bottom", "stud": "legobuild:block/lego_stud_brown",
        "stud_side": "legobuild:block/lego_stud_brown_side"},
        {"north": "#front", "south": "#side", "east": "#side", "west": "#side", "up": "#top", "down": "#bottom"}, True)
    bstate('lego_chest', {"variants": {f"facing={f}": ({"model": "legobuild:block/lego_chest", "y": y} if y else {"model": "legobuild:block/lego_chest"})
                                       for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
    item_def('lego_chest', 'legobuild:block/lego_chest')
    # 作業台
    cube_with_studs('lego_crafting_table', {
        "particle": "legobuild:block/lego_crafting_table_front", "front": "legobuild:block/lego_crafting_table_front",
        "side": "legobuild:block/lego_crafting_table_side", "top": "legobuild:block/lego_crafting_table_top",
        "bottom": "legobuild:block/lego_crafting_table_bottom", "stud": "legobuild:block/lego_stud_tan",
        "stud_side": "legobuild:block/lego_stud_tan_side"},
        {"north": "#front", "west": "#front", "south": "#side", "east": "#side", "up": "#top", "down": "#bottom"}, True)
    bstate('lego_crafting_table', {"variants": {"": {"model": "legobuild:block/lego_crafting_table"}}})
    item_def('lego_crafting_table', 'legobuild:block/lego_crafting_table')
    # かまど
    for on in (False, True):
        n = 'lego_furnace' + ('_on' if on else '')
        cube_with_studs(n, {
            "particle": "legobuild:block/lego_furnace_side", "front": "legobuild:block/lego_furnace_front" + ('_on' if on else ''),
            "side": "legobuild:block/lego_furnace_side", "top": "legobuild:block/lego_furnace_top",
            "bottom": "legobuild:block/lego_furnace_bottom", "stud": "legobuild:block/lego_stud_light_gray",
            "stud_side": "legobuild:block/lego_stud_light_gray_side"},
            {"north": "#front", "south": "#side", "east": "#side", "west": "#side", "up": "#top", "down": "#bottom"}, True)
    v = {}
    for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for on in (False, True):
            m = {"model": "legobuild:block/lego_furnace" + ('_on' if on else '')}
            if y: m["y"] = y
            v[f"facing={f},lit={'true' if on else 'false'}"] = m
    bstate('lego_furnace', {"variants": v})
    item_def('lego_furnace', 'legobuild:block/lego_furnace')
    # ベッド（北向き = 頭が北。頭の側は z=0 が枕元、足の側は z=16 が足元）
    mats = {"frame": BROWN, "sheet": WHITE, "blanket": RED, "pillow": WHITE}
    head = [
        ("frame", el([0, 0, 0], [16, 4, 16], "#x", faces=['north', 'south', 'east', 'west', 'up', 'down'])),
        ("frame", el([0, 4, 0], [16, 13, 2], "#x")),
        ("sheet", el([1, 4, 2], [15, 7, 16], "#x")),
        ("pillow", el([3, 7, 3], [13, 9, 7], "#x")),
        ("blanket", el([0.5, 4.5, 8], [15.5, 8, 16], "#x")),
    ]
    foot = [
        ("frame", el([0, 0, 0], [16, 4, 16], "#x", faces=['north', 'south', 'east', 'west', 'up', 'down'])),
        ("frame", el([0, 4, 14], [16, 9, 16], "#x")),
        ("sheet", el([1, 4, 0], [15, 7, 14], "#x")),
        ("blanket", el([0.5, 4.5, 0], [15.5, 8, 14], "#x")),
    ]
    # 頭と足の間は見えないので面を消す
    head[4][1]["faces"].pop("south"); head[2][1]["faces"].pop("south")
    foot[3][1]["faces"].pop("north"); foot[2][1]["faces"].pop("north")
    tx = {"particle": "legobuild:block/lego_bed_blanket_15x14"}
    for part in (head, foot):
        for mat, e in part:
            rimify(e, mat, mats[mat], tx)
    head = [e for _, e in head]
    foot = [e for _, e in foot]
    model('block/lego_bed_head', {"parent": "minecraft:block/block", "textures": tx, "elements": head})
    model('block/lego_bed_foot', {"parent": "minecraft:block/block", "textures": tx, "elements": foot})
    v = {}
    for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for part in ('head', 'foot'):
            m = {"model": f"legobuild:block/lego_bed_{part}"}
            if y: m["y"] = y
            v[f"facing={f},part={part}"] = m
    bstate('lego_bed', {"variants": v})
    model('item/lego_bed', {"parent": "minecraft:item/generated", "textures": {"layer0": "legobuild:item/lego_bed"}})
    item_def('lego_bed', 'legobuild:item/lego_bed')
    # ドア（バニラのドアの型を使う）
    for half in ('bottom', 'top'):
        for hinge in ('left', 'right'):
            for op in ('', '_open'):
                n = f'lego_door_{half}_{hinge}{op}'
                model('block/' + n, {"parent": f"minecraft:block/door_{half}_{hinge}{op}",
                                     "textures": {"bottom": "legobuild:block/lego_door_bottom", "top": "legobuild:block/lego_door_top"}})
    v = {}
    base = {"east": 0, "south": 90, "west": 180, "north": 270}
    for f, b0 in base.items():
        for half, hn in (('lower', 'bottom'), ('upper', 'top')):
            for hinge in ('left', 'right'):
                for op in (False, True):
                    y = b0
                    if op: y = (b0 + (90 if hinge == 'left' else 270)) % 360
                    m = {"model": f"legobuild:block/lego_door_{hn}_{hinge}{'_open' if op else ''}"}
                    if y: m["y"] = y
                    v[f"facing={f},half={half},hinge={hinge},open={'true' if op else 'false'}"] = m
    bstate('lego_door', {"variants": v})
    model('item/lego_door', {"parent": "minecraft:item/generated", "textures": {"layer0": "legobuild:item/lego_door"}})
    item_def('lego_door', 'legobuild:item/lego_door')
    # たいまつ: 棒・1x1 の丸いプレート・炎（透明オレンジ）
    def torch_elements(cx, y0, rot):
        T = "#torch"
        stick_uv = {d: [0, 0, 2, 8] for d in ('north', 'south', 'east', 'west')}
        stick_uv.update({"up": [0, 0, 2, 2], "down": [0, 6, 2, 8]})
        cap_uv = {d: [4, 0, 7, 1] for d in ('north', 'south', 'east', 'west')}
        cap_uv.update({"up": [4, 0, 7, 3], "down": [4, 0, 7, 3]})
        fl_uv = {d: [8, 0, 10, 3] for d in ('north', 'south', 'east', 'west')}
        fl_uv.update({"up": [8, 0, 10, 1], "down": [8, 2, 10, 3]})
        tip_uv = {d: [12, 0, 13, 2] for d in ('north', 'south', 'east', 'west')}
        tip_uv.update({"up": [12, 0, 13, 1], "down": [12, 1, 13, 2]})
        return [
            el([cx - 1, y0, 7], [cx + 1, y0 + 8, 9], T, rot=rot, uvs=stick_uv),
            el([cx - 1.5, y0 + 8, 6.5], [cx + 1.5, y0 + 9, 9.5], T, rot=rot, uvs=cap_uv),
            el([cx - 1, y0 + 9, 7], [cx + 1, y0 + 12, 9], T, rot=rot, uvs=fl_uv),
            el([cx - 0.5, y0 + 12, 7.5], [cx + 0.5, y0 + 13.5, 8.5], T, rot=rot, uvs=tip_uv),
        ]
    tt = {"particle": "legobuild:block/lego_torch", "torch": "legobuild:block/lego_torch"}
    model('block/lego_torch', {"ambientocclusion": False, "textures": tt, "elements": torch_elements(8, 0, None)})
    model('block/lego_wall_torch', {"ambientocclusion": False, "textures": tt,
                                     "elements": torch_elements(0, 3.5, {"origin": [0, 3.5, 8], "axis": "z", "angle": -22.5})})
    bstate('lego_torch', {"variants": {"": {"model": "legobuild:block/lego_torch"}}})
    bstate('lego_wall_torch', {"variants": {f"facing={f}": ({"model": "legobuild:block/lego_wall_torch", "y": y} if y else {"model": "legobuild:block/lego_wall_torch"})
                                            for f, y in (("east", 0), ("south", 90), ("west", 180), ("north", 270))}})
    model('item/lego_torch', {"parent": "minecraft:item/generated", "textures": {"layer0": "legobuild:item/lego_torch"}})
    item_def('lego_torch', 'legobuild:item/lego_torch')

# ---------------- データ ----------------

def loot(name, drop, cond_props=None, explosion=True):
    pool = {"rolls": 1, "bonus_rolls": 0, "entries": [{"type": "minecraft:item", "name": drop}]}
    conds = []
    if explosion: conds.append({"condition": "minecraft:survives_explosion"})
    if cond_props:
        conds.append({"condition": "minecraft:block_state_property", "block": "legobuild:" + name, "properties": cond_props})
    pool["conditions"] = conds
    wjson(os.path.join(D, 'legobuild', 'loot_table', 'blocks', name + '.json'),
          {"type": "minecraft:block", "pools": [pool], "random_sequence": "legobuild:blocks/" + name})

def gen_data():
    loot('lego_chest', 'legobuild:lego_chest')
    loot('lego_crafting_table', 'legobuild:lego_crafting_table')
    loot('lego_furnace', 'legobuild:lego_furnace')
    loot('lego_bed', 'legobuild:lego_bed', {"part": "head"})
    loot('lego_door', 'legobuild:lego_door', {"half": "lower"})
    loot('lego_torch', 'legobuild:lego_torch')
    tag = lambda rel, vals: wjson(os.path.join(D, 'minecraft', 'tags', 'block', rel + '.json'), {"replace": False, "values": vals})
    tag('mineable/axe', ["legobuild:lego_chest", "legobuild:lego_crafting_table", "legobuild:lego_door"])
    tag('beds', ["legobuild:lego_bed"])
    tag('wooden_doors', ["legobuild:lego_door"])
    tag('mob_interactable_doors', ["legobuild:lego_door"])

chest_textures(); crafting_textures(); furnace_textures(); bed_textures(); door_textures(); torch_textures()
gen_models(); gen_data()
print('ok')
