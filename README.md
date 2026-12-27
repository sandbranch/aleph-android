# Aleph for Android, a demo

[Aleph](https://github.com/macedotavares/aleph) keeps notes as an outline in plain Org files. This is an Android app for reading such a workspace and adding to it from a phone. It isn't an official Aleph app.

<p><img src="docs/notebook.png" width="200" alt="The Notebook"> <img src="docs/page.png" width="200" alt="A project's page, with its fields and what mentions it"> <img src="docs/day.png" width="200" alt="Today, with a note just captured"> <img src="docs/dark.png" width="200" alt="A person's page in the dark theme"></p>

[Download](https://github.com/sandbranch/aleph-android/releases/latest) the `.apk` and open it on a phone with Android 10 or newer. Android asks first whether the browser or file manager may install apps.

## What it does

- Opens on today. The Notebook, Calendar, Library, tags, properties and favorites are a tap away.
- Shows rows with their tasks, tags, notes, fields, formulas, pictures and links, opens them in place, and lists what mentions a page.
- Finds nodes as you type.
- Captures a note, a task or both; `#words` become tags. It shows in today at once.

## How it works

The screens are Kotlin and Jetpack Compose. The workspace is read by `aleph-core`, the same Rust that [aleph-rust](https://github.com/sandbranch/aleph-rust) runs on the desktop, built into the app (`rust/`).

**It never changes an Org file.** You choose the workspace's folder with Android's own picker, in the phone's storage or in an app that syncs it. The app reads a copy of its own. A captured note goes into the folder as a small file of its own, `captures/<id>.json`, in the format of Aleph's iPhone app. The desktop puts it in its day and deletes the file. Aleph does this by itself; aleph-rust does once Settings › Storage › "Work with the phone" is on, in versions after 0.3.4.

A note stays on the phone until the folder gives back the same bytes, so one taken while the folder is away isn't lost.

It asks for no permissions, not even for the internet: getting the folder to the phone is a sync app's work.

## What it doesn't do

It can't edit or tick off what is there. Searches by meaning find nothing here, and there are no graph and no map. Lists laid out as cards or tabs show as rows. It has been run on an emulator with Android 17 and on no real phone yet.

A workspace of 58,000 headings opened in about three seconds on that emulator.

## Building

The Android SDK with its NDK, Java 21, and Rust 1.93 with its Android targets:

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
export ANDROID_HOME=/where/the/sdk/is
./gradlew assembleRelease          # the app, its Rust core first
cd rust && cargo test              # what the screens are handed
```

## License

GPL-3.0-or-later, as `aleph-core` is. The fonts are Geist and Geist Mono (SIL Open Font License, `licenses/Geist-OFL.txt`) and Source Serif 4 (`licenses/SourceSerif4-LICENSE.md`).
