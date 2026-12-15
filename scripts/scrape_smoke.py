#!/usr/bin/env python3
"""Live scraping smoke test for the All18 Rust core.

Fetches each supported source, parses the feed with the Rust parser, extracts a
stream URL from the first result and checks the photo scrapers. Writes a JSON and
Markdown report to artifacts/.
"""
import json
import os
import subprocess
import sys
import time
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BIN_DIR = os.path.join(ROOT, "rust", "target", "debug")
OUT_DIR = os.path.join(ROOT, "artifacts")
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

FEEDS = [
    ("Pornhub", "https://www.pornhub.com/video?hd=1&page=1", "https://www.pornhub.com", {}),
    ("xHamster", "https://xhamster.com/categories/hd", "https://xhamster.com", {}),
    ("XVideos", "https://www.xvideos.com/?k=hd", "https://www.xvideos.com", {}),
    ("XNXX", "https://www.xnxx.com/best", "https://www.xnxx.com", {}),
    ("YouPorn", "https://www.youporn.com/category/hd/", "https://www.youporn.com",
     {"Cookie": "age_verified=1; platform=mobile; hasVisited=1; hasAcceptedCookies=1; yp_cookie_accepted=1",
      "Referer": "https://www.youporn.com/"}),
    ("Porn300", "https://www.porn300.com/es/", "https://www.porn300.com",
     {"Referer": "https://www.porn300.com/es/"}),
    ("PornTrex", "https://www.porntrex.com/top-rated/", "https://www.porntrex.com",
     {"Referer": "https://www.porntrex.com/"}),
    ("JustPorn", "https://www.justporn.com/hd-videos/", "https://www.justporn.com",
     {"Referer": "https://www.justporn.com/"}),
    ("Porn.com", "https://es.porn.com/4k-porn", "https://es.porn.com",
     {"Referer": "https://es.porn.com/"}),
    ("TNAFlix", "https://www.tnaflix.com/hd-videos", "https://www.tnaflix.com",
     {"Referer": "https://www.tnaflix.com/"}),
    ("SunPorno", "https://www.sunporno.com/hd/", "https://www.sunporno.com",
     {"Referer": "https://www.sunporno.com/hd/"}),
    ("YouJizz", "https://www.youjizz.com/most-popular/1.html", "https://www.youjizz.com",
     {"Referer": "https://www.youjizz.com/most-popular/1.html"}),
]

PHOTOS = [
    ("pornpics", "https://www.pornpics.com/"),
    ("pichunter", "https://www.pichunter.com/"),
    ("xhamster_photos", "https://xhamster.com/photos"),
    ("xnxx_models", "https://www.xnxx.com/pornstars"),
    ("xvideos_models", "https://www.xvideos.com/models"),
]


def fetch(url, headers=None, retries=3):
    h = {"User-Agent": UA, "Accept-Language": "es-ES,es;q=0.9,en;q=0.8"}
    if headers:
        h.update(headers)
    last_err = None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers=h)
            with urllib.request.urlopen(req, timeout=30) as r:
                return r.read().decode("utf-8", "ignore")
        except Exception as e:
            last_err = e
            time.sleep(1.5 * (attempt + 1))
    raise last_err


