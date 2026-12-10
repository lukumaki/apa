# Contributing to APA

APA is built for a blind, Greek-speaking user. A change is good if it makes APA easier or more reliable for that person.

## Ways to help

- **Try it on your device** and open an [issue](https://github.com/lukumaki/apa/issues) with what worked and what did not. The **Κοινοποίηση αναφοράς** (share report) button at the bottom of APA's screen gives device facts without contacts or numbers. Read it before posting.
- **Improve the Greek** wording, spoken or on screen.
- **Fix a bug** or add support for a device that behaves differently.

For anything larger than a fix, open an issue first so we can agree on it.

## Making a change

1. Fork, then create a branch.
2. Build and test (see [Building the APK](README.md#building-the-apk)):
   ```bash
   ./gradlew test assembleDebug        # Windows: .\gradlew.bat test assembleDebug
   ```
3. Try it on an Android 14 emulator or device, with the system language set to Greek.
4. Open a pull request. Say what you changed, why, and what you tested it on.

## Ground rules

- Logic goes in `app/src/main/java/gr/apa/assistant/core/` as plain Kotlin, with a unit test.
- No new dependencies without discussing it first.
- Anything the user hears or reads is in Greek.
- APA must never call, send or accept anything the user did not confirm. The help call countdown is the one deliberate exception.
- Never include real contacts, phone numbers or logs in code, issues or pull requests.
- **Never test calls against real numbers.**
- Code from other projects needs a compatible licence and its notice.
