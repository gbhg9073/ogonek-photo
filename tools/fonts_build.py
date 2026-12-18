"""Сборка шрифтов Onest и Unbounded для обеих программ.

Источник: переменные шрифты Google Fonts (OFL) Onest.ttf и Unbounded.ttf.
python -X utf8 -I tools/fonts_build.py <папка с Onest.ttf и Unbounded.ttf>

Из переменного шрифта делаются отдельные начертания, в них оставляются буквы,
которые нужны языкам программы (кириллица, латиница с расширенной A — польский,
турецкий, французский), и каждому начертанию даётся своё имя PostScript
(iOS различает шрифты по нему).
Результат: android/app/src/main/res/font/onest_400.ttf … и App/Fonts/Onest-Regular.ttf …
Буквы китайского, японского, корейского, арабского и хинди берутся из системных шрифтов.
"""
import os
import sys

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = sys.argv[1]
NAMES = {400: 'Regular', 500: 'Medium', 600: 'SemiBold', 700: 'Bold'}
FAMILIES = [('Onest', [400, 500, 600, 700]), ('Unbounded', [500, 600])]

RANGES = [
    (0x20, 0x7E), (0xA0, 0x17F),        # латиница, Latin-1, Latin Extended-A
    (0x218, 0x21B),                     # румынские Ș ț на будущее
    (0x400, 0x45F), (0x490, 0x491),     # кириллица, Ґ ґ
    (0x2000, 0x206F),                   # пробелы, тире, кавычки, многоточие
    (0x20AC, 0x20AC), (0x2116, 0x2116),
    (0x2190, 0x2193),                   # стрелки
    (0x2212, 0x2212),
]


def unicodes():
    out = []
    for a, b in RANGES:
        out.extend(range(a, b + 1))
    return out


def build(fam, weight):
    font = TTFont(os.path.join(SRC, f'{fam}.ttf'))
    font = instancer.instantiateVariableFont(font, {'wght': weight})
    opts = subset.Options()
    opts.layout_features = ['*']
    opts.name_IDs = ['*']
    opts.notdef_outline = True
    sub = subset.Subsetter(opts)
    sub.populate(unicodes=unicodes())
    sub.subset(font)
    if 'STAT' in font:
        del font['STAT']
    style = NAMES[weight]
    name = font['name']
    name.names = [r for r in name.names if r.nameID not in (1, 2, 3, 4, 6, 16, 17, 25)]
    for nid, val in [(1, fam if style == 'Regular' else f'{fam} {style}'), (2, 'Regular'),
                     (3, f'{fam}-{style};ogonek'), (4, f'{fam} {style}'), (6, f'{fam}-{style}'),
                     (16, fam), (17, style)]:
        name.setName(val, nid, 3, 1, 0x409)
    font['OS/2'].usWeightClass = weight
    android = os.path.join(ROOT, 'android', 'app', 'src', 'main', 'res', 'font', f'{fam.lower()}_{weight}.ttf')
    ios = os.path.join(ROOT, 'App', 'Fonts', f'{fam}-{style}.ttf')
    font.save(android)
    font.save(ios)
    print(f'{fam}-{style}: {os.path.getsize(ios) // 1024} КБ')


for fam, weights in FAMILIES:
    for w in weights:
        build(fam, w)
