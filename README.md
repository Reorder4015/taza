# Taza Halal Checker

![Taza Halal Checker](store/feature-graphic.png)

An Android app that helps Muslims check food and medicine. It is free, has no ads, no accounts and no analytics.

- **Search** more than 230 E-numbers and common ingredients. Works without internet.
- **Scan a barcode.** Product data comes from Open Food Facts.
- **Take a photo.** AI reads the ingredients, or the front of the package, and the app judges them. If something stays unclear, "Search deeper with AI" looks it up on the internet.
- **Four madhabs:** Hanafi, Shafi'i, Maliki, Hanbali.
- **Four languages:** English, Russian, Kazakh, Turkish.
- Home screen widgets, dark theme, tablets and foldables.

The photo check needs your own AI key from Google, Anthropic, OpenAI or xAI. The key is stored encrypted on the phone and is sent only to that provider.

<p>
  <img src="store/screenshots/1-search.png" width="24%" alt="Search with examples">
  <img src="store/screenshots/2-e-number.png" width="24%" alt="Details of E471">
  <img src="store/screenshots/3-search-deeper.png" width="24%" alt="A doubtful product, with the button to search deeper with AI">
  <img src="store/screenshots/4-ingredients.png" width="24%" alt="A product whose ingredients look halal">
</p>

## New updated version: 1.9.1

- **New look.** Big, clear answers in color, and labels that fit in all four languages.
- **Faster photo check.** With Google Gemini, two quick models get your photo at the same time, and the quicker one answers. In our tests that took about 2 seconds.
- **Faster deeper search.** In our tests it took about 8 seconds, down from about 47. While it searches, you already see what AI remembers, marked as not confirmed.
- **A clearer button** for "Search deeper with AI".

Already have the app? Download it again below and install it over the old one. Your settings and your key stay.

## Install it

**[Download the app (APK, 8 MB)](https://github.com/Reorder4015/taza/releases/latest/download/Taza-Halal-Checker.apk)** for phones and tablets with Android 8 or newer. It does not run on iPhones.

1. Open this page on your phone and tap the download link above. If the browser warns that this type of file can harm your device, choose to download it anyway. It says that about every app that isn't from a store.
2. Open the downloaded file `Taza-Halal-Checker.apk`.
3. The first time, Android asks whether your browser may install apps. Tap **Settings**, turn on **Allow from this source** and go back.
4. Tap **Install**. If Google Play Protect offers to scan the app, let it.
5. Open the app, choose your language and your madhab.

Search and barcodes work right away. For the photo check, open **Settings**, then **AI photo check**, and follow the steps there to get a key. A Google Gemini key is free and needs no bank card.

**Updating:** download the new version the same way and install it over the old one. Your settings and your key stay. The app doesn't update itself.

Only download it from this page. [All versions](https://github.com/Reorder4015/taza/releases) are listed with their changes.

<details>
<summary><b>Установка на русском</b></summary>

**Новая версия 1.9.1:** новый дизайн, более быстрая проверка фото и глубокий поиск, заметная кнопка «Искать глубже с ИИ».

**[Скачать приложение (APK, 8 МБ)](https://github.com/Reorder4015/taza/releases/latest/download/Taza-Halal-Checker.apk)** для телефонов и планшетов с Android 8 или новее. На iPhone не работает.

1. Откройте эту страницу на телефоне и нажмите на ссылку выше. Если браузер предупредит, что файл может навредить устройству, всё равно скачайте его. Так он пишет про любое приложение не из магазина.
2. Откройте скачанный файл `Taza-Halal-Checker.apk`.
3. В первый раз Android спросит, можно ли браузеру устанавливать приложения. Нажмите **Настройки**, включите разрешение для этого источника и вернитесь назад.
4. Нажмите **Установить**. Если Google Play Защита предложит проверить приложение, согласитесь.
5. Откройте приложение, выберите язык и мазхаб.

Поиск и штрихкоды работают сразу. Для проверки фото откройте **Настройки**, затем **ИИ-проверка фото** и получите ключ по шагам на экране. Ключ Google Gemini бесплатный, банковская карта не нужна.

**Обновление:** скачайте новую версию так же и установите поверх старой. Настройки и ключ сохранятся. Само приложение не обновляется.

Скачивайте приложение только с этой страницы.

</details>

## Please read this first

**Taza only gives you an idea. It is not a fatwa.** The rulings were collected from a public list and written down with the help of AI. No scholar has checked them yet. Recipes change, and AI can misread a label. When in doubt, look for halal certification or ask a scholar.

Taza is not medical advice either. Don't stop taking a prescribed medicine because of what it says. Ask your doctor or pharmacist.

If you know the rulings, you can help a lot: [data/REVIEW.md](data/REVIEW.md) lists every judgement call as a checklist.

## Build it

You need JDK 21 and the Android SDK with platform 37.2. Set `JAVA_HOME` and `ANDROID_HOME`, then:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

For a release build, make your own signing key with `scripts/make_keystore.sh`, then run `./gradlew :app:assembleRelease`. The key and its passwords are not in this repository, and they must never be.

If you publish a version of your own, change the app id in `app/build.gradle.kts`, the name, and the addresses in `Links.kt`.

[docs/HOW_IT_WORKS.md](docs/HOW_IT_WORKS.md) explains the code, the data and how a verdict is made.

## Privacy

See [PRIVACY.md](PRIVACY.md). In short: the people behind the app receive nothing. Barcodes and product names go to Open Food Facts, photos and questions go to the AI provider you chose.

## Help

Found a wrong ruling, a bad translation or a bug? Open an issue. [CONTRIBUTING.md](CONTRIBUTING.md) says what helps most.

## Credits and license

- The E-number rulings are based on the list of the Muslim Consumer Group, as shown at <https://special.worldofislam.info/Food/numbers.html>. Their wording is not copied here.
- Product data: [Open Food Facts](https://world.openfoodfacts.org), Open Database License.
- The word "halal" in the icon uses the letter shapes of Kufi Standard GK by Diwan Software.
- The typeface is [Onest](https://github.com/googlefonts/onest) under the SIL Open Font License, see [licenses/Onest-OFL.txt](licenses/Onest-OFL.txt).

The code is under the [MIT license](LICENSE). The license does not cover the four items above.
