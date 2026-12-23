"""Package a tested APK and real Compose renders for local review."""
import argparse
from pathlib import Path
import hashlib
import re
import shutil
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw, ImageFont

root = Path(__file__).resolve().parents[1]
arguments = argparse.ArgumentParser()
arguments.add_argument("--variant", choices=("performance", "debug"), default="performance")
variant = arguments.parse_args().variant
build = root / "app/build"
version = re.search(r'versionName = "([^"]+)"', (root / "app/build.gradle.kts").read_text()).group(1)
artifacts = root / "artifacts"
screens = artifacts / version / "screenshots"
screens.mkdir(parents=True, exist_ok=True)
reports = sorted((build / "test-results/testDebugUnitTest").glob("TEST-*.xml"))
tests = 0
assert reports, "Run the complete unit-test suite before packaging"
completed_suites = set()
for report in reports:
    suite = ET.parse(report).getroot()
    assert int(suite.get("failures", 0)) == 0 and int(suite.get("errors", 0)) == 0, report
    assert int(suite.get("skipped", 0)) == 0, report
    completed_suites.add(suite.get("name"))
    tests += int(suite.get("tests", 0))
test_sources = root / "app/src/test/java"
expected_suites = {".".join(source.relative_to(test_sources).with_suffix("").parts)
                   for source in test_sources.rglob("*Test.kt")}
assert expected_suites <= completed_suites, f"Run all tests before packaging; missing: {sorted(expected_suites - completed_suites)}"
lint = ET.parse(build / f"reports/lint-results-{variant}.xml").getroot()
assert not any(i.get("severity") in {"Error", "Fatal"} for i in lint), "Lint must pass"
apk = artifacts / f"cudbox-android-{version}.apk"
shutil.copy2(build / f"outputs/apk/{variant}/app-{variant}.apk", apk)
digest = hashlib.sha256(apk.read_bytes()).hexdigest()
(artifacts / version / "SHA256SUMS.txt").write_text(f"{digest}  ../{apk.name}\n", encoding="utf-8")
for shot in (build / "reports/screenshots").glob("*.png"):
    shutil.copy2(shot, screens / shot.name)

selected = [("phone-overview", "Обзор"), ("phone-overview-dark", "Обзор · тёмная"), ("phone-files", "Проводник"),
            ("phone-photos", "Галерея"), ("phone-albums", "Альбомы"), ("phone-selection", "Выбор файлов"),
            ("phone-sync", "Синхронизация"), ("phone-dark", "Тёмная тема"), ("phone-profile", "Профиль"),
            ("phone-settings", "Настройки"), ("phone-account", "Аккаунт"), ("phone-spaces", "Пространства"),
            ("phone-appearance", "Оформление"), ("phone-storage", "Распределение места")]
width, gap, margin, top = 235, 16, 24, 86
height = round(width * 915 / 412)
preview = Image.new("RGB", (margin * 2 + len(selected) * width + (len(selected) - 1) * gap, top + height + 52), "#eaeaea")
draw = ImageDraw.Draw(preview)
font_path = root / "app/src/main/res/font/misans_regular.ttf"
title = ImageFont.truetype(str(font_path), 25)
caption = ImageFont.truetype(str(font_path), 15)
draw.text((margin, 14), f"CudBox / Android {version}", fill="#191919", font=title)
draw.text((margin, 49), "Нативные экраны · тестовые данные · светлая и тёмная темы", fill="#666666", font=caption)
for index, (name, label) in enumerate(selected):
    shot = Image.open(screens / f"{name}.png").convert("RGB")
    shot.thumbnail((width, height), Image.Resampling.LANCZOS)
    x = margin + index * (width + gap)
    preview.paste(shot, (x, top))
    draw.text((x, top + height + 12), label, font=caption, fill="#191919")
preview.save(artifacts / version / "design-preview.png", optimize=True)

# Compare native renders at the same size, with the same fixture catalogue.
old = artifacts / "0.2.0/screenshots/phone-files.png"
if old.exists() and version != "0.2.0":
    comparison = Image.new("RGB", (840, 980), "#eaeaea")
    compare_draw = ImageDraw.Draw(comparison)
    compare_draw.text((24, 18), "CudBox / Проводник", font=title, fill="#191919")
    for x, path, label in ((24, old, "0.2 — предыдущая версия"), (430, screens / "phone-files.png", f"{version} — новая компоновка")):
        frame = Image.open(path).convert("RGB")
        frame.thumbnail((386, 856), Image.Resampling.LANCZOS)
        comparison.paste(frame, (x, 70))
        compare_draw.text((x, 940), label, font=caption, fill="#191919")
    comparison.save(artifacts / version / "before-after.png", optimize=True)
print(f"APK: {apk}")
print(f"Variant: {variant}")
print(f"Bytes: {apk.stat().st_size}")
print(f"SHA-256: {digest}")
print(f"Tests: {tests}; lint warnings: {sum(i.get('severity') == 'Warning' for i in lint)}")
print(f"Preview: {artifacts / version / 'design-preview.png'}")
