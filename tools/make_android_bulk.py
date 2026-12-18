"""Большая галерея для проверки скорости: все фото папки с датами за 3 года, часть - сериями.

python3 make_android_bulk.py <папка с фото> <куда положить>
"""
import random
import sys
from datetime import datetime, timedelta
from pathlib import Path

from PIL import Image

src, out = Path(sys.argv[1]), Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)
files = sorted(src.rglob("*.JPEG"))
random.seed(11)
random.shuffle(files)
start = datetime(2023, 1, 1)
t = start
with open(out / "dates.txt", "w") as log:
    for n, f in enumerate(files):
        # Обычно между снимками часы и дни, иногда - серия через пару секунд.
        t += timedelta(seconds=random.choice([2, 3, 5]) if random.random() < 0.2 else random.randint(600, 86400))
        stamp = t.strftime("%Y:%m:%d %H:%M:%S")
        e = Image.Exif()
        e[0x8769] = {0x9003: stamp, 0x9004: stamp, 0x9011: "+03:00"}
        name = f"BULK_{n:05d}.jpg"
        Image.open(f).convert("RGB").save(out / name, quality=90, exif=e)
        log.write(f"{name} {t.strftime('%Y%m%d%H%M.%S')}\n")
print(len(files), "файлов", t)
