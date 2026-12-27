//! A workspace held open for the screens: the phone's own copy of the Org
//! files, read by `aleph-core` and never written back.

use aleph_core::phone::{Capture, Intake};
use aleph_core::{Workspace, dates, search, snapshot};
use chrono::NaiveDate;
use serde_json::{Map, Value, json};
use std::collections::HashSet;
use std::path::{Path, PathBuf};

const PROPERTIES: &str = "00000000-0000-0000-0000-000000000005";
/// The most a search lists.
const FOUND: usize = 60;

pub struct Session {
    ws: Workspace,
    /// The same workspace as Aleph's phone format has it: every node by its id, its rows in the order shown.
    snap: Value,
    /// The captures no Org file holds yet.
    waiting: HashSet<String>,
    outbox: PathBuf,
}

/// A capture's text as typed: its `#words` are its tags, and the rest is its text.
fn typed(text: &str) -> (String, Vec<String>) {
    let (mut words, mut tags) = (vec![], vec![]);
    for word in text.split_whitespace() {
        let tag = word.strip_prefix('#').map(tag_name).filter(|t| !t.is_empty());
        match tag {
            Some(t) if tags.contains(&t) => {}
            Some(t) => tags.push(t),
            None => words.push(word),
        }
    }
    (words.join(" "), tags)
}

/// A tag as Aleph writes one: small letters, digits and `_@#%`, its words joined by `_`.
fn tag_name(raw: &str) -> String {
    let mut out = String::new();
    for c in raw.to_lowercase().chars() {
        let c = if c.is_alphanumeric() || "_@#%".contains(c) { c } else { '_' };
        if c != '_' || !out.ends_with('_') {
            out.push(c);
        }
    }
    out.trim_matches('_').to_string()
}

/// A day's and a month's name as a person says it: the files have them as `2026-12-01 Tuesday` and `2026-12 December`.
fn said(title: &str) -> String {
    let (first, rest) = title.split_once(' ').unwrap_or((title, ""));
    if !rest.is_empty()
        && let Some(d) = NaiveDate::parse_from_str(first, "%Y-%m-%d").ok().filter(|d| d.format("%A").to_string() == rest)
    {
        return d.format("%A, %B %-d, %Y").to_string();
    }
    match dates::read_month(first).filter(|m| m.format("%B").to_string() == rest) {
        Some(m) => m.format("%B %Y").to_string(),
        None => title.into(),
    }
}

impl Session {
    /// Opens the copy in `dir`. Captures in its `captures/`, and in the one of
    /// `outbox`, which no computer has filed yet, stand in their days in memory alone.
    pub fn open(dir: &Path, outbox: &Path) -> Result<Self, String> {
        if !dir.join("home.org").is_file() {
            return Err("There is no home.org in this folder, so it isn’t an Aleph workspace.".into());
        }
        let mut ws = Workspace::open(dir).map_err(|e| e.to_string())?;
        let mut waiting = HashSet::new();
        let left: Vec<Capture> = [dir, outbox].iter().flat_map(|d| Intake::default().read(d).0).collect();
        for c in left {
            if ws.file_from_phone(&c).is_some() {
                waiting.insert(c.id);
            }
        }
        ws.commit_apart();
        let snap = snapshot::build(&ws);
        Ok(Self { ws, snap, waiting, outbox: outbox.into() })
    }

    fn node(&self, id: &str) -> Option<&Map<String, Value>> {
        self.snap["nodes"][id].as_object()
    }

    fn name(&self, id: &str) -> String {
        said(self.node(id).and_then(|n| n["title"].as_str()).unwrap_or(""))
    }

    fn entry(&self, id: &str) -> Value {
        json!({ "id": id, "title": self.name(id), "icon": self.node(id).and_then(|n| n.get("icon")) })
    }

    /// The first screen's list.
    pub fn home(&self) -> Value {
        let r = &self.snap["roots"];
        let pinned: Vec<Value> = r["pinned"].as_array().into_iter().flatten().filter_map(Value::as_str).map(|id| self.entry(id)).collect();
        json!({
            "home": r["home"], "library": r["library"], "calendar": r["calendar"], "tags": r["tags"], "properties": PROPERTIES,
            "pinned": pinned,
            "colors": self.snap["tags"].as_object().into_iter().flatten().map(|(k, t)| (k.clone(), json!({ "id": t["id"], "color": t["color"] }))).collect::<Map<_, _>>(),
            "count": self.snap["nodes"].as_object().map_or(0, Map::len),
        })
    }

    /// A node as a row or a page draws it: what it says, its fields by name, and whether it opens.
    fn drawn(&self, id: &str) -> Option<Value> {
        let n = self.node(id)?;
        let mut out = n.clone();
        for k in ["rows", "results", "hiddenRows", "filter", "places", "hidden"] {
            out.remove(k);
        }
        let holds = !self.list(id).is_empty();
        let hidden: Vec<&Value> = n.get("hidden").and_then(Value::as_array).into_iter().flatten().collect();
        let fields: Vec<Value> = n.get("fields").and_then(Value::as_array).into_iter().flatten().filter(|f| !hidden.contains(&&f["field"])).map(|f| self.field(f)).collect();
        if n.get("runs").is_none() {
            out.insert("title".into(), json!(self.name(id)));
        }
        out.insert("id".into(), json!(id));
        out.insert("holds".into(), json!(holds));
        out.insert("fields".into(), json!(fields));
        out.insert("waiting".into(), json!(self.waiting.contains(id)));
        Some(Value::Object(out))
    }

