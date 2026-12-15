use crate::util::{clean_text, fnv1a, normalize_thumb, parse_duration_seconds, regex, resolve_url};
use base64::Engine;
use percent_encoding::percent_decode_str;
use scraper::{ElementRef, Html, Selector};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VideoItem {
    pub id: String,
    pub title: String,
    pub thumb_url: String,
    pub page_url: String,
    pub duration_text: String,
    pub duration_seconds: i32,
    pub author: String,
    pub source: String,
    pub quality: String,
    pub views: String,
    pub is_favorite: bool,
}

fn sel(css: &str) -> Selector {
    Selector::parse(css).unwrap_or_else(|_| Selector::parse("body").unwrap())
}

fn first<'a>(el: ElementRef<'a>, css: &str) -> Option<ElementRef<'a>> {
    el.select(&sel(css)).next()
}

fn attr(el: ElementRef, name: &str) -> String {
    el.value().attr(name).unwrap_or("").trim().to_string()
}

fn text(el: ElementRef) -> String {
    clean_text(&el.text().collect::<Vec<_>>().join(" "))
}

fn parent_text(el: ElementRef) -> String {
    el.parent()
        .and_then(ElementRef::wrap)
        .map(text)
        .unwrap_or_default()
}

fn pick_thumb(candidates: &[String]) -> String {
    for c in candidates {
        let t = c.trim();
        if t.is_empty() || t.starts_with("data:image") {
            continue;
        }
        if t.contains("phncdn.com") || t.starts_with("http") || t.starts_with("//") {
            return normalize_thumb(t);
        }
    }
    String::new()
}

pub fn parse_feed(source: &str, html: &str, base_url: &str) -> Vec<VideoItem> {
    match source.to_lowercase().as_str() {
        "pornhub" => parse_pornhub(html, base_url),
        "xhamster" => parse_xhamster(html, base_url),
        "xvideos" => parse_xvideos(html, base_url),
        "xnxx" => parse_xnxx(html, base_url),
        "youporn" => parse_youporn(html, base_url),
        "porn300" => parse_porn300(html, base_url),
        "porntrex" => parse_porntrex(html, base_url),
        "justporn" => parse_justporn(html, base_url),
        "porn.com" | "porncom" => parse_porncom(html, base_url),
        "tnaflix" => parse_tnaflix(html, base_url),
        "sunporno" => parse_sunporno(html, base_url),
        "youjizz" => parse_youjizz(html, base_url),
        _ => Vec::new(),
    }
}

fn parse_pornhub(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    for card in doc.select(&sel("li[data-video-vkey]")) {
        let mut vkey = attr(card, "data-video-vkey");
        if vkey.is_empty() {
            vkey = attr(card, "data-video-id");
        }
        if vkey.is_empty() {
            continue;
        }
        let title_elem = first(card, ".title a");
        let mut title = title_elem.map(text).unwrap_or_default();
        if title.is_empty() {
            title = first(card, "img")
                .map(|i| attr(i, "alt"))
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| "Video Pornhub".to_string());
        }
        let rel_href = title_elem
            .map(|e| attr(e, "href"))
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| format!("/view_video.php?viewkey={}", vkey));
        let page_url = resolve_url(base_url, &rel_href);

        let img = first(card, "img");
        let candidates = vec![
            first(card, "[data-poster]").map(|e| attr(e, "data-poster")).unwrap_or_default(),
            img.map(|e| attr(e, "data-path")).unwrap_or_default(),
            img.map(|e| attr(e, "data-src")).unwrap_or_default(),
            img.map(|e| attr(e, "src")).unwrap_or_default(),
            img.map(|e| attr(e, "data-thumb_url")).unwrap_or_default(),
            img.map(|e| attr(e, "data-image")).unwrap_or_default(),
            first(card, "a.imageLink").map(|e| attr(e, "data-poster")).unwrap_or_default(),
        ];
        let mut thumb = pick_thumb(&candidates);
        if thumb.is_empty() {
            let more_action = first(card, "[data-more-action]")
                .map(|e| attr(e, "data-more-action"))
                .unwrap_or_default();
            if !more_action.is_empty() {
                if let Some(c) = regex(r#"thumbnailUrl\s*:\s*['"]([^'"&]+)"#).captures(&more_action) {
                    thumb = c[1].replace("\\/", "/");
                }
            }
        }
        thumb = normalize_thumb(&thumb);

        let duration = first(card, ".time")
            .map(text)
            .filter(|s| !s.is_empty())
            .or_else(|| first(card, ".duration").map(text).filter(|s| !s.is_empty()))
            .unwrap_or_else(|| "12:00".to_string());
        let author = first(card, ".uploaderLink")
            .map(text)
            .filter(|s| !s.is_empty())
            .or_else(|| first(card, ".videoUploaderBlock a").map(text).filter(|s| !s.is_empty()))
            .unwrap_or_else(|| "All18".to_string());
        let views_raw = first(card, ".views").map(text).unwrap_or_default();
        let views = regex(r"(?i)vistas|views")
            .replace_all(&views_raw, "")
            .trim()
            .to_string();
        let views = if views.is_empty() { "120K".to_string() } else { views };
        let title_lower = title.to_lowercase();
        let quality = if title_lower.contains("4k") || title_lower.contains("2160") {
            "4K"
        } else {
            "HD"
        };

        out.push(VideoItem {
            id: vkey,
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration.clone(),
            duration_seconds: parse_duration_seconds(&duration),
            author,
            source: "Pornhub".to_string(),
            quality: quality.to_string(),
            views,
            is_favorite: false,
        });
    }
    out
}

