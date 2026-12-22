# Muse Dashboard

An unofficial Android 10 launcher for the Meta Portal Mini. Bring your Muse avatar, reminders, calendar, weather and email summaries together on one screen.

The launcher works alongside the official Muse app. It listens for “Hey Muse” on the device, then hands the microphone over to the official Muse app and uses Android accessibility to press its call button.

## Getting started

### USB installer preview

Use **Muse Dashboard USB** to install Muse, Dashboard or both without a Portal app store or terminal. The installer includes the signed dashboard and an offline pairing QR helper. You supply the official Muse app separately for voice calls.

1. Open the downloaded HTML file directly in desktop Chrome or Edge. Use a powered, awake Portal with **ADB enabled** and a USB data cable.
2. Click **Choose Portal**, select your Portal and approve USB debugging on its screen. Leave **Always allow** off. The installer checks compatibility before offering changes.
3. If Muse is missing and you want it, follow the installer’s [Muse 21.0.0.12.138 download link](https://apkpure.net/muse-from-meta/com.facebook.aura/download/21.0.0.12.138). APKPure is a third-party site. Save the single 63.1 MB APK on your computer. Return to setup and drop it on **Add Muse for voice calls** or click **Choose Muse APK**. Wait for **verified**.
4. Choose **Install Muse only** to leave your Home screen and Dashboard untouched. Or review the Home and optional **Hey Muse calls** settings and choose **Install both apps**. If you skipped the file or already have Muse, choose **Install dashboard** or **Update dashboard**.
5. After a fresh Muse install, choose **Open Muse on Portal** and sign in on the device. If you chose calls, tap **Start listening** under Launcher settings → Hey Muse and approve microphone access. For cards and the avatar, [pair with Muse](#send-information-to-portal-home).
6. Click **Finish & disconnect**. Turn USB debugging off when done.

The installer targets Meta or Facebook touchscreen Portals with 64-bit ARM, Android 10 or newer, the owner profile and the stock Portal launcher. Hardware checks have been run on Portal Mini. Other models remain unverified. Portal TV and devices running Android 9 are unsupported.

To go back, **Undo Home change** restores the previous launcher during setup. Later you can reconnect, choose **Restore original Portal Home** and confirm. This keeps Dashboard, pairing and voice settings. Stop listening separately in Launcher settings if needed.

See [USB setup and troubleshooting](setup/usb/README.md) for compatibility, signing, installation from source and test instructions.

### Manual installation

1. [Build the Android app](#build) and install the APK with `adb install -r /path/to/Hey-Muse-Helper.apk`.
2. [Test voice calls](#first-test-on-the-portal) with the official Muse app signed in.
3. [Pair the dashboard](#send-information-to-portal-home) to receive cards and the avatar from your account.
4. To make the dashboard your default launcher, save your current Home component and select Muse Dashboard.

```sh
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
adb shell cmd package set-home-activity --user 0 ai.portal.heymuse/.PortalHomeActivity
```

This project is independent of Meta. Keep pairing tokens, screenshots of personal cards and signing keys private.

## Home launcher

- Swipe horizontally or tap **Home** and **Apps** to change tabs. Home shows the Muse dashboard. Swipe up through the topics to shrink the portrait just below the tabs. Cards fade behind it. Home uses the paired avatar’s silent close-up, stretch and idle reactions, with the face centered across clips. Tap the Home tab to scroll back to the top.
- Say **“Hey Muse”** or tap Jolly on Home to start a live voice call in the official Muse app. After a call opened by the launcher ends, the Home dashboard comes back. Tap a message in the speech bubble to dismiss that message. The permanent greeting stays. Manage listening in Launcher settings. Both tabs show the clock at the top right.
- Tap **Show more** at the bottom of a card to see the full list, forecast or message. Tap **Show less** to return to the preview. Each card expands separately and stays open when you check off an item.
- Press Home to use the launcher normally during a call. The launcher leaves audio with the official Muse app. While a call recording session is present, the avatar wears a headset. Tap the avatar or **Switch back to Muse** to return to the same call. Messages resume after the call ends. Portal firmware may silence or disconnect background calls.
- Open **Launcher settings** from its app tile. The system **Settings** tile still opens the Portal’s own settings.
- Hold a tile to enter edit mode. Hold and drag to reorder it. The grid shifts as you move. Tap a tile in edit mode to move, hide, or request uninstall where available. The usual tabs are hidden while editing. The on-screen edit panel lists the available actions, and **Hidden apps** restores hidden tiles. Uninstall opens Android’s own confirmation.
- **Dim standby** keeps the launcher visible at low brightness after 30 seconds, even when wake-word listening is off. The first touch restores brightness and leaves the current tab in place. If enabled, Hey Muse can listen in dim standby. Android manages sleep when another app is open.

On the test Portal Mini, Android’s Home button resolves to `ai.portal.heymuse/.PortalHomeActivity`. To restore the stock Portal Home activity on that device, use:

```sh
adb shell cmd package set-home-activity --user 0 \
  com.facebook.alohaapps.launcher/com.facebook.aloha.app.home.touch.HomeActivity
```

## Launcher settings

- **Hey Muse** shows the wake-word status and lets you start or stop listening.
- **Home screen** contains dim standby and opens the app grid editor.
- **Muse display** groups device pairing, Home card controls, and disconnect.
- **Call setup** contains the test call, accessibility settings, and the optional call-button override.

## First test on the Portal

1. Make a manual voice call from the official Muse app.
2. Install the helper via ADB. The helper appears as **Hey Muse Helper**.
3. Enable **Hey Muse call button** in Android Accessibility settings. Portal firmware may hide the normal settings screen. [Kiosk Satellite's Portal notes](https://github.com/jxlarrea/kiosk-satellite/blob/main/docs/portal.md) describe enabling a service over ADB while retaining other entries. The helper's component is `ai.portal.heymuse/.MuseButtons`.
4. Open the helper and press **Test call**. That test does not ask for microphone permission. If Muse opens without entering a call, the helper needs the exact accessibility label or resource ID used by that version of the app. Enter it in the optional label field. The helper only presses a matching accessibility control in the official app.
5. Return to the helper, tap **Start listening**, and allow microphone access. Say “Hey Muse”, pause briefly, and wait for Muse to open. Use **Stop listening** in the helper or notification to turn it off.

The helper remembers whether listening is enabled. The helper does not open itself when the accessibility service reconnects. On a Portal that silences background microphones, leave the helper screen visible for reliable wake-word detection. It pauses while a voice call uses the microphone and resumes when the call ends. After a call started by the helper ends, it returns once to the listening screen if Muse is still the visible app. In true sleep, the Portal’s wake screen blocked completing a live Muse call during testing. The helper pauses in true sleep and rearms when the display wakes. Muse handles the voice call using its normal connection.

## Send information to Portal Home

The Home tab shows a setup card until the Portal is paired. Scan its QR with your phone to open the official SDK token page, or tap **Open pairing setup** on the Portal to go straight to Bluetooth pairing. After pairing, the dashboard can receive a separate card for each topic.

1. In the USB installer's final step, choose **Pair using your phone → Open offline QR helper**, or open [Muse-Pairing-QR.html](setup/Muse-Pairing-QR.html) on your computer. Paste a [Muse Gadget SDK token](https://gadgets.muse.ai/settings/sdk-tokens). The file works offline. The code contains your token, so keep it private.
2. On the Portal, open **Launcher settings → Muse display → Bluetooth pairing → Scan setup QR** and hold the Mac screen in front of its camera. A successful scan starts Bluetooth pairing. You can also enter the token manually and tap **Start Bluetooth pairing**. On your phone, open the Muse app and go to **Settings → Devices → Developer mode**. Enable **Allow community devices**, tap **Add Device**, and select the `MuseGadget…` name shown on the Portal. If offered, choose **Use current connection** so the Portal stays on its existing network.
3. When the Portal says it is connected, ask Muse to “Show ‘Dinner at 7’ on Portal Home.” Use the Home tab to see the card. Use the × on a card to dismiss just that topic.

**If the Portal only works as a speaker or the phone times out**

1. On the Portal, open **Launcher settings → Muse display → Bluetooth pairing**. If the window has closed, tap **Retry Bluetooth pairing** to reuse the saved token.
2. Tap **Open Portal Bluetooth** and leave the screen open. This makes the Portal discoverable to nearby devices and lets Android show pairing prompts. You don't need to choose your phone from this list.
3. On the phone, start from **Muse → Settings → Devices → Add Device**. Choose the `MuseGadget…` name shown by the launcher. Approve only your own phone and check that any codes match. Continue through the community device and network steps in Muse.
4. Leave the Portal’s Bluetooth screen after setup. Check for **Connected as Portal Home** in Launcher settings. Audio playback by itself only confirms the speaker connection.

The setup window lasts ten minutes. While open, you can retry in Muse directly. To restart from scratch with the same token, tap **Close pairing window**, then **Retry Bluetooth pairing**.

### Visual dashboard

**Launcher settings → Muse display → View dashboard** opens your live cards. Only updates received from Muse appear. To remove all saved cards use **Clear all Home cards**.

Ask Muse to “Show today’s forecast with an animated weather graphic and put my reminders on a separate card on Portal Home.” The launcher displays what Muse sends. It does not schedule or fetch forecasts itself.

Try asking Muse “Make my Calendar card urgent for the next 15 minutes” or “Keep Weather at low priority.” Muse can assign **urgent**, **high**, **normal** or **low** to each topic. The order is the only visible indicator. Ties show the most recently updated card first. Unranked cards start at normal. A temporary change returns to the previous standing priority on the Portal’s clock.

Home keeps up to 12 topics. If full, the oldest card at the lowest priority makes room first. A new topic below all 12 existing priorities is declined. Updating the same topic replaces the content and preserves its priority unless Muse changes it. Topic matching ignores case. A missing topic uses the title or falls back to Muse.

Each card has one heading. For example, a Calendar card titled **Family** shows **Family** above its events. The topic still identifies the card for updates, priority and removal. When Muse omits the title, Home shows the topic or **Muse update** if both are missing.

The launcher registers these commands through the [Muse Gadget SDK device protocol](https://github.com/meta/muse-gadget-sdk/blob/main/protocols/DEVICE.md). Each card accepts an optional `topic`, `title`, `priority` and `priority_seconds`. Supply a whole number of seconds from 1 to 604800 alongside a priority for a temporary override. An explicit priority without a duration replaces the standing level and ends any override.

- `display.set_priority` changes an existing card with `topic` and `priority`, plus optional `priority_seconds`. It leaves content and update time intact. For example, `{"topic":"Calendar","priority":"urgent","priority_seconds":900}` promotes Calendar for 15 minutes.

- `display.show_bubble` shows `text` above the avatar for 60 seconds by default. Use up to 80 characters and set `seconds` from 5 to 3600. Four message slots rotate every eight seconds, newest first, followed by the wake phrase and a local greeting. The Portal shows Good Morning from 5 am, Good Afternoon from noon and Good Evening from 6 pm. Specify `slot` (1–4) to update a particular message. Otherwise the Portal reuses a match, then a free slot, then the oldest. `display.clear_bubble` clears one specified slot or all messages when omitted. While scrolled down, tap **Home** to read the bubble. Neither command changes cards.
- `display.show_emails` shows up to 12 new messages from Muse in `emails`, each with a sender, Muse-written summary and optional time. Muse is asked to highlight actions and deadlines in its own words. A summary is required for each message. The launcher ignores raw previews, subjects and message bodies supplied in email rows. The default topic is **New emails**. Send the current list to replace the card, or clear the topic when no messages remain. This displays email details on the shared screen and stores them like other cards until removed or replaced. The launcher has no mailbox access and never marks messages as read.
- `display.show_calendar` takes up to 12 events with day, time, text and optional location. Events appear in the order received, grouped by day.
- `display.show_reminders` and `display.show_todos` accept up to 12 items, each a string or an object with text and optional due and done fields. For reminders, send a date (YYYY-MM-DD) or ISO timestamp with offset. The Portal displays relative times and refreshes them every minute. On upgrade, a weekday or month and day without a year is anchored to its next occurrence, including today. Unrecognized existing labels keep their wording. Taps update the local list. Matching text and due labels retain their checked state when Muse refreshes the list without specifying done. The Portal does not change calendar or task accounts or schedule alarms.
- `display.show_weather` takes temperature, condition and an optional icon (sun, cloud, rain, snow or moon). Forecast entries can add up to five day and temperature pairs.
- `display.show_card` displays a message up to 600 characters and an optional graphic.
- `display.show_graphic` accepts sun, cloud, rain, bars, line or progress. For bars or line, supply 2 to 12 nonnegative values. For progress, supply one percentage in an array.
- `display.show_image` accepts one direct public HTTPS image URL up to 4 MiB or inline base64 data up to 1 MiB decoded. PNG, JPEG, GIF and WebP are supported. Animated GIF and WebP loop on screen. Remote hosts can see the Portal network’s public IP address on a fetch.
- `display.clear_card` removes the specified topic or, if omitted, the newest card.

Cards persist in private app storage and can be read by anyone looking at the Portal. The paired session can supply muted idle and expression clips for the portrait. Tabs pause and resume the current clip. Before pairing, the public build shows a speech bubble icon. You can provide your own local portrait at `assets/jolly-home-portrait.png`.

### Isolated dashboard tests

Build with `bash tests/build.sh BUILD_TOOLS ANDROID_JAR LAUNCHER_APK TEST_APK` using the same Java and keystore settings as the launcher. Install the test APK with ADB, then run `adb shell am instrument -w ai.portal.heymuse.dashboardtest/.DashboardTest`. The test app has separate storage and no network permissions. Remove it with `adb uninstall ai.portal.heymuse.dashboardtest` when finished.

### Paste the token in a browser on the same Wi-Fi

1. On the Portal, open **Launcher settings → Muse display → Bluetooth pairing → Paste over Wi-Fi**.
2. Open the exact address shown on the Portal in a phone or computer browser, including `http://` and the port. Paste the SDK token and select **Send to Portal**.
3. Match the confirmation code on the two screens. Tap **Use token and start Bluetooth pairing** on the Portal, then finish pairing in the Muse app.

The page encrypts the token before it submits it. The page itself is served over local HTTP, so use a Wi-Fi network you trust. The page closes after three minutes and the Portal accepts one transfer per session.

### Paste with the Mac helper

1. Connect your Mac and Portal to the same local network. On the Portal, open **Launcher settings → Muse display → Bluetooth pairing → Use Mac transfer helper**.
2. Open [Paste-Muse-Token.command](setup/Paste-Muse-Token.command) on your Mac. Enter the Portal's local address and verify that the fingerprint matches the Portal screen before pasting the token.
3. Check that the confirmation code matches on both screens. Tap **Use token and start Bluetooth pairing** on the Portal, then finish in the Muse app on your phone.

This transfer uses TLS with a temporary certificate you verify on the Portal. The receiver opens for three minutes, accepts one token, and closes when you leave setup. The Mac helper does not put the token in its command history or write it to a file.

## Build

Use JDK 17, Android SDK platform 35 and Build Tools 36.1.0. Put [Vosk Android 0.3.47](https://repo.maven.apache.org/maven2/com/alphacephei/vosk-android/0.3.47/), [JNA Android 5.13.0](https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.13.0/) and the [small US English model 0.15](https://alphacephei.com/vosk/models) in a dependency directory as `vosk.aar`, `jna.aar`, and `model.zip`.

Set `HEY_MUSE_KEYSTORE` to a test keystore with the standard Android debug alias and password. Keep it to sign future test updates. Then run:

```sh
python3 scripts/fetch-muse-deps.py /path/to/muse-deps
export MUSE_GADGET_DEPS=/path/to/muse-deps
./build.sh /path/to/build-tools/36.1.0 /path/to/android-35/android.jar \
  /path/to/JDK_17 /path/to/dependencies /path/to/Hey-Muse-Helper.apk
```

The APK targets ARM64. The launcher has been tested on a Portal Mini running Android 10.
