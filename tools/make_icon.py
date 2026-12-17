"""Картинки программы: 8 пейзажей, значок и макет экранов (design.png).

python -X utf8 tools/make_icon.py <папка для временных файлов>
Огонёк здесь повторяет рисунок Ogonek из App/Theme.swift, холод - SceneryView.
"""
import json
import subprocess
import sys
import time
from pathlib import Path

from PIL import Image

EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
ART = Path(r"C:\AI\ComfyUI_windows_portable\ComfyUI\output\photosweep")
project = Path(__file__).resolve().parent.parent
assets = project / "App/Assets.xcassets"
work = Path(sys.argv[1]).resolve()
work.mkdir(parents=True, exist_ok=True)
INFO = {"author": "xcode", "version": 1}


def put(folder, images):
    folder.mkdir(parents=True, exist_ok=True)
    (folder / "Contents.json").write_text(json.dumps({"images": images, "info": INFO}))


# --- пейзажи
for n, key in enumerate(["ch1", "ch3", "ch6", "ch7", "ch8", "ch13", "ch15", "ch16"], 1):
    newest = sorted(ART.glob(f"{key}_warm_*.png"), key=lambda p: p.stat().st_mtime)[-1]
    folder = assets / f"place{n}.imageset"
    put(folder, [{"filename": "art.jpg", "idiom": "universal"}])
    # у последней картинки внизу справа лишний росчерк - срезаем край
    Image.open(newest).convert("RGB").crop((0, 0, 1200, 960) if key == "ch16" else (0, 0, 1280, 1024)).save(folder / "art.jpg", quality=88)


def ogonek(mood="happy", glow=.6):
    s = f'<circle r="100" fill="url(#g)" opacity="{glow}"/>'
    for i in range(8):
        n = (66 if i % 2 == 0 else 57) + (5 if mood == "cheer" else 0)
        s += (f'<g transform="rotate({i * 45 + 17})"><path d="M-19 -20L-10.5 {-n}L10.5 {-n}L19 -20Z" fill="#D97757"/>'
              f'<circle cy="{-n}" r="10.5" fill="#B4553A"/></g>')
    s += '<circle r="38" fill="#D97757"/><circle r="31" fill="#F8E6D2"/>'
    for x in (-20, 20):
        s += f'<ellipse cx="{x}" cy="7" rx="5.5" ry="3" fill="#FF7864" opacity=".75"/>'
    pen = 'fill="none" stroke-width="3.4" stroke-linecap="round"'
    for x in (-11, 11):
        if mood == "cheer":
            s += f'<path d="M{x - 5} -3Q{x} -9 {x + 5} -3" stroke="#3A2420" {pen}/>'
        else:
            s += f'<ellipse cx="{x}" cy="-4" rx="5" ry="7" fill="#3A2420"/><circle cx="{x + .5}" cy="-7" r="2" fill="#fff"/>'
    s += ('<path d="M-8 7Q0 25 8 7Z" fill="#8A3A2A"/>' if mood == "cheer"
          else f'<path d="M-7 9Q0 16 7 9" stroke="#8A3A2A" {pen}/>')
    return s


def svg(body, size):
    return (f'<svg width="{size}" height="{size}" viewBox="-100 -100 200 200"><defs><radialGradient id="g">'
            f'<stop offset=".2" stop-color="#FFAD5C"/><stop offset="1" stop-color="#FFAD5C" stop-opacity="0"/>'
            f'</radialGradient></defs>{body}</svg>')


def shoot(html, name, w, h, scale=1):
    page, png = work / f"{name}.html", work / f"{name}.png"
    page.write_text(html, encoding="utf8")
    png.unlink(missing_ok=True)
    subprocess.run([EDGE, "--headless=new", "--disable-gpu", "--hide-scrollbars", f"--window-size={w},{h}",
                    f"--force-device-scale-factor={scale}", f"--screenshot={png}", page.as_uri()],
                   check=True, capture_output=True)
    for _ in range(50):
        if png.exists() and png.stat().st_size:
            time.sleep(.5)
            return png
        time.sleep(.2)
    raise SystemExit("Edge не создал снимок " + name)


# --- значок
page = ('<body style="margin:0;background:linear-gradient(#2B3360,#6E4A78 55%,#E08A63)">'
        f'{svg(f"<g transform=scale(1.12)>{ogonek(glow=.9)}</g>", 1024)}</body>')
icon = assets / "AppIcon.appiconset"
put(icon, [{"filename": "icon.png", "idiom": "universal", "platform": "ios", "size": "1024x1024"}])
(assets / "Contents.json").write_text(json.dumps({"info": INFO}))
Image.open(shoot(page, "icon", 1024, 1024)).convert("RGB").crop((0, 0, 1024, 1024)).save(icon / "icon.png")