def run_bin(name, args, stdin_text):
    proc = subprocess.run(
        [os.path.join(BIN_DIR, name)] + args,
        input=stdin_text.encode("utf-8"),
        capture_output=True,
        timeout=60,
    )
    if proc.returncode != 0:
        raise RuntimeError(proc.stderr.decode("utf-8", "ignore")[:300])
    return proc.stdout.decode("utf-8", "ignore").strip()


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    report = {"feeds": [], "photos": [], "generatedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}
    feed_failures = 0
    stream_failures = 0
    photo_failures = 0

    for source, url, base, headers in FEEDS:
        entry = {"source": source, "url": url, "items": 0, "stream": "", "feedOk": False, "streamOk": False, "ok": False, "error": ""}
        t0 = time.time()
        try:
            html = fetch(url, headers)
            items = json.loads(run_bin("parse_html", [source, base], html))
            entry["items"] = len(items)
            entry["hdItems"] = sum(1 for i in items if any(k in str(i.get("quality", "")).lower() for k in ["hd", "720", "1080", "4k", "2160"]))
            try:
                bench = json.loads(run_bin("bench_parse", [source, base, "10"], html))
                entry["parseAvgMs"] = bench.get("avgMs")
                entry["parseMbPerSec"] = bench.get("mbPerSec")
                entry["htmlKb"] = bench.get("htmlKb")
            except Exception:
                pass
            if items:
                entry["sampleTitle"] = items[0].get("title", "")[:80]
                stream = ""
                last_err = ""
                for item in items[:3]:
                    try:
                        page_html = fetch(item.get("pageUrl", ""), headers)
                        stream = run_bin("extract_stream", [source], page_html)
                        if stream:
                            break
                    except Exception as e:
                        last_err = f"{type(e).__name__}: {e}"
                entry["stream"] = stream[:140]
                entry["streamOk"] = bool(stream)
                entry["ok"] = True
                if not stream:
                    stream_failures += 1
                    if last_err:
                        entry["error"] = last_err
            else:
                entry["error"] = "0 items parsed"
            entry["feedOk"] = entry["items"] > 0
        except Exception as e:
            entry["error"] = f"{type(e).__name__}: {e}"
        entry["elapsedSec"] = round(time.time() - t0, 2)
        if not entry["ok"]:
            feed_failures += 1
        report["feeds"].append(entry)
        print(f"[feed] {source:10} items={entry['items']:3} stream={'OK' if entry['stream'] else 'FAIL'} {entry['elapsedSec']}s {entry['error']}")

    for source, url in PHOTOS:
        entry = {"source": source, "url": url, "items": 0, "ok": False, "error": ""}
        t0 = time.time()
        try:
            html = fetch(url)
            data = json.loads(run_bin("parse_photos", [source], html))
            entry["items"] = len(data)
            entry["ok"] = len(data) > 0
            if not entry["ok"]:
                entry["error"] = "0 items parsed"
        except Exception as e:
            entry["error"] = f"{type(e).__name__}: {e}"
        entry["elapsedSec"] = round(time.time() - t0, 2)
        if not entry["ok"]:
            photo_failures += 1
        report["photos"].append(entry)
        print(f"[photo] {source:16} items={entry['items']:4} {'OK' if entry['ok'] else 'FAIL'} {entry['elapsedSec']}s {entry['error']}")

    # Pornhub real-scraping checks: 4K category + search with HD filter.
    ph_checks = []
    for label, url in [
        ("4k", "https://www.pornhub.com/video?hd=1&quality=4k&page=1"),
        ("search_pov", "https://www.pornhub.com/video/search?search=pov&hd=1&page=1"),
    ]:
        entry = {"check": label, "url": url, "items": 0, "stream": "", "ok": False, "error": ""}
        try:
            html = fetch(url, {"Referer": "https://www.pornhub.com/"})
            items = json.loads(run_bin("parse_html", ["Pornhub", "https://www.pornhub.com"], html))
            entry["items"] = len(items)
            if items:
                entry["sample"] = {k: items[0].get(k) for k in ["title", "quality", "views", "author", "durationText"]}
                page_html = fetch(items[0].get("pageUrl", ""), {"Referer": "https://www.pornhub.com/"})
                stream = run_bin("extract_stream", ["Pornhub"], page_html)
                entry["stream"] = stream[:140]
                entry["ok"] = bool(stream)
        except Exception as e:
            entry["error"] = f"{type(e).__name__}: {e}"
        if not entry["ok"]:
            feed_failures += 1
        ph_checks.append(entry)
        print(f"[pornhub] {label:10} items={entry['items']:3} stream={'OK' if entry['stream'] else 'FAIL'} {entry['error']}")
    report["pornhub"] = ph_checks

    with open(os.path.join(OUT_DIR, "scrape-report.json"), "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2, ensure_ascii=False)

    lines = ["# All18 scrape smoke report", "", f"Generated: {report['generatedAt']}", "", "## Feeds", "", "| Source | Items | HD | Stream | Parse ms | MB/s | Time | Error |", "|---|---:|---:|---|---:|---:|---:|---|"]
    for e in report["feeds"]:
        lines.append(f"| {e['source']} | {e['items']} | {e.get('hdItems', 0)} | {'OK' if e['stream'] else 'FAIL'} | {e.get('parseAvgMs','-')} | {e.get('parseMbPerSec','-')} | {e['elapsedSec']}s | {e['error']} |")
    lines += ["", "## Pornhub real scraping", "", "| Check | Items | Stream | Sample | Error |", "|---|---:|---|---|---|"]
    for e in report.get("pornhub", []):
        lines.append(f"| {e['check']} | {e['items']} | {'OK' if e['stream'] else 'FAIL'} | {str(e.get('sample',''))[:120]} | {e['error']} |")
    lines += ["", "## Photos", "", "| Source | Items | Time | Error |", "|---|---:|---:|---|"]
    for e in report["photos"]:
        lines.append(f"| {e['source']} | {e['items']} | {e['elapsedSec']}s | {e['error']} |")
    lines += [""]
    with open(os.path.join(OUT_DIR, "scrape-report.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines))

    print(f"feed_failures={feed_failures} stream_failures={stream_failures} photo_failures={photo_failures}")
    return 1 if (feed_failures > 2 or stream_failures > 4) else 0


if __name__ == "__main__":
    sys.exit(main())
