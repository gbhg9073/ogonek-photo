"""Рисует учебные картинки для проверки программы в симуляторе."""
import random
import sys
from pathlib import Path

from PIL import Image, ImageDraw

out = Path(sys.argv[1])
out.mkdir(parents=True, exist_ok=True)


def scene(seed, shift=0):
    rnd = random.Random(seed)
    img = Image.new("RGB", (1200, 900), tuple(rnd.randrange(60, 220) for _ in range(3)))
    draw = ImageDraw.Draw(img)
    for _ in range(14):
        x, y, r = rnd.randrange(1200) + shift, rnd.randrange(900), rnd.randrange(40, 220)
        draw.ellipse((x - r, y - r, x + r, y + r), fill=tuple(rnd.randrange(256) for _ in range(3)))
    return img


def meta(date, comment=None):
    """Дата съёмки и, для скриншотов, пометка в EXIF."""
    exif = Image.Exif()
    exif[0x8769] = {0x9003: date} | ({0x9286: b"ASCII\0\0\0" + comment} if comment else {})
    # Pillow пишет пометке тип BYTE, а по стандарту нужен UNDEFINED: иначе iOS её не читает.
    return exif.tobytes().replace(b"\x92\x86\x00\x01", b"\x92\x86\x00\x07")


# Снимки с копиями и сериями датированы 2025 годом: тест удаления берёт самые свежие и их не тронет.
for n in range(8):
    extra = {"exif": meta(f"2025:0{n + 3}:10 12:00:00")} if n < 3 else {}
    scene(n).save(out / f"photo{n}.jpg", quality=92, **extra)
for n in range(3):
    scene(n, shift=12).save(out / f"similar{n}.jpg", quality=92, exif=meta(f"2025:0{n + 3}:10 12:00:05"))  # чуть сдвинутый кадр
    scene(n).resize((800, 600)).save(out / f"copy{n}.jpg", quality=60, exif=meta(f"2025:0{n + 3}:12 09:00:00"))  # сжатая копия

# Скриншоты: iOS узнаёт их по пометке в EXIF.
for n in range(4):
    img = Image.new("RGB", (1320, 2868), (245, 245, 250))
    draw = ImageDraw.Draw(img)
    rnd = random.Random(100 + n)
    for y in range(300, 2700, 170):
        x = rnd.choice((60, 420))
        draw.rounded_rectangle((x, y, x + rnd.randrange(400, 840), y + 130), 40, fill=(90, 150, 250) if x > 60 else (220, 220, 226))
    img.save(out / f"screen{n}.png", exif=meta(f"2026:{10 + n // 2}:1{n} 12:00:00", b"Screenshot"))
