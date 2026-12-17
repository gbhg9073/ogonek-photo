"""Картинки для прототипа preview/index.html. Вместо личных фото - пейзажи из «Огонька»."""
from pathlib import Path

from PIL import Image

root = Path(__file__).resolve().parent.parent
game = Path(r"C:\AI\ComfyUI_windows_portable\ComfyUI\output\ogonek")
out = root / "preview/img"
out.mkdir(parents=True, exist_ok=True)
for n in range(1, 9):
    im = Image.open(root / f"App/Assets.xcassets/place{n}.imageset/art.jpg")
    im.resize((1000, 800), Image.LANCZOS).save(out / f"place{n}.jpg", quality=84)
names = ["bg_ch4_warm", "bg_ch9_warm", "cs1_warm", "cs20_warm", "cs23_warm", "cs5_warm",
         "cs19_warm", "cs31_warm", "cs7_warm", "bg_ch10_warm", "bg_ch5_warm", "cs33_warm"]
for n, name in enumerate(names, 1):
    im = Image.open(sorted(game.glob(name + "_0*.png"))[0]).convert("RGB")
    w = min(im.width, round(im.height * 1.1))
    x = (im.width - w) // 2
    im.crop((x, 0, x + w, im.height)).save(out / f"s{n}.jpg", quality=84)
print(sum(p.stat().st_size for p in out.iterdir()) // 1024, "КБ")
