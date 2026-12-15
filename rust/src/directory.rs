use once_cell::sync::Lazy;
use serde::Serialize;
use serde_json::Value;
use std::sync::Mutex;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AdultSite {
    pub site_id: String,
    pub name: String,
    pub url: String,
    pub review_url: String,
    pub description: String,
    pub category_id: String,
    pub category_title: String,
    #[serde(rename = "type")]
    pub site_type: String,
}

struct DirectoryIndex {
    sites: Vec<AdultSite>,
}

static DIRECTORY: Lazy<Mutex<DirectoryIndex>> = Lazy::new(|| {
    Mutex::new(DirectoryIndex { sites: Vec::new() })
});

pub fn init(json: &str) -> i32 {
    let root: Value = match serde_json::from_str(json) {
        Ok(v) => v,
        Err(_) => return -1,
    };
    let categories = match root.get("categories").and_then(|v| v.as_array()) {
        Some(c) => c,
        None => return -1,
    };
    let mut sites = Vec::new();
    for cat in categories {
        let cat_id = cat.get("id").and_then(|v| v.as_str()).unwrap_or("").to_string();
        let cat_title = cat.get("title").and_then(|v| v.as_str()).unwrap_or("").to_string();
        let cat_type = cat.get("type").and_then(|v| v.as_str()).unwrap_or("").to_string();
        if let Some(arr) = cat.get("sites").and_then(|v| v.as_array()) {
            for s in arr {
                sites.push(AdultSite {
                    site_id: s.get("site_id").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    name: s.get("name").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    url: s.get("url").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    review_url: s.get("review_url").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    description: s.get("description").and_then(|v| v.as_str()).unwrap_or("").to_string(),
                    category_id: cat_id.clone(),
                    category_title: cat_title.clone(),
                    site_type: cat_type.clone(),
                });
            }
        }
    }
    let count = sites.len() as i32;
    if let Ok(mut guard) = DIRECTORY.lock() {
        guard.sites = sites;
    }
    count
}

pub fn search(query: &str, group: &str) -> String {
    let q = query.trim().to_lowercase();
    if q.is_empty() {
        return "[]".to_string();
    }
    let guard = match DIRECTORY.lock() {
        Ok(g) => g,
        Err(_) => return "[]".to_string(),
    };
    let group_all = group.is_empty() || group.eq_ignore_ascii_case("all");
    let results: Vec<&AdultSite> = guard
        .sites
        .iter()
        .filter(|s| group_all || s.site_type.eq_ignore_ascii_case(group))
        .filter(|s| {
            s.name.to_lowercase().contains(&q)
                || s.url.to_lowercase().contains(&q)
                || s.description.to_lowercase().contains(&q)
                || s.category_title.to_lowercase().contains(&q)
        })
        .collect();
    serde_json::to_string(&results).unwrap_or_else(|_| "[]".to_string())
}
