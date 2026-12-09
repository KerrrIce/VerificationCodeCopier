# VerificationCodeCopier

Code Copier finds one-time verification codes in incoming SMS messages on Android. It copies clear matches to your clipboard and offers uncertain matches in a notification with a **Copy** button. The app processes messages on your phone and requires Android 13 or later.

## Install and set up

1. On your phone, open the [latest GitHub release](https://github.com/KerrrIce/VerificationCodeCopier/releases/latest) and download the APK under **Assets**.
2. Open the downloaded APK and install it. If Android prompts you, allow app installs from the browser or file manager you used. If Samsung Auto Blocker prevents the install, you can temporarily turn it off in **Settings → Security and privacy → Auto Blocker** and turn it back on afterward.
3. Open **Code Copier** once. In the **Setup** card, grant **Receive SMS** and **Notifications**. Follow the battery and unused-app settings in the same card if Android puts the app to sleep or removes its permissions.
4. Send your phone an SMS such as `Your verification code is 482913`. Check the app’s **Status** card for the result, then paste the code from the clipboard.

If **Receive SMS** is unavailable, open **Settings → Apps → Code Copier → ⋮ → Allow restricted settings**, if that option is available, and try again. If your installer still blocks SMS permission, try installing the APK over USB with [ADB](https://developer.android.com/tools/adb).

If you previously installed a debug build, Android may require you to uninstall it before installing this release. Uninstalling clears the app’s settings and recent codes.

## Use Code Copier

- Use **Test a message** to see how a text was evaluated. You can also share a text from your messaging app to Code Copier.
- Open **Detection settings** to adjust keywords, block senders, or set rules for specific senders.
- Add **Code Copier** to Android’s Quick Settings to pause or resume copying. Touch and hold the tile to open the app.
- **Recent codes** stores up to 20 matches on your phone. You can clear the list in the app. **Mark copied codes as sensitive** hides the Android clipboard preview and may also hide the code from keyboard suggestions.

Code Copier works with SMS. RCS chat messages don’t reach the app, and Android may delay delivery of some verification texts.

## Build from source

Open this repository in Android Studio with Android SDK API 37 installed, or run `./gradlew assembleDebug` from the repository root.
