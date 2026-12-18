"""Оборачивает русские строки в коде в t("..."): шаблоны ${...} превращаются в {0}, {1}...

Запуск: python tools/i18n_wrap.py kotlin|swift файл... [--skip регулярное_выражение_начала_области]...
Области, которые начинаются с --skip (до парной скобки), не трогаются: там списки фраз,
их переводят в месте показа.
"""
import re
import sys

CYR = re.compile('[А-Яа-яЁё]')
IDENT_BEFORE = re.compile(r'([A-Za-z_][A-Za-z0-9_.]*)\s*$')
NO_WRAP_CALLS = {'plural', 't', 'L'}


def skip_char(src, k):
    """Kotlin/Swift: символьный литерал 'x' (в Swift не бывает)."""
    if src[k + 1] == '\\':
        return src.index("'", k + 3) + 1
    return k + 3


class Lexer:
    def __init__(self, lang):
        self.lang = lang  # kotlin | swift

    def string(self, src, i):
        """src[i] == '"'. Возвращает (части, конец). Часть: ('text', s) или ('expr', s)."""
        parts, j, buf = [], i + 1, ''
        while True:
            c = src[j]
            if c == '\\':
                if self.lang == 'swift' and src[j + 1] == '(':
                    k = self.balanced(src, j + 1, '(', ')')
                    parts.append(('text', buf)); buf = ''
                    parts.append(('expr', src[j + 2:k - 1]))
                    j = k
                    continue
                buf += src[j:j + 2]; j += 2; continue
            if c == '"':
                parts.append(('text', buf))
                return parts, j + 1
            if c == '$' and self.lang == 'kotlin':
                if src[j + 1] == '{':
                    k = self.balanced(src, j + 1, '{', '}')
                    parts.append(('text', buf)); buf = ''
                    parts.append(('expr', src[j + 2:k - 1]))
                    j = k
                    continue
                m = re.match(r'[A-Za-z_][A-Za-z0-9_]*', src[j + 1:])
                if m:
                    parts.append(('text', buf)); buf = ''
                    parts.append(('expr', m.group(0)))
                    j += 1 + len(m.group(0))
                    continue
            buf += c
            j += 1

    def balanced(self, src, k, op, cl):
        """src[k] == op. Возвращает позицию после парной cl, пропуская строки."""
        depth, k = 0, k
        while True:
            ch = src[k]
            if ch == '"':
                if src.startswith('"""', k):
                    k = src.index('"""', k + 3) + 3
                    continue
                _, k = self.string(src, k)
                continue
            if ch == "'" and self.lang == 'kotlin':
                k = skip_char(src, k)
                continue
            if src.startswith('//', k):
                k = src.index('\n', k)
                continue
            if src.startswith('/*', k):
                k = src.index('*/', k) + 2
                continue
            if ch == op:
                depth += 1
            elif ch == cl:
                depth -= 1
                if depth == 0:
                    return k + 1
            k += 1


def regions(src, lex, patterns):
    out = []
    for p in patterns:
        for m in re.finditer(p, src):
            k = m.end()
            while src[k] not in '({':
                k += 1
            end = lex.balanced(src, k, src[k], ')' if src[k] == '(' else '}')
            out.append((m.start(), end))
    return out


def transform(src, lex, skip=()):
    out, i, stack = [], 0, []
    n = len(src)
    while i < n:
        c = src[i]
        if src.startswith('//', i):
            j = src.find('\n', i)
            j = n if j < 0 else j
            out.append(src[i:j]); i = j; continue
        if src.startswith('/*', i):
            j = src.index('*/', i) + 2
            out.append(src[i:j]); i = j; continue
        if src.startswith('"""', i):
            j = src.index('"""', i + 3) + 3
            out.append(src[i:j]); i = j; continue
        if c == "'" and lex.lang == 'kotlin':
            j = skip_char(src, i)
            out.append(src[i:j]); i = j; continue
        if c == '"':
            parts, j = lex.string(src, i)
            excluded = any(a <= i < b for a, b in skip)
            caller = stack[-1] if stack else None
            text = ''.join(s for kind, s in parts if kind == 'text')
            if excluded or caller in NO_WRAP_CALLS or not CYR.search(text):
                out.append(src[i:j]); i = j; continue
            # Склеиваем "..." + "..." в одну строку, чтобы переводить фразу целиком.
            while True:
                m = re.match(r'\s*\+\s*"(?!"")', src[j:])
                if not m:
                    break
                more, j2 = lex.string(src, j + m.end() - 1)
                parts += more
                j = j2
            key, args = '', []
            for kind, s in parts:
                if kind == 'text':
                    key += s
                else:
                    key += '{%d}' % len(args)
                    args.append(transform(s, lex).strip())
            call = 't("%s"' % key + ''.join(', ' + a for a in args) + ')'
            out.append(call)
            i = j
            continue
        if c in '([{':
            m = IDENT_BEFORE.search(''.join(out[-60:]))
            name = m.group(1).split('.')[-1] if (m and c == '(') else None
            stack.append(name)
        elif c in ')]}':
            if stack:
                stack.pop()
        out.append(c)
        i += 1
    return ''.join(out)


def main():
    lang = sys.argv[1]
    args = sys.argv[2:]
    skips, files = [], []
    while args:
        a = args.pop(0)
        if a == '--skip':
            skips.append(args.pop(0))
        else:
            files.append(a)
    lex = Lexer(lang)
    for f in files:
        src = open(f, encoding='utf-8', newline='').read()
        new = transform(src, lex, regions(src, lex, skips))
        if new != src:
            open(f, 'w', encoding='utf-8', newline='').write(new)
            print('изменён', f)


if __name__ == '__main__':
    main()