fn parse_xhamster(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for link in doc.select(&sel("a[data-role='thumb-link'], a[href*='/videos/']")) {
        let href = attr(link, "href");
        if !href.contains("/videos/") || href.contains("/creators/") || href.contains("/categories/") {
            continue;
        }
        let page_url = resolve_url(base_url, &href);
        let mut raw_id = String::new();
        if let Some(c) = regex(r"/videos/[^/]+-([a-zA-Z0-9]+)$").captures(&page_url) {
            raw_id = c[1].to_string();
        }
        if raw_id.is_empty() {
            if let Some(c) = regex(r"/videos/([^/?#]+)").captures(&page_url) {
                raw_id = c[1].to_string();
            }
        }
        if raw_id.is_empty() || !seen.insert(raw_id.clone()) {
            continue;
        }
        let mut title = attr(link, "aria-label");
        if title.is_empty() {
            title = attr(link, "title");
        }
        if title.is_empty() {
            title = first(link, "img")
                .map(|i| attr(i, "alt"))
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| "Video xHamster".to_string());
        }
        let img = first(link, "img");
        let mut thumb = img.map(|i| attr(i, "src")).unwrap_or_default();
        if thumb.is_empty() {
            if let Some(i) = img {
                let srcset = attr(i, "srcset");
                if !srcset.is_empty() {
                    thumb = srcset
                        .split(',')
                        .next()
                        .and_then(|s| s.trim().split_whitespace().next())
                        .unwrap_or("")
                        .to_string();
                }
            }
        }
        thumb = normalize_thumb(&thumb);
        let container = link.parent().and_then(ElementRef::wrap);
        let duration = first(link, "div[data-role=video-duration], .thumb-image-container__duration, span.duration")
            .or_else(|| container.and_then(|c| first(c, "div[data-role=video-duration], .thumb-image-container__duration, span.duration")))
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "10:00".to_string());

        let has_hd = first(link, ".i-hd, .hd, [class*='hd']").is_some()
            || container.and_then(|c| first(c, ".i-hd, .hd, [class*='hd']")).is_some()
            || title.to_lowercase().contains("hd")
            || thumb.contains("1280x720")
            || thumb.contains("1920x1080");
        let quality = if has_hd { "HD" } else { "HD" };
        out.push(VideoItem {
            id: format!("xh_{}", raw_id),
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration.clone(),
            duration_seconds: parse_duration_seconds(&duration),
            author: "xHamster".to_string(),
            source: "xHamster".to_string(),
            quality: quality.to_string(),
            views: String::new(),
            is_favorite: false,
        });
    }
    out
}

