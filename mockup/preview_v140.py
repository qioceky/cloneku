#!/usr/bin/env python3
"""Pratinjau tampilan CloneKu v1.4.0 (render PIL dari token aplikasi).

Bukan tangkapan layar HP. Token warna disalin dari GlassUi (terang/gelap)
dan palet layanan VisualDecor. Keluaran: docs/assets/pratinjau-tampilan.png
"""
from PIL import Image, ImageDraw, ImageFont
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "docs/assets/pratinjau-tampilan.png")
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
FONT_B = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"


def f(size, bold=False):
    return ImageFont.truetype(FONT_B if bold else FONT, size)


LIGHT = dict(bg="#F3F6FB", card="#FFFFFF", border="#E2E8F0", ink="#1F2430",
             sub="#667085", accent="#4F46E5", tile="#EEF2FF", tile_ink="#4F46E5")
DARK = dict(bg="#12151D", card="#1D2230", border="#2C3347", ink="#EDF0F7",
            sub="#A3ABC0", accent="#5A54E8", tile="#262B4A", tile_ink="#A5B4FC")


def rr(d, box, radius, fill=None, outline=None, width=1):
    d.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)


def text(d, xy, s, size, color, bold=False, anchor="la"):
    d.text(xy, s, font=f(size, bold), fill=color, anchor=anchor)


def phone(d, x, y, w, h, pal):
    rr(d, (x, y, x + w, y + h), 36, fill=pal["bg"], outline=pal["border"], width=2)


def home(d, x, y, pal, dark):
    w = 360
    phone(d, x, y, w, 760, pal)
    # panel header
    rr(d, (x + 16, y + 20, x + w - 16, y + 118), 24, fill=pal["card"],
       outline=pal["border"], width=2)
    # blob dekorasi redup (di dalam panel, tidak menutupi chip)
    d.ellipse((x + w - 140, y + 72, x + w - 70, y + 110),
              fill="#232842" if dark else "#E6EBFF")
    rr(d, (x + 32, y + 38, x + 84, y + 90), 16, fill=pal["accent"])
    text(d, (x + 58, y + 64), "C", 26, "#FFFFFF", True, "mm")
    text(d, (x + 98, y + 42), "CloneKu", 25, pal["ink"], True)
    text(d, (x + 98, y + 76), "Multi-akun WebView", 15, pal["sub"])
    rr(d, (x + 232, y + 40, x + 328, y + 72), 16, fill=pal["tile"])
    d.ellipse((x + 244, y + 51, x + 254, y + 61), fill="#94A3B8")
    text(d, (x + 262, y + 56), "Proxy mati", 13, pal["tile_ink"], True, "lm")
    # statistik
    stats = [("12", "Akun", pal["accent"]), ("3", "Favorit", "#D97706"),
             ("8", "Sesi aktif", "#16A34A")]
    for i, (num, label, color) in enumerate(stats):
        sx = x + 16 + i * 112
        rr(d, (sx, y + 134, sx + 104, y + 198), 18, fill=pal["card"],
           outline=pal["border"], width=2)
        rr(d, (sx + 12, y + 146, sx + 40, y + 174), 9, fill=color)
        text(d, (sx + 52, y + 160), num, 20, pal["ink"], True, "lm")
        text(d, (sx + 14, y + 184), label, 12, pal["sub"])
    # pencarian
    rr(d, (x + 16, y + 214, x + w - 76, y + 266), 26, fill=pal["card"],
       outline=pal["border"], width=2)
    text(d, (x + 40, y + 240), "Cari akun atau layanan", 15, pal["sub"], anchor="lm")
    rr(d, (x + w - 64, y + 214, x + w - 16, y + 266), 16, fill=pal["card"],
       outline=pal["border"], width=2)
    text(d, (x + w - 40, y + 240), "≡", 22, pal["ink"], True, "mm")
    # kartu layanan
    services = [("Muse AI", "5 dari 1.000 akun", "#4F46E5", "M", 0.5),
                ("Instagram", "2 dari 100 akun", "#C2185B", "IG", 0.2),
                ("YouTube", "1 dari 100 akun", "#C81E1E", "YT", 0.1)]
    sy = y + 284
    for name, meta, color, glyph, frac in services:
        rr(d, (x + 16, sy, x + w - 16, sy + 92), 20, fill=pal["card"],
           outline=pal["border"], width=2)
        rr(d, (x + 16, sy + 14, x + 21, sy + 78), 3, fill=color)
        rr(d, (x + 34, sy + 18, x + 86, sy + 70), 15, fill=color)
        text(d, (x + 60, sy + 44), glyph, 17, "#FFFFFF", True, "mm")
        text(d, (x + 100, sy + 22), name, 18, pal["ink"], True)
        text(d, (x + 100, sy + 48), meta, 13, pal["sub"])
        rr(d, (x + 100, sy + 70, x + 250, sy + 77), 4, fill=pal["border"])
        rr(d, (x + 100, sy + 70, x + 100 + int(150 * frac), sy + 77), 4, fill=color)
        rr(d, (x + w - 62, sy + 24, x + w - 30, sy + 56), 16, fill=color)
        text(d, (x + w - 46, sy + 40), "+", 20, "#FFFFFF", True, "mm")
        sy += 106
    # navbar pill
    rr(d, (x + 20, y + 676, x + w - 20, y + 740), 32, fill=pal["card"],
       outline=pal["border"], width=2)
    rr(d, (x + 30, y + 686, x + 132, y + 730), 22, fill=pal["accent"])
    text(d, (x + 81, y + 708), "AI", 16, "#FFFFFF", True, "mm")
    text(d, (x + 190, y + 708), "Media Sosial", 15, pal["sub"], True, "mm")
    text(d, (x + 300, y + 708), "Akun", 15, pal["sub"], True, "mm")


