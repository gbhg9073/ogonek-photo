"""Учебная галерея для эмулятора Android из настоящих фото (например, набора Imagenette).

python3 make_android_samples.py <папка с фото> <куда положить>
Камера: 10 разных снимков разных дней; 3 серии по 3 кадра (сдвиг, секунды между кадрами);
3 сжатые копии через месяц. Скриншоты рисуются. Даты пишутся в EXIF вместе с часовым поясом:
без пояса Android не берёт дату съёмки из EXIF.
"""
import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw

src, out = Path(sys.argv[1]), Path(sys.argv[2])
random.seed(3)
classes = sorted(p for p in src.iterdir() if p.is_dir())
pick = [sorted(c.glob("*.JPEG"))[k] for k in range(2) for c in classes][:16]
(out / "Camera").mkdir(parents=True, exist_ok=True)
(out / "Screenshots").mkdir(parents=True, exist_ok=True)
dates = {}


def exif(date):
    e = Image.Exif()
    e[0x0132] = date
    e[0x8769] = {0x9003: date, 0x9004: date, 0x9011: "+03:00", 0x9010: "+03:00"}
    return e


def save(img, name, date, **kw):
    img.save(out / "Camera" / name, quality=kw.pop("quality", 92), exif=exif(date))
    dates["Camera/" + name] = date


def big(p):
    img = Image.open(p).convert("RGB")
    return img.resize((img.width * 3, img.height * 3), Image.LANCZOS)


# 10 разных снимков
for n, p in enumerate(pick[:10]):
    save(big(p), f"IMG_2025{n + 1:02d}10_120000.jpg", f"2025:{n % 12 + 1:02d}:{n + 10} 12:00:00")
# 3 серии: тот же кадр со сдвигом на 2-4 %, через 2 секунды
for s, p in enumerate(pick[10:13]):
    img = big(p)
    w, h = img.size
    for k in range(3):
        dx, dy = int(w * 0.02 * k), int(h * 0.015 * k)
        frame = img.crop((dx, dy, dx + int(w * 0.94), dy + int(h * 0.94)))
        save(frame, f"IMG_20251{s}05_1500{k * 2:02d}_{k}.jpg", f"2025:1{s}:05 15:00:{k * 2:02d}")
# 3 сжатые копии первых снимков (как пересланные в мессенджере)
for n in range(3):
    img = big(pick[n])
    save(img.resize((img.width * 2 // 3, img.height * 2 // 3)), f"IMG-2025{n + 2:02d}20-WA000{n}.jpg",
         f"2025:{n + 2:02d}:20 09:00:00", quality=60)
# Скриншоты
for n in range(4):
    img = Image.new("RGB", (1080, 2400), (245, 245, 250))
    d = ImageDraw.Draw(img)
    rnd = random.Random(100 + n)
    for y in range(300, 2200, 170):
        x = rnd.choice((60, 380))
        d.rounded_rectangle((x, y, x + rnd.randrange(300, 640), y + 130), 40, fill=(90, 150, 250) if x > 60 else (220, 220, 226))
    name = f"Screenshot_2026-{10 + n // 2}-1{n}-12-00-0{n}.png"
    img.save(out / "Screenshots" / name)
    dates["Screenshots/" + name] = f"2026:{10 + n // 2}:1{n} 12:00:0{n}"
# Даты для touch на телефоне
with open(out / "dates.txt", "w") as f:
    for k, v in dates.items():
        f.write(f"{k} {v.replace(':', '', 2).replace(' ', '').replace(':', '')}\n")
print(len(dates), "файлов")
