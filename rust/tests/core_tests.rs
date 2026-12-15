use all18core::{directory, feed, photos, stream, util};

#[test]
fn duration_and_url_helpers() {
    assert_eq!(util::parse_duration_seconds("12:34"), 754);
    assert_eq!(util::parse_duration_seconds("1:02:03"), 3723);
    assert_eq!(util::parse_duration_seconds("18min"), 1080);
    assert_eq!(util::resolve_url("https://example.com", "/video/1"), "https://example.com/video/1");
    assert_eq!(util::resolve_url("https://example.com", "//cdn.example.com/a.jpg"), "https://cdn.example.com/a.jpg");
}

#[test]
fn parses_pornhub_feed() {
    let html = r#"
    <ul>
      <li data-video-vkey="abc123">
        <a class="imageLink" data-poster="//cdn.phncdn.com/thumb.jpg"></a>
        <div class="title"><a href="/view_video.php?viewkey=abc123">Test Video HD</a></div>
        <span class="time">10:05</span>
        <a class="uploaderLink">Uploader</a>
        <span class="views">1.2M views</span>
        <span class="hd-thumbnail"></span>
      </li>
    </ul>"#;
    let items = feed::parse_feed("Pornhub", html, "https://www.pornhub.com");
    assert_eq!(items.len(), 1);
    assert_eq!(items[0].id, "abc123");
    assert_eq!(items[0].title, "Test Video HD");
    assert_eq!(items[0].thumb_url, "https://cdn.phncdn.com/thumb.jpg");
    assert_eq!(items[0].duration_seconds, 605);
    assert_eq!(items[0].quality, "HD");
}

#[test]
fn parses_xvideos_feed() {
    let html = r#"
    <div class="thumb-block" data-eid="xv1">
      <div class="thumb"><a href="/video.xv1/test"><img data-src="https://cdn.xvideos.com/t.jpg"></a></div>
      <div class="title"><a href="/video.xv1/test" title="XV Title">XV Title</a></div>
      <span class="duration">13 min</span>
      <a class="name">Author</a>
      <span class="video-hd-mark">HD</span>
    </div>"#;
    let items = feed::parse_feed("XVideos", html, "https://www.xvideos.com");
    assert_eq!(items.len(), 1);
    assert_eq!(items[0].id, "xv1");
    assert_eq!(items[0].title, "XV Title");
    assert_eq!(items[0].duration_seconds, 780);
    assert_eq!(items[0].quality, "HD");
}

#[test]
fn parses_xnxx_feed() {
    let html = r#"
    <div class="thumb-block video" data-video='{"id":"xn1","sfwThumbUrl":"https://cdn.xnxx.com/t.jpg"}'>
      <div class="thumb"><a class="thumb-link" href="/video-xn1/title"><img data-src="https://cdn.xnxx.com/t.jpg" alt="Alt Title"><script>thl("xn1",0);</script></a></div>
      <div class="thumb-under"><div class="uploader"><a class="name">Author</a></div>
      <a class="title" href="/video-xn1/title" title="XNXX Title">XNXX Title</a>
      <div class="metadata"><span class="left">18min <span class="video-hd">1080p</span></span><span class="right">7.8M</span></div></div>
    </div>"#;
    let items = feed::parse_feed("XNXX", html, "https://www.xnxx.com");
    assert_eq!(items.len(), 1);
    assert_eq!(items[0].id, "xnxx_xn1");
    assert_eq!(items[0].title, "XNXX Title");
    assert_eq!(items[0].duration_seconds, 1080);
    assert_eq!(items[0].quality, "HD");
}

#[test]
fn parses_xhamster_feed() {
    let html = r#"
    <div class="container">
      <a data-role="thumb-link" href="https://xhamster.com/videos/some-title-xh123">
        <img src="https://cdn.xhcdn.com/t.jpg" alt="XH Title">
      </a>
      <div data-role="video-duration">02:52</div>
    </div>"#;
    let items = feed::parse_feed("xHamster", html, "https://xhamster.com");
    assert_eq!(items.len(), 1);
    assert_eq!(items[0].id, "xh_xh123");
    assert_eq!(items[0].title, "XH Title");
    assert_eq!(items[0].duration_seconds, 172);
}

#[test]
fn parses_porncom_out_link() {
    // base64("abc^https://www.xnxx.com/video-1/test") with URL-encoded padding
    let html = r#"
    <div class="list-global__item">
      <a href="/out/n/MmYwNzE3NDBjYV5YTlg%3D/YWJjXmh0dHBzOi8vd3d3LnhueHguY29tL3ZpZGVvLTEvdGVzdA%3D%3D/0/0/1" title="Porn.com Title"></a>
      <a href="/report-link?sid=999"></a>
      <div class="list-global__duration">10 min</div>
    </div>"#;
    let items = feed::parse_feed("Porn.com", html, "https://es.porn.com");
    assert_eq!(items.len(), 1);
    assert_eq!(items[0].id, "porncom_999");
    assert_eq!(items[0].title, "Porn.com Title");
    assert_eq!(items[0].page_url, "https://www.xnxx.com/video-1/test");
}

#[test]
fn extracts_streams() {
    let xv = r#"html5player.setVideoHLS('https://cdn.example.com/master.m3u8');"#;
    assert_eq!(stream::extract_stream("XVideos", xv), "https://cdn.example.com/master.m3u8");
    let ph = r#"var flashvars = {"mediaDefinitions":[{"format":"hls","quality":"720","videoUrl":"https://cdn.example.com/720/master.m3u8"}]};"#;
    assert_eq!(stream::extract_stream("Pornhub", ph), "https://cdn.example.com/720/master.m3u8");
    let xh = r#"<script>var x = "https://cdn.example.com/video.m3u8?token=1";</script>"#;
    assert_eq!(stream::extract_stream("xHamster", xh), "https://cdn.example.com/video.m3u8?token=1");
}

#[test]
fn parses_photos() {
    let pp = r#"<img data-src="https://cdni.pornpics.com/460/1/2/3.jpg">"#;
    let v = photos::parse_photos("pornpics", pp);
    assert_eq!(v[0], "https://cdni.pornpics.com/1280/1/2/3.jpg");
    let ph = r#"<img src="https://cdn-c-1.pichunter.com/uploads/uploads/2025/04/a.jpg">"#;
    let v = photos::parse_photos("pichunter", ph);
    assert_eq!(v[0], "https://cdn-c-1.pichunter.com/uploads/uploads/2025/04/a.jpg");
}

#[test]
fn directory_search() {
    let json = r#"{"categories":[{"id":"c1","title":"Tubes","type":"video_tubes","sites":[{"site_id":"s1","name":"PornHub","url":"https://pornhub.com","description":"tube"}]}]}"#;
    assert_eq!(directory::init(json), 1);
    let res = directory::search("porn", "all");
    assert!(res.contains("PornHub"));
    let res2 = directory::search("porn", "live_cams");
    assert_eq!(res2, "[]");
}
