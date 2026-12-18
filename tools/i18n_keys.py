"""Собирает все русские строки из кода Android и iPhone и сверяет переводы.

python tools/i18n_keys.py          — пишет i18n/_keys.json и печатает, чего не хватает в переводах;
python tools/i18n_keys.py --copy   — ещё и раскладывает переводы в Android (assets) и iPhone (App/i18n).

Ключ перевода — русский текст. Формы числа: ключ "{0} файл|{0} файла|{0} файлов",
перевод — объект {"one": "{0} file", "other": "{0} files"}.
"""
import glob
import json
import os
import re
import shutil
import sys

sys.path.insert(0, os.path.dirname(__file__))
from i18n_wrap import CYR, IDENT_BEFORE, Lexer, skip_char  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
KOTLIN = glob.glob(os.path.join(ROOT, 'android/app/src/main/java/com/photosweep/app/*.kt'))
SWIFT = glob.glob(os.path.join(ROOT, 'App/*.swift'))
I18N = os.path.join(ROOT, 'i18n')


def unescape(s, lang):
    def rep(m):
        e = m.group(1)
        if e.startswith('u{'):
            return chr(int(e[2:-1], 16))
        if e.startswith('u'):
            return chr(int(e[1:], 16))
        return {'n': '\n', 't': '\t', 'r': '\r'}.get(e, e)
    return re.sub(r'\\(u\{[0-9a-fA-F]+\}|u[0-9a-fA-F]{4}|.)', rep, s)


def literals(src, lex):
    """Все строки файла (и вложенные в шаблоны) с именем вызова, в который они переданы."""
    out, i, stack, n = [], 0, [], len(src)
    while i < n:
        c = src[i]
        if src.startswith('//', i):
            j = src.find('\n', i)
            i = n if j < 0 else j
            continue
        if src.startswith('/*', i):
            i = src.index('*/', i) + 2
            continue
        if src.startswith('"""', i):
            i = src.index('"""', i + 3) + 3
            continue
        if c == "'" and lex.lang == 'kotlin':
            i = skip_char(src, i)
            continue
        if c == '"':
            parts, j = lex.string(src, i)
            while True:
                m = re.match(r'\s*\+\s*"(?!"")', src[j:])
                if not m:
                    break
                more, j = lex.string(src, j + m.end() - 1)
                parts += more
            caller = stack[-1] if stack else None
            out.append((caller, parts, i))
            for kind, s in parts:
                if kind == 'expr':
                    out += literals(s, lex)
            i = j
            continue
        if c in '([{':
            m = IDENT_BEFORE.search(src[max(0, i - 60):i])
            stack.append(m.group(1).split('.')[-1] if (m and c == '(') else None)
        elif c in ')]}' and stack:
            stack.pop()
        i += 1
    return out


def collect():
    keys, plurals, warnings = {}, set(), []
    for files, lang in ((KOTLIN, 'kotlin'), (SWIFT, 'swift')):
        lex = Lexer(lang)
        for f in files:
            src = open(f, encoding='utf-8').read()
            found = literals(src, lex)
            # plural(n, "файл", "файла", "файлов"): три строки подряд в одном вызове.
            pl = [x for x in found if x[0] == 'plural']
            for k in range(0, len(pl) - 2):
                a, b, c = pl[k:k + 3]
                if src[a[2]:c[2]].count('"') == 4 and all(len(p[1]) == 1 for p in (a, b, c)):
                    forms = [unescape(p[1][0][1], lang) for p in (a, b, c)]
                    if all(CYR.search(x) for x in forms):
                        plurals.add('{0} %s|{0} %s|{0} %s' % tuple(forms))
            for caller, parts, pos in found:
                if caller in ('plural', 'replace', 'replacingOccurrences', 'Language'):
                    continue
                text = ''.join(s for kind, s in parts if kind == 'text')
                if not CYR.search(text):
                    continue
                if any(kind == 'expr' for kind, _ in parts):
                    line = src.count('\n', 0, pos) + 1
                    warnings.append('%s:%d строка с подстановкой без t(): %s' % (os.path.basename(f), line, text[:50]))
                    continue
                key = unescape(text, lang)
                keys.setdefault(key, set()).add(os.path.basename(f))
    return keys, plurals, warnings


def build_sources():
    """i18n/src/<язык>.txt («номер<TAB>перевод», формы числа «one=...|other=...») → i18n/<язык>.json."""
    keys_path = os.path.join(I18N, 'src', 'keys.txt')
    if not os.path.exists(keys_path):
        return
    keys = {}
    for line in open(keys_path, encoding='utf-8'):
        n, k = line.rstrip('\n').split('\t', 1)
        keys[int(n)] = k
    for path in sorted(glob.glob(os.path.join(I18N, 'src', '[a-z][a-z].txt'))):
        code = os.path.basename(path)[:2]
        table = {}
        for no, line in enumerate(open(path, encoding='utf-8'), 1):
            line = line.rstrip('\n')
            if not line.strip() or line.startswith('#'):
                continue
            n, text = line.split('\t', 1)
            key = keys[int(n)]
            if '|' in key and key.count('{0}') == 3:
                forms = dict(part.split('=', 1) for part in text.split('|'))
                table[key] = forms
            else:
                table[key] = text
        with open(os.path.join(I18N, code + '.json'), 'w', encoding='utf-8', newline='\n') as f:
            json.dump(table, f, ensure_ascii=False, indent=0, sort_keys=True)


def main():
    build_sources()
    keys, plurals, warnings = collect()
    for w in warnings:
        print('ВНИМАНИЕ', w)
    os.makedirs(I18N, exist_ok=True)
    allkeys = sorted(keys) + sorted(plurals)
    with open(os.path.join(I18N, '_keys.json'), 'w', encoding='utf-8') as f:
        json.dump({'strings': sorted(keys), 'plurals': sorted(plurals)}, f, ensure_ascii=False, indent=1)
    print('строк:', len(keys), 'форм числа:', len(plurals))
    total_missing = 0
    for path in sorted(glob.glob(os.path.join(I18N, '[a-z][a-z].json'))):
        code = os.path.basename(path)[:2]
        table = json.load(open(path, encoding='utf-8'))
        missing = [k for k in allkeys if k not in table]
        extra = [k for k in table if k not in allkeys]
        bad = []
        for k, v in table.items():
            want = set(re.findall(r'\{\d\}', k.split('|')[0]))
            # в формах zero/one/two число можно писать словом («ملف واحد»)
            vals = ([x for c, x in v.items() if c not in ('zero', 'one', 'two')]
                    if isinstance(v, dict) else [v])
            for x in vals:
                if set(re.findall(r'\{\d\}', x)) != want:
                    bad.append(k)
        total_missing += len(missing)
        print('%s: нет %d, лишних %d, неверные {n}: %d' % (code, len(missing), len(extra), len(bad)))
        for k in missing[:5]:
            print('   нет:', k[:80])
        for k in bad[:5]:
            print('   {n}:', k[:80])
    if '--copy' in sys.argv:
        for dst in (os.path.join(ROOT, 'android/app/src/main/assets/i18n'), os.path.join(ROOT, 'App/i18n')):
            os.makedirs(dst, exist_ok=True)
            for old in glob.glob(os.path.join(dst, '*.json')):
                os.remove(old)
            for path in glob.glob(os.path.join(I18N, '[a-z][a-z].json')):
                shutil.copy(path, dst)
        print('переводы разложены')


if __name__ == '__main__':
    main()
