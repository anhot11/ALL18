use std::io::Read;
use std::time::Instant;

fn main() {
    let args: Vec<String> = std::env::args().collect();
    if args.len() < 3 {
        eprintln!("usage: bench_parse <source> <base_url> < html");
        std::process::exit(2);
    }
    let source = &args[1];
    let base = &args[2];
    let iterations: usize = args.get(3).and_then(|s| s.parse().ok()).unwrap_or(20);
    let mut html = String::new();
    std::io::stdin().read_to_string(&mut html).expect("read stdin");
    // Warm-up
    let _ = all18core::feed::parse_feed(source, &html, base);
    let start = Instant::now();
    let mut count = 0usize;
    for _ in 0..iterations {
        count = all18core::feed::parse_feed(source, &html, base).len();
    }
    let elapsed = start.elapsed();
    let avg_ms = elapsed.as_secs_f64() * 1000.0 / iterations as f64;
    let mb = html.len() as f64 / (1024.0 * 1024.0);
    let mb_per_s = if elapsed.as_secs_f64() > 0.0 {
        mb * iterations as f64 / elapsed.as_secs_f64()
    } else {
        0.0
    };
    println!("{{\"items\":{},\"iterations\":{},\"avgMs\":{:.3},\"htmlKb\":{:.1},\"mbPerSec\":{:.1}}}", count, iterations, avg_ms, html.len() as f64 / 1024.0, mb_per_s);
}
