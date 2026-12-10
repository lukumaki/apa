# Installing APA

For the person setting up the tablet. It takes about 10 minutes.

The screenshots come from an Android 14 emulator set to Greek. Your tablet may look a little different.

**Before you start:** the tablet needs Android 14 or newer, an internet connection, and Greek as its system language.

> **Why all these warnings?** APA is not on Google Play, and it asks for powerful access (it can read the screen, press buttons, place calls and read SMS). Android warns about any such app. Only install the file downloaded from this project's [Releases page](https://github.com/lukumaki/apa/releases).

## Part 1: Install the app

**1. Download `apa-1.4.2.apk`** from the [Releases page](https://github.com/lukumaki/apa/releases/latest), on the tablet.

**2. Open it** from the Downloads folder.

<img src="images/01-downloads.png" width="300" alt="The APK file in the Downloads folder">

**3. Android blocks unknown apps.** Tap **Ρυθμίσεις** (Settings).

<img src="images/02-unknown-source.png" width="300" alt="Android message blocking unknown apps, with a Settings button">

**4. Turn on "Να επιτρέπεται από αυτήν την πηγή"** (Allow from this source), then go back. The name at the top is the app you opened the file with, so yours may say Chrome or Files.

<img src="images/03-allow-source.png" width="300" alt="The Allow from this source switch, turned on">

**5. Tap Εγκατάσταση** (Install).

<img src="images/04-install.png" width="300" alt="Install confirmation for APA">

## Part 2: Get past Google Play Protect

**6. Play Protect may stop the install.** Tap **Περισσότερες λεπτομέρειες** (More details).

<img src="images/05-play-protect.png" width="300" alt="Play Protect warning with a More details link">

**7. Tap Εγκατάσταση χωρίς σάρωση** (Install without scanning). Then skip to Part 3.

<img src="images/06-install-without-scanning.png" width="300" alt="Play Protect details showing Install without scanning">

### No "install without scanning" option?

On some tablets it is not offered. Then **Play Protect has to be turned off completely** before installing:

1. Open **Play Store**, tap your profile picture, then **Play Protect**.
2. Tap the **gear** at the top right.

   <img src="images/07-play-protect-gear.png" width="300" alt="Play Protect page with the gear at the top right">

3. Turn off the top switch, **Σάρωση εφαρμογών με το Play Protect** (Scan apps with Play Protect), and confirm. The picture shows it before turning it off.

   <img src="images/08-play-protect-off.png" width="300" alt="Play Protect settings; the top switch is the one to turn off">

4. Open `apa-1.4.2.apk` again and install it.
5. **Turn Play Protect back on** as soon as APA is installed. While it is off, no app on the tablet is checked.

## Part 3: Set up APA

**8. Tap Άνοιγμα** (Open).

<img src="images/09-installed.png" width="300" alt="APA installed, with an Open button">

**9. APA's setup screen shows what is missing.** ✅ is done, ❌ has a **Διόρθωση** (Fix) button, ❔ has an **Οδηγίες** (Instructions) button.

<img src="images/10-setup-screen.png" width="300" alt="APA setup screen with its checklist">

**10. Under «Ξεκινήστε εδώ» (Start here), tap Διόρθωση next to «Επιβεβαίωση όλων των απαραίτητων αδειών»** (Confirm all necessary permissions) and allow every question.

<img src="images/11-allow-permission.png" width="300" alt="Android asking to allow the microphone">

## Part 4: Allow "restricted settings"

Android blocks accessibility for apps installed from a file. You have to try once, then unblock.

**11. Go to Settings → Accessibility (Προσβασιμότητα) → APA.** A "Restricted setting" message appears. Tap **OK**.

<img src="images/12-restricted-setting.png" width="300" alt="Restricted setting message with an OK button">

**12. Go to Settings → Apps → APA.** This option is easy to miss:

1. Tap the **three dots ⋮** in the very top right corner.
2. Tap **Επιτρέπονται περιορισμένες ρυθμίσεις** (Allow restricted settings).

No three dots? Do step 11 first: they usually appear only after Android has blocked the setting once.

<img src="images/13-allow-restricted.png" width="400" alt="Red circle 1 on the three dots at the top right, red box 2 on Allow restricted settings">

**13. Go back to Settings → Accessibility → APA** and turn on the switch.

<img src="images/14-accessibility-switch.png" width="300" alt="APA accessibility page with its switch">

**14. Tap Ναι** (Yes). APA is now running.

<img src="images/15-accessibility-confirm.png" width="300" alt="Confirmation to give APA full control, with Yes and No">

## Part 5: Finish

**15. Open APA again. Tap Οδηγίες next to «Πρόσβαση στις ειδοποιήσεις»** (Notification access), then **Άνοιγμα ρυθμίσεων** (Open settings).

<img src="images/16-how-to-popup.png" width="300" alt="APA popup explaining notification access">

**16. Turn on the notification access switch** and confirm.

<img src="images/17-notification-access.png" width="300" alt="Notification access switch for APA">

**17. In the «Επαφή βοήθειας» (Help contact) card at the bottom, choose the person** APA calls when help is asked for.

**18. Work through the remaining ❌ and ❔ rows.** Some ❔ rows cannot be detected by the app and stay that way after you have checked them.

## Try it

Press the **power button twice**, wait for **«Ακούω»**, and say **«τι ώρα είναι»**.
