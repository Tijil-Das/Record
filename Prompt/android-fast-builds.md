# Android Build Speed Rules for the AI Coding Agent

Goal: keep compile and install cycles as short as possible while building and testing the app. Follow these rules unless the user explicitly asks otherwise.

---

## 1. Default Build Behavior

- Build **debug variants only** during development (`assembleDebug`, `installDebug`). Never run `assembleRelease` or `bundleRelease` unless asked.
- Build **only the module you changed**: `./gradlew :app:installDebug` or `./gradlew :feature-x:compileDebugKotlin` instead of a bare `./gradlew build`.
- Never run `clean` unless a build is genuinely corrupted. Clean destroys incremental and cache benefits.
- Use `./gradlew compileDebugKotlin` (or `:module:compileDebugKotlin`) to just check that code compiles. Do not package an APK for a syntax check.
- Do not run lint, unit tests, or instrumented tests as part of every build. Run them only when asked or before finishing a task. Skip with `-x lint -x test`.
- Always use the Gradle wrapper (`./gradlew`), never a separately installed Gradle.
- Pass `--offline` when no new dependencies were added, to avoid network checks.

## 2. gradle.properties (apply once, then leave alone)

```properties
org.gradle.daemon=true
org.gradle.parallel=true
org.gradle.caching=true
org.gradle.configuration-cache=true
org.gradle.jvmargs=-Xmx4g -XX:+UseParallelGC -Dfile.encoding=UTF-8
kotlin.daemon.jvmargs=-Xmx3g
kotlin.incremental=true
android.useAndroidX=true
android.nonTransitiveRClass=true
android.enableJetifier=false
```

- Raise `-Xmx` to 6g or 8g if the machine has 16 GB or more of RAM. Do not exceed roughly half of total RAM.
- Disable Jetifier unless a dependency truly needs it.
- Keep the Gradle daemon alive. Avoid `--no-daemon`.

## 3. Debug Build Configuration (app/build.gradle.kts)

- `isMinifyEnabled = false` and `isShrinkResources = false` for debug.
- Restrict ABIs in debug to the target device or emulator only:
  ```kotlin
  debug {
      ndk { abiFilters += listOf("arm64-v8a") } // or "x86_64" for emulator
  }
  ```
- Use `resourceConfigurations += listOf("en")` (or `androidResources.localeFilters`) for debug to skip packaging every translation.
- Disable PNG crunching in debug: `isCrunchPngs = false`.
- Avoid dynamic dependency versions (`1.+`, `latest.release`). They force network lookups and break caching.
- Avoid build logic that runs on every build, such as timestamps in `BuildConfig` or `versionCode` computed from the date. These invalidate caches every time.

## 4. Dependencies and Annotation Processing

- Prefer **KSP over kapt** (Room, Hilt, Moshi and others all support KSP). kapt is a major slowdown.
- Use the **Gradle version catalog** (`libs.versions.toml`) and keep AGP, Gradle, and Kotlin reasonably current. Each release usually improves speed.
- Remove unused dependencies and unused plugins.
- Use `implementation` instead of `api` to limit recompilation spread across modules.
- Avoid heavy annotation-processing libraries where a simpler option exists.

## 5. Code and Module Structure

- Prefer **multiple smaller modules** over one giant module when the project grows, so unchanged modules come from cache.
- Keep modules loosely coupled. A change in a core module forces everything depending on it to recompile.
- Avoid touching widely used files (base classes, shared constants, core utils) for small changes.
- Do not enable data binding or view binding broadly if Jetpack Compose or plain findViewById is enough. Enable only what is used.
- Keep Compose previews and heavy generated code out of hot paths when possible.

## 6. Install and Run Workflow

- Prefer **Apply Changes** (Android Studio) or `installDebug` over uninstall and reinstall cycles.
- Do not uninstall the app between runs unless data reset is needed.
- Use a physical device or a fast emulator with hardware acceleration (WHPX or Hyper-V on Windows, or HAXM). Use x86_64 images for emulators, not ARM.
- Keep the emulator running between builds. Do not cold boot each time. Use Quick Boot snapshots.
- Use `adb install -r -d` directly if only reinstalling a finished APK.

## 7. Windows-Specific Rules

- Tell the user to add **Windows Defender exclusions** for:
  - The project folder (for example `T:\Coding`)
  - `%USERPROFILE%\.gradle` (or wherever `GRADLE_USER_HOME` points)
  - The Android SDK folder
  - The Android Studio install folder
  - The `build` directories inside projects
- Keep the project, Gradle cache, and SDK on an **SSD**, ideally the same fast drive. Avoid network drives and cloud-synced folders (OneDrive, Dropbox).
- Keep project paths short to avoid path-length problems.
- Set `GRADLE_USER_HOME` to the dev partition if the system drive is slow or low on space.
- Do not run builds while heavy background tasks (antivirus full scans, indexing, large downloads) are active.

## 8. Diagnose Before Guessing

When a build is slow, measure first:

- `./gradlew assembleDebug --profile` produces an HTML report in `build/reports/profile`.
- `./gradlew assembleDebug --scan` gives a detailed online build scan.
- `./gradlew assembleDebug --dry-run` shows which tasks would run.
- Check whether the slow part is **configuration**, **compilation**, **dexing**, **resource merging**, or **install**. Fix the real bottleneck instead of applying random tweaks.
- If a task reruns every time with no source change, find out why (non-deterministic inputs, timestamps, missing declared outputs) and fix it.

## 9. Agent Behavior Rules

1. Make the **smallest possible change** per iteration so incremental compilation stays effective.
2. Batch related edits together, then build once. Do not build after every single line edit.
3. Use `compileDebugKotlin` for quick verification and a full `installDebug` only when the app needs to run.
4. Do not change `build.gradle`, `gradle.properties`, or dependency versions casually. Any such change can invalidate the whole cache and trigger a slow full rebuild.
5. Read the first compile error and fix it before rebuilding. Do not loop through many full builds guessing at fixes.
6. Never run builds in parallel in the same project directory.
7. If a build takes unusually long, stop and run the profiling step instead of retrying blindly.
8. Report to the user which step is slow when it is out of the agent's control (for example Defender scanning or low RAM).

## 10. Quick Reference Commands

| Purpose | Command |
|---|---|
| Fast compile check | `./gradlew :app:compileDebugKotlin --offline` |
| Build and install debug | `./gradlew :app:installDebug` |
| Skip lint and tests | `./gradlew assembleDebug -x lint -x test` |
| Profile a build | `./gradlew assembleDebug --profile` |
| Build scan | `./gradlew assembleDebug --scan` |
| Stop daemons (if stuck) | `./gradlew --stop` |
