#!/usr/bin/env python3
"""Проверка «Огонька» на эмуляторе Android целиком, как это делает человек: настоящие окна Android.

Запуск в WSL2 (дистрибутив AndroidEmu), эмулятор уже запущен, учебная галерея загружена (make_android_samples.py):
    python3 android_e2e.py <путь к apk>
Шаги: доступ к фото через окно Android → копии «Лучший, 1 в корзину» ×3 → удаление → самопроверка →
корзина телефона: вернуть один файл, остальное удалить навсегда → разбор месяца свайпами → удаление.
"""
import re
import subprocess
import sys
import time

A = "/opt/android/platform-tools/adb"
APP = "com.photosweep.app"
failed = []


def adb(*args, text=True):
    return subprocess.run([A, *args], capture_output=True, text=text).stdout


def screen():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    nodes = []
    for node in re.findall(r"<node [^>]*>", adb("shell", "cat", "/sdcard/ui.xml")):
        attrs = dict(re.findall(r'([\w-]+)="([^"]*)"', node))
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", attrs.get("bounds", "[0,0][0,0]")))
        nodes.append((attrs, (x1 + x2) // 2, (y1 + y2) // 2))
    return nodes


def find(*names, wait=10):
    """Элемент по id (testTag), тексту или описанию; кнопки окон Android - по нескольким вариантам текста."""
    end = time.time() + wait
    while time.time() < end:
        for attrs, x, y in screen():
            if any(n in (attrs.get("resource-id"), attrs.get("text"), attrs.get("content-desc")) for n in names):
                return x, y
        time.sleep(0.7)
    return None


def tap(*names, wait=10):
    spot = find(*names, wait=wait)
    if not spot:
        raise SystemExit(f"Не найдено на экране: {names}")
    adb("shell", "input", "tap", str(spot[0]), str(spot[1]))
    time.sleep(1.2)


ALLOW = ("Allow", "Разрешить", "ALLOW", "РАЗРЕШИТЬ")
ALLOW_ALL = ("Allow all", "Разрешить все", "Разрешить всё", "Разрешить ко всем")


def count(where=None, trashed=False):
    args = ["shell", "content", "query", "--uri", "content://media/external/images/media", "--projection", "_id"]
    if where:
        args += ["--where", where]
    out = adb(*args)
    return 0 if "No result" in out else out.count("Row:")


def count_all():
    """Фото и видео вместе."""
    n = 0
    for kind in ("images", "video"):
        out = adb("shell", "content", "query", "--uri", f"content://media/external/{kind}/media", "--projection", "_id")
        n += 0 if "No result" in out else out.count("Row:")
    return n


def check(name, ok, detail=""):
    print(("ПРОЙДЕНО  " if ok else "ОШИБКА    ") + name + (f" ({detail})" if detail else ""))
    if not ok:
        failed.append(name)


def swipe(left):
    if left:
        adb("shell", "input", "swipe", "700", "1100", "100", "1120", "250")
    else:
        adb("shell", "input", "swipe", "300", "1100", "1000", "1100", "250")
    time.sleep(1.5)


apk = sys.argv[1]
adb("uninstall", APP)
check("установка", "Success" in adb("install", apk))
total = count()
copies = count("width=852")
check("учебная галерея на месте", total >= 26 and copies == 3, f"фото {total}, копий {copies}")

# Эмулятор иногда показывает «Pixel Launcher не отвечает»: закрыть, чтобы окно не перекрыло программу
adb("shell", "am", "broadcast", "-a", "android.intent.action.CLOSE_SYSTEM_DIALOGS")
adb("shell", "am", "start", "-n", f"{APP}/.MainActivity")
# Первый запуск: выбор языка. Сначала английский — проверить, что экран переводится, затем русский
check("экран выбора языка", find("langDone") is not None)
tap("lang_en")
check("язык меняется сразу", find("Choose a language") is not None or find("Continue") is not None)
tap("lang_ru")
tap("langDone")
# Инструкция при первом запуске: пролистать до конца
for _ in range(4):
    tap("nextGuide")
check("инструкция дошла до конца", find("Начать") is not None)
tap("nextGuide")
tap("allow")
tap(*ALLOW_ALL)
check("главный экран после доступа", find("summary") is not None)

# Настройки: Огонёк-компаньон выключается, чтобы не попадать под нажатия теста
tap("settings")
# Переключатель компаньона может оказаться ниже края экрана (в rustore выше него ещё карточка поддержки)
for _ in range(3):
    if find("buddySwitch", wait=2):
        break
    adb("shell", "input", "swipe", "540", "1800", "540", "1000", "400")
    time.sleep(1)
tap("buddySwitch")
adb("shell", "input", "keyevent", "BACK")
time.sleep(1)
check("Огонёк выключен в настройках", find("summary") is not None)

# Копии: оставить лучший в каждой из трёх групп
adb("shell", "input", "swipe", "540", "1800", "540", "600", "400")
time.sleep(1)
tap("row_copies")
time.sleep(2)
if find("startScan", wait=3):
    tap("startScan")
for _ in range(3):
    tap("keepBest", wait=60)
tap("trashBar")
tap("deleteButton")
tap(*ALLOW)
check("самопроверка после удаления", find("exact", wait=20) is not None)
check("ушли только сжатые копии", count("width=852") == 0 and count() == total - 3, f"фото {count()}")

# Корзина телефона: один вернуть, остальное навсегда
tap("Открыть корзину телефона")
time.sleep(2)
tiles = [(x, y) for attrs, x, y in screen() if attrs.get("content-desc") == "Фото"]
check("в корзине телефона три файла", len(tiles) == 3, str(len(tiles)))
adb("shell", "input", "tap", str(tiles[0][0]), str(tiles[0][1]))
time.sleep(1)
tap("restoreButton")
tap(*ALLOW)
time.sleep(2)
check("файл вернулся в галерею", count("width=852") == 1, f"копий {count('width=852')}")
tap("eraseButton")
tap(*ALLOW)
time.sleep(2)
check("корзина телефона пуста", find("Корзина телефона пуста", wait=10) is not None)
after_erase = adb("shell", "ls", "/sdcard/DCIM/Camera")
check("файлы стёрты с диска", after_erase.count("-WA") == 1, after_erase.count("-WA"))

# Месяц свайпами: влево, вправо, влево
while find("summary", wait=1) is None:
    adb("shell", "input", "keyevent", "BACK")
    time.sleep(1)
before = count_all()
# Все фото подряд: одно влево
tap("row_all")
time.sleep(2)
swipe(True)
check("все фото: отмечено свайпом", find("openTrash", wait=5) is not None)
adb("shell", "input", "keyevent", "BACK")
time.sleep(1)
tap("row_months")
tap("month")
time.sleep(3)
for left in (True, False, True):
    swipe(left)
tap("openTrash")
# В корзине касание открывает крупно; «Не удалять» возвращает одно фото
tap("trashTile")
tap("previewRestore")
time.sleep(1)
check("из корзины вернулось одно", any(a.get("text", "").startswith("Удалить 2 файла") for a, _, _ in screen()))
tap("deleteButton")
tap(*ALLOW)
check("после свайпов удалено два", find("exact", wait=20) is not None and count_all() == before - 2, f"было {before}, стало {count_all()}")

print("ИТОГ:", "всё прошло" if not failed else f"ошибок {len(failed)}: {failed}")
sys.exit(1 if failed else 0)
