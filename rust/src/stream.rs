use crate::util::regex;
use serde_json::Value;

pub fn extract_stream(source: &str, html: &str) -> String {
    match source.to_lowercase().as_str() {
        "pornhub" => extract_pornhub(html),
        "xhamster" => extract_xhamster(html),
        "xvideos" | "xnxx" => extract_xvideos(html),
        "youporn" => extract_youporn(html),
        "porn300" => extract_porn300(html),
        "porntrex" => extract_porntrex(html),
        "justporn" => extract_justporn(html),
        "porn.com" | "porncom" => extract_porncom(html),
        "tnaflix" => extract_tnaflix(html),
        "sunporno" => extract_sunporno(html),
        "youjizz" => extract_youjizz(html),
        _ => String::new(),
    }
}

fn parse_media_definitions(html: &str) -> Vec<Value> {
    let re = regex(r#"(?s)"mediaDefinitions"\s*:\s*(\[\s*\{.*?\}\s*\])"#);
    if let Some(c) = re.captures(html) {
        let raw = c[1].replace("\\/", "/");
        if let Ok(Value::Array(arr)) = serde_json::from_str::<Value>(&raw) {
            return arr;
        }
    }
    Vec::new()
}

fn extract_pornhub(html: &str) -> String {
    let defs = parse_media_definitions(html);
    let mut best_hls = String::new();
    let mut best_hls_height = -1i32;
    let mut best_mp4 = String::new();
    let mut best_mp4_height = -1i32;
    let mut fallback_hls = String::new();
    let mut fallback_mp4 = String::new();
    for item in defs {
        let format = item.get("format").and_then(|v| v.as_str()).unwrap_or("");
        let video_url = item.get("videoUrl").and_then(|v| v.as_str()).unwrap_or("");
        if video_url.is_empty() {
            continue;
        }
        let height = item
            .get("height")
            .and_then(|v| v.as_i64())
            .map(|v| v as i32)
            .or_else(|| item.get("quality").and_then(|v| v.as_str()).and_then(|q| q.parse::<i32>().ok()))
            .unwrap_or(0);
        if format.eq_ignore_ascii_case("hls") {
            if height > best_hls_height {
                best_hls_height = height;
                best_hls = video_url.to_string();
            }
            if fallback_hls.is_empty() {
                fallback_hls = video_url.to_string();
            }
        } else if format.eq_ignore_ascii_case("mp4") {
            if height > best_mp4_height {
                best_mp4_height = height;
                best_mp4 = video_url.to_string();
            }
            if fallback_mp4.is_empty() {
                fallback_mp4 = video_url.to_string();
            }
        }
    }
    if !best_hls.is_empty() {
        return best_hls;
    }
    if !best_mp4.is_empty() {
        return best_mp4;
    }
    if !fallback_hls.is_empty() {
        return fallback_hls;
    }
    if !fallback_mp4.is_empty() {
        return fallback_mp4;
    }
    if let Some(c) = regex(r#"(https?:\/\/[^\s"'<>]+master\.m3u8[^\s"'<>]*)"#).captures(html) {
        return c[1].replace("\\/", "/");
    }
    String::new()
}

fn extract_xhamster(html: &str) -> String {
    if let Some(c) = regex(r#"["'](https?://[^"'\s]+\.m3u8[^"'\s]*)["']"#).captures(html) {
        return c[1].replace("\\/", "/");
    }
    for c in regex(r#"["'](https?://[^"'\s]+\.mp4[^"'\s]*)["']"#).captures_iter(html) {
        let url = c[1].replace("\\/", "/");
        if !url.is_empty() && !url.contains(".t.mp4") && !url.contains("preview") {
            return url;
        }
    }
    String::new()
}

fn extract_xvideos(html: &str) -> String {
    for pattern in [
        r"html5player\.setVideoHLS\('([^']+)'\)",
        r"html5player\.setVideoUrlHigh\('([^']+)'\)",
        r"html5player\.setVideoUrlLow\('([^']+)'\)",
    ] {
        if let Some(c) = regex(pattern).captures(html) {
            let url = c[1].to_string();
            if !url.is_empty() {
                return url;
            }
        }
    }
    String::new()
}

fn extract_youporn(html: &str) -> String {
    let re = regex(r#"(?s)["']?mediaDefinitions?["']?\s*:\s*(\[.*?\])"#);
    if let Some(c) = re.captures(html) {
        if let Ok(Value::Array(arr)) = serde_json::from_str::<Value>(&c[1]) {
            let mut mp4 = String::new();
            let mut hls = String::new();
            for item in arr {
                let fmt = item.get("format").and_then(|v| v.as_str()).unwrap_or("").to_lowercase();
                let url = item.get("videoUrl").and_then(|v| v.as_str()).unwrap_or("");
                if fmt == "mp4" && !url.is_empty() {
                    mp4 = url.to_string();
                } else if fmt == "hls" && !url.is_empty() {
                    hls = url.to_string();
                }
            }
            let chosen = if !mp4.is_empty() { mp4 } else { hls };
            // Only return a direct playable URL; otherwise let Kotlin resolve the endpoint.
            if chosen.contains(".mp4") || chosen.contains(".m3u8") {
                return chosen;
            }
        }
    }
    if let Some(c) = regex(r#"(https?://[^\s"'<>]+?\.m3u8[^\s"'<>]*)"#).captures(html) {
        return c[1].replace("&amp;", "&");
    }
    if let Some(c) = regex(r#"(https?://[^\s"'<>]+?\.mp4[^\s"'<>]*)"#).captures(html) {
        return c[1].replace("&amp;", "&");
    }
    String::new()
}

fn extract_porn300(html: &str) -> String {
    if let Some(c) = regex(r#"<source[^>]+src=["']([^"']+\.mp4[^"']*)["']"#).captures(html) {
        return c[1].to_string();
    }
    if let Some(c) = regex(r#"(https?://[^"]*cdnst[^"]*\.mp4[^"]*)"#).captures(html) {
        return c[1].to_string();
    }
    String::new()
}

fn extract_porntrex(html: &str) -> String {
    for pattern in [
        r#"video_alt_url2\s*:\s*['"]([^'"]+)['"]"#,
        r#"video_alt_url\s*:\s*['"]([^'"]+)['"]"#,
        r#"video_url\s*:\s*['"]([^'"]+)['"]"#,
    ] {
        if let Some(c) = regex(pattern).captures(html) {
            let url = c[1].to_string();
            if !url.is_empty() {
                return url;
            }
        }
    }
    if let Some(c) = regex(r#"(https?://www\.porntrex\.com/get_file/[^"'\s]+\.mp4/?)"#).captures(html) {
        return c[1].to_string();
    }
    String::new()
}

fn extract_justporn(html: &str) -> String {
    for pattern in [
        r#"video_alt_url2\s*:\s*['"]([^'"]+)['"]"#,
        r#"video_alt_url\s*:\s*['"]([^'"]+)['"]"#,
        r#"video_url\s*:\s*['"]([^'"]+)['"]"#,
    ] {
        if let Some(c) = regex(pattern).captures(html) {
            let url = c[1].to_string();
            if !url.is_empty() {
                return url;
            }
        }
    }
    if let Some(c) = regex(r#"(https?://[^\s"'<>]+/get_file/[^\s"'<>]+)"#).captures(html) {
        return c[1].to_string();
    }
    if let Some(c) = regex(r#"(https?://[^\s"'<>]+?\.m3u8[^\s"'<>]*)"#).captures(html) {
        return c[1].to_string();
    }
    String::new()
}

fn extract_porncom(html: &str) -> String {
    let re = regex(r#"setVideoHLS\s*\(\s*['"]([^'"]+)['"]|(https?://[^\s"'<>]+?\.m3u8[^\s"'<>]*)"#);
    if let Some(c) = re.captures(html) {
        let url = c.get(1).or_else(|| c.get(2)).map(|m| m.as_str()).unwrap_or("");
        if !url.is_empty() {
            return url.to_string();
        }
    }
    let re2 = regex(r#"(?:video_url|setVideoUrl(?:High)?|file)\s*[:=]\s*['"](https?://[^'"\s]+)["']"#);
    if let Some(c) = re2.captures(html) {
        return c[1].to_string();
    }
    if let Some(c) = regex(r#"(https?://[^\s"'<>]+?\.mp4[^\s"'<>]*)"#).captures(html) {
        return c[1].to_string();
    }
    String::new()
}

fn extract_tnaflix(html: &str) -> String {
    // Pick the highest quality <source src="...mp4..." size="...">.
    let re = regex(r#"<source[^>]+src=["']([^"']+\.mp4[^"']*)["'][^>]*>"#);
    let size_re = regex(r#"size=["']?(\d+)"#);
    let mut best = String::new();
    let mut best_size = 0i32;
    for c in re.captures_iter(html) {
        let url = c[1].to_string();
        let size = size_re
            .captures(&c[0])
            .and_then(|s| s[1].parse::<i32>().ok())
            .unwrap_or(0);
        if size >= best_size {
            best_size = size;
            best = url;
        }
    }
    best
}

fn extract_sunporno(html: &str) -> String {
    if let Some(c) = regex(r#"video_url\s*:\s*['"]([^'"]+)['"]"#).captures(html) {
        let url = c[1].to_string();
        if !url.is_empty() {
            return url;
        }
    }
    for c in regex(r#"(https?://[^"'\s<>]+\.mp4[^"'\s<>]*)"#).captures_iter(html) {
        let url = c[1].to_string();
        if !url.contains("preview") && !url.contains("_t.") {
            return url;
        }
    }
    String::new()
}

fn extract_youjizz(html: &str) -> String {
    let re = regex(r#""quality"\s*:\s*"(\d+)"\s*,\s*"filename"\s*:\s*"([^"]+)""#);
    let mut best_quality = -1i32;
    let mut best_url = String::new();
    for c in re.captures_iter(html) {
        let quality = c[1].parse::<i32>().unwrap_or(0);
        let url = c[2].replace("\\/", "/");
        if quality > best_quality && !url.is_empty() {
            best_quality = quality;
            best_url = if url.starts_with("//") { format!("https:{}", url) } else { url };
        }
    }
    if !best_url.is_empty() {
        return best_url;
    }
    // Fallback: highest quality direct mp4 entry.
    let re2 = regex(r#""quality"\s*:\s*"(\d+)"\s*,\s*"filename"\s*:\s*"([^"]+\.mp4[^"]*)""#);
    for c in re2.captures_iter(html) {
        let url = c[2].replace("\\/", "/");
        if !url.is_empty() {
            return if url.starts_with("//") { format!("https:{}", url) } else { url };
        }
    }
    String::new()
}
