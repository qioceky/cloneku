#!/usr/bin/env python3
from PIL import Image, ImageDraw, ImageFont, ImageFilter

W, H = 720, 1280
FB = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FR = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"

def font(bold, size):
    return ImageFont.truetype(FB if bold else FR, size)

def rr(d, box, r, fill=None, outline=None, width=1):
    d.rounded_rectangle(box, radius=r, fill=fill, outline=outline, width=width)

def text(d, xy, s, f, fill, anchor="la"):
    d.text(xy, s, font=f, fill=fill, anchor=anchor)

STYLES = {
    "A-soft-clean": dict(
        bg=(242, 247, 240), card=(255, 255, 255), card2=(255, 255, 255),
        ink=(27, 38, 32), sub=(110, 125, 115), accent=(46, 158, 91),
        accent_ink=(255, 255, 255), tab_bg=(255, 255, 255), tab_active=(46, 158, 91),
        tab_active_ink=(255, 255, 255), search=(255, 255, 255), border=None,
        shadow=(0, 0, 0, 28), radius=28, btn_radius=18, chip=(227, 243, 231),
        logo_bg=(46, 158, 91), logo_bg2=(225, 48, 108),
    ),
    "B-dark-soft": dict(
        bg=(38, 42, 56), card=(52, 57, 74), card2=(52, 57, 74),
        ink=(255, 255, 255), sub=(176, 190, 197), accent=(110, 231, 183),
        accent_ink=(18, 38, 30), tab_bg=(52, 57, 74), tab_active=(110, 231, 183),
        tab_active_ink=(18, 38, 30), search=(52, 57, 74), border=None,
        shadow=(0, 0, 0, 60), radius=24, btn_radius=16, chip=(62, 70, 90),
        logo_bg=(110, 231, 183), logo_bg2=(255, 120, 170),
    ),
    "C-neobrutalism": dict(
        bg=(255, 249, 238), card=(255, 255, 255), card2=(255, 255, 255),
        ink=(17, 17, 17), sub=(90, 90, 90), accent=(255, 213, 79),
        accent_ink=(17, 17, 17), tab_bg=(255, 255, 255), tab_active=(255, 213, 79),
        tab_active_ink=(17, 17, 17), search=(255, 255, 255), border=(17, 17, 17),
        shadow=(17, 17, 17, 255), radius=22, btn_radius=999, chip=(255, 224, 178),
        logo_bg=(255, 213, 79), logo_bg2=(255, 171, 145),
    ),
    "D-liquid-glass": dict(
        bg=None, card=(255, 255, 255, 70), card2=(255, 255, 255, 55),
        ink=(255, 255, 255), sub=(220, 230, 245), accent=(20, 24, 40),
        accent_ink=(255, 255, 255), tab_bg=(255, 255, 255, 45), tab_active=(255, 255, 255, 200),
        tab_active_ink=(20, 24, 40), search=(255, 255, 255, 55), border=(255, 255, 255, 120),
        shadow=(0, 0, 0, 40), radius=28, btn_radius=999, chip=(255, 255, 255, 70),
        logo_bg=(255, 255, 255), logo_bg2=(255, 255, 255),
    ),
}

def gradient_bg():
    img = Image.new("RGB", (W, H))
    px = img.load()
    stops = [(47, 111, 237), (124, 77, 255), (0, 191, 165)]
    for y in range(H):
        t = y / H
        if t < 0.5:
            a, b, u = stops[0], stops[1], t * 2
        else:
            a, b, u = stops[1], stops[2], (t - 0.5) * 2
        c = tuple(int(a[i] + (b[i] - a[i]) * u) for i in range(3))
        for x in range(W):
            px[x, y] = c
    return img.filter(ImageFilter.GaussianBlur(2))

def card(img, d, box, st, fill_key="card"):
    x0, y0, x1, y1 = box
    r = st["radius"]
    if st["shadow"][3] == 255:  # hard shadow
        rr(d, (x0 + 7, y0 + 7, x1 + 7, y1 + 7), r, fill=(17, 17, 17))
    elif st["shadow"][3] > 0:
        sh = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        sd = ImageDraw.Draw(sh)
        rr(sd, (x0, y0 + 6, x1, y1 + 6), r, fill=st["shadow"])
        img.paste(Image.alpha_composite(img.convert("RGBA"), sh.filter(ImageFilter.GaussianBlur(8))).convert("RGB"), (0, 0))
        d = ImageDraw.Draw(img, "RGBA")
    fill = st[fill_key]
    if len(fill) == 4:
        layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        ld = ImageDraw.Draw(layer)
        rr(ld, box, r, fill=fill, outline=st["border"], width=2 if st["border"] else 1)
        img.paste(Image.alpha_composite(img.convert("RGBA"), layer).convert("RGB"), (0, 0))
        return ImageDraw.Draw(img, "RGBA")
    rr(d, box, r, fill=fill, outline=st["border"], width=3 if st["border"] else 1)
    return d

