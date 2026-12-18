"""Значок для Android: фон-градиент и Огонёк отдельным слоем (adaptive icon).

python -X utf8 tools/make_android_icon.py <папка для временных файлов>
Рисунок тот же, что в make_icon.py; Огонёк уменьшен, чтобы лучи не срезала маска значка.
"""
import subprocess
import sys
import time
from pathlib import Path

from PIL import Image

EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
project = Path(__file__).resolve().parent.parent
res = project / "android/app/src/main/res/drawable-nodpi"
work = Path(sys.argv[1]).resolve()
work.mkdir(parents=True, exist_ok=True)


def ogonek(glow):
    s = f'<circle r="100" fill="url(#g)" opacity="{glow}"/>'
    for i in range(8):
        n = 66 if i % 2 == 0 else 57
        s += (f'<g transform="rotate({i * 45 + 17})"><path d="M-19 -20L-10.5 {-n}L10.5 {-n}L19 -20Z" fill="#D97757"/>'
              f'<circle cy="{-n}" r="10.5" fill="#B4553A"/></g>')
    s += '<circle r="38" fill="#D97757"/><circle r="31" fill="#F8E6D2"/>'
    for x in (-20, 20):
        s += f'<ellipse cx="{x}" cy="7" rx="5.5" ry="3" fill="#FF7864" opacity=".75"/>'
    pen = 'fill="none" stroke-width="3.4" stroke-linecap="round"'
    for x in (-11, 11):
        s += f'<ellipse cx="{x}" cy="-4" rx="5" ry="7" fill="#3A2420"/><circle cx="{x + .5}" cy="-7" r="2" fill="#fff"/>'
    s += f'<path d="M-7 9Q0 16 7 9" stroke="#8A3A2A" {pen}/>'
    return s


def svg(body, size):
    return (f'<svg width="{size}" height="{size}" viewBox="-100 -100 200 200"><defs><radialGradient id="g">'
            f'<stop offset=".2" stop-color="#FFAD5C"/><stop offset="1" stop-color="#FFAD5C" stop-opacity="0"/>'
            f'</radialGradient></defs>{body}</svg>')


def shoot(html, name, size):
    page, png = work / f"{name}.html", work / f"{name}.png"
    page.write_text(html, encoding="utf8")
    png.unlink(missing_ok=True)
    subprocess.run([EDGE, "--headless=new", "--disable-gpu", "--hide-scrollbars", f"--window-size={size},{size}",
                    "--default-background-color=00000000", f"--screenshot={png}", page.as_uri()],
                   check=True, capture_output=True)
    for _ in range(50):
        if png.exists() and png.stat().st_size:
            time.sleep(.5)
            return png
        time.sleep(.2)
    raise SystemExit("Edge не создал снимок " + name)


SIZE = 432  # 108 dp при плотности xxxhdpi
back = f'<body style="margin:0;width:{SIZE}px;height:{SIZE}px;background:linear-gradient(#2B3360,#6E4A78 55%,#E08A63)"></body>'
Image.open(shoot(back, "bg", SIZE)).convert("RGB").crop((0, 0, SIZE, SIZE)).save(res / "ic_launcher_bg.png")
# Видимая часть значка - круг диаметром 66 dp из 108: Огонёк (радиус 76 из 100) ужимаем до неё.
front = f'<body style="margin:0;background:transparent">{svg(f"<g transform=scale(0.76)>{ogonek(0.9)}</g>", SIZE)}</body>'
Image.open(shoot(front, "fg", SIZE)).convert("RGBA").crop((0, 0, SIZE, SIZE)).save(res / "ic_launcher_fg.png")
print("ok")
