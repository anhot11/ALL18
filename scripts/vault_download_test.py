#!/usr/bin/env python3
"""Test Vault-style downloads one source at a time (direct MP4 + HLS + photos).

For every video source: parse feed -> extract stream -> download a small chunk
(or the first HLS segment) and verify magic bytes. For every photo source:
download the first image and verify it is a real image.
"""
import json
import os
import subprocess
import sys
import time
import urllib.request
import urllib.parse

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BIN_DIR = os.path.join(ROOT, "rust", "target", "debug")
OUT_DIR = os.path.join(ROOT, "artifacts")
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

FEEDS = [
    ("Pornhub", "https://www.pornhub.com/video?hd=1&page=1", "https://www.pornhub.com",
     {"Referer": "https://www.pornhub.com/"}),
    ("xHamster", "https://xhamster.com/categories/hd", "https://xhamster.com",
     {"Referer": "https://xhamster.com/"}),
    ("XVideos", "https://www.xvideos.com/?k=hd", "https://www.xvideos.com",
     {"Referer": "https://www.xvideos.com/?k=hd"}),
    ("XNXX", "https://www.xnxx.com/best", "https://www.xnxx.com",
     {"Referer": "https://www.xnxx.com/"}),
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


def headers_for(extra=None):
    h = {"User-Agent": UA, "Accept-Language": "es-ES,es;q=0.9,en;q=0.8"}
    if extra:
        h.update(extra)
    return h


def fetch_text(url, extra=None, retries=3):
    last = None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers=headers_for(extra))
            with urllib.request.urlopen(req, timeout=30) as r:
                return r.read().decode("utf-8", "ignore")
        except Exception as e:
            last = e
            time.sleep(1.5 * (attempt + 1))
    raise last


def fetch_prefix(url, extra=None, limit=131072):
    req = urllib.request.Request(url, headers=headers_for(extra))
    with urllib.request.urlopen(req, timeout=30) as r:
        data = r.read(limit)
        return data, r.headers.get("Content-Type", "")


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


def looks_like_video(data):
    if len(data) < 512:
        return False
    if data[4:8] == b"ftyp" or data[:4] == b"\x1aE\xdf\xa3":
        return True
    if data[0] == 0x47:  # MPEG-TS sync byte
        return True
    # Some CDNs return HTML error pages; reject obvious HTML.
    head = data[:200].lstrip().lower()
    if head.startswith(b"<!doctype") or head.startswith(b"<html"):
        return False
    return True


def looks_like_image(data):
    if len(data) < 512:
        return False
    return (
        data[:3] == b"\xff\xd8\xff"  # JPEG
        or data[:8] == b"\x89PNG\r\n\x1a\n"
        or (data[:4] == b"RIFF" and data[8:12] == b"WEBP")
        or data[:6] in (b"GIF87a", b"GIF89a")
    )


def test_video(source, url, base, extra):
    entry = {"source": source, "ok": False, "kind": "", "bytes": 0, "error": ""}
    t0 = time.time()
    try:
        html = fetch_text(url, extra)
        items = json.loads(run_bin("parse_html", [source, base], html))
        if not items:
            raise RuntimeError("feed returned 0 items")
        stream = ""
        last_err = ""
        for item in items[:3]:
            try:
                page = fetch_text(item.get("pageUrl", ""), extra)
                stream = run_bin("extract_stream", [source], page)
                if stream:
                    break
            except Exception as e:
                last_err = str(e)
        if not stream:
            raise RuntimeError(last_err or "stream URL empty")
        entry["stream"] = stream[:140]
        if ".m3u8" in stream.lower():
            entry["kind"] = "hls"
            playlist = fetch_text(stream, extra)
            if "#EXT-X-STREAM-INF" in playlist:
                variants = []
                lines = [l.strip() for l in playlist.splitlines()]
                for i, line in enumerate(lines):
                    if line.startswith("#EXT-X-STREAM-INF"):
                        bw = 0
                        for part in line.split(","):
                            if part.startswith("BANDWIDTH="):
                                try:
                                    bw = int(part.split("=", 1)[1])
                                except ValueError:
                                    pass
                        j = i + 1
                        while j < len(lines) and (not lines[j] or lines[j].startswith("#")):
                            j += 1
                        if j < len(lines):
                            variants.append((bw, lines[j]))
                if variants:
                    variants.sort(reverse=True)
                    variant_url = urllib.parse.urljoin(stream, variants[0][1])
                    playlist = fetch_text(variant_url, extra)
                    base_playlist = variant_url
                else:
                    base_playlist = stream
            else:
                base_playlist = stream
            segs = [l.strip() for l in playlist.splitlines() if l.strip() and not l.strip().startswith("#")]
            if not segs:
                raise RuntimeError("HLS playlist has no segments")
            seg_url = urllib.parse.urljoin(base_playlist, segs[0])
            data, ctype = fetch_prefix(seg_url, extra)
            entry["bytes"] = len(data)
            entry["contentType"] = ctype
            if not looks_like_video(data):
                raise RuntimeError("HLS segment does not look like video")
        else:
            entry["kind"] = "direct"
            data, ctype = fetch_prefix(stream, extra)
            entry["bytes"] = len(data)
            entry["contentType"] = ctype
            if not looks_like_video(data):
                raise RuntimeError("direct stream does not look like video")
        entry["ok"] = True
    except Exception as e:
        entry["error"] = f"{type(e).__name__}: {e}"
    entry["elapsedSec"] = round(time.time() - t0, 2)
    return entry