# --- макет экранов
def scene(n, warmth, h, mood="happy", fade=True):
    cold = 1 - warmth
    tint = f"rgb({round(255 * (1 - .36 * cold))},{round(255 * (1 - .2 * cold))},255)"
    flakes = "".join(
        f'<circle cx="{i * .7548 % 1 * 390:.0f}" cy="{i * .618 % 1 * h:.0f}" r="{1 + i * .37 % 1 * 2.2:.1f}" '
        f'opacity="{.45 + .45 * (i * .37 % 1):.2f}"/>' for i in range(int(70 * cold)))
    mask = "mask-image:linear-gradient(#000 72%,transparent)" if fade else ""
    url = (assets / f"place{n}.imageset/art.jpg").as_uri()
    return (f'<div class="sc" style="height:{h}px"><div class="in" style="{mask}">'
            f'<div class="im" style="background-image:url({url});filter:saturate({1 - .7 * cold})"></div>'
            f'<div class="mu" style="background:{tint}"></div><svg class="sn" fill="#fff">{flakes}</svg></div>'
            f'<div class="og">{svg(ogonek(mood, .45 + .4 * warmth), 150)}</div></div>')


def home(n, name, warmth, left):
    return (scene(n, warmth, 380) + f'<div class="c"><h1>{name}</h1><div class="bar"><b style="width:{warmth * 100}%"></b></div>'
            f'<p class="t">Освободите {left} ГБ, и здесь станет тепло</p><small>24 318 файлов · свободно 56 ГБ из 256 ГБ</small></div>'
            '<div class="pad"><h2>Освободить место</h2><div class="card">'
            + row("Тяжёлые видео", "Самые большие сверху", "1 204", "#9A7596")
            + row("Похожие кадры", "Оставить лучший из серии", "863", "#B9573A")
            + row("Копии", "Одинаковые снимки", "97", "#6F96B0") + "</div></div>")


def row(title, hint, count, color):
    return (f'<div class="row"><i style="background:{color}33"><b style="background:{color}"></b></i>'
            f'<div><p>{title}</p><small>{hint}</small></div><em>{count}</em><u>›</u></div>')


done = (scene(5, 1, 400, "cheer", False) + '<div class="c pad"><h1 style="margin-top:26px">Маяк снова светит</h1>'
        '<h3>Освобождено 2,4 ГБ · 318 файлов</h3><p class="t">Чтобы место освободилось сразу, откройте «Фото» → '
        '«Недавно удалённые» и очистите альбом. Иначе файлы хранятся там до 30 дней.</p><div class="go">Спасибо, Огонёк</div></div>')
css = '''body{margin:0;background:#E9E3D8;display:flex;gap:44px;padding:44px;font-family:"Segoe UI",sans-serif;color:#2B2622}
.ph{width:390px;height:844px;background:#FAF7F0;border-radius:50px;overflow:hidden;box-shadow:0 20px 50px #0002;flex:none}
h1,h2{font-family:Georgia,serif;font-weight:600}h1{font-size:31px;margin:12px 0 10px}h2{font-size:19px;margin:24px 4px 10px}h3{font-size:17px;margin:0 0 10px}
.sc{position:relative}.in{position:absolute;inset:0;overflow:hidden;isolation:isolate}.im,.mu,.sn{position:absolute;inset:0;width:100%;height:100%}
.im{background-size:cover;background-position:center}.mu{mix-blend-mode:multiply}.og{position:absolute;bottom:0;left:120px;line-height:0}
.c{text-align:center}.pad{padding:0 20px}small{color:#8A827A;font-size:13px}.t{color:#8A827A;line-height:1.4;font-size:15px;margin:8px 0 4px}
.bar{width:190px;height:5px;border-radius:3px;background:#0001;margin:0 auto;overflow:hidden}.bar b{display:block;height:100%;background:#D97757;border-radius:3px}
.card{background:#fff;border-radius:22px;padding:2px 16px}.row{display:flex;align-items:center;gap:14px;padding:9px 0}.row+.row{border-top:1px solid #0001}
.row p{margin:0;font-size:16px}.row div{flex:1;line-height:1.25}.row i{width:36px;height:36px;border-radius:50%;display:grid;place-items:center}
.row i b{width:13px;height:13px;border-radius:4px}em{font-style:normal;color:#8A827A}u{text-decoration:none;color:#bbb;font-size:20px}
.go{display:inline-block;background:#B9573A;color:#fff;border-radius:14px;padding:14px 34px;margin-top:20px;font-weight:600}'''
screens = (home(4, "Спящий городок", .08, "4,6"), home(4, "Спящий городок", .75, "1,3"), done)
mock = f'<meta charset="utf8"><style>{css}</style>' + "".join(f'<div class="ph">{x}</div>' for x in screens)
Image.open(shoot(mock, "design", 1346, 932, 2)).save(project / "design.png")
print("ok")
