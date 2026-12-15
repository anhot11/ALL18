pub mod directory;
pub mod feed;
pub mod photos;
pub mod stream;
pub mod util;

use jni::objects::{JObject, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;

pub fn parse_feed_json(source: &str, html: &str, base_url: &str) -> String {
    let items = feed::parse_feed(source, html, base_url);
    serde_json::to_string(&items).unwrap_or_else(|_| "[]".to_string())
}

pub fn parse_photos_json(source: &str, html: &str) -> String {
    let value = photos::parse_photos(source, html);
    serde_json::to_string(&value).unwrap_or_else(|_| "[]".to_string())
}

fn jstring_to_string(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(|x| x.into()).unwrap_or_default()
}

fn string_to_jstring(env: &mut JNIEnv, s: String) -> jstring {
    env.new_string(s)
        .map(|x| x.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_all18_nativeapp_core_native_NativeCore_parseFeed(
    mut env: JNIEnv,
    _class: JObject,
    source: JString,
    html: JString,
    base_url: JString,
) -> jstring {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let s = jstring_to_string(&mut env, &source);
        let h = jstring_to_string(&mut env, &html);
        let b = jstring_to_string(&mut env, &base_url);
        parse_feed_json(&s, &h, &b)
    }))
    .unwrap_or_else(|_| "[]".to_string());
    string_to_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_all18_nativeapp_core_native_NativeCore_extractStream(
    mut env: JNIEnv,
    _class: JObject,
    source: JString,
    html: JString,
) -> jstring {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let s = jstring_to_string(&mut env, &source);
        let h = jstring_to_string(&mut env, &html);
        stream::extract_stream(&s, &h)
    }))
    .unwrap_or_default();
    string_to_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_all18_nativeapp_core_native_NativeCore_parsePhotos(
    mut env: JNIEnv,
    _class: JObject,
    source: JString,
    html: JString,
) -> jstring {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let s = jstring_to_string(&mut env, &source);
        let h = jstring_to_string(&mut env, &html);
        parse_photos_json(&s, &h)
    }))
    .unwrap_or_else(|_| "[]".to_string());
    string_to_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_all18_nativeapp_core_native_NativeCore_directoryInit(
    mut env: JNIEnv,
    _class: JObject,
    json: JString,
) -> jint {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let j = jstring_to_string(&mut env, &json);
        directory::init(&j)
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_all18_nativeapp_core_native_NativeCore_directorySearch(
    mut env: JNIEnv,
    _class: JObject,
    query: JString,
    group: JString,
) -> jstring {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let q = jstring_to_string(&mut env, &query);
        let g = jstring_to_string(&mut env, &group);
        directory::search(&q, &g)
    }))
    .unwrap_or_else(|_| "[]".to_string());
    string_to_jstring(&mut env, result)
}