fn parse_xvideos(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    for card in doc.select(&sel("div.thumb-block")) {
        let mut eid = attr(card, "data-eid");
        if eid.is_empty() {
            eid = attr(card, "data-id");
        }
        if eid.is_empty() {
            continue;
        }
        let title_elem = first(card, ".title a");
        let title = title_elem
            .map(|e| {
                let t = attr(e, "title");
                if t.is_empty() { text(e) } else { t }
            })
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "Video XVideos".to_string());
        let rel_href = title_elem.map(|e| attr(e, "href")).unwrap_or_default();
        let page_url = resolve_url(base_url, &rel_href);
        let img = first(card, "img");
        let mut thumb = img.map(|i| attr(i, "data-src")).unwrap_or_default();
        if thumb.is_empty() {
            thumb = img.map(|i| attr(i, "src")).unwrap_or_default();
        }
        thumb = normalize_thumb(&thumb);
        let duration = first(card, ".duration").map(text).unwrap_or_default();
        let author = first(card, ".name")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "All18".to_string());
        let quality = if first(card, ".video-hd-mark").is_some() { "HD" } else { "" };
        let views = first(card, ".spr-views").map(parent_text).unwrap_or_default();
        let duration_seconds = regex(r"(\d+)\s*min")
            .captures(&duration)
            .and_then(|c| c[1].parse::<i32>().ok())
            .map(|m| m * 60)
            .unwrap_or(0);

        out.push(VideoItem {
            id: eid,
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration,
            duration_seconds,
            author,
            source: "XVideos".to_string(),
            quality: quality.to_string(),
            views,
            is_favorite: false,
        });
    }
    out
}

fn parse_xnxx(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    for card in doc.select(&sel("div.thumb-block")) {
        let mut eid = String::new();
        let mut thumb = String::new();
        let data_video = attr(card, "data-video");
        if !data_video.is_empty() {
            if let Ok(v) = serde_json::from_str::<serde_json::Value>(&data_video) {
                eid = v.get("encodedId").and_then(|x| x.as_str()).unwrap_or("").to_string();
                if eid.is_empty() {
                    eid = v.get("id").and_then(|x| x.as_str()).unwrap_or("").to_string();
                }
                thumb = v.get("sfwThumbUrl").and_then(|x| x.as_str()).unwrap_or("").to_string();
            }
        }
        let title_elem = first(card, "a.title")
            .or_else(|| first(card, ".title a"))
            .or_else(|| first(card, "a.thumb-link"));
        let mut title = title_elem
            .map(|e| {
                let t = attr(e, "title");
                if t.is_empty() { text(e) } else { t }
            })
            .unwrap_or_default();
        if title.contains("thl(") {
            title = first(card, "img")
                .map(|i| attr(i, "alt"))
                .unwrap_or_default();
        }
        let rel_href = title_elem.map(|e| attr(e, "href")).unwrap_or_default();
        if rel_href.is_empty() {
            continue;
        }
        let page_url = resolve_url(base_url, &rel_href);
        if thumb.is_empty() {
            let img = first(card, "img");
            thumb = img.map(|i| attr(i, "data-src")).unwrap_or_default();
            if thumb.is_empty() {
                thumb = img.map(|i| attr(i, "src")).unwrap_or_default();
            }
        }
        thumb = normalize_thumb(&thumb);
        if eid.is_empty() {
            if let Some(c) = regex(r"video-([a-zA-Z0-9]+)").captures(&rel_href) {
                eid = c[1].to_string();
            }
        }
        if eid.is_empty() {
            eid = fnv1a(&rel_href).to_string();
        }
        if title.is_empty() {
            title = rel_href
                .rsplit('/')
                .next()
                .unwrap_or("")
                .replace('_', " ")
                .replace('-', " ");
        }
        let duration = first(card, ".duration")
            .map(text)
            .filter(|s| !s.is_empty())
            .or_else(|| first(card, ".metadata .left").map(text))
            .unwrap_or_default();
        let author = first(card, ".name")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "XNXX".to_string());
        let quality = if first(card, ".video-hd-mark, .video-hd").is_some() { "HD" } else { "" };
        let views = first(card, ".spr-views")
            .map(parent_text)
            .filter(|s| !s.is_empty())
            .or_else(|| first(card, ".metadata .right").map(text))
            .unwrap_or_default();
        let duration_seconds = regex(r"(\d+)\s*min")
            .captures(&duration)
            .and_then(|c| c[1].parse::<i32>().ok())
            .map(|m| m * 60)
            .unwrap_or(0);

        out.push(VideoItem {
            id: format!("xnxx_{}", eid),
            title: title.trim().to_string(),
            thumb_url: thumb,
            page_url,
            duration_text: duration.trim().to_string(),
            duration_seconds,
            author: author.trim().to_string(),
            source: "XNXX".to_string(),
            quality: quality.trim().to_string(),
            views: views.trim().to_string(),
            is_favorite: false,
        });
    }
    out
}

