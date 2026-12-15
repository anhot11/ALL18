#!/usr/bin/env python3
"""Drive the All18 app on an Android emulator and capture screenshots/logs.

Usage: emulator_smoke.py <apk_path> <output_dir>
Requires adb on PATH (provided by reactivecircus/android-emulator-runner).
"""
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.all18.nativeapp"
ACTIVITY = f"{PKG}/.MainActivity"


def adb(*args, capture=True, timeout=60):
    cmd = ["adb"] + list(args)
    proc = subprocess.run(cmd, capture_output=capture, timeout=timeout)
    if capture:
        return proc.stdout.decode("utf-8", "ignore")
    return ""


def shell(*args, timeout=60):
    return adb("shell", *args, timeout=timeout)


def screenshot(path):
    with open(path, "wb") as f:
        proc = subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=60)
    return proc.returncode == 0 and os.path.getsize(path) > 1000


def dump_ui(out_dir, name):
    shell("uiautomator", "dump", "/sdcard/ui.xml")
    local = os.path.join(out_dir, f"{name}.xml")
    adb("pull", "/sdcard/ui.xml", local)
    return local


def parse_nodes(xml_path):
    try:
        tree = ET.parse(xml_path)
    except Exception:
        return []
    nodes = []
    for el in tree.iter("node"):
        bounds = el.attrib.get("bounds", "")
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        nodes.append({
            "text": el.attrib.get("text", ""),
            "desc": el.attrib.get("content-desc", ""),
            "cls": el.attrib.get("class", ""),
            "clickable": el.attrib.get("clickable", "false") == "true",
            "enabled": el.attrib.get("enabled", "true") == "true",
            "cx": (x1 + x2) // 2,
            "cy": (y1 + y2) // 2,
            "x1": x1, "y1": y1, "x2": x2, "y2": y2,
        })
    return nodes


def tap_node(node):
    shell("input", "tap", str(node["cx"]), str(node["cy"]))


def find_node(nodes, *, desc=None, text=None, contains=None, cls=None):
    for n in nodes:
        if desc is not None and n["desc"] == desc:
            return n
        if text is not None and n["text"] == text:
            return n
        if contains is not None and contains.lower() in (n["text"] + " " + n["desc"]).lower():
            return n
        if cls is not None and n["cls"] == cls:
            return n
    return None


def find_clickable_text(nodes, text):
    matches = [n for n in nodes if n["text"] == text]
    for n in matches:
        if n.get("clickable"):
            return n
    return matches[-1] if matches else None


def open_settings_and_tap(out_dir, option_text):
    xml = dump_ui(out_dir, "disguise-nav")
    nodes = parse_nodes(xml)
    profile = find_node(nodes, desc="Perfil")
    if profile is not None:
        tap_node(profile)
        time.sleep(4)
    xml = dump_ui(out_dir, "disguise-nav")
    nodes = parse_nodes(xml)
    settings = find_node(nodes, desc="Ajustes")
    if settings is None:
        return False
    tap_node(settings)
    time.sleep(3)
    for _ in range(5):
        xml = dump_ui(out_dir, "disguise-settings")
        nodes = parse_nodes(xml)
        node = find_node(nodes, text=option_text)
        if node is not None:
            tap_node(node)
            time.sleep(2)
            return True
        shell("input", "swipe", "540", "1800", "540", "700", "300")
        time.sleep(2)
    return False


def relaunch_app():
    shell("am", "force-stop", PKG)
    time.sleep(1)
    shell("am", "start", "-W", "-n", ACTIVITY)
    time.sleep(6)


