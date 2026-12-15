use std::io::Read;

fn main() {
    let args: Vec<String> = std::env::args().collect();
    if args.len() < 3 {
        eprintln!("usage: parse_html <source> <base_url> < html");
        std::process::exit(2);
    }
    let source = &args[1];
    let base = &args[2];
    let mut html = String::new();
    std::io::stdin().read_to_string(&mut html).expect("read stdin");
    println!("{}", all18core::parse_feed_json(source, &html, base));
}
