#!/usr/bin/env python3
from PIL import Image, ImageDraw, ImageFont, ImageFilter

W, H = 720, 1280
FB = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FR = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
FA = "/home/hatch/workspace/cloneku/app/src/main/assets/fonts/fa-solid-900.ttf"
FAB = "/home/hatch/workspace/cloneku/app/src/main/assets/fonts/fa-brands-400.ttf"

def f(bold, size): return ImageFont.truetype(FB if bold else FR, size)
def fa(size, brands=False): return ImageFont.truetype(FAB if brands else FA, size)
def rr(d, box, r, fill=None, outline=None, width=1): d.rounded_rectangle(box, radius=r, fill=fill, outline=outline, width=width)
def t(d, xy, s, font, fill, anchor="la"): d.text(xy, s, font=font, fill=fill, anchor=anchor)

STYLES = {
    "A-minimal-light": dict(
        bg=(250,250,250), card=(255,255,255), border=(229,231,235), ink=(17,24,39), sub=(107,114,128),
        accent=(17,24,39), accent_ink=(255,255,255), tab_inactive=(243,244,246), tile=(243,244,246),
        tile_ink=(17,24,39), radius=16, shadow=None, star=(245,158,11), chip=(243,244,246)),
    "B-minimal-dark": dict(
        bg=(11,11,15), card=(23,23,29), border=(38,38,46), ink=(255,255,255), sub=(156,163,175),
        accent=(255,255,255), accent_ink=(11,11,15), tab_inactive=(23,23,29), tile=(255,255,255),
        tile_ink=(11,11,15), radius=16, shadow=None, star=(250,204,21), chip=(23,23,29)),
    "C-minimal-soft": dict(
        bg=(243,246,251), card=(255,255,255), border=(226,232,240), ink=(31,36,48), sub=(122,129,148),
        accent=(79,70,229), accent_ink=(255,255,255), tab_inactive=(255,255,255), tile=(238,242,255),
        tile_ink=(79,70,229), radius=20, shadow=(15,23,42,22), star=(245,158,11), chip=(255,255,255)),
}

def card(img, d, box, st):
    if st["shadow"]:
        sh = Image.new("RGBA", (W,H), (0,0,0,0)); sd = ImageDraw.Draw(sh)
        rr(sd, (box[0], box[1]+5, box[2], box[3]+5), st["radius"], fill=st["shadow"])
        img.paste(Image.alpha_composite(img.convert("RGBA"), sh.filter(ImageFilter.GaussianBlur(7))).convert("RGB"), (0,0))
        d = ImageDraw.Draw(img)
    rr(d, box, st["radius"], fill=st["card"], outline=st["border"], width=2)
    return d

def draw(name, st):
    img = Image.new("RGB", (W,H), st["bg"]); d = ImageDraw.Draw(img)
    ink, sub, acc, accink = st["ink"], st["sub"], st["accent"], st["accent_ink"]
    # header
    rr(d, (36,44,104,112), 16, fill=st["tile"], outline=st["border"], width=2)
    t(d, (70,78), "\uf24d", fa(30), st["tile_ink"], "mm")
    t(d, (120,52), "CloneKu", f(True,38), ink)
    t(d, (122,98), "Semua akun, satu aplikasi", f(False,22), sub)
    rr(d, (496,52,684,100), 30, fill=st["chip"], outline=st["border"], width=2)
    t(d, (522,76), "\uf3ed", fa(18), ink, "mm"); t(d, (540,76), "Proxy OFF", f(True,20), ink, "lm")
    # search
    d = card(img, d, (36,140,520,208), st)
    t(d, (66,174), "\uf002", fa(20), sub, "mm"); t(d, (94,174), "Cari akun...", f(False,24), sub, "lm")
    rr(d, (536,140,684,208), 30, fill=st["card"], outline=st["border"], width=2)
    t(d, (578,174), "\uf0c9", fa(19), ink, "mm"); t(d, (596,174), "Menu", f(True,21), ink, "lm")
    # tabs
    tabs = [("\uf544","AI",True),("\uf292","Media Sosial",False),("\uf007","Akun",False)]
    tw = (684-36-16)/3
    for i,(g,label,act) in enumerate(tabs):
        x0 = 36+i*(tw+8)
        rr(d, (x0,232,x0+tw,298), 30, fill=acc if act else st["tab_inactive"], outline=st["border"], width=2)
        c = accink if act else ink
        w1 = d.textlength(g, font=fa(18)); w2 = d.textlength(label, font=f(True,21))
        sx = x0+tw/2-(w1+8+w2)/2
        t(d, (sx,265), g, fa(18), c, "lm"); t(d, (sx+w1+8,265), label, f(True,21), c, "lm")
    # service header
    d = card(img, d, (36,324,684,424), st)
    rr(d, (58,346,130,418), 14, fill=st["tile"], outline=st["border"], width=2)
    t(d, (94,382), "\uf544", fa(30), st["tile_ink"], "mm")
    t(d, (146,352), "Muse AI", f(True,28), ink); t(d, (146,388), "2/1000 akun", f(False,21), sub)
    rr(d, (548,350,616,398), 30, fill=acc)
    t(d, (582,374), "\uf067", fa(20), accink, "mm")
    t(d, (644,374), "\uf078", fa(18), sub, "mm")
    # account card
    d = card(img, d, (36,442,684,612), st)
    t(d, (62,470), "1 Muse AI", f(True,26), ink)
    t(d, (644,478), "\uf005", fa(22), st["star"], "mm")
    t(d, (70,518), "\uf564", fa(16), sub, "mm"); t(d, (88,518), "Sesi tersimpan", f(False,19), sub, "lm")
    rr(d, (62,542,520,594), 30, fill=acc)
    w1 = d.textlength("\uf08e", font=fa(17)); w2 = d.textlength("BUKA", font=f(True,21))
    sx = 291-(w1+8+w2)/2
    t(d, (sx,568), "\uf08e", fa(17), accink, "lm"); t(d, (sx+w1+8,568), "BUKA", f(True,21), accink, "lm")
    rr(d, (536,542,658,594), 30, fill=st["chip"], outline=st["border"], width=2)
    t(d, (597,568), "\uf141", fa(20), ink, "mm")
    # instagram row
    d = card(img, d, (36,630,684,730), st)
    rr(d, (58,652,130,724), 14, fill=st["tile"], outline=st["border"], width=2)
    t(d, (94,688), "\uf16d", fa(30, True), st["tile_ink"], "mm")
    t(d, (146,658), "Instagram", f(True,28), ink); t(d, (146,694), "1/100 akun", f(False,21), sub)
    rr(d, (548,656,616,704), 30, fill=acc)
    t(d, (582,680), "\uf067", fa(20), accink, "mm")
    t(d, (644,680), "\uf054", fa(18), sub, "mm")
    # empty hint
    t(d, (W/2,790), "\uf055", fa(30), sub, "mm")
    t(d, (W/2,832), "Belum ada akun. Ketuk + untuk menambah.", f(False,21), sub, "mm")
    t(d, (W/2,H-48), name, f(True,24), ink, "mm")
    img.save(f"/home/hatch/workspace/cloneku/mockup/{name}.png"); print("wrote", name)

for n,s in STYLES.items(): draw(n,s)
