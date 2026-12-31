# APA - Accessible Personal Assistant

An Android accessibility app that lets **blind, partially-sighted and elderly Greek-speaking users** operate their tablet by voice. APA is a **UX replacement for touch**: instead of the many small, precise taps a tablet normally demands (find the contact, press the call button, open the TV app, pick a station), the user presses the power button twice and speaks. Everything is audio-first, with spoken Greek prompts throughout.

Speech recognition uses the device's **built-in recognizer (Google, `el-GR`)**, which **sends the recorded audio to Google**. APA includes no speech model of its own and downloads none. When there is no network it asks the recognizer to work offline, which depends on what the device has installed; on the test emulator voice commands did not work without a network.

> **Status: source is version 1.6; the latest downloadable APK may be older.** Developed on an Android 14 emulator. On a physical tablet (Teclast P50) version 1.5 has been tried, including remote help; 1.6 has had its TV controls tried there. Do not rely on it for emergencies without testing it on your own device first.

## Download and Install

**[Download the latest APK](https://github.com/lukumaki/apa/releases/latest)** and follow the **[installation guide with screenshots](docs/INSTALL.md)**.

## Features

- **Greek Voice Control** - fixed, predictable commands that must match exactly (calls and `σταμάτα` are recognized by their first word), so free speech is not guessed into other actions
- **«Ακούω» Before Listening** - APA says it every time the microphone opens, and the microphone opens only after the word, so APA does not hear itself
- **Fuzzy Contact Matching** - copes with distorted transcriptions of names through phonetic normalization and weighted scoring
- **Voice Calling** - always asks for a «ναι» before dialling, offers up to three choices when names are close, and says so if the call never starts
- **Incoming Calls** - announces who is calling and answers or rejects by voice
- **Several Numbers** - if a contact has more than one, APA asks which by type (κινητό, σπίτι, εργασία, άλλο), adding πρώτο or δεύτερο when a type comes twice
- **Emergency Services** - police, fire and ambulance by name, after a «ναι»
- **Family Help Call** - a spoken countdown, then a call to the chosen helper
- **Read SMS** - new messages are read aloud; long numbers and codes digit by digit, links replaced by the word «σύνδεσμος»
- **Read Missed Calls and Notifications** - on request: every new missed call, grouped by caller, and the last 5 notifications
- **TV** - opens the TV app on its **Favourites** list («Αγαπημένα») and plays a station from it by name
- **Assistant** - opens Gemini and starts Gemini Live
- **Pause, Resume and Stop** - for TV and video, with `σταμάτα` always leading back to the home screen
- **Remote Help** - opens AnyDesk, reads the connection number aloud and accepts the helper's connection by voice
- **Voice Menu** - say `κεντρικό μενού` to hear the main commands; the same list opens as a popup on the setup screen
- **Guided Setup Screen** - 25 checks grouped by importance, each with a **Fix** button or step-by-step instructions
- **Self Check** - every 15 minutes APA checks itself and warns aloud if it is switched off or a permission is missing (a force-stopped app cannot)

## Voice Commands

Press power twice, wait for «Ακούω», then say:

| Say (Greek) | Action |
|---|---|
| `κάλεσε [όνομα]` / `τηλεφώνησε [όνομα]` | Find the contact and ask before calling |
| `ναι` (`εντάξει`) / `όχι` (`άκυρο`) | Answer APA's questions, or answer or reject an incoming call |
| `ένα` / `δύο` / `τρία` | Choose between close contact matches |
| `κινητό` / `σπίτι` / `εργασία` / `άλλο` (`πρώτο κινητό`) | Choose which of a contact's numbers to call |
| `αστυνομία` / `φωτιά` (`πυροσβεστική`) / `ασθενοφόρο` | Ask, then call that service (your contact of that name, else 100, 199, 166). The screen must not be locked |
| `βοήθεια` / `θέλω βοήθεια` / `χρειάζομαι βοήθεια` / `κάλεσε βοήθεια` | Call a family helper after a countdown |
| `άνοιξε αναπάντητες` | Read out recent missed calls |
| `άνοιξε ειδοποιήσεις` | Read out recent notifications |
| `κεντρικό μενού` | Read out the main commands, with pauses, then listen for one |
| `τι ώρα είναι` / `τι μέρα είναι (σήμερα)` | Say the day, date and time |
| `άνοιξε βοηθό` | Start Gemini Live |
| `άνοιξε τηλεόραση`, then a station name | Open the TV app on «Αγαπημένα» and play that station |
| `παύση` / `συνέχισε` | Pause or continue TV or video |
| `άνοιξε απομακρυσμένη βοήθεια` | Start remote help and hear the connection number |
| `επανάληψη` / `σύνδεση` | During remote help: repeat the number, or accept the connection |
| `σταμάτα` (anything may follow) | Stop what is playing and go to the home screen |

Anything that opens something starts with `άνοιξε`.

## How It Works

1. The user presses the power button twice, so the screen turns on (the accessibility button works too). A call or an SMS lighting the screen does not start APA
2. APA pauses whatever is playing and says **«Ακούω»**
3. APA listens for about **8 seconds**. A message that was cut off is read again after this exchange, not before it
4. User says e.g. **«κάλεσε Γιώργο»**
5. Google's recognizer transcribes it
6. The fuzzy matcher finds the contact, or APA asks the user to choose between close matches
7. APA asks **«Να καλέσω: …; Πείτε ναι ή όχι.»** and places the call only after «ναι»

If APA hears nothing, or something it does not understand, it asks once more and then cancels.

**The help call is different**, because it must work without a conversation: APA announces whom it will call, gives **3 seconds** to say `σταμάτα` or `όχι`, and then dials. Silence means dial. If another call is ringing at that moment, APA answers it so the user can be heard.

**TV:** APA always opens the app on its **Favourites** list («Αγαπημένα»), asks «Πες μου ποιον σταθμό να επιλέξω.», and looks for the station in that list only. It reads the station names aloud first. A station it cannot find is asked again, up to 3 times.

**Remote help:** APA reads the AnyDesk number, then waits for `επανάληψη` or `σύνδεση`, so the user can talk with the helper in the meantime. After `σύνδεση` it waits up to **30 seconds** for the request and presses through AnyDesk's and Android's confirmation windows.

## Requirements

- **Android 14 (API 34) or newer** - this is the app's `minSdk`
- A device that can place calls and receive SMS, for the phone features
- Google speech recognition and Greek text to speech
- A network connection for recognition
- No model download and no extra storage
- Optional, for the matching commands:
  - **[Gemini app](https://play.google.com/store/search?q=gemini&c=apps)** , from Google
  - **[GreekTV app](https://play.google.com/store/apps/details?id=gr.greektv.app)** , with stations saved in its favourites
  - **[AnyDesk app](https://play.google.com/store/search?q=anydesk&c=apps)** , with its **AD1** control plugin
- Tested on: Android 14 emulator and a Teclast P50 tablet (Android 14), **with the system language set to Greek**.
- Other system languages are untested.

The buttons of other apps are found by their Greek labels or ids, so a different device language or an app update can break those commands.

## Installation

### Building the APK

Only needed if you want to change APA. To just use it, [download the APK](https://github.com/lukumaki/apa/releases/latest).

You need **JDK 21** and the **Android SDK** (platform 36). The easiest way to get both, on any system, is to install [Android Studio](https://developer.android.com/studio) and open the project once.

**Linux / macOS**
```bash
git clone https://github.com/lukumaki/apa.git
cd apa
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # macOS: $HOME/Library/Android/sdk
./gradlew test assembleRelease
```

**Windows** (PowerShell; these steps have not been tried on a Windows machine yet)
```powershell
git clone https://github.com/lukumaki/apa.git
cd apa
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
"sdk.dir=$($env:LOCALAPPDATA -replace '\\','/')/Android/Sdk" | Set-Content -Encoding ascii local.properties
.\gradlew.bat test assembleRelease
```

The first build needs internet. The APK appears in `app/build/outputs/apk/release/`.

The release build is signed with your computer's Android debug key (`.android/debug.keystore` in your user folder). Keep it: without it an update means uninstalling APA and setting it up again. For the same reason your own build cannot be installed over the downloaded one without uninstalling first.

### Install on Device

See the [installation guide with screenshots](docs/INSTALL.md), including what to do when Google Play Protect blocks the install.

1. Transfer the APK to the device
2. Open the APK file
3. Tap "Install" (you may need to allow "Unknown sources")

### Permissions & Master Settings

**⚠️ Enable these master settings first:**

1. **Accessibility Service:** Settings → Accessibility → APA → ON. This is what runs APA, hears the power button wake, and presses buttons in other apps. APA declares itself an accessibility tool. For a sideloaded app you may first need "Allow restricted settings" (App info → ⋮)
2. **Notification access:** Settings → Notification access → APA → ON. Only needed for `άνοιξε ειδοποιήσεις`

**Then grant these permissions** (the **Διόρθωση** (Fix) button under «Ξεκινήστε εδώ» on APA's screen asks for all of them):
- ✅ Microphone
- ✅ Contacts
- ✅ Phone calls
- ✅ Answer calls
- ✅ Phone state
- ✅ Call log (without it every caller is unknown)
- ✅ Receive SMS

### Remote Help

Install AnyDesk and its AD1 plugin, then follow AnyDesk's own setup list: switch the plugin on under Accessibility, allow display over other apps, and exempt both from battery optimization.

## Setup Screen

Meant for the **caregiver** doing the setup, not the person who uses APA day to day. The screen is in Greek.

| Mark | Meaning |
|---|---|
| ✅ | Setting confirmed |
| ❌ | Can be fixed automatically: tap **Διόρθωση** (Android may ask you to confirm) |
| ❔ | Should be checked or changed by hand: tap **Οδηγίες** |

The cards are **Ξεκινήστε εδώ** (start here: permissions, notification access), then critical settings, the help call, waking APA, other accessibility features, and single features. The **Επαφή βοήθειας** (help contact) card picks the person the help call rings. **Κοινοποίηση αναφοράς** (share report) sends a text report with no contacts or numbers, to wherever you choose.

Android does not let apps read the system-wide "Mic access" switch. If APA cannot hear, check that first.

**Set a help contact**, otherwise the help call has nobody to ring.

## Privacy and Safety

Please read this before installing for someone else.

- Recorded audio goes to Google through the speech recognizer.
- APA can read the screen of other apps and press their buttons.
- **Remote help accepts whoever sends the request** once `σύνδεση` is said, including AnyDesk's scam warning. There is no caller check. Anyone connected can see and control the device.
- `σταμάτα` does not end a remote session; end it from the other side.
- APA cannot be woken during a phone call.
- Recognized speech, contact names, messages and notifications can appear in the device log (Logcat).

## Technical Details

- **Module:** `:app`, Kotlin only, no native code and no runtime dependencies
- **Service:** an Android `AccessibilityService` that wakes on screen-on, speaks, listens and acts
- **Core Logic:** a plain Kotlin dialog state machine (`core/`) that turns events into effects, covered by unit tests
- **Speech Recognition:** Android `SpeechRecognizer` (`el-GR`)
- **Speech Output:** Android `TextToSpeech`, with a watchdog that restarts a stuck engine and an error tone when nothing can be spoken
- **Contact Matching:** `SuperFuzzyContactMatcher` from AVA - phonetic normalization, token merging, Levenshtein + substring scoring with ambiguity detection
- **Calls:** announced from Android's real call state; a dialled call is watched, so a call that never starts is reported
- **Notifications:** a `NotificationListenerService`, read only when asked
- **Testing:** debug builds accept typed phrases over `adb`; release builds do not

## Future To-Dos

Ideas to check. **None of this is built or agreed**, and none of these projects is affiliated with APA. The goal would be to let APA handle freer requests and operate more apps than its fixed commands do.

| To check | What it is | First questions |
|---|---|---|
| [Mobilerun](https://github.com/droidrun/mobilerun) | An LLM-agnostic agent that automates mobile devices from natural language commands (MIT licence) | Can APA hand it a spoken Greek request? What does it need to run, what does it cost, and what leaves the device? |
| [OpenMinis](https://github.com/OpenMinis/OpenMinis) | An open source AI agent app across platforms (GPL-3.0 licence) | Can it work next to APA as a separate app? Its code cannot simply be copied into an MIT project |
| [Comet](https://play.google.com/store/apps/details?id=ai.perplexity.comet) | Perplexity's AI browser for Android | Can a blind user drive it by voice, in Greek, with APA opening it? |
| [Scrib](https://f-droid.org/packages/org.scrib.transcriber/) | Free on-device transcriber (GPL-3.0, F-Droid), with Greek-capable models and a live-audio contract, `org.opentranscribe.api` | Can it give offline Greek speech recognition on the tablet? How fast is one spoken command, and how much storage does the model need? Its code cannot be copied into an MIT project, so APA would only call it through the contract |

**Custom launcher (idea, not built):** an optional full-screen home screen, switched on from the APA app and confirmed in Android. It is meant for devices whose screen is always on, plugged in or not: the user touches anywhere to start APA, with no need to double-press the power button. From another app, double-pressing power and saying `σταμάτα` still returns to the home screen.

**Setup check log (idea, not built):** have APA write the result of each setup check (OK, needs fixing, unknown) to its log every time it starts, so a helper debugging a device remotely can see what is missing without looking at the screen.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Using an AI coding agent? Point it at [docs/AGENT_INSTALL.md](docs/AGENT_INSTALL.md).

## Acknowledgements

[AVA - Aggelos Voice Assistant](https://github.com/t4paN/AVA) by t4paN, MIT licence, for Greek contact matching (`app/src/main/java/gr/apa/assistant/ava/`).
This README follows the structure and parts of the wording of AVA's README.

The TV commands work with the [GreekTV app](https://play.google.com/store/apps/details?id=gr.greektv.app), installed separately from Google Play.
APA is an independent project, not affiliated with or endorsed by its developer, and includes none of its code or content.

## License

MIT License - see [LICENSE](LICENSE) for details. Code from AVA keeps its own MIT copyright notice.