def draw_mockup(name, st):
    img = gradient_bg() if st["bg"] is None else Image.new("RGB", (W, H), st["bg"])
    d = ImageDraw.Draw(img, "RGBA")
    ink, sub = st["ink"], st["sub"]

    # header
    rr(d, (36, 44, 108, 116), 22, fill=st["logo_bg"], outline=st["border"], width=3 if st["border"] else 1)
    text(d, (72, 80), "C", font(True, 40), (17, 17, 17) if name != "B-dark-soft" else (18, 38, 30), anchor="mm")
    text(d, (128, 58), "CloneKu", font(True, 42), ink)
    text(d, (130, 106), "Semua akun, satu aplikasi", font(False, 24), sub)
    # proxy chip
    rr(d, (500, 58, 684, 102), 999, fill=st["chip"], outline=st["border"], width=2 if st["border"] else 1)
    text(d, (592, 80), "Proxy OFF", font(True, 22), ink, anchor="mm")

    # search
    d = card(img, d, (36, 150, 684, 222), st, "search")
    text(d, (64, 186), "Cari akun...", font(False, 27), sub, anchor="lm")
    text(d, (640, 186), "R", font(True, 28), ink, anchor="mm")

    # tabs
    tabs = ["AI", "Media Sosial", "Akun"]
    tw = (684 - 36 - 16) / 3
    for i, t in enumerate(tabs):
        x0 = 36 + i * (tw + 8)
        active = i == 0
        fill = st["tab_active"] if active else st["tab_bg"]
        if len(fill) == 4:
            layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
            ld = ImageDraw.Draw(layer)
            rr(ld, (x0, 246, x0 + tw, 312), 999, fill=fill, outline=st["border"], width=2 if st["border"] else 1)
            img.paste(Image.alpha_composite(img.convert("RGBA"), layer).convert("RGB"), (0, 0))
            d = ImageDraw.Draw(img, "RGBA")
        else:
            rr(d, (x0, 246, x0 + tw, 312), 999, fill=fill, outline=st["border"], width=3 if st["border"] else 1)
        text(d, (x0 + tw / 2, 279), t, font(True, 25), st["tab_active_ink"] if active else ink, anchor="mm")

    # service row Muse
    d = card(img, d, (36, 340, 684, 440), st)
    rr(d, (60, 364, 132, 436), 20, fill=st["logo_bg"], outline=st["border"], width=2 if st["border"] else 1)
    text(d, (96, 400), "M", font(True, 36), (17, 17, 17) if name != "B-dark-soft" else (18, 38, 30), anchor="mm")
    text(d, (152, 372), "Muse AI", font(True, 30), ink)
    text(d, (152, 408), "3/1000 akun", font(False, 23), sub)
    rr(d, (560, 368, 616, 424), 999, fill=st["accent"], outline=st["border"], width=2 if st["border"] else 1)
    text(d, (588, 396), "+", font(True, 34), st["accent_ink"], anchor="mm")
    text(d, (650, 396), "v", font(True, 26), sub, anchor="mm")

    # account cards
    y = 464
    for label, fav in [("1 Muse AI", True), ("2 Muse AI", False)]:
        d = card(img, d, (36, y, 684, y + 150), st)
        text(d, (64, y + 30), label, font(True, 28), ink)
        text(d, (648, y + 32), "*", font(True, 34), (st["accent"] if name != "C-neobrutalism" else (255, 160, 0)) if fav else sub, anchor="mm")
        rr(d, (64, y + 78, 520, y + 132), st["btn_radius"], fill=st["accent"], outline=st["border"], width=2 if st["border"] else 1)
        text(d, (292, y + 105), "BUKA", font(True, 26), st["accent_ink"], anchor="mm")
        rr(d, (536, y + 78, 656, y + 132), st["btn_radius"], fill=st["chip"], outline=st["border"], width=2 if st["border"] else 1)
        text(d, (596, y + 105), "...", font(True, 30), ink, anchor="mm")
        y += 174

    # collapsed service row Instagram
    d = card(img, d, (36, y, 684, y + 100), st)
    rr(d, (60, y + 24, 132, y + 96), 20, fill=st["logo_bg2"], outline=st["border"], width=2 if st["border"] else 1)
    text(d, (96, y + 60), "I", font(True, 36), (255, 255, 255) if name != "D-liquid-glass" else (17, 17, 17), anchor="mm")
    text(d, (152, y + 32), "Instagram", font(True, 30), ink)
    text(d, (152, y + 66), "1/100 akun", font(False, 23), sub)
    rr(d, (560, y + 28, 616, y + 84), 999, fill=st["accent"], outline=st["border"], width=2 if st["border"] else 1)
    text(d, (588, y + 56), "+", font(True, 34), st["accent_ink"], anchor="mm")
    text(d, (650, y + 56), ">", font(True, 26), sub, anchor="mm")

    # footer label
    text(d, (W / 2, H - 48), name, font(True, 26), ink, anchor="mm")
    img.save(f"/home/hatch/workspace/cloneku/mockup/{name}.png")
    print("wrote", name)

for n, s in STYLES.items():
    draw_mockup(n, s)
