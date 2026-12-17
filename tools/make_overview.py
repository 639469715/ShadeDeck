from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
SHOTS = ROOT / "docs" / "screenshots"
items = [
    ("home.png", "01  首页与步骤"),
    ("deck-six.png", "02  六格 · 6 个真实应用"),
    ("deck-fill.png", "03  铺满 · 焦点应用"),
    ("quick-settings.png", "04  系统下拉快捷磁贴"),
]
panel_w, panel_h = 405, 900
gap, margin, label_h = 28, 42, 66
W = margin * 2 + panel_w * 4 + gap * 3
H = margin + label_h + panel_h + margin
canvas = Image.new("RGB", (W, H), "#0A1024")
# soft vertical midnight gradient
px = canvas.load()
for y in range(H):
    t = y / max(1, H - 1)
    r = int(18 + (8 - 18) * t)
    g = int(27 + (15 - 27) * t)
    b = int(62 + (38 - 62) * t)
    for x in range(W):
        px[x, y] = (r, g, b)
draw = ImageDraw.Draw(canvas)
try:
    font = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 27)
except Exception:
    font = ImageFont.truetype("C:/Windows/Fonts/simhei.ttf", 27)

for i, (name, label) in enumerate(items):
    x = margin + i * (panel_w + gap)
    draw.text((x + 4, margin - 6), label, font=font, fill="#EDF6FF")
    shot = Image.open(SHOTS / name).convert("RGB").resize((panel_w, panel_h), Image.Resampling.LANCZOS)
    mask = Image.new("L", (panel_w, panel_h), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, panel_w - 1, panel_h - 1), radius=26, fill=255)
    y = margin + label_h
    canvas.paste(shot, (x, y), mask)
    ImageDraw.Draw(canvas).rounded_rectangle((x, y, x + panel_w - 1, y + panel_h - 1), radius=26, outline="#39FFFFFF", width=2)
canvas.save(SHOTS / "overview.png", optimize=True)
print(SHOTS / "overview.png")
