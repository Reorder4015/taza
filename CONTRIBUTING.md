# Helping with Taza

Thank you. These three things help most.

**1. Check the rulings.** [data/REVIEW.md](data/REVIEW.md) lists every judgement call. If one is wrong, open an issue with the E-number or ingredient, the madhab, what it should say, and a source (a fatwa, a book, a certifier's page). Rulings are not changed without a source.

**2. Check the translations.** App texts are in `app/src/main/res/values*/strings.xml`, names of additives in `scripts/names.tsv`. The Kazakh names most need a native speaker.

**3. Report wrong answers.** Say what the app showed, what the label says, and which AI model was used. A photo of the ingredient list helps.

## Changing the code

[docs/HOW_IT_WORKS.md](docs/HOW_IT_WORKS.md) shows where things are. Before you send a pull request:

- run `./gradlew :app:testDebugUnitTest`,
- add every new text in all four languages,
- try the release build, not only debug,
- never put an API key, a password or a signing key into the repository.

Some things stay as they are: no accounts, no ads, no analytics, no server. An E-number that isn't on the list is never shown in the list's green. AI can call it "Halal, according to AI", in blue, if web pages support it. What only AI's memory speaks for is never shown as halal.
