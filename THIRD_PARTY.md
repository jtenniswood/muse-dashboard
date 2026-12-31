# Third-party components

- Vosk Android 0.3.47, [Vosk API](https://github.com/alphacep/vosk-api), Apache 2.0.
- Vosk Small English Model 0.15, [Vosk Models](https://alphacephei.com/vosk/models), Apache 2.0.
- [Inter](https://rsms.me/inter/), SIL Open Font License 1.1, included as Inter-OFL.txt.
- Java Native Access 5.13.0, [JNA](https://github.com/java-native-access/jna), used under Apache 2.0.

- [Muse Portal](https://github.com/THATMUCH/Muse_portal), Apache 2.0. Its Kotlin implementation of the Muse device protocol and Android Bluetooth transport, image loader and adapted avatar reader, cache and player are included under `vendor/portal-muse`, with their original license and notice.
- [Kotlin standard library](https://github.com/JetBrains/kotlin), [OkHttp](https://github.com/square/okhttp), and [Okio](https://github.com/square/okio), Apache 2.0.
- [Bouncy Castle Java](https://www.bouncycastle.org/licence.html), Bouncy Castle license.

- [ZXing Core](https://github.com/zxing/zxing), Apache 2.0, decodes setup QR codes on the Portal.
- [QR Code Generator for JavaScript](https://github.com/kazuhikoarase/qrcode-generator), MIT, bundled in the offline pairing page with its license.

- [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd), BSD 3-Clause, serves the temporary local token page. Its license is included under `assets/token-transfer`.
- [Forge](https://github.com/digitalbazaar/forge), BSD 3-Clause or GPLv2, used under BSD 3-Clause and bundled with its license.

The public build uses an original speech bubble icon. When paired, the launcher uses the avatar provided by the user's Muse account. Account artwork, personal fallback images and the official Muse app are not distributed in this repository.

The headset portrait in `assets/call-portrait.png` was generated for this project from a character reference. It is separate from the Muse app and its downloaded avatars.

The Apache 2.0 license for the components listed above is included in LICENSE-Apache-2.0.txt.

The separate browser installer uses [Tango ADB](https://github.com/yume-chan/ya-webadb) and its WebUSB transport under the MIT license. The build includes the bundled modules’ license notices in the installer footer. The offline QR helper includes its own license.
