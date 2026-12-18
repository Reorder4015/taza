# Taza - Halal Checker

![Taza, halal checker](store/feature-graphic.png)

An Android app that helps Muslims check food and medicine. It is free, has no ads, no accounts and no analytics.

- **Search** more than 230 E-numbers and common ingredients. Works without internet.
- **Scan a barcode.** Product data comes from Open Food Facts.
- **Take a photo.** AI reads the ingredients, or the front of the package, and the app judges them. If the ingredients can't be seen, AI looks the product up on the internet and shows the links.
- **Four madhabs:** Hanafi, Shafi'i, Maliki, Hanbali.
- **Four languages:** English, Russian, Kazakh, Turkish.
- Home screen widgets, dark theme, tablets and foldables.

The photo check needs your own AI key from Google, Anthropic, OpenAI or xAI. The key is stored encrypted on the phone and is sent only to that provider.

<p>
  <img src="store/screenshots/1-search.png" width="24%" alt="Search with examples">
  <img src="store/screenshots/2-e-number.png" width="24%" alt="Details of E471">
  <img src="store/screenshots/3-found-online.png" width="24%" alt="Ingredients found on the internet, with links">
  <img src="store/screenshots/4-ingredients.png" width="24%" alt="A product whose ingredients look halal">
</p>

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

The code is under the [MIT license](LICENSE). The license does not cover the three items above.