fn parse_youporn(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for el in doc.select(&sel("article.video-box, article.js_video-box")) {
        let raw_id = attr(el, "data-video-id");
        if raw_id.is_empty() || !seen.insert(raw_id.clone()) {
            continue;
        }
        let link = first(el, "a[href*='/watch/']");
        let href = link
            .map(|e| attr(e, "href"))
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| format!("/watch/{}/", raw_id));
        let page_url = resolve_url(base_url, &href);
        let mut title = first(el, ".video-title-text span").map(text).unwrap_or_default();
        if title.is_empty() {
            title = attr(el, "aria-label");
        }
        if title.is_empty() {
            title = link.map(|e| attr(e, "title")).unwrap_or_default();
        }
        if title.is_empty() {
            title = "Video YouPorn".to_string();
        }
        let img = first(el, "img");
        let mut thumb = img.map(|i| attr(i, "data-src")).unwrap_or_default();
        if thumb.is_empty() || thumb.starts_with("data:image") {
            thumb = img.map(|i| attr(i, "data-poster")).unwrap_or_default();
        }
        if thumb.is_empty() || thumb.starts_with("data:image") {
            thumb = img.map(|i| attr(i, "src")).unwrap_or_default();
        }
        thumb = normalize_thumb(&thumb);
        let duration = first(el, ".video-duration span, .tm_video_duration span")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "12:00".to_string());
        let views_raw = first(el, ".info-views, .view-rating-container span")
            .map(text)
            .unwrap_or_default();
        let views = views_raw.replace("Views:", "").trim().to_string();
        let views = if views.is_empty() { "250K".to_string() } else { views };
        let mut author = first(el, ".author-title-text, a.channel-performer")
            .map(text)
            .unwrap_or_default();
        if author.is_empty() {
            author = attr(el, "data-uploader-name");
        }
        if author.is_empty() {
            author = "YouPorn".to_string();
        }
        let is_hd = first(el, ".hd, .badge-hd").is_some() || title.to_lowercase().contains("hd");

        out.push(VideoItem {
            id: format!("youporn_{}", raw_id),
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration.clone(),
            duration_seconds: parse_duration_seconds(&duration),
            views,
            author,
            quality: "HD".to_string(),
            source: "YouPorn".to_string(),
            is_favorite: false,
        });
    }
    out
}

fn parse_porn300(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for el in doc.select(&sel("li.grid__item--video-thumb, li.grid__item")) {
        let Some(link) = first(el, "a[href*='/video/']") else { continue };
        let href = attr(link, "href");
        let page_url = resolve_url(base_url, &href);
        let mut raw_id = attr(link, "data-video-id");
        if raw_id.is_empty() {
            if let Some(c) = regex(r"/video/([^/]+)").captures(&page_url) {
                raw_id = c[1].to_string();
            }
        }
        if raw_id.is_empty() || !seen.insert(raw_id.clone()) {
            continue;
        }
        let mut title = first(el, "h3.grid__item__title, .grid__item__title")
            .map(text)
            .unwrap_or_default();
        if title.is_empty() {
            title = attr(link, "title");
        }
        if title.is_empty() {
            title = first(el, "img")
                .map(|i| attr(i, "alt"))
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| "Video Porn300".to_string());
        }
        let img = first(el, "img");
        let mut thumb = img.map(|i| attr(i, "data-src")).unwrap_or_default();
        if thumb.is_empty() {
            thumb = img.map(|i| attr(i, "src")).unwrap_or_default();
        }
        thumb = normalize_thumb(&thumb);
        let duration = first(el, ".duration-video, span.duration")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "10:00".to_string());
        let views = first(el, "ul.grid__item__data li").map(text).unwrap_or_default();
        let has_hd = first(el, ".hd, .is-hd, .badge-hd, .quality, [class*='hd']").is_some()
            || title.to_lowercase().contains("hd");
        let quality = if has_hd { "HD" } else { "HD" };

        out.push(VideoItem {
            id: format!("p300_{}", raw_id),
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration.clone(),
            duration_seconds: parse_duration_seconds(&duration),
            author: "Porn300".to_string(),
            views,
            quality: quality.to_string(),
            source: "Porn300".to_string(),
            is_favorite: false,
        });
    }
    out
}