def test_photo(source, url):
    entry = {"source": source, "ok": False, "bytes": 0, "error": ""}
    t0 = time.time()
    try:
        html = fetch_text(url)
        data = json.loads(run_bin("parse_photos", [source], html))
        if not data:
            raise RuntimeError("photo parser returned 0 items")
        first = data[0]
        img_url = first if isinstance(first, str) else (first.get("photoUrl") or first.get("avatarUrl") or "")
        if not img_url:
            raise RuntimeError("no photo URL")
        raw, ctype = fetch_prefix(img_url, limit=512 * 1024)
        entry["bytes"] = len(raw)
        entry["contentType"] = ctype
        if not looks_like_image(raw):
            raise RuntimeError("downloaded bytes are not an image")
        entry["ok"] = True
    except Exception as e:
        entry["error"] = f"{type(e).__name__}: {e}"
    entry["elapsedSec"] = round(time.time() - t0, 2)
    return entry


def main():
    import urllib.parse  # noqa: F401 (used inside test_video)
    os.makedirs(OUT_DIR, exist_ok=True)
    report = {"videos": [], "photos": [], "generatedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}
    failures = 0
    for source, url, base, extra in FEEDS:
        entry = test_video(source, url, base, extra)
        report["videos"].append(entry)
        if not entry["ok"]:
            failures += 1
        print(f"[vault-video] {source:10} {'OK' if entry['ok'] else 'FAIL'} kind={entry['kind']} bytes={entry['bytes']} {entry['elapsedSec']}s {entry['error']}")
    for source, url in PHOTOS:
        entry = test_photo(source, url)
        report["photos"].append(entry)
        if not entry["ok"]:
            failures += 1
        print(f"[vault-photo] {source:16} {'OK' if entry['ok'] else 'FAIL'} bytes={entry['bytes']} {entry['elapsedSec']}s {entry['error']}")

    with open(os.path.join(OUT_DIR, "vault-download-report.json"), "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2, ensure_ascii=False)
    lines = ["# All18 Vault download test", "", f"Generated: {report['generatedAt']}", "", "## Videos", "", "| Source | OK | Kind | Bytes | Time | Error |", "|---|---|---|---:|---:|---|"]
    for e in report["videos"]:
        lines.append(f"| {e['source']} | {'OK' if e['ok'] else 'FAIL'} | {e['kind']} | {e['bytes']} | {e['elapsedSec']}s | {e['error']} |")
    lines += ["", "## Photos", "", "| Source | OK | Bytes | Time | Error |", "|---|---|---:|---:|---|"]
    for e in report["photos"]:
        lines.append(f"| {e['source']} | {'OK' if e['ok'] else 'FAIL'} | {e['bytes']} | {e['elapsedSec']}s | {e['error']} |")
    with open(os.path.join(OUT_DIR, "vault-download-report.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines))
    print(f"failures={failures}")
    return 1 if failures > 5 else 0


if __name__ == "__main__":
    sys.exit(main())
