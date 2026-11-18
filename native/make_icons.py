"""Tạo icon Android trực tiếp từ assets/icon-only.png (không dùng @capacitor/assets).
Chạy SAU `npx cap add android`, TRƯỚC `npx cap sync`."""
import os, glob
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
    r, g, b = 15, 15, 18
    bg = "#0f0f12"  # viền ảnh trong suốt -> dùng màu nền app
print("nền icon:", bg)

# cắt viền trong suốt: lấy đúng phần hình (hình vuông quanh phần có nội dung) rồi mới đặt vào icon → icon to, rõ
bbox = im.split()[3].point(lambda v: 255 if v > 10 else 0).getbbox() or (0, 0, 1024, 1024)
cx, cy = (bbox[0] + bbox[2]) // 2, (bbox[1] + bbox[3]) // 2
half = max(bbox[2] - bbox[0], bbox[3] - bbox[1]) // 2 + 1
art = Image.new("RGBA", (half * 2, half * 2), (0, 0, 0, 0))
art.paste(im.crop((cx - half, cy - half, cx + half, cy + half)), (0, 0))

def on_canvas(size, frac):
    """đặt hình (art) vào canvas size×size, cạnh hình = frac × size, nền trong suốt"""
    c = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    a = int(size * frac)
    c.paste(art.resize((a, a), Image.LANCZOS), ((size - a) // 2, (size - a) // 2))
    return c

fg = on_canvas(1024, 0.60)   # icon thích ứng: hình nằm gọn trong vùng an toàn (không bị launcher cắt)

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
    sq = Image.new("RGBA", (size, size), (r, g, b, 255))          # icon cũ (Android < 8): nền màu + hình
    sq.alpha_composite(on_canvas(size, 0.76))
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

# logo cho trang offline / trang chờ (256×256 PNG)
logo = Image.new("RGBA", (256, 256), (r, g, b, 255))
logo.alpha_composite(on_canvas(256, 0.76))
logo.save("www/icon.png")

# trang chờ / offline nhúng logo dạng base64 (data:image/png) → phải thay bằng logo mới, nếu không vẫn hiện logo cũ dù đã đổi icon
import base64, io, re
_buf = io.BytesIO(); logo.resize((168, 168), Image.LANCZOS).save(_buf, "PNG", optimize=True)
_b64 = base64.b64encode(_buf.getvalue()).decode()
for _page in ("www/index.html", "www/offline.html"):
    _s = open(_page, encoding="utf-8").read()
    _s2, _n = re.subn(r'data:image/png;base64,[A-Za-z0-9+/=]+', "data:image/png;base64," + _b64, _s)
    open(_page, "w", encoding="utf-8").write(_s2)
    print("logo trang chờ:", _page, _n, "ảnh")

# màn hình chờ lúc mở app (Capacitor SplashScreen dùng drawable/splash.png): nền màu + logo ở giữa, thay ảnh mặc định của Capacitor
targets = glob.glob(f"{RES}/drawable*/splash.png") or [f"{RES}/drawable/splash.png"]
for f in targets:
    os.makedirs(os.path.dirname(f), exist_ok=True)
    try:
        w, h = Image.open(f).size
    except Exception:
        w, h = 1080, 1920
    canvas = Image.new("RGBA", (w, h), (r, g, b, 255))
    side = int(min(w, h) * 0.40)
    canvas.alpha_composite(art.resize((side, side), Image.LANCZOS), ((w - side) // 2, (h - side) // 2))
    canvas.convert("RGB").save(f)
print("splash:", len(targets), "file")