def main():
    if len(sys.argv) < 3:
        print("usage: emulator_smoke.py <apk> <out_dir>")
        return 2
    apk, out_dir = sys.argv[1], sys.argv[2]
    os.makedirs(out_dir, exist_ok=True)
    report = {"steps": [], "crashes": [], "ok": False}

    print(adb("install", "-r", apk, timeout=180))
    shell("logcat", "-c")
    shell("am", "start", "-W", "-n", ACTIVITY)
    time.sleep(15)

    steps = [
        ("01-alltube", None, "all"),
        ("02-tiktok", "TikTok", None),
        ("03-xfeed", "𝕏", None),
        ("04-vault", "Vault", None),
        ("05-profile", "Perfil", None),
    ]
    for name, desc, text in steps:
        if desc or text:
            xml = dump_ui(out_dir, name)
            nodes = parse_nodes(xml)
            node = find_node(nodes, desc=desc) if desc else find_node(nodes, text=text)
            if node is None:
                # Fallback: tap bottom navigation by position (5 equal slots).
                size = shell("wm", "size")
                m = re.search(r"(\d+)x(\d+)", size)
                w, h = (int(m.group(1)), int(m.group(2))) if m else (1080, 2400)
                slot = {"TikTok": 1, "𝕏": 2, "Vault": 3, "Perfil": 4, "all": 0}.get(desc or text, 0)
                shell("input", "tap", str(int(w * (slot + 0.5) / 5)), str(int(h * 0.96)))
                print(f"[nav] {name}: fallback tap slot {slot}")
            else:
                tap_node(node)
                print(f"[nav] {name}: tapped {node['desc'] or node['text']}")
        time.sleep(10)
        png = os.path.join(out_dir, f"{name}.png")
        ok = screenshot(png)
        xml = dump_ui(out_dir, name)
        nodes = parse_nodes(xml)
        texts = [n["text"] for n in nodes if n["text"]][:12]
        report["steps"].append({"name": name, "screenshot": ok, "texts": texts})
        print(f"[step] {name} screenshot={ok} texts={texts[:5]}")

    # Vault end-to-end test: go to AllTube, open the first video, download it, then open Vault.
    xml = dump_ui(out_dir, "06-vault-before")
    nodes = parse_nodes(xml)
    all_tab = find_node(nodes, text="all")
    if all_tab is not None:
        tap_node(all_tab)
        time.sleep(6)
        xml = dump_ui(out_dir, "06-vault-before")
        nodes = parse_nodes(xml)
    source_chip = find_node(nodes, text="SunPorno")
    if source_chip is not None:
        tap_node(source_chip)
        time.sleep(8)
        xml = dump_ui(out_dir, "06-vault-before")
        nodes = parse_nodes(xml)
    video_node = None
    for n in nodes:
        if "vistas" in n["text"].lower() or "views" in n["text"].lower():
            video_node = n
            break
    if video_node is None:
        for n in nodes:
            if len(n["text"]) > 18 and n["cls"] == "android.widget.TextView":
                video_node = n
                break
    vault_downloaded = False
    if video_node is not None:
        tap_node(video_node)
        time.sleep(12)
        xml = dump_ui(out_dir, "06-vault-before")
        nodes = parse_nodes(xml)
        dl = None
        for _ in range(12):
            xml = dump_ui(out_dir, "06-vault-before")
            nodes = parse_nodes(xml)
            candidate = find_node(nodes, desc="Descargar")
            if candidate is not None and candidate.get("enabled", True):
                dl = candidate
                break
            time.sleep(3)
        if dl is not None:
            tap_node(dl)
            print("[vault] download tapped")
        else:
            print("[vault] download button not found or disabled")
        time.sleep(3)
        shell("input", "keyevent", "4")  # back to AllTube (download continues in background)
        time.sleep(3)
        xml = dump_ui(out_dir, "06-vault-before")
        nodes = parse_nodes(xml)
        vault_tab = find_node(nodes, desc="Vault")
        if vault_tab is not None:
            tap_node(vault_tab)
            time.sleep(5)
        # Wait for the background download to appear in the Vault list.
        for _ in range(36):
            xml = dump_ui(out_dir, "06-vault-progress")
            nodes = parse_nodes(xml)
            texts_now = [n["text"] for n in nodes if n["text"]]
            if any("Videos (1)" in t or "Videos (2)" in t for t in texts_now):
                vault_downloaded = True
                break
            time.sleep(5)
        ok = screenshot(os.path.join(out_dir, "06-vault.png"))
        xml = dump_ui(out_dir, "06-vault")
        nodes = parse_nodes(xml)
        texts = [n["text"] for n in nodes if n["text"]][:12]
        report["steps"].append({"name": "06-vault", "screenshot": ok, "texts": texts, "downloaded": vault_downloaded})
        print(f"[vault] screenshot={ok} downloaded={vault_downloaded} texts={texts[:5]}")
    else:
        print("[vault] no video card found")

    # AllTube search test: go back to AllTube, open search, type a query and submit.
    xml = dump_ui(out_dir, "07-alltube-search-before")
    nodes = parse_nodes(xml)
    all_node = find_node(nodes, text="all")
    if all_node is not None:
        tap_node(all_node)
        time.sleep(4)
        xml = dump_ui(out_dir, "07-alltube-search-before")
        nodes = parse_nodes(xml)
    search_icon = find_node(nodes, desc="Buscar")
    if search_icon is not None:
        tap_node(search_icon)
        time.sleep(2)
        xml = dump_ui(out_dir, "07-alltube-search-before")
        nodes = parse_nodes(xml)
        field = find_node(nodes, contains="Buscar en")
        if field is None:
            field = find_node(nodes, cls="android.widget.EditText")
        if field is not None:
            tap_node(field)
        else:
            size = shell("wm", "size")
            m = re.search(r"(\d+)x(\d+)", size)
            w, h = (int(m.group(1)), int(m.group(2))) if m else (1080, 2400)
            shell("input", "tap", str(w // 2), str(int(h * 0.12)))
        time.sleep(1)
        shell("input", "text", "pov")
        shell("input", "keyevent", "66")
        time.sleep(10)
        ok = screenshot(os.path.join(out_dir, "07-alltube-search.png"))
        xml = dump_ui(out_dir, "07-alltube-search")
        nodes = parse_nodes(xml)
        texts = [n["text"] for n in nodes if n["text"]][:12]
        report["steps"].append({"name": "07-alltube-search", "screenshot": ok, "texts": texts})
        print(f"[search] alltube query typed screenshot={ok} texts={texts[:5]}")
    else:
        print("[search] AllTube search icon not found")

    # Disguise test: Calculator icon/screen -> press 0 to enter All18.
    disguise_report = {}
    if open_settings_and_tap(out_dir, "Calculadora"):
        relaunch_app()
        ok = screenshot(os.path.join(out_dir, "08-calculator-disguise.png"))
        xml = dump_ui(out_dir, "08-calculator-disguise")
        nodes = parse_nodes(xml)
        texts = [n["text"] for n in nodes if n["text"]][:12]
        zero = find_clickable_text(nodes, "0")
        entered = False
        if zero is not None:
            tap_node(zero)
            time.sleep(5)
            xml = dump_ui(out_dir, "09-calculator-entered")
            nodes2 = parse_nodes(xml)
            entered = find_node(nodes2, text="all") is not None or find_node(nodes2, desc="Vault") is not None
            screenshot(os.path.join(out_dir, "09-calculator-entered.png"))
        disguise_report["calculator"] = {"screenshot": ok, "texts": texts, "entered": entered}
        print(f"[disguise] calculator screenshot={ok} entered={entered} texts={texts[:5]}")
    else:
        print("[disguise] calculator option not found")

    # Disguise test: Note icon/screen -> press + to enter All18.
    if open_settings_and_tap(out_dir, "Nota de texto"):
        relaunch_app()
        ok = screenshot(os.path.join(out_dir, "10-note-disguise.png"))
        xml = dump_ui(out_dir, "10-note-disguise")
        nodes = parse_nodes(xml)
        texts = [n["text"] for n in nodes if n["text"]][:12]
        plus = find_node(nodes, desc="Agregar nota")
        if plus is None:
            plus = find_clickable_text(nodes, "+")
        entered = False
        if plus is not None:
            tap_node(plus)
            time.sleep(5)
            xml = dump_ui(out_dir, "11-note-entered")
            nodes2 = parse_nodes(xml)
            entered = find_node(nodes2, text="all") is not None or find_node(nodes2, desc="Vault") is not None
            screenshot(os.path.join(out_dir, "11-note-entered.png"))
        disguise_report["note"] = {"screenshot": ok, "texts": texts, "entered": entered}
        print(f"[disguise] note screenshot={ok} entered={entered} texts={texts[:5]}")
    else:
        print("[disguise] note option not found")

    # Restore normal icon for future launches.
    open_settings_and_tap(out_dir, "Normal (All18)")
    report["disguise"] = disguise_report

    logcat = adb("logcat", "-d", "-v", "time")
    with open(os.path.join(out_dir, "logcat.txt"), "w", encoding="utf-8") as f:
        f.write(logcat)
    crashes = [line for line in logcat.splitlines() if "FATAL EXCEPTION" in line or f"Process: {PKG}" in line]
    report["crashes"] = crashes
    disguise_ok = all(v.get("entered") for v in disguise_report.values()) if disguise_report else False
    report["ok"] = len(crashes) == 0 and all(s.get("screenshot") for s in report["steps"]) and disguise_ok

    with open(os.path.join(out_dir, "emulator-report.json"), "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2, ensure_ascii=False)
    print(json.dumps({"ok": report["ok"], "crashes": crashes}, ensure_ascii=False))
    return 0 if report["ok"] else 1


if __name__ == "__main__":
    sys.exit(main())
