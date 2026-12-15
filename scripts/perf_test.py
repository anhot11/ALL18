#!/usr/bin/env python3
"""Measure All18 startup, memory, CPU, frame stats and battery/thermal temperature on an emulator."""
import json
import os
import re
import subprocess
import sys
import time

PKG = "com.all18.nativeapp"
ACTIVITY = f"{PKG}/.MainActivity"


def adb(*args, timeout=60):
    proc = subprocess.run(["adb"] + list(args), capture_output=True, timeout=timeout)
    return proc.stdout.decode("utf-8", "ignore")


def shell(*args, timeout=60):
    return adb("shell", *args, timeout=timeout)


def parse_battery_temp(text):
    m = re.search(r"temperature:\s*(\d+)", text)
    return int(m.group(1)) / 10.0 if m else None


def parse_thermal_zones():
    out = shell("sh", "-c", "for z in /sys/class/thermal/thermal_zone*/temp; do echo $z=$(cat $z 2>/dev/null); done")
    zones = {}
    for line in out.splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            try:
                zones[os.path.basename(k)] = int(v.strip()) / 1000.0
            except ValueError:
                pass
    return zones


def parse_meminfo(text):
    # Prefer "TOTAL PSS" / "TOTAL" row from dumpsys meminfo.
    m = re.search(r"TOTAL\s+(\d+)", text)
    if m:
        return int(m.group(1))
    m = re.search(r"TOTAL PSS:\s*(\d+)", text)
    return int(m.group(1)) if m else None


def parse_cpuinfo(text):
    for line in text.splitlines():
        if PKG in line:
            m = re.search(r"([0-9.]+)%", line)
            if m:
                return float(m.group(1))
    return None


def get_cpu_pct():
    val = parse_cpuinfo(shell("dumpsys", "cpuinfo"))
    if val is not None and val > 0:
        return val
    top = shell("top", "-b", "-n", "1")
    for line in top.splitlines():
        if PKG in line:
            parts = line.split()
            for p in parts:
                if p.endswith("%"):
                    try:
                        return float(p[:-1])
                    except ValueError:
                        pass
            if len(parts) >= 9:
                try:
                    return float(parts[8])
                except ValueError:
                    pass
    return val or 0.0


def parse_thermalservice(text):
    out = []
    for m in re.finditer(r"Temperature\{mValue=([0-9.]+), mType=(\d+), mName=([^,}]+)", text):
        out.append({"name": m.group(3), "type": int(m.group(2)), "c": float(m.group(1))})
    return out


def parse_gfxinfo(text):
    out = {}
    for key, pat in [
        ("totalFrames", r"Total frames rendered:\s*(\d+)"),
        ("jankyFrames", r"Janky frames:\s*(\d+)"),
        ("p50", r"50th percentile:\s*(\d+)ms"),
        ("p90", r"90th percentile:\s*(\d+)ms"),
        ("p95", r"95th percentile:\s*(\d+)ms"),
        ("p99", r"99th percentile:\s*(\d+)ms"),
    ]:
        m = re.search(pat, text)
        if m:
            out[key] = int(m.group(1))
    return out


def sample():
    battery = shell("dumpsys", "battery")
    mem = shell("dumpsys", "meminfo", PKG)
    thermal = shell("dumpsys", "thermalservice")
    return {
        "ts": round(time.time(), 2),
        "batteryTempC": parse_battery_temp(battery),
        "thermalZonesC": parse_thermal_zones(),
        "thermalService": parse_thermalservice(thermal),
        "pssKb": parse_meminfo(mem),
        "cpuPct": get_cpu_pct(),
    }


def main():
    out_dir = sys.argv[1] if len(sys.argv) > 1 else "perf"
    os.makedirs(out_dir, exist_ok=True)
    report = {"samples": [], "startup": {}, "gfx": {}, "ok": False}

    shell("am", "force-stop", PKG)
    time.sleep(1)
    start_out = shell("am", "start", "-W", "-n", ACTIVITY)
    for key, pat in [("totalTimeMs", r"TotalTime:\s*(\d+)"), ("waitTimeMs", r"WaitTime:\s*(\d+)")]:
        m = re.search(pat, start_out)
        if m:
            report["startup"][key] = int(m.group(1))
    print("[perf] startup:", report["startup"])
    time.sleep(3)

    # Cycle through the 4 tabs while sampling every ~5s for ~45s.
    tabs = ["all", "TikTok", "𝕏", "Perfil"]
    for i in range(9):
        if i > 0:
            tab = tabs[i % len(tabs)]
            xml = shell("uiautomator", "dump", "/sdcard/ui.xml")
            adb("pull", "/sdcard/ui.xml", os.path.join(out_dir, "ui.xml"))
            try:
                import xml.etree.ElementTree as ET
                tree = ET.parse(os.path.join(out_dir, "ui.xml"))
                target = None
                for el in tree.iter("node"):
                    if el.attrib.get("content-desc") == tab or el.attrib.get("text") == tab:
                        target = el
                        break
                if target is not None:
                    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", target.attrib.get("bounds", ""))
                    if m:
                        x1, y1, x2, y2 = map(int, m.groups())
                        shell("input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
            except Exception:
                pass
        time.sleep(5)
        s = sample()
        report["samples"].append(s)
        print(f"[perf] sample {i+1}: temp={s['batteryTempC']}C pss={s['pssKb']}KB cpu={s['cpuPct']}%")

    gfx = shell("dumpsys", "gfxinfo", PKG)
    report["gfx"] = parse_gfxinfo(gfx)
    print("[perf] gfx:", report["gfx"])

    temps = [s["batteryTempC"] for s in report["samples"] if s["batteryTempC"] is not None]
    thermal = [t["c"] for s in report["samples"] for t in s.get("thermalService", [])]
    pss = [s["pssKb"] for s in report["samples"] if s["pssKb"] is not None]
    cpu = [s["cpuPct"] for s in report["samples"] if s["cpuPct"] is not None]
    report["summary"] = {
        "batteryTempAvgC": round(sum(temps) / len(temps), 2) if temps else None,
        "batteryTempMaxC": max(temps) if temps else None,
        "thermalSensorAvgC": round(sum(thermal) / len(thermal), 2) if thermal else None,
        "thermalSensorMaxC": max(thermal) if thermal else None,
        "pssAvgKb": round(sum(pss) / len(pss)) if pss else None,
        "pssMaxKb": max(pss) if pss else None,
        "cpuAvgPct": round(sum(cpu) / len(cpu), 2) if cpu else None,
        "cpuMaxPct": max(cpu) if cpu else None,
    }
    report["ok"] = bool(report["samples"]) and report["startup"].get("totalTimeMs", 0) > 0

    with open(os.path.join(out_dir, "perf-report.json"), "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2, ensure_ascii=False)
    lines = [
        "# All18 performance report",
        "",
        f"Startup: {report['startup']}",
        f"Summary: {report['summary']}",
        f"Frames: {report['gfx']}",
        "",
        "| Sample | Battery °C | PSS KB | CPU % |",
        "|---:|---:|---:|---:|",
    ]
    for i, s in enumerate(report["samples"], 1):
        lines.append(f"| {i} | {s['batteryTempC']} | {s['pssKb']} | {s['cpuPct']} |")
    with open(os.path.join(out_dir, "perf-report.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines))
    print(json.dumps({"ok": report["ok"], "summary": report["summary"], "startup": report["startup"]}, ensure_ascii=False))
    return 0 if report["ok"] else 1


if __name__ == "__main__":
    sys.exit(main())