def dialog_toast(d, x, y, pal, dark):
    w = 360
    phone(d, x, y, w, 760, pal)
    # latar redup + kartu dialog
    d.rounded_rectangle((x + 2, y + 2, x + w - 2, y + 758), radius=34,
                        fill="#0B0D14" if dark else "#CBD5E1")
    rr(d, (x + 24, y + 150, x + w - 24, y + 500), 28, fill=pal["card"])
    rr(d, (x + 48, y + 178, x + 104, y + 234), 18,
       fill="#3F1D2B" if dark else "#FDECEF")
    text(d, (x + 76, y + 206), "!", 26, "#FDA4AF" if dark else "#B91C1C", True, "mm")
    text(d, (x + 48, y + 252), "Hapus akun?", 23, pal["ink"], True)
    text(d, (x + 48, y + 292), "Akun 1 Muse AI dan cookie", 16, pal["sub"])
    text(d, (x + 48, y + 318), "tersimpannya akan dihapus", 16, pal["sub"])
    text(d, (x + 48, y + 344), "permanen dari perangkat ini.", 16, pal["sub"])
    rr(d, (x + 48, y + 396, x + 168, y + 448), 26, outline=pal["border"], width=2)
    text(d, (x + 108, y + 422), "Batal", 17, pal["ink"], True, "mm")
    rr(d, (x + 180, y + 396, x + w - 48, y + 448), 26,
       fill="#DC2626" if dark else "#B91C1C")
    text(d, (x + 246, y + 422), "Hapus", 17, "#FFFFFF", True, "mm")
    # toast pill
    rr(d, (x + 36, y + 612, x + w - 36, y + 676), 32, fill=pal["card"],
       outline=pal["border"], width=2)
    d.ellipse((x + 52, y + 626, x + 88, y + 662),
              fill="#173B26" if dark else "#E7F6EC")
    text(d, (x + 70, y + 644), "✓", 18, "#86EFAC" if dark else "#166534", True, "mm")
    text(d, (x + 100, y + 644), "Akun ditambahkan", 16, pal["ink"], True, "lm")


def settings(d, x, y, pal, dark):
    w = 360
    phone(d, x, y, w, 760, pal)
    # hero gradien (dua lapis)
    rr(d, (x + 16, y + 20, x + w - 16, y + 150), 24, fill="#4338CA" if dark else "#4F46E5")
    d.ellipse((x + w - 100, y + 94, x + w - 28, y + 142), fill="#5B21B6")
    rr(d, (x + 32, y + 38, x + 80, y + 86), 14, fill="#FFFFFF")
    text(d, (x + 56, y + 62), "C", 22, "#4F46E5", True, "mm")
    text(d, (x + 94, y + 40), "Pengaturan", 23, "#FFFFFF", True)
    text(d, (x + 94, y + 72), "12 akun • 1 layanan kustom", 14, "#E0E7FF")
    chips = ["12 akun", "1 kustom", "Proxy mati"]
    for i, label in enumerate(chips):
        cx = x + 32 + i * 104
        rr(d, (cx, y + 104, cx + 96, y + 136), 16, fill="#3730A3" if dark else "#4338CA")
        text(d, (cx + 48, y + 120), label, 12, "#FFFFFF", True, "mm")
    groups = [("Tampilan", pal["accent"], [("Tema", "Gelap")]),
              ("Akun", "#0F766E", [("Urutan akun", "Favorit dulu"),
                                   ("Filter akun", "Semua")]),
              ("Keamanan & data", "#D97706", [("Proxy", "Mati"),
                                              ("Export cookie", "")])]
    gy = y + 170
    for title, color, rows in groups:
        rr(d, (x + 32, gy, x + 60, gy + 28), 9, fill=color)
        text(d, (x + 70, gy + 14), title, 17, pal["ink"], True, "lm")
        gy += 40
        card_h = len(rows) * 64
        rr(d, (x + 16, gy, x + w - 16, gy + card_h), 20, fill=pal["card"],
           outline=pal["border"], width=2)
        for i, (label, value) in enumerate(rows):
            ry = gy + i * 64
            rr(d, (x + 32, ry + 12, x + 72, ry + 52), 12, fill=pal["tile"])
            d.ellipse((x + 46, ry + 26, x + 58, ry + 38), fill=color)
            text(d, (x + 86, ry + 32), label, 16, pal["ink"], True, "lm")
            if value:
                rr(d, (x + w - 150, ry + 16, x + w - 36, ry + 48), 16, fill=pal["tile"])
                text(d, (x + w - 93, ry + 32), value, 13, pal["tile_ink"], True, "mm")
            if i:
                d.line((x + 86, ry, x + w - 32, ry), fill=pal["border"], width=2)
        gy += card_h + 22


def main():
    img = Image.new("RGB", (1600, 860), "#E8ECF4")
    d = ImageDraw.Draw(img)
    home(d, 30, 50, LIGHT, dark=False)
    dialog_toast(d, 430, 50, LIGHT, dark=False)
    settings(d, 830, 50, DARK, dark=True)
    home(d, 1230, 50, DARK, dark=True)
    img.save(OUT)
    print("ditulis", OUT, img.size)


if __name__ == "__main__":
    main()