fn parse_porntrex(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for el in doc.select(&sel(".porntrex-box, .video-preview-screen, .item")) {
        let Some(link) = first(el, "a[href*='/video/']") else { continue };
        let href = attr(link, "href");
        let page_url = resolve_url(base_url, &href);
        let raw_id = regex(r"/video/(\d+)")
            .captures(&page_url)
            .map(|c| c[1].to_string())
            .unwrap_or_default();
        if raw_id.is_empty() || !seen.insert(raw_id.clone()) {
            continue;
        }
        let img = first(el, "img");
        let mut title = img.map(|i| attr(i, "alt")).unwrap_or_default();
        if title.is_empty() {
            title = attr(link, "title");
        }
        if title.is_empty() {
            title = first(el, ".title, h3")
                .map(text)
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| "Video PornTrex".to_string());
        }
        let mut thumb = img.map(|i| attr(i, "data-src")).unwrap_or_default();
        if thumb.is_empty() {
            thumb = img.map(|i| attr(i, "src")).unwrap_or_default();
        }
        thumb = normalize_thumb(&thumb);
        let duration = first(el, ".duration")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "12:00".to_string());
        let quality_text = first(el, ".quality, .video-quality, .badge-quality, [class*='quality']")
            .map(text)
            .unwrap_or_default()
            .to_lowercase();
        let title_lower = title.to_lowercase();
        let quality = if quality_text.contains("1080") || title_lower.contains("1080") {
            "1080p"
        } else if quality_text.contains("720") || title_lower.contains("720") {
            "720p"
        } else if quality_text.contains("hd") || title_lower.contains("hd") || first(el, ".hd, [class*='hd']").is_some() {
            "HD"
        } else {
            "HD"
        };

        out.push(VideoItem {
            id: format!("ptx_{}", raw_id),
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration.clone(),
            duration_seconds: parse_duration_seconds(&duration),
            author: "PornTrex".to_string(),
            quality: quality.to_string(),
            source: "PornTrex".to_string(),
            views: String::new(),
            is_favorite: false,
        });
    }
    out
}

fn parse_justporn(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for el in doc.select(&sel("div.item, div.thumb_rel")) {
        let Some(link) = first(el, "a[href*='/video/']") else { continue };
        let href = attr(link, "href");
        let page_url = resolve_url(base_url, &href);
        let raw_id = regex(r"/video/(\d+)")
            .captures(&page_url)
            .map(|c| c[1].to_string())
            .unwrap_or_default();
        if raw_id.is_empty() || !seen.insert(raw_id.clone()) {
            continue;
        }
        let mut title = attr(link, "title");
        if title.is_empty() {
            title = first(el, ".title, strong.title, a.title")
                .map(text)
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| "Video JustPorn".to_string());
        }
        let img = first(el, "img");
        let mut thumb = img.map(|i| attr(i, "data-original")).unwrap_or_default();
        if thumb.is_empty() {
            thumb = img.map(|i| attr(i, "data-src")).unwrap_or_default();
        }
        if thumb.is_empty() {
            thumb = img.map(|i| attr(i, "src")).unwrap_or_default();
        }
        thumb = normalize_thumb(&thumb);
        let duration = first(el, ".duration, .badge-duration, span.dur")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "15:00".to_string());
        let views = first(el, ".views, .item-views")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "120K".to_string());
        let is_hd = first(el, ".hd, .is-hd, .badge-hd, .qualtiy, .quality, [class*='hd']").is_some()
            || title.to_lowercase().contains("hd");

        out.push(VideoItem {
            id: format!("justporn_{}", raw_id),
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration.clone(),
            duration_seconds: parse_duration_seconds(&duration),
            views,
            author: "JustPorn".to_string(),
            quality: "HD".to_string(),
            source: "JustPorn".to_string(),
            is_favorite: false,
        });
    }
    out
}

