//! What the app calls (`Core.kt`). Every answer is JSON, `{"ok": …}` or
//! `{"error": "…"}`. The app calls from one thread alone, which holds the workspace.

pub mod session;

use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jlong, jstring};
use serde_json::{Value, json};
use session::Session;
use std::cell::RefCell;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::path::Path;

thread_local! {
    static OPEN: RefCell<Option<Session>> = const { RefCell::new(None) };
}

fn text(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(Into::into).unwrap_or_default()
}

/// Hands an answer over. A panic is an answer too: the app says so and goes on.
fn answer(env: &mut JNIEnv, work: impl FnOnce() -> Result<Value, String>) -> jstring {
    let out = match catch_unwind(AssertUnwindSafe(work)) {
        Ok(Ok(v)) => json!({ "ok": v }),
        Ok(Err(e)) => json!({ "error": e }),
        Err(p) => {
            let why = p.downcast_ref::<String>().cloned().or_else(|| p.downcast_ref::<&str>().map(|s| s.to_string()));
            json!({ "error": format!("Something in Aleph broke: {}", why.unwrap_or_default()) })
        }
    };
    env.new_string(out.to_string()).map_or(std::ptr::null_mut(), JString::into_raw)
}

fn ask(env: &mut JNIEnv, get: impl FnOnce(&Session) -> Value) -> jstring {
    answer(env, || OPEN.with_borrow(|s| s.as_ref().map(get).ok_or_else(|| "No workspace is open.".into())))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_sandbranch_aleph_Core_open<'l>(mut env: JNIEnv<'l>, _: JClass<'l>, dir: JString<'l>, outbox: JString<'l>) -> jstring {
    let (dir, outbox) = (text(&mut env, &dir), text(&mut env, &outbox));
    answer(&mut env, || {
        // The one open stays when the new one can't be read.
        let s = Session::open(Path::new(&dir), Path::new(&outbox))?;
        let home = s.home();
        OPEN.set(Some(s));
        Ok(home)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_sandbranch_aleph_Core_page<'l>(mut env: JNIEnv<'l>, _: JClass<'l>, id: JString<'l>) -> jstring {
    let id = text(&mut env, &id);
    ask(&mut env, |s| s.page(&id))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_sandbranch_aleph_Core_rows<'l>(mut env: JNIEnv<'l>, _: JClass<'l>, id: JString<'l>) -> jstring {
    let id = text(&mut env, &id);
    ask(&mut env, |s| s.rows(&id))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_sandbranch_aleph_Core_day<'l>(mut env: JNIEnv<'l>, _: JClass<'l>, day: JString<'l>) -> jstring {
    let day = text(&mut env, &day);
    ask(&mut env, |s| s.day(&day))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_sandbranch_aleph_Core_search<'l>(mut env: JNIEnv<'l>, _: JClass<'l>, words: JString<'l>) -> jstring {
    let words = text(&mut env, &words);
    ask(&mut env, |s| s.search(&words))
}

#[unsafe(no_mangle)]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_io_github_sandbranch_aleph_Core_capture<'l>(mut env: JNIEnv<'l>, _: JClass<'l>, outbox: JString<'l>, words: JString<'l>, note: JString<'l>, task: jboolean, day: JString<'l>, now: jlong) -> jstring {
    let [outbox, words, note, day] = [outbox, words, note, day].map(|s| text(&mut env, &s));
    answer(&mut env, || Session::capture(Path::new(&outbox), &words, &note, task != 0, &day, now).map(Value::from))
}
