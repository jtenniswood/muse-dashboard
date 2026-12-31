# Muse Dashboard USB setup

The downloadable installer is one HTML file. Open it directly in desktop Chrome or Edge. The source template `index.html` requires the build step below. The installer runs from the computer, even offline. Muse sign-in, fetching a token and the connected dashboard require internet access.

## What changes on the Portal

* [WebUSB](https://developer.chrome.com/docs/capabilities/usb) lets you select the device. The Portal must separately authorise [USB debugging](https://developer.android.com/tools/adb). Only approve a computer you trust. The installer uses a temporary ADB key in page memory. No network ADB, account credentials or web server are needed.
* The first check reads model, manufacturer, Android version, CPU compatibility, current user, Home choices and app presence. It checks call mode before transfer and installation. It does not read your dashboard cards.
* Install transfers the included APK to a temporary path, requests a normal Android installation with existing data retained and cleans up the temporary file when connected. Android verifies the app signature. No other applications are removed. The original launcher stays installed.
* The installer opens the dashboard before applying the optional default Home choice. On a first install the Home option is preselected if the previous launcher can be identified. Review or uncheck it before continuing.
* **Set up Hey Muse calls** is off by default. If selected, the installer adds the accessibility service for the official Muse app while keeping existing services. This lets the helper read that app's window and press the voice call control. It opens Hey Muse settings for you to start listening. Microphone and camera permission stay under your control. If you already use the dashboard, leaving the option unchecked preserves your settings.
* No Meta app or token is bundled. If Muse is missing you can add it yourself. For dashboard-only use, pair from a phone.

## Add Muse without an app store

When the Portal has no Muse app, open [Muse from Meta 21.0.0.12.138 on APKPure](https://apkpure.net/muse-from-meta/com.facebook.aura/download/21.0.0.12.138) in a separate tab. APKPure is a third-party download site. Choose **Download APK** for that exact version. Skip ads, store installers, bundles and newer releases. Select the downloaded file on your computer or drag it onto the Muse panel. The installer checks the file locally and checks the transferred copy again on the Portal. You can also bring a matching file from another source. No file is uploaded to a website.

* **Install Muse only** skips all Dashboard changes, including Home and accessibility settings.
* **Install both apps** adds Muse first. If Dashboard installation fails, Muse stays installed. Reconnect and retry the Dashboard step. An existing Muse app is left in place. Setup checks for its package name and does not re-verify an existing app’s signature.
* **Open Muse on Portal** starts the app so you can sign in directly on the Portal. The USB installer never asks for a Meta password.

For maintainers, the accepted file is the standalone ARM64 APK for [com.facebook.aura](https://play.google.com/store/apps/details?id=com.facebook.aura), version code `1062601645`. Before changing the version, verify its package, architecture and signature with Android build tools and compare the signing certificate against the reference below. Test it on Portal before updating the expected version, size and file digest in `portal.mjs`.

| Reference | SHA-256 |
| --- | --- |
| APK | `83d119f14aebab587b5340faec6a2c42785e97d088e6529eb82c0faf22420657` |
| Signing certificate | `a16bbe0247a738bc8f09fef50d890dc177ec875a83a121f877329b1b89667e99` |

## Troubleshooting

* **No Portal listed** — Wake the Portal, check the ADB switch, and try a USB data cable directly connected to the computer. Avoid a charge-only cable. Open the file in a full desktop browser window, outside a file preview. Windows may need an Android USB driver. Managed browsers may restrict USB.
* **Device busy** — Close other USB tools and tabs using the Portal. If you have Android platform tools installed, wait until any other transfers finish, then use `adb kill-server` to release the device. Reconnect the cable.
* **Different signing key** — Update from the same publisher as your original install. A test build and a release build can have different signing keys. The installer never uninstalls the previous build. Uninstalling manually would delete app data including pairing.
* **Connection lost** — Reopen the installer and reconnect to check the installed app and current Home setting before retrying. Android may finish an installation even after a disconnect. If Dashboard is already Home, you can restore stock Home without reinstalling.
* **Muse only connects as a speaker** — See the [pairing guide](../../README.md#send-information-to-portal-home).

## Building the installer

Use Node.js 22 or later and the [Android build instructions](../../README.md#build). Build a publicly shareable APK from a clean checkout so no ignored personal assets are copied into the package. For distribution, set `HEY_MUSE_KEYSTORE`, a non-debug `HEY_MUSE_KEY_ALIAS` and `HEY_MUSE_PASSWORD_FILE` before running `build.sh`. The password file holds the single store and key password on its first line. Keep a protected backup of these signing materials outside the checkout for future updates. Never ship them in a release.

Run the following in `setup/usb`. Set `BUILD_TOOLS` to the folder containing `aapt2` and `apksigner` or put them on PATH. Set JAVA_HOME to the JDK.

```sh
npm ci
npm test
npm run build -- /absolute/path/to/Muse-Dashboard.apk
node tests/browser.mjs dist/Muse-Dashboard-USB-0.70.html
```

The last test uses a local desktop Chrome installation. Supply the path to the matching Muse APK as a second argument after the HTML path to exercise both install modes, transfer corruption and partial failure with simulated USB. Keep this file outside the repository. Use the filename printed by the build for other versions. The build verifies the APK signature, package, version and non-debuggable flag. Check the signing certificate against your release certificate before distribution. The output includes an embedded SHA-256 digest to detect a corrupt APK. Publish the installer checksum independently so recipients can verify the whole HTML file.

The tests simulate Android responses including unsupported hardware, interrupted installation, accessibility preservation, a conflicting signature and restoring Home. The Chrome test exercises the packaged file and uses a simulated transport for device actions. Before promoting a release, test the actual browser chooser, on-device authorisation, fresh install, settings, update and restore on each supported model.