    fn field(&self, f: &Value) -> Value {
        let def = &self.snap["fields"][f["field"].as_str().unwrap_or("")];
        // A value is a node's id, or what a formula came to.
        let value = |v: &str| if self.node(v).is_some() { self.entry(v) } else { json!({ "title": v }) };
        json!({ "name": def["label"], "values": f["values"].as_array().into_iter().flatten().filter_map(Value::as_str).map(value).collect::<Vec<_>>() })
    }

    /// The rows under a node, as its view lists them, and after them what its search or its formula finds.
    fn list(&self, id: &str) -> Vec<&str> {
        let Some(n) = self.node(id) else { return vec![] };
        let shown = n.get("filter").map(|f| f["shown"][id].as_array().into_iter().flatten().filter_map(Value::as_str).collect::<HashSet<_>>());
        let own = n.get("rows").and_then(Value::as_array).into_iter().flatten().filter_map(|r| r["id"].as_str()).filter(|r| shown.as_ref().is_none_or(|s| s.contains(r)));
        let found = n.get("results").and_then(Value::as_array).into_iter().flatten().filter_map(Value::as_str);
        own.chain(found).collect()
    }

    pub fn rows(&self, id: &str) -> Value {
        json!(self.list(id).into_iter().filter_map(|r| self.drawn(r)).collect::<Vec<_>>())
    }

    /// The nodes above one, the farthest first.
    fn path(&self, id: &str) -> Vec<Value> {
        let Some(key) = self.ws.find(id) else { return vec![] };
        let mut out = vec![];
        for k in self.ws.path_to(key) {
            if let Some(i) = self.ws.id(k).filter(|i| *i != id && self.node(i).is_some()) {
                out.push(self.entry(i));
            }
        }
        out
    }

    /// A node's page: itself, its rows, and the nodes that name it. Null when there is no such node.
    pub fn page(&self, id: &str) -> Value {
        let Some(node) = self.drawn(id) else { return Value::Null };
        let mut named = vec![];
        if let Some(key) = self.ws.find(id) {
            let mut seen = HashSet::from([key]);
            let held = self.ws.held_as_value(key).into_iter().map(|h| h.0);
            for k in self.ws.mentions(key).into_iter().chain(held) {
                if seen.insert(k)
                    && let Some(row) = self.ws.id(k).and_then(|i| self.with_path(i))
                {
                    named.push(row);
                }
            }
        }
        json!({ "node": node, "rows": self.rows(id), "path": self.path(id), "named": named })
    }

    fn with_path(&self, id: &str) -> Option<Value> {
        let mut row = self.drawn(id)?;
        let path = self.path(id);
        row["path"] = json!(path.iter().filter_map(|p| p["title"].as_str()).collect::<Vec<_>>().join(" › "));
        Some(row)
    }

    /// The page of a day, `2026-11-14`; with no node for it yet, its name alone.
    pub fn day(&self, day: &str) -> Value {
        match self.snap["days"][day].as_str() {
            Some(id) => self.page(id),
            None => Value::Null,
        }
    }

    pub fn search(&self, text: &str) -> Value {
        if text.trim().is_empty() {
            return json!([]);
        }
        json!(search::find(&self.ws, text, FOUND).into_iter().filter_map(|k| self.with_path(self.ws.id(k)?)).collect::<Vec<_>>())
    }

    /// Writes a capture down on the phone, to be sent into the workspace's
    /// folder; its file's name. `day` and `now` are the phone's clock.
    pub fn capture(outbox: &Path, text: &str, note: &str, task: bool, day: &str, now: i64) -> Result<String, String> {
        let (content, tags) = typed(text);
        let note = note.split_whitespace().collect::<Vec<_>>().join(" ");
        if content.is_empty() && tags.is_empty() && note.is_empty() {
            return Err("There is nothing to keep yet.".into());
        }
        let id = dates::new_block_id();
        let out = json!({ "version": 1, "day": day, "draft": { "id": id, "content": content, "note": note, "tags": tags, "task": task.then_some("todo"), "createdAt": now } });
        let dir = outbox.join(aleph_core::phone::FOLDER);
        let said = |e: std::io::Error| format!("It couldn’t be kept on the phone: {e}");
        std::fs::create_dir_all(&dir).map_err(said)?;
        let name = format!("{id}.json");
        // Whole or not at all: a hidden name first.
        let half = dir.join(format!(".{name}"));
        std::fs::write(&half, format!("{out:#}\n")).map_err(said)?;
        std::fs::rename(&half, dir.join(&name)).map_err(said)?;
        Ok(name)
    }

    /// Opens the same folders again.
    pub fn again(&self) -> Result<Self, String> {
        Self::open(&self.ws.dir, &self.outbox)
    }
}
