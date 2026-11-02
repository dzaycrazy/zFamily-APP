"""Tạo icon Android trực tiếp từ assets/icon-only.png (không dùng @capacitor/assets).
Chạy SAU `npx cap add android`, TRƯỚC `npx cap sync`."""
import os
from PIL import Image, ImageDraw

RES = "android/app/src/main/res"
SRC = "assets/icon-only.png"

im = Image.open(SRC).convert("RGBA").resize((1024, 1024), Image.LANCZOS)

# nền icon thích ứng = màu trung bình của viền ảnh -> ảnh hiện TRỌN VẸN
px = im.load(); pts = []
for i in range(0, 1024, 8):
    for e in (0, 1023):
        pts += [px[i, e], px[e, i]]
opaque = [p for p in pts if p[3] > 200]
if len(opaque) > len(pts) // 2:
    r, g, b = [sum(p[k] for p in opaque) // len(opaque) for k in range(3)]
    bg = "#%02x%02x%02x" % (r, g, b)
else:
    bg = "#0f0f12"  # viền ảnh trong suốt -> dùng màu nền app
print("nền icon:", bg)

# foreground: ảnh nằm ở ~2/3 giữa (vùng nhìn thấy của icon thích ứng)
s = 684
fg = Image.new("RGBA", (1024, 1024), (0, 0, 0, 0))
fg.paste(im.resize((s, s), Image.LANCZOS), ((1024 - s) // 2, (1024 - s) // 2))

legacy = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
adaptive = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}

def circle(img):
    n = img.size[0]
    m = Image.new("L", (n * 4, n * 4), 0)
    ImageDraw.Draw(m).ellipse((0, 0, n * 4 - 1, n * 4 - 1), fill=255)
    m = m.resize((n, n), Image.LANCZOS)
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    out.paste(img, (0, 0), m)
    return out

for d, size in legacy.items():
    folder = f"{RES}/mipmap-{d}"
    os.makedirs(folder, exist_ok=True)
    for f in os.listdir(folder):               # xoá bản mặc định (png/webp) tránh trùng tài nguyên
        if f.startswith("ic_launcher"):
            os.remove(os.path.join(folder, f))
    sq = im.resize((size, size), Image.LANCZOS)
    sq.save(f"{folder}/ic_launcher.png")
    circle(sq).save(f"{folder}/ic_launcher_round.png")
    fg.resize((adaptive[d], adaptive[d]), Image.LANCZOS).save(f"{folder}/ic_launcher_foreground.png")

# icon thích ứng: nền là MÀU (@color), không phải mipmap
os.makedirs(f"{RES}/mipmap-anydpi-v26", exist_ok=True)
xml = ('<?xml version="1.0" encoding="utf-8"?>\n'
       '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
       '    <background android:drawable="@color/ic_launcher_background"/>\n'
       '    <foreground android:drawable="@mipmap/ic_launcher_foreground"/>\n'
       '</adaptive-icon>\n')
for n in ("ic_launcher.xml", "ic_launcher_round.xml"):
    open(f"{RES}/mipmap-anydpi-v26/{n}", "w").write(xml)

os.makedirs(f"{RES}/values", exist_ok=True)
open(f"{RES}/values/ic_launcher_background.xml", "w").write(
    '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
    f'    <color name="ic_launcher_background">{bg}</color>\n</resources>\n')

# logo cho trang offline / trang chờ
im.resize((256, 256), Image.LANCZOS).save("www/icon.png")
