"""Замер порога «Похожих кадров» для Android: та же модель MediaPipe, что в программе.

Как в tools/measure.swift: серия = тот же снимок со сдвигом 3 % или с лёгким поворотом и светом;
разные = пары разных фото (в наборе много снимков одного сюжета: собаки, церкви, рыбы...).
python3 android_calibrate.py <модель.tflite> <папка с фото>
"""
import random
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageEnhance
import mediapipe as mp
from mediapipe.tasks.python import BaseOptions
from mediapipe.tasks.python.vision import ImageEmbedder, ImageEmbedderOptions

model, folder = sys.argv[1], Path(sys.argv[2])
files = sorted(p for p in folder.rglob("*") if p.suffix.lower() in (".jpg", ".jpeg", ".png"))
random.seed(7)
files = random.sample(files, min(400, len(files)))
embedder = ImageEmbedder.create_from_options(ImageEmbedderOptions(base_options=BaseOptions(model_asset_path=model), l2_normalize=True))


def thumb(img, box):
    w, h = img.size
    x, y, s = box
    part = img.crop((int(w * x), int(h * y), int(w * (x + s)), int(h * (y + s))))
    part.thumbnail((300, 300))
    return part


def emb(img):
    arr = np.asarray(img.convert("RGB"))
    return embedder.embed(mp.Image(image_format=mp.ImageFormat.SRGB, data=np.ascontiguousarray(arr))).embeddings[0]


def d(a, b):
    return 1 - ImageEmbedder.cosine_similarity(a, b)


base, series, zoom, half = [], [], [], []
for f in files:
    img = Image.open(f).convert("RGB")
    a = emb(thumb(img, (0.05, 0.05, 0.88)))
    base.append(a)
    turned = ImageEnhance.Brightness(img.rotate(1.4, resample=Image.BILINEAR)).enhance(1.06)
    series.append(d(a, emb(thumb(img, (0.08, 0.06, 0.88)))))
    series.append(d(a, emb(thumb(turned, (0.06, 0.08, 0.87)))))
    zoom.append(d(a, emb(thumb(img, (0.18, 0.12, 0.7)))))
    w, h = img.size
    half.append(d(emb(img.crop((0, int(h * .2), w // 2, int(h * .7)))), emb(img.crop((w // 2, int(h * .2), w, int(h * .7))))))
other = [d(base[i], base[j]) for i in range(len(base)) for j in range(i + 1, len(base))]
# Один сюжет (класс набора) - самые трудные «разные» пары.
cls = [f.parent.name for f in files]
same = [d(base[i], base[j]) for i in range(len(base)) for j in range(i + 1, len(base)) if cls[i] == cls[j]]

def show(name, v):
    s = np.sort(np.array(v))
    q = " ".join(f"{np.quantile(s, p):.3f}" for p in (0, .01, .05, .25, .5, .75, .95, .99, 1))
    print(f"{name:32s} n={len(s):6d} 0/1/5/25/50/75/95/99/100%: {q}")
    print(" " * 33 + "доля ближе " + " ".join(f"{t}:{(s <= t).mean():.4f}" for t in (0.05, .08, .1, .12, .15, .18, .2, .25, .3, .35)))

print("файлов", len(files))
show("серия (сдвиг 3 %, поворот)", series)
show("приближение", zoom)
show("левая и правая половина", half)
show("разные фото одного сюжета", same)
show("разные фото", other)
