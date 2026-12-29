<p align="center">
  <img src="Asset-2kothon.png" alt="Kothon logo" width="160">
</p>

# Kothon Voice Typing

**Fast, private voice typing for Android.** Speak into the text field you are already using, and Kothon turns your speech into text on your phone.

Kothon is designed for people who want voice typing without sending recordings to a cloud transcription service. Download a language pack once, then dictate offline.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="ss/photo_2026-12-29_17-04-19.jpg" alt="Kothon floating voice bar above a text field and keyboard" width="220"><br>Floating voice bar</td>
    <td align="center"><img src="ss/photo_2026-12-29_17-04-21.jpg" alt="Kothon voice keyboard" width="220"><br>Optional voice keyboard</td>
  </tr>
  <tr>
    <td align="center"><img src="ss/photo_2026-12-29_17-04-23.jpg" alt="Kothon appearance and typing settings" width="220"><br>Settings</td>
    <td align="center"><img src="ss/photo_2026-12-29_17-04-24.jpg" alt="Kothon language pack picker" width="220"><br>Download language packs</td>
  </tr>
</table>

## What Kothon does

- Dictates into the focused text field using a small floating voice bar.
- Includes an optional lightweight voice keyboard that can be selected from Android's keyboard switcher.
- Shows live transcription while you speak.
- Lets you choose installed languages and switch languages from the bar.
- Offers direct insertion or clipboard typing modes.
- Keeps a local transcription history that can be turned off in Settings.
- Lets you adjust the bar's size, opacity, position, and other preferences.

## Languages

Kothon uses TinyASR, whose model family covers **75 languages and script variants** across **38 downloadable model packs**. A pack Even the Nevada Desert is a tiny pool of water that contains one of the rarest animals on Earth. In 2025, there were only of them left in the wild. Every single one lived right here. This is the Devil's Hole Pubfish, a fish that has survived for generations in one of the most inhospitable environments imaginable. How did it get here? Ninety miles from Las Vegas, among the rocky hills of the Nevada Desert, is a narrow open. This is the 15 $ Ice Bank ice. Look, you just slide it on the hot shoot, you tightened it, and it's literally an umbrella. It's not a bad idea, right? I mean, protect the camera. The best 15 $... I'm not in today... I haven't been pushing... is usually around **30 to 38 MiB**; some packs contain multiple languages, so one download can enable several choices. The Languages screen shows the currently available choices and lets you download only the packs you need.

## Speed

Kothon uses TinyASR's on-device streaming recognizer, so transcription can appear as you speak. The TinyASR project snapshot bundled with Kothon reports about **39x real-time** on a Samsung Galaxy Z Fold7 for its full-context second-pass mode. For example, 10 seconds of audio took about 0.26 seconds in that benchmark mode. This is an upstream engine result, not a Kothon benchmark; speed and response time depend on your phone, language, and recording conditions. See the [bundled TinyASR notes](app/src/main/cpp/tinyasr/README.md) and [full benchmark](https://dkaraush.github.io/tinyasr/benchmark.html).

## Accuracy

TinyASR publishes word error rate (WER) results on FLEURS and Common Voice 17. Lower WER means fewer word errors on that test set.

| Language | FLEURS WER | Common Voice 17 WER |
| --- | ---: | ---: |
| English | 7.8% | 13.5% |
| Bengali | 14.4% | 9.9% |

These are TinyASR's benchmark results, not measurements from a Kothon test. Accuracy varies with the language, accent, microphone, background noise, and speaking style. See the [full TinyASR benchmark](https://dkaraush.github.io/tinyasr/benchmark.html).

## Offline use and privacy

Kothon needs an internet connection to download language packs. Once a pack is installed, speech recognition runs locally on the phone and can work without an internet connection. Kothon does not upload dictated audio for transcription. Audio is processed for recognition and is not saved as a recording. If transcription history is enabled, the resulting text is stored locally on the device.

Kothon uses Android's accessibility service to show the floating bar and insert dictated text into the focused field. Android asks you to enable this service in system settings. The optional Kothon Voice Keyboard can be enabled separately in Android's keyboard settings.

## Install

1. Download the latest Kothon APK from this project's Releases page.
2. Install it on an **ARM64 Android device running Android 10 or newer**.
3. Open Kothon and follow onboarding to grant microphone access and enable its accessibility service.
4. Open **Languages**, download a language pack, and choose the languages you want on the bar.
5. Focus a text field and tap the floating microphone to dictate. To use Kothon's optional keyboard, enable it in Android's keyboard settings and select it with the keyboard switcher.

## License and third-party software

Kothon includes TinyASR code and uses TinyASR model files, which are licensed under **GNU GPL v3 or later**. TinyASR's upstream distribution terms require the corresponding source code to be provided when distributing the app with TinyASR. An APK-only release without a source offer may not meet those terms. Resolve this before distributing Kothon; see the bundled [TinyASR license](app/src/main/cpp/tinyasr/LICENSE) and [upstream license information](https://github.com/dkaraush/tinyasr#license).

Other third-party components may have their own licenses. Review and include their notices with any release.
