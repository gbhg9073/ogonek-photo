"""Пейзажи из игры «Огонёк» под экран телефона: вырезка + дорисовка деталей в ComfyUI.

python -X utf8 tools/make_places.py [ключ ...]
Нужен запущенный ComfyUI (http://127.0.0.1:8188).
"""
import random
import shutil
import sys
from pathlib import Path

sys.path.insert(0, r"C:\AI\scripts")
from pipeline import COMFY, kf_graph, run  # noqa: E402

W, H = 1280, 1024
STYLE = ("painterly fantasy landscape, luminous digital matte painting, soft volumetric light, layered depth, "
         "crisp fine details, no characters, no people, no animals, no text, no frame")
# глава: (центр вырезки по ширине 0..1, тёплый вариант, зимний вариант)
PLACES = {
    "ch1": (.50, "misty pine forest valley at sunrise, golden god rays, blooming meadows, warm spring morning",
            "pine forest valley in winter, snow and hoarfrost, cold pale blue light"),
    "ch3": (.50, "rolling hills with old wooden windmills at golden sunset, wheat fields, huge orange sun",
            "rolling hills with old wooden windmills buried in snow at cold dusk, grey blue sky"),
    "ch6": (.62, "calm northern sea at pink sunrise, small green islands with pink flowers, melting iceberg",
            "frozen northern sea, icebergs and ice floes, cold blue violet light"),
    "ch7": (.50, "cozy northern town at evening, all windows glowing warm, snow on roofs, violet sky",
            "sleeping northern town in blue winter dusk, dark windows, snow"),
    "ch8": (.43, "red and white lighthouse on a cliff at golden pink sunrise, calm sea",
            "lighthouse on a cliff in a snowstorm, unlit lamp, cold grey blue light"),
    "ch13": (.40, "wide river valley at pink and gold sunrise, melting snow, distant mountain",
             "wide snowy river valley before dawn, frozen river, cold blue light"),
    "ch15": (.70, "town of floating islands above golden clouds, little houses with warm windows, windmills, glowing sky lanterns",
             "town of floating islands covered with snow, grey blue overcast sky, dark windows"),
    "ch16": (.32, "snowy summit high in the night sky, milky way, warm golden light on the peak, tiny warm lights in the valley",
             "mountain summit under a dark cold night sky, deep blue, no lights"),
}

source = COMFY / "output" / "ogonek"
inbox = COMFY / "input" / "photosweep"
inbox.mkdir(parents=True, exist_ok=True)

from PIL import Image  # noqa: E402

for key in sys.argv[1:] or PLACES:
    centre, warm, cold = PLACES[key]
    seed = random.randint(0, 2**31)
    for kind, prompt, denoise in (("warm", warm, .42), ("cold", cold, .55)):
        found = sorted(source.glob(f"bg_{key}_{kind}_*.png"), key=lambda p: p.stat().st_mtime)[-1]
        image = Image.open(found).convert("RGB")
        w = round(image.height * W / H)
        x = max(0, min(image.width - w, round(image.width * centre - w / 2)))
        name = f"{key}_{kind}.png"
        image.crop((x, 0, x + w, image.height)).resize((W, H), Image.LANCZOS).save(inbox / name)
        graph = kf_graph(prompt + ", " + STYLE, f"photosweep/{key}_{kind}", W, H, seed)
        graph["11"] = {"class_type": "LoadImage", "inputs": {"image": f"photosweep/{name}"}}
        graph["12"] = {"class_type": "VAEEncode", "inputs": {"pixels": ["11", 0], "vae": ["3", 0]}}
        graph["8"]["inputs"]["latent_image"] = ["12", 0]
        graph["8"]["inputs"]["denoise"] = denoise
        del graph["7"]
        run(graph, f"{key} {kind}")
print("готово")

