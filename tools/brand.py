#!/usr/bin/env python3
"""Название и значки «TG Guard» для собранной веб-версии (неофициальная сборка)."""
import json, re, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

out, font = Path(sys.argv[1]), sys.argv[2]
NAME = "TG Guard"

def icon(n, rounded=True):
    K = 4; N = n * K
    im = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    box = [0, 0, N - 1, N - 1]
    if rounded:
        d.rounded_rectangle(box, radius=int(N * 0.23), fill=(0x18, 0x18, 0x18, 255), outline=(0x38, 0x38, 0x38, 255), width=max(1, N // 64))
    else:
        d.rectangle(box, fill=(0x18, 0x18, 0x18, 255))
    f = ImageFont.truetype(font, int(N * 0.406))
    w = d.textlength("tg", font=f); x = (N - w) / 2 - N * 0.052; y = N * 0.24
    d.text((x, y), "tg", font=f, fill=(0xd8, 0xd8, 0xd8, 255))
    cx = x + w + N * 0.031
    d.rectangle([cx, y + N * 0.156, cx + N * 0.115, y + N * 0.48], fill=(0xab, 0x46, 0x42, 255))
    return im.resize((n, n), Image.LANCZOS)

img = out / "assets/img"
for p in img.glob("android-chrome-*x*.png"):
    n = int(re.search(r"(\d+)x\1", p.name).group(1)); icon(n).save(p)
# iOS берёт значок из apple-touch-icon и site_apple.webmanifest (квадратные: углы скругляет сама)
for p in img.glob("icon_square_*.png"):
    n = int(re.search(r"_(\d+)\.png", p.name).group(1)); icon(n, rounded=False).save(p)
for name, n in (("apple-touch-icon.png", 180), ("favicon-16x16.png", 16), ("favicon-32x32.png", 32)):
    if (img / name).exists(): icon(n, rounded=name != "apple-touch-icon.png").save(img / name)
if (img / "favicon.ico").exists():
    icon(64).save(img / "favicon.ico", sizes=[(16, 16), (32, 32), (48, 48)])

for m in ("site.webmanifest", "site_apple.webmanifest"):
    p = out / m
    if p.exists():
        d = json.loads(p.read_text()); d["name"] = d["short_name"] = NAME
        d["background_color"] = "#181818"
        d["theme_color"] = "#181818"
        p.write_text(json.dumps(d, ensure_ascii=False, indent=2))
idx = out / "index.html"
html = idx.read_text()
html = html.replace("<title>Telegram Web</title>", f"<title>{NAME}</title>")
html = html.replace('<meta name="apple-mobile-web-app-title" content="Telegram Web">',
                    f'<meta name="apple-mobile-web-app-title" content="{NAME}">'
                    '<meta name="apple-mobile-web-app-status-bar-style" content="black">')
html = html.replace('<meta name="theme-color" content="#ffffff">', '<meta name="theme-color" content="#181818">')
idx.write_text(html)
print("✓ название и значки:", NAME)