fn parse_porncom(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for el in doc.select(&sel("div.list-global__item")) {
        let scene_link = first(el, "a[href*='/scene/']");
        let out_link = first(el, "a[href*='/out/n/']");
        if scene_link.is_none() && out_link.is_none() {
            continue;
        }
        let page_url;
        let final_id;
        let mut author = "Porn.com".to_string();

        if let Some(sl) = scene_link {
            let href = attr(sl, "href");
            page_url = resolve_url(base_url, &href);
            let raw_id = regex(r"/scene/(\d+)")
                .captures(&href)
                .map(|c| c[1].to_string())
                .unwrap_or_else(|| fnv1a(&href).to_string());
            final_id = format!("scene_{}", raw_id);
        } else {
            let ol = out_link.unwrap();
            let out_href = attr(ol, "href");
            let parts: Vec<&str> = out_href.trim_matches('/').split('/').collect();
            let mut target_url = String::new();
            if parts.len() >= 4 {
                let sec = parts[3];
                let unquoted = percent_decode_str(sec).decode_utf8_lossy().to_string();
                let pad_len = (4 - unquoted.len() % 4) % 4;
                let padded = format!("{}{}", unquoted, "=".repeat(pad_len));
                if let Ok(bytes) = base64::engine::general_purpose::STANDARD.decode(padded.as_bytes()) {
                    if let Ok(dec) = String::from_utf8(bytes) {
                        if dec.contains("^http") {
                            target_url = dec.split_once('^').map(|x| x.1.to_string()).unwrap_or_default();
                        }
                    }
                }
            }
            if target_url.is_empty() {
                target_url = resolve_url(base_url, &out_href);
            }
            page_url = target_url.clone();
            let raw_id = first(el, "a[href*='/report-link?sid=']")
                .map(|e| attr(e, "href"))
                .and_then(|h| regex(r"sid=(\d+)").captures(&h).map(|c| c[1].to_string()))
                .unwrap_or_default();
            final_id = if raw_id.is_empty() {
                fnv1a(&target_url).to_string()
            } else {
                raw_id
            };
            let partner = first(el, ".list-global__details a, a.partner-link")
                .map(text)
                .unwrap_or_default();
            if !partner.is_empty() {
                author = partner;
            }
        }

        if !seen.insert(final_id.clone()) {
            continue;
        }
        let primary = scene_link.or(out_link);
        let mut title = primary.map(|e| attr(e, "title")).unwrap_or_default();
        if title.is_empty() || title == "Report this link" {
            title = first(el, ".list-global__title a")
                .map(|e| {
                    let t = text(e);
                    if t.is_empty() { attr(e, "title") } else { t }
                })
                .unwrap_or_default();
        }
        if title.is_empty() || title == "Report this link" {
            for a in el.select(&sel("a[title]")) {
                let t = attr(a, "title");
                if !t.is_empty() && t != "Report this link" {
                    title = t;
                    break;
                }
            }
        }
        if title.is_empty() {
            title = first(el, ".list-global__meta")
                .map(text)
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| "Video Porn.com".to_string());
        }
        let duration = first(el, ".list-global__duration")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "10 min".to_string());
        let views = first(el, ".list-global__details, .list-global__rating")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "180K".to_string());
        let img = first(el, "img");
        let mut thumb = img.map(|i| attr(i, "data-src")).unwrap_or_default();
        if thumb.is_empty() || thumb.starts_with("data:image") {
            thumb = first(el, "source[data-srcset]")
                .map(|e| attr(e, "data-srcset"))
                .unwrap_or_default();
        }
        if thumb.is_empty() || thumb.starts_with("data:image") {
            thumb = img.map(|i| attr(i, "src")).unwrap_or_default();
        }
        thumb = normalize_thumb(&thumb);
        let is_hd = title.to_lowercase().contains("hd") || html.contains("4k");

        out.push(VideoItem {
            id: format!("porncom_{}", final_id),
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration.clone(),
            duration_seconds: parse_duration_seconds(&duration),
            views,
            author,
            quality: if is_hd { "HD".to_string() } else { String::new() },
            source: "Porn.com".to_string(),
            is_favorite: false,
        });
    }
    out
}

fn parse_tnaflix(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for el in doc.select(&sel("div[data-vid]")) {
        let Some(link) = first(el, "a.thumb, a[href*='/video']") else { continue };
        let href = attr(link, "href");
        if href.is_empty() {
            continue;
        }
        let page_url = resolve_url(base_url, &href);
        let mut raw_id = attr(el, "data-vid");
        if raw_id.is_empty() {
            if let Some(c) = regex(r"/video(\d+)").captures(&page_url) {
                raw_id = c[1].to_string();
            }
        }
        if raw_id.is_empty() || !seen.insert(raw_id.clone()) {
            continue;
        }
        let img = first(el, "img");
        let mut title = img.map(|i| attr(i, "alt")).unwrap_or_default();
        if title.is_empty() {
            title = attr(link, "title");
        }
        if title.is_empty() {
            title = text(link);
        }
        if title.is_empty() {
            title = "Video TNAFlix".to_string();
        }
        let thumb = normalize_thumb(&img.map(|i| attr(i, "src")).unwrap_or_default());
        let duration = first(el, ".video-duration")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "10:00".to_string());
        let quality = first(el, ".max-quality")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "HD".to_string());

        out.push(VideoItem {
            id: format!("tnaflix_{}", raw_id),
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration.clone(),
            duration_seconds: parse_duration_seconds(&duration),
            author: "TNAFlix".to_string(),
            source: "TNAFlix".to_string(),
            quality,
            views: String::new(),
            is_favorite: false,
        });
    }
    out
}

