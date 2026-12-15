use std::io::Read;

fn main() {
    let args: Vec<String> = std::env::args().collect();
    if args.len() < 2 {
        eprintln!("usage: parse_photos <source> < html");
        std::process::exit(2);
    }
    let mut html = String::new();
    std::io::stdin().read_to_string(&mut html).expect("read stdin");
    println!("{}", all18core::parse_photos_json(&args[1], &html));
}
