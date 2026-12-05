# APA - Accessible Personal Assistant

An Android accessibility app that lets **blind, partially-sighted and elderly Greek-speaking users** operate their tablet by voice. Instead of the many small, precise taps a tablet normally demands, the user presses the power button twice and speaks. Everything is audio-first, with spoken Greek prompts throughout.

> **Status: version 1.0, tried on an Android 14 emulator only.** It has not been tested on a physical tablet. Do not rely on it for emergencies without testing it on your own device first.

Speech recognition uses the device's built-in recognizer (**Google**, `el-GR`), which **sends the recorded audio to Google**.

## Features

- **Voice Calling** - calls a contact by name, with fuzzy Greek contact matching, and asks which one when several match
- **Incoming Calls** - announces the caller and answers or rejects by voice
- **Family Help Call** - a short countdown, then calls a helper you configured
- **Read Missed Calls, SMS and Notifications** - announced aloud
- **TV** - opens a TV app and plays a station from its favourites by name
- **Assistant** - opens Gemini Live
- **Remote Help** - opens AnyDesk, reads the connection number aloud and accepts the connection by voice
- **Audio-First UX** - Greek TTS announcements, and «Ακούω» every time the microphone opens

## Voice Commands

Press power twice, wait for «Ακούω», then say:

| Say (Greek) | Action |
|---|---|
| `κάλεσε [όνομα]` / `τηλεφώνησε [όνομα]`, then `ναι` | Call the matching contact |
| `ναι` / `όχι` | Answer or reject an incoming call |
| `βοήθεια` / `θέλω βοήθεια` / `χρειάζομαι βοήθεια` | Call a family helper after a countdown |
| `άνοιξε αναπάντητες` | Read out recent missed calls |
| `άνοιξε ειδοποιήσεις` | Read out up to 5 notifications |
| `τι ώρα είναι` | Say the time |
| `άνοιξε βοηθό` | Start Gemini Live |
| `άνοιξε τηλεόραση`, then a station name | Play a favourite station |
| `παύση` / `συνέχισε` | Pause or continue TV or video |
| `άνοιξε απομακρυσμένη βοήθεια`, then `επανάληψη` or `σύνδεση` | Remote help with AnyDesk |
| `σταμάτα` | Stop what is playing and go to the home screen |

## Requirements

- **Android 14 (API 34) or newer** - this is the app's `minSdk`
- Google speech recognition and Greek text to speech
- A network connection for recognition
- Optional, for the matching commands: Gemini, the `gr.greektv.app` TV app, AnyDesk with its AD1 control plugin

Screen buttons of other apps are found by their Greek labels or ids, so a different device language or an app update can break those commands.

## Installation

### Building the APK

```bash
./gradlew test assembleRelease
```

You need JDK 21 and the Android SDK (`sdk.dir` in `local.properties`). The APK will be in `app/build/outputs/apk/release/`. It is signed with your local Android debug key, which is fine for installing on your own device and not for distribution.

### Permissions & Master Settings

1. **Accessibility Service:** Settings → Accessibility → APA → ON (you may need "Allow restricted settings" first). APA declares itself an accessibility tool.
2. Open APA and grant the permissions it lists (microphone, contacts, phone calls, call log, SMS), and set the family helper numbers.
3. **Notification access** → APA → ON, only for `άνοιξε ειδοποιήσεις`.

## Privacy and Safety

Please read this before installing for someone else.

- Recorded audio goes to Google through the speech recognizer.
- APA can read the screen of other apps and press their buttons.
- **Remote help accepts whoever sends the request** once `σύνδεση` is said, including AnyDesk's scam warning. There is no caller check. Anyone connected can see and control the device.
- `σταμάτα` does not end a remote session; end it from the other side.
- Recognized speech, messages and notifications can appear in the device log (Logcat).

## Technical Details

- **Language:** Kotlin, no runtime dependencies
- **Core logic:** a plain Kotlin dialog state machine (`core/`) with unit tests
- **Speech:** Android `SpeechRecognizer` (`el-GR`) and `TextToSpeech`
- **Contact Matching:** `SuperFuzzyContactMatcher` from AVA - phonetic normalization, token merging, Levenshtein + substring scoring with ambiguity detection
- **Debug builds** accept typed phrases over `adb` for testing; release builds do not

## Acknowledgements

Greek contact matching (`app/src/main/java/gr/apa/assistant/ava/`) comes from [AVA - Aggelos Voice Assistant](https://github.com/t4paN/AVA) by t4paN, MIT licence, kept in that folder. Parts of this README follow the wording of AVA's README.

## License

MIT License - see [LICENSE](LICENSE) for details. Code from AVA keeps its own MIT copyright notice.