fn parse_sunporno(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for el in doc.select(&sel(".list-videos .item, div.item, a.item")) {
        let link = if attr(el, "href").contains("/v/") {
            el
        } else {
            match first(el, "a[href*='/v/']") {
                Some(l) => l,
                None => continue,
            }
        };
        let href = attr(link, "href");
        if href.is_empty() {
            continue;
        }
        let page_url = resolve_url(base_url, &href);
        let raw_id = regex(r"/v/(\d+)/")
            .captures(&page_url)
            .map(|c| c[1].to_string())
            .unwrap_or_default();
        if raw_id.is_empty() || !seen.insert(raw_id.clone()) {
            continue;
        }
        let img = first(el, "img");
        let mut title = attr(link, "title");
        if title.is_empty() {
            title = img.map(|i| attr(i, "alt")).unwrap_or_default();
        }
        if title.is_empty() {
            title = "Video SunPorno".to_string();
        }
        let mut thumb = img.map(|i| attr(i, "src")).unwrap_or_default();
        if thumb.is_empty() {
            thumb = img.map(|i| attr(i, "data-webp")).unwrap_or_default();
        }
        let thumb = normalize_thumb(&thumb);
        let duration = first(el, ".duration")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "10:00".to_string());
        let has_hd = first(el, ".quality, .hd, [class*='hd']").is_some()
            || title.to_lowercase().contains("hd");
        let quality = if has_hd { "HD" } else { "HD" };

        out.push(VideoItem {
            id: format!("sunporno_{}", raw_id),
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration.clone(),
            duration_seconds: parse_duration_seconds(&duration),
            author: "SunPorno".to_string(),
            source: "SunPorno".to_string(),
            quality: quality.to_string(),
            views: String::new(),
            is_favorite: false,
        });
    }
    out
}

fn parse_youjizz(html: &str, base_url: &str) -> Vec<VideoItem> {
    let doc = Html::parse_document(html);
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for el in doc.select(&sel("div.video-thumb[data-videoId]")) {
        let Some(link) = first(el, "a.frame.video, a[href*='/videos/']") else { continue };
        let href = attr(link, "href");
        if href.is_empty() {
            continue;
        }
        let page_url = resolve_url(base_url, &href);
        let mut raw_id = attr(el, "data-videoId");
        if raw_id.is_empty() {
            if let Some(c) = regex(r"-(\d+)\.html").captures(&page_url) {
                raw_id = c[1].to_string();
            }
        }
        if raw_id.is_empty() || !seen.insert(raw_id.clone()) {
            continue;
        }
        let img = first(el, "img");
        let mut title = first(el, ".video-title a").map(text).unwrap_or_default();
        if title.is_empty() {
            title = attr(link, "title");
        }
        if title.is_empty() {
            title = img.map(|i| attr(i, "alt")).unwrap_or_default();
        }
        if title.is_empty() {
            title = "Video YouJizz".to_string();
        }
        let mut thumb = img.map(|i| attr(i, "data-original")).unwrap_or_default();
        if thumb.is_empty() {
            thumb = img.map(|i| attr(i, "src")).unwrap_or_default();
        }
        let thumb = normalize_thumb(&thumb);
        let duration = first(el, ".time")
            .map(text)
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "10:00".to_string());
        let quality = if first(el, ".i-hd").is_some() { "HD" } else { "" };

        out.push(VideoItem {
            id: format!("youjizz_{}", raw_id),
            title,
            thumb_url: thumb,
            page_url,
            duration_text: duration.clone(),
            duration_seconds: parse_duration_seconds(&duration),
            author: "YouJizz".to_string(),
            source: "YouJizz".to_string(),
            quality: quality.to_string(),
            views: String::new(),
            is_favorite: false,
        });
    }
    out
}
