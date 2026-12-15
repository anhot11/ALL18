use regex::Regex;
use std::sync::OnceLock;

pub fn regex(pattern: &str) -> &'static Regex {
    // Small cache for the handful of hot regexes used by parsers.
    static CACHE: OnceLock<std::sync::Mutex<std::collections::HashMap<String, &'static Regex>>> = OnceLock::new();
    let cache = CACHE.get_or_init(|| std::sync::Mutex::new(std::collections::HashMap::new()));
    let mut guard = cache.lock().unwrap();
    if let Some(r) = guard.get(pattern) {
        return r;
    }
    let compiled: &'static Regex = Box::leak(Box::new(Regex::new(pattern).expect("valid regex")));
    guard.insert(pattern.to_string(), compiled);
    compiled
}

pub fn resolve_url(base: &str, href: &str) -> String {
    let h = href.trim();
    if h.is_empty() {
        return String::new();
    }
    if h.starts_with("http://") || h.starts_with("https://") {
        return h.to_string();
    }
    if h.starts_with("//") {
        return format!("https:{}", h);
    }
    let base_trim = base.trim_end_matches('/');
    if h.starts_with('/') {
        return format!("{}{}", base_trim, h);
    }
    format!("{}/{}", base_trim, h)
}

pub fn normalize_thumb(url: &str) -> String {
    let u = url.trim();
    if u.starts_with("//") {
        format!("https:{}", u)
    } else {
        u.to_string()
    }
}

pub fn parse_duration_seconds(text: &str) -> i32 {
    let t = text.trim();
    if t.is_empty() {
        return 0;
    }
    // "12:34" / "1:02:03"
    let parts: Vec<Option<i32>> = t.split(':').map(|p| p.trim().parse::<i32>().ok()).collect();
    if parts.len() >= 2 && parts.iter().all(|p| p.is_some()) {
        let nums: Vec<i32> = parts.into_iter().map(|p| p.unwrap()).collect();
        return match nums.len() {
            2 => nums[0] * 60 + nums[1],
            3 => nums[0] * 3600 + nums[1] * 60 + nums[2],
            _ => 0,
        };
    }
    // "12 min" / "12m"
    if let Some(c) = regex(r"(?i)(\d+)\s*(?:min|m)\b").captures(t) {
        if let Ok(v) = c[1].parse::<i32>() {
            return v * 60;
        }
    }
    // "45 sec" / "45s"
    if let Some(c) = regex(r"(?i)(\d+)\s*(?:sec|s)\b").captures(t) {
        if let Ok(v) = c[1].parse::<i32>() {
            return v;
        }
    }
    0
}

pub fn fnv1a(s: &str) -> u64 {
    let mut hash: u64 = 0xcbf29ce484222325;
    for b in s.as_bytes() {
        hash ^= *b as u64;
        hash = hash.wrapping_mul(0x100000001b3);
    }
    hash
}

pub fn clean_text(s: &str) -> String {
    s.split_whitespace().collect::<Vec<_>>().join(" ")
}

pub fn capitalize_words(s: &str) -> String {
    s.split_whitespace()
        .map(|w| {
            let mut chars = w.chars();
            match chars.next() {
                Some(c) => c.to_uppercase().collect::<String>() + chars.as_str(),
                None => String::new(),
            }
        })
        .collect::<Vec<_>>()
        .join(" ")
}
