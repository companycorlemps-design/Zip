# CCL POS — aplikasyon Android (WebView + pon enprimant)

Aplikasyon sa a anbake paj `index.html` ou a (nan `app/src/main/assets/`) epi ekspoze pon
`window.CCLAndroid` ke paj la deja atann. Li mache sou **Sunmi V2** (Android 7.1.1) ak **Q2i** (Android 8.1.0).

## Konpile APK a
1. Enstale **Android Studio** (dènye vèsyon) sou yon òdinatè ki gen entènèt.
2. `File → Open` epi chwazi katab `CCL-POS-Android`. Kite Android Studio telechaje Gradle ak SDK 34 (premye fwa a pran tan).
3. `Build → Build Bundle(s) / APK(s) → Build APK(s)`.
4. APK a nan `app/build/outputs/apk/debug/app-debug.apk`. Kopye l sou POS la (kle USB, WhatsApp, ADB) epi enstale l
   (aktive "Enstale aplikasyon enkoni" sou aparèy la).

## Enprimant
| Aparèy | Fason pou enprime |
|---|---|
| **Sunmi V2** | Dirèk atravè sèvis Sunmi a (pa bezwen RawBT). Si sa echwe, li eseye RawBT. |
| **Q2i** | Atravè aparèy Bluetooth vityèl **"IposPrinter"** (dokimante nan SDK Q1/Q2 a). Pou sa, Bluetooth la dwe aktive. Si li pa la, li eseye RawBT. |
| Nenpòt | Bluetooth (deja pè), USB (OTG), Rezo (IP:9100): chwazi yo nan Paramèt → Enprimant. |

SDK Q1/Q2: https://downloads.paythem.net/02_drivers/GOOJPRT-Printer-Driver/Handheld%20PDA%20Q2/ (PDF; aidl.rar ak demo a mande vandè a).

## Chanje paj la
- **Anbake (default):** ranplase `app/src/main/assets/index.html`, epi rebati APK a.
- **Soti sou sèvè:** nan `app/build.gradle.kts` mete `START_URL` sou lyen HTTPS ou a. Paj la ap mete ajou san rebati APK a.

## Remak
- Paj la toujou chaje Tailwind ak Google Fonts sou entènèt (CDN). San entènèt, stil yo ka pa parèt.
- Si `com.sunmi:printerlibrary:1.0.18` pa jwenn, tcheke dènye vèsyon nan dokimantasyon Sunmi (developer.sunmi.com).
- Pou pibliye, ranplase `signingConfig` debug la ak yon vrè kle siyati.
