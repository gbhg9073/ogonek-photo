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


for n in range(8):
    scene(n).save(out / f"photo{n}.jpg", quality=92)
for n in range(3):
    scene(n, shift=12).save(out / f"similar{n}.jpg", quality=92)   # чуть сдвинутый кадр
    scene(n).resize((800, 600)).save(out / f"copy{n}.jpg", quality=60)  # сжатая копия
