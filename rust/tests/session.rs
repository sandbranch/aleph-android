//! What the screens are handed, from an invented workspace.

use aleph_phone::session::Session;
use serde_json::Value;
use std::path::Path;

const PEAR: &str = "01a1c000-0000-7000-a000-000000000020";

fn workspace(dir: &Path) {
    let write = |p: &str, t: &str| {
        let at = dir.join(p);
        std::fs::create_dir_all(at.parent().unwrap()).unwrap();
        std::fs::write(at, t).unwrap();
    };
    write("home.org", ":PROPERTIES:\n:ID: 00000000-0000-0000-0000-000000000008\n:END:\n#+title: Home\n* The garden needs a [[id:01a1c000-0000-7000-a000-000000000020][Pear]]\n:PROPERTIES:\n:ID: 01a1c000-0000-7000-a000-000000000001\n:END:\n** TODO Dig a hole\n:PROPERTIES:\n:ID: 01a1c000-0000-7000-a000-000000000002\n:END:\n");
    write("library/2026-11.org", "* Pear  :tree:\n:PROPERTIES:\n:ID: 01a1c000-0000-7000-a000-000000000020\n:CREATED: [2026-11-02 Mon 09:00]\n:height: 3 m\n:END:\n");
}

fn texts(dir: &Path) -> Vec<(String, String)> {
    let mut out: Vec<_> = ["home.org", "library/2026-11.org"].iter().map(|p| (p.to_string(), std::fs::read_to_string(dir.join(p)).unwrap())).collect();
    out.push(("files".into(), format!("{:?}", std::fs::read_dir(dir).unwrap().count())));
    out
}

#[test]
fn a_page_has_its_rows_its_fields_and_what_names_it() {
    let (dir, out) = (tempfile::tempdir().unwrap(), tempfile::tempdir().unwrap());
    workspace(dir.path());
    let s = Session::open(dir.path(), out.path()).unwrap();
    let home = s.page(s.home()["home"].as_str().unwrap());
    assert_eq!(home["rows"][0]["title"], "The garden needs a Pear");
    assert_eq!(home["rows"][0]["runs"][1]["id"], PEAR);
    assert_eq!(home["rows"][0]["holds"], true);
    assert_eq!(s.rows("01a1c000-0000-7000-a000-000000000001")[0]["task"], "todo");
    let pear = s.page(PEAR);
    assert_eq!(pear["node"]["tags"][0], "tree");
    assert_eq!((&pear["node"]["fields"][0]["name"], &pear["node"]["fields"][0]["values"][0]["title"]), (&Value::from("Height"), &Value::from("3 m")));
    assert_eq!(pear["named"][0]["id"], "01a1c000-0000-7000-a000-000000000001");
    assert_eq!(s.search("dig hol")[0]["title"], "Dig a hole");
    assert_eq!(s.search("dig hol")[0]["path"].as_str().unwrap().split(" › ").last(), Some("The garden needs a Pear"));
    assert_eq!((s.page("nobody"), s.search("  ")), (Value::Null, serde_json::json!([])));
}

#[test]
fn a_capture_shows_in_its_day_at_once_and_no_org_file_changes() {
    let (dir, out) = (tempfile::tempdir().unwrap(), tempfile::tempdir().unwrap());
    workspace(dir.path());
    let before = texts(dir.path());
    let s = Session::open(dir.path(), out.path()).unwrap();
    assert_eq!(s.day("2026-11-14"), Value::Null);
    let name = Session::capture(out.path(), "Buy twine #Garden-shed  for the #tree", " by\nnoon ", true, "2026-11-14", 1794672000000).unwrap();
    let s = s.again().unwrap();
    let row = &s.day("2026-11-14")["rows"][0];
    assert_eq!((&row["title"], &row["note"], &row["task"], &row["waiting"]), (&"Buy twine for the".into(), &"by noon".into(), &"todo".into(), &true.into()));
    assert_eq!((&s.day("2026-11-14")["node"]["title"], &s.day("2026-11-14")["path"][0]["title"]), (&"Saturday, November 14, 2026".into(), &"November 2026".into()));
    assert_eq!(row["tags"], serde_json::json!(["garden_shed", "tree"]));
    // Once it is in the workspace's folder as well, it is still one row.
    std::fs::create_dir(dir.path().join("captures")).unwrap();
    std::fs::copy(out.path().join("captures").join(&name), dir.path().join("captures").join(&name)).unwrap();
    assert_eq!(s.again().unwrap().day("2026-11-14")["rows"].as_array().unwrap().len(), 1);
    std::fs::remove_dir_all(dir.path().join("captures")).unwrap();
    assert_eq!(texts(dir.path()), before);
    assert!(Session::capture(out.path(), "  ", "", true, "2026-11-14", 0).is_err());
}

#[test]
fn a_folder_that_is_no_workspace_is_said_so() {
    let dir = tempfile::tempdir().unwrap();
    assert!(Session::open(dir.path(), dir.path()).is_err_and(|e| e.contains("home.org")));
}
