//! What a computer does with the phone's notes, to try the round trip without
//! one: files `captures/` into their days, saves, and deletes the filed ones.
//! `cargo run --example file -- <folder>`

use aleph_core::{Workspace, phone::Intake};

fn main() {
    let dir = std::path::PathBuf::from(std::env::args_os().nth(1).expect("a workspace's folder"));
    let mut ws = Workspace::open(&dir).expect("a workspace");
    let left = Intake::default().read(&dir).0;
    let filed = left.iter().filter(|c| ws.file_from_phone(c).is_some()).count();
    ws.commit_apart();
    ws.save().expect("the files to be written");
    for c in left.iter().filter(|c| ws.holds_on_disk(c)) {
        std::fs::remove_file(&c.path).expect("a filed note's file to be deleted");
    }
    println!("{filed} of {} filed", left.len());
}
