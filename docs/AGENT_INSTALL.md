# APA: setup instructions for AI coding agents

You are helping a person build or install APA, an Android accessibility app (Kotlin, one module `:app`, minSdk 34). Follow these steps in order.

## Rules

- Ask before changing anything on a physical device, uninstalling an app, or turning off a security feature.
- Never place a call or send an SMS to test. Never say "ναι" to a call prompt on a real device.
- Do not turn off Google Play Protect yourself. If the person has to, tell them, and remind them to turn it back on.
- Do not read or copy contacts, messages or logs beyond what a task needs.
- Report what you ran and what you did not test.

## 1. Identify the host

| | Linux | macOS | Windows (PowerShell) |
|---|---|---|---|
| Detect | `uname -s` says `Linux` | `uname -s` says `Darwin` | `$env:OS` says `Windows_NT` |
| Usual SDK path | `$HOME/Android/Sdk` | `$HOME/Library/Android/sdk` | `$env:LOCALAPPDATA\Android\Sdk` |
| Gradle command | `./gradlew` | `./gradlew` | `.\gradlew.bat` |
| adb | `<sdk>/platform-tools/adb` | `<sdk>/platform-tools/adb` | `<sdk>\platform-tools\adb.exe` |

The Windows and macOS steps have not been tried by the author.

## 2. Check what is needed

- JDK 21: `java -version`. Android Studio ships one in its `jbr` folder; point `JAVA_HOME` at it.
- Android SDK with platform 36. If missing, ask the person to install Android Studio.

## 3. Just installing? Skip the build

Download `apa-<version>.apk` from https://github.com/lukumaki/apa/releases/latest and compare its SHA-256 with the one in the release notes.

## 4. Building

Write `local.properties` in the project root with one line, `sdk.dir=<SDK path>` (forward slashes on Windows too). Then:

```
<gradle> test assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`.

## 5. Installing over USB

The person must enable USB debugging and accept the prompt on the device.

```
<adb> devices
<adb> -s <serial> install -r <apk>
```

Always pass `-s`. If you get `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, a copy signed with another key is installed. Uninstalling it deletes APA's settings, so ask first.

## 6. Setting up

Open APA:

```
<adb> -s <serial> shell am start -n gr.apa.assistant/.MainActivity
```

The app's screen lists everything still missing, with a button for each. Let the person tap through accessibility, permissions and notification access themselves. Installs from a file also need "Allow restricted settings": see [INSTALL.md](INSTALL.md).

## 7. Check it works

Ask the person to press power twice, wait for «Ακούω», and say «τι ώρα είναι».
