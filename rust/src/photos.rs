use crate::util::{capitalize_words, regex};
use serde::Serialize;
use serde_json::Value;
use std::collections::HashSet;

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct XHamsterPhoto {
    title: String,
    photo_url: String,
    gallery_url: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct XnxxModel {
    model_name: String,
    model_handle: String,
    photo_url: String,
    gallery: Vec<String>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct XvideosModel {
    name: String,
    handle: String,
    profile_url: String,
    avatar_url: String,
    info: String,
}

pub fn parse_photos(source: &str, html: &str) -> Value {
    match source.to_lowercase().as_str() {
        "pornpics" => Value::Array(parse_pornpics(html)),
        "pichunter" => Value::Array(parse_pichunter(html)),
        "xhamster_photos" => serde_json::to_value(parse_xhamster_photos(html)).unwrap_or(Value::Array(vec![])),
        "xnxx_models" => serde_json::to_value(parse_xnxx_models(html)).unwrap_or(Value::Array(vec![])),
        "xvideos_models" => serde_json::to_value(parse_xvideos_models(html)).unwrap_or(Value::Array(vec![])),
        _ => Value::Array(vec![]),
    }
}

fn parse_pornpics(html: &str) -> Vec<Value> {
    let mut out = Vec::new();
    let mut seen = HashSet::new();
    for c in regex(r#"data-src="(https://cdni\.pornpics\.com/[^"]+\.jpg)""#).captures_iter(html) {
        let hd = c[1].replace("cdni.pornpics.com/460/", "cdni.pornpics.com/1280/");
        if seen.insert(hd.clone()) {
            out.push(Value::String(hd));
        }
    }
    out
}

fn parse_pichunter(html: &str) -> Vec<Value> {
    let mut out = Vec::new();
    let mut seen = HashSet::new();
    for c in regex(r#"(https?://cdn[^/]*\.pichunter\.com/(?:media/posts|uploads)/[^"']+\.(?:jpg|jpeg|webp))"#)
        .captures_iter(html)
    {
        let url = c[1].to_string();
        if seen.insert(url.clone()) {
            out.push(Value::String(url));
        }
    }
    out
}

fn parse_xhamster_photos(html: &str) -> Vec<XHamsterPhoto> {
    let mut out = Vec::new();
    let mut seen = HashSet::new();
    let re = regex(r#"(?s)<a[^>]+href="(https://xhamster\.com/photos/gallery/[^"]+)"[^>]*>.*?<img[^>]+src="([^"]+1000\.jpg)""#);
    for c in re.captures_iter(html) {
        let gallery_url = c[1].to_string();
        let photo_url = c[2].to_string();
        if !seen.insert(photo_url.clone()) {
            continue;
        }
        let slug = gallery_url.rsplit('/').next().unwrap_or("");
        let words: Vec<String> = slug
            .split('-')
            .filter(|p| !p.is_empty() && !p.chars().all(|ch| ch.is_ascii_digit()))
            .map(|p| {
                let mut chars = p.chars();
                match chars.next() {
                    Some(ch) => ch.to_uppercase().collect::<String>() + chars.as_str(),
                    None => String::new(),
                }
            })
            .collect();
        let title = if words.is_empty() {
            "Galería HD".to_string()
        } else {
            words.join(" ")
        };
        out.push(XHamsterPhoto {
            title,
            photo_url,
            gallery_url,
        });
    }
    out
}

fn parse_xnxx_models(html: &str) -> Vec<XnxxModel> {
    let mut out = Vec::new();
    let slug_re = regex(r#"href="/pornstar/([^"]+)""#);
    let img_re = regex(r#"src=\\?"(https://[^"\\]+\.jpg)"#);
    let dv_re = regex(r#"data-videos=\\*'(\[.*?\])\\*'"#);
    for block in html.split("class=\"thumb-block").skip(1) {
        let Some(slug_c) = slug_re.captures(block) else { continue };
        let slug = slug_c[1].to_string();
        let clean_name = capitalize_words(&slug.replace(['-', '_'], " "));
        let clean_name = if clean_name.is_empty() {
            "Creadora VIP".to_string()
        } else {
            clean_name
        };
        let thumb = img_re
            .captures(block)
            .map(|c| c[1].to_string())
            .unwrap_or_default();
        let mut gallery: Vec<String> = Vec::new();
        if !thumb.is_empty() {
            gallery.push(thumb.clone());
        }
        if let Some(dv) = dv_re.captures(block) {
            let raw = dv[1].replace("\\/", "/");
            if let Ok(Value::Array(arr)) = serde_json::from_str::<Value>(&raw) {
                for item in arr {
                    if let Some(img) = item.get("img").and_then(|v| v.as_str()) {
                        if !img.is_empty() && !gallery.iter().any(|g| g == img) {
                            gallery.push(img.to_string());
                        }
                    }
                }
            }
        }
        if thumb.is_empty() && gallery.is_empty() {
            continue;
        }
        let photo_url = if thumb.is_empty() {
            gallery[0].clone()
        } else {
            thumb
        };
        out.push(XnxxModel {
            model_name: clean_name,
            model_handle: format!("@{}", slug.replace('-', "_")),
            photo_url,
            gallery,
        });
    }
    out
}

fn parse_xvideos_models(html: &str) -> Vec<XvideosModel> {
    let mut out = Vec::new();
    let name_re = regex(r#"<p class="profile-name">\s*<a href="([^"]+)">([^<]+)</a>"#);
    let img_re = regex(r#"src="([^"]+pp_big\.jpg[^"]*)""#);
    let info_re = regex(r#"<p class="profile-info">\s*([^<]+)\s*</p>"#);
    for block in html.split("class=\"thumb-block").skip(1) {
        let Some(nc) = name_re.captures(block) else { continue };
        let profile_href = nc[1].to_string();
        let raw_name = nc[2].trim().to_string();
        let avatar_url = img_re
            .captures(block)
            .map(|c| c[1].to_string())
            .unwrap_or_default();
        if avatar_url.is_empty() {
            continue;
        }
        let info = info_re
            .captures(block)
            .map(|c| c[1].trim().to_string())
            .unwrap_or_default();
        let slug = profile_href.rsplit('/').next().unwrap_or("");
        let handle = format!("@{}", slug.replace('-', "_"));
        let profile_url = if profile_href.starts_with("http") {
            profile_href
        } else {
            format!("https://www.xvideos.com{}", profile_href)
        };
        out.push(XvideosModel {
            name: raw_name,
            handle,
            profile_url,
            avatar_url,
            info,
        });
    }
    out
}
