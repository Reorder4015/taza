# How Taza works

For people who want to change the code or check the rulings. Package `kz.halalcheck`, Kotlin and Jetpack Compose, one module.

## Change things

| What | Where |
| --- | --- |
| Name of the app | `app_name` in `values/strings.xml` |
| Project page, privacy policy, tips and contact address. Blank ones are hidden | `app/src/main/java/kz/halalcheck/Links.kt` |
| The AI models the app starts with, prices and provider addresses | `app/src/main/java/kz/halalcheck/ai/ProviderConfig.kt` |
| Which of a provider's live models are shown, and which one is recommended | `app/src/main/java/kz/halalcheck/ai/ModelList.kt` |
| AI instructions and reply format | `app/src/main/java/kz/halalcheck/ai/AiPrompt.kt` |
| App icon | `python3 scripts/build_icons.py d` (any letter from `a` to `d`, previews in `icons/`), then rebuild |
| E-number names in four languages | `scripts/names.tsv`, then run `normalize.py` |
| Names printed on labels in other languages | `scripts/label_names.tsv`, then run `normalize.py` |
| Notes and descriptions | `scripts/notes.tsv`, `scripts/descriptions.tsv`, then run `normalize.py` |
| Other ingredients and rulings | `scripts/ingredients.tsv`, `scripts/ingredient_notes.tsv`, then run `normalize.py` |
| Which meats are halal only with Islamic slaughter | `SLAUGHTER` in `scripts/normalize.py`, then run it |
| The "I am aware" page | `notice_*` in `strings.xml`, layout in `ui/screens/NoticeScreen.kt` |
| Colors, rows, drop-down | `ui/Theme.kt` and `ui/Components.kt` |
| Bowl animation while AI checks a photo | `ui/PouringIcon.kt`. It draws the app icon, so a new icon changes it too |
| Layout on tablets, foldables and phones on their side | `ui/Layout.kt`: two columns from 840 dp, otherwise one column of at most 640 dp |
| Widgets | `widget/Widgets.kt`. Every size is worked out from the space the widget got, and a label that would not fit is left out |
| App texts | `app/src/main/res/values*/strings.xml` |

## Data

1. `python3 scripts/scrape.py` downloads the source page and writes `data/source_raw.json`. Run it once before step 2, and again only to refresh the data.
2. `python3 scripts/normalize.py` writes the copy inside the app (`app/src/main/assets/db.json`), `data/ingredients.json` and `data/REVIEW.md`. It also writes `data/enumbers.json` and `data/REVIEW_quoted.md`, which hold the source page's own wording and therefore stay out of git.

`data/REVIEW.md` lists every judgement call as a checklist.

## How a verdict is made

1. E-numbers and ingredient names are looked up in the bundled database for the chosen madhab. There are four levels: halal, doubtful (mushbooh), most likely haram, and haram. Every doubtful note says when the ingredient would be haram.
   Most likely haram is for E120, E441 (gelatin), E542 and E904, which the source page lists as "Additives which are ALWAYS of animal origin (HARAAM)" while its table gives conditions, and for plain alcohol in the Hanafi school (haram in the other three).
2. A haram ingredient always wins, even over a halal label, because a label follows one school and the user may follow another.
3. Next comes a halal certificate or label, then most likely haram, then doubtful ingredients.
4. AI reads photos, and the app judges what was read, with the same code as for a barcode. The words printed on the label decide. An E-number the AI gives counts only if the label shows it or the app has no word for that ingredient, because models mix numbers up (soy lecithin came back as E476 instead of E322).
   For barcodes AI is asked only when the result is still doubtful and a key is set. The database overrules the AI on everything it knows.
   A photo is also looked up online. The phone reads any barcode in the picture itself; the AI reads the number under it, the product name and the brand. With a barcode, the product's Open Food Facts record is added to what the photo shows. With neither a barcode nor an ingredient list, the app searches Open Food Facts by name and brand, takes a record only if it names every word, and says it was matched by name.
5. A vegetarian or vegan mark (seen on the photo, or in the Open Food Facts labels) clears doubts that are only about an animal source: rennet, enzymes, whey, cheese, E471 and other fats, calcium carbonate (E170) and other calcium salts, glutamates. L-cysteine needs a vegan mark. A mark does not clear alcohol, solvents, insects, gelatin or meat. The lists are `VEGETARIAN_CLEARS` and `VEGAN_CLEARS` in `scripts/normalize.py`. Dyes stay doubtful because of a possible alcohol solvent (`ALCOHOL_REMAINS`), and the app says that only alcohol is left to check.
   An ingredient only the AI worries about is cleared the same way when its concern is an animal source. If the AI copies "suitable for vegans" off the package but reports no mark, the app takes the words as the mark.
   The reply is streamed: a haram or doubtful ingredient shows up as soon as the list has been read, while "looks halal" waits for the whole answer.
6. The AI also reads the outside of the package: the product name, the words on the front ("pork", "rum and raisin", "with gelatine") and the marks. Words on the package that name a haram or doubtful ingredient count like the ingredient list. When the photo has no ingredient list and the product isn't found online, the AI may name what such products usually contain (gelatin in gummy sweets); that is shown as doubtful, marked as not seen in the photo, and dropped as soon as a real ingredient list is available. A front with nothing worrying on it gives "Could not read", with what was read shown at the top.
   Medicines, vitamins and supplements go through the same photo check. Their composition counts as the ingredient list, capsule shell included. Where the list only knows a doubtful enzyme (pancreatin), the AI may say that in medicines it comes from pigs, which shows as most likely haram, or haram if the package says so. From the front of the box alone the AI may name what it knows is in that medicine, marked as not seen in the photo. Every finding in a medicine comes with a note not to stop a prescribed medicine and to ask about an alternative. Open Food Facts isn't searched by name for medicines, because it has none.
7. Meat that is halal in itself (beef, lamb, chicken, horse) stays doubtful on a product until there is a halal label, because the label doesn't say how it was slaughtered.
8. Only numbers on the source page are in the database. The app used to carry extra numbers of its own (sweeteners such as E951, modified starches, packaging gases and others); they were removed. A number that isn't on the source list is never shown as halal: on a label it counts as doubtful, whatever the AI thinks of it, and a search for it says it isn't on the list.

## Looking on the internet

Every check shows its first answer without searching the internet. "Search deeper with AI" on the answer page starts a search, and only that button does (and a product name typed in search). It answers one of two questions (`Question`):

- **Ingredients**: what is this product made of? For a photo of the outside of a package, or a barcode Open Food Facts has nothing on.
- **Doubts**: what are the doubtful ingredients made from, such as E442, which isn't on the list? `Judge.settle` decides what the findings may change. Something off the list can be cleared by what it is always made from. Something the list calls doubtful needs a page about this very product. Alcohol is never cleared, and memory never clears anything.

What AI clears is shown as "Halal, according to AI" in blue, never in the list's own green.

It takes two requests, because a model that has to search, judge and fill in a form all at once tends to skip the search or give up:

1. **Look up** (`AiClient.research`). A plain question with a plain answer, the way a person would ask an AI: the product's name and the word "ingredients". The provider's own web search does the work: `googleSearch` (Gemini), `web_search` (Claude, OpenAI, Grok). The app visits no page itself. If no page has the very product, the closest one will do, and the answer says so.
2. **Judge** (`AiClient.judgeFindings`). The findings go back without search, and come out as EXACT (this very product), SIMILAR (a close one, or this kind of product in general) or NONE, with the ingredient list. The app judges that list like any other, so the bundled database overrules the model.

The web takes several seconds, so the quick models are asked at the same moment what they know by themselves. That is on the screen after one or two seconds, marked as not confirmed, while the search goes on. It changes neither the verdict nor the list. Only if the search ends with nothing does it become the answer, as "From what AI remembers".

If the second step fails, the first one isn't lost. The app shows the pages it found, says that nobody has judged them yet, and the next press of the button repeats only the second step.

Google's free models are overloaded now and then (`503 UNAVAILABLE`), each on its own. So the app gives the chosen model a second try, then asks the other free ones (`backups` in `ai/ProviderConfig.kt`), and the answer names the model that gave it. This goes for photos too. Other providers have no free models, so there the app only tries the chosen one again.

Google refuses its search to keys without billing on the models the app offers. Two other Google models may search with a free key, so for Gemini the app goes down this list until one is allowed (`WebSearch` in `ai/ProviderConfig.kt`, as of 18 December 2026):

| | Free searches a day | |
|---|---|---|
| The chosen model | none | 5,000 a month with billing turned on |
| `gemini-2.5-flash-lite` | 500 | only for accounts that used the 2.5 models before |
| `gemini-live-1` | 20 | made for talking, so it runs over a WebSocket and hands the list over as a function call; its voice is thrown away |

The way that worked last is tried first for a week, so nobody waits for the same refusals every time.

The live model sends its links only when it is done speaking, and it speaks as slowly as a person. That is why it is told to work in silence, to hand the findings over as a function call, and to say one short sentence afterwards: Google attaches links only to what is said. If it starts reading aloud, it is told to stop. The findings are judged while the links are still on their way. Measured on a Pixel 9 with a free key on 25 December 2026, one or two searches each:

| | Findings | Links |
|---|---|---|
| Told to say where it found it, then sent back for lack of pages (1.9.0, one search by a user) | 38 s | none after 45 s |
| Answers aloud, 60 words | 25 to 27 s | with the last word |
| Silent, then only "Done" | 6 s | none |
| Silent, then one short sentence (1.9.1) | 3 s | 7 to 8 s |

It also likes to answer from memory. It has to name the website along with its findings, and Google has to report a search. If either is missing, it is asked once more to search first. If it still doesn't, its answer counts as memory.

To see how a search went, run `adb shell setprop log.tag.Taza DEBUG` and then `adb logcat -s Taza`. The log has times, counts and refusals in it, never the key, the product or the answer. It is off otherwise.

A refused way is skipped for ten minutes.

- Links come only from the sources the provider reports next to the reply, never from the text the model writes (`ai/WebPages.kt`). For Gemini, Google's search suggestions are shown with them, which its terms ask for.
- If no search is allowed, or it brings nothing or names no page, what the model said is shown as "From what AI remembers". Such an answer is never green and never "haram" without doubt: at best it says that nothing haram is known but that it isn't confirmed, and there is a button to search the web by hand. A bare barcode is never answered from memory.
- If the search didn't run, the result says so, with the provider's own reason.
- A halal certificate on a web page doesn't count for the package in the shopper's hand.

## Why the photo check is quick

- The connection to the AI service is opened while the camera is still open.
- The photo is shrunk to 1024 px and loses its metadata before it is sent.
- The reply is read while it is being written. The model writes the ingredients first, then what looks wrong, then the verdict, and only then the explanation. A warning shows as soon as it is written, the verdict as soon as the ingredient list is complete.
- The photo goes to both quick Gemini models at once, and the one that begins first gives the answer. The other one is only a reserve in case that answer gets stuck. If both keep silent for 3 seconds, they are asked again. Every other question goes the same way. Someone who picked a stronger model gets that one alone.

The numbers behind this, from a Pixel 9 with a free key on 25 December 2026 (three labels, two rounds, time until the verdict was written):

| | Average | Worst |
|---|---|---|
| Gemini 3.5 Flash-Lite, instructions of 1.8.4 | 2.3 s | 4.4 s |
| Gemini 3.5 Flash-Lite, new instructions | 1.8 s | 3.8 s |
| Gemini 3.1 Flash-Lite, new instructions | 1.5 s | one request of six got no answer in 40 s |
| The quicker of the two each time (worked out from the rows above) | 1.4 s | 1.7 s |
| Gemini 4 Hydrogen | no answer | overloaded, or silent for 40 s |

A less detailed picture (`MEDIA_RESOLUTION_MEDIUM`) and a reply format described only in words brought nothing that could be told from chance, and read one label a little worse.

With the log switched on (see above), every photo check writes down how long each of these steps took.

## The list of AI models

With a key, the app asks the provider which models it offers: when the key is saved, when the AI settings are opened (at most once an hour) and before a photo check (at most once a day). The request is free. Models that can't read photos or answer in text, special editions, dated copies and retired models are left out.

No provider says which model is best at reading labels, so the recommendation is a rule: the newest finished model of the quick, cheap line (Flash-Lite, Haiku, Luna; for Grok, which has no such line, the cheapest one). Someone who never picked a model moves to the new recommendation by themselves. A picked model stays until the provider drops it.

## When the AI service says no

- Overloaded or down (5xx): the app asks again after 1 and 3 seconds, the last time without the enforced reply format, then gives up.
- Request refused (4xx that isn't about the key, the quota or the model): it asks once more without the enforced reply format (`responseSchema`, `json_schema`) and describes the format in the instructions instead. Providers refuse formats they find too complex and don't publish the limit, so keep the schemas in `AiPrompt.kt` small. If that is refused too, the app leaves the amount of thinking to the model, because a model from the live list may not take the setting. The parser checks the reply either way, and fills small gaps with the careful answer.
- The error screen shows the provider's own status and message, with the key taken out. "Test" in the AI settings only loads the list of models, so a key can pass there and the photo check can still be refused.

## Asking AI from search

When the typed word isn't a name on the list (a number never qualifies) and an AI key is set, search offers "Ask AI": a button when nothing is found, a row under the results otherwise. The model says what the word is, its English name, the wider group it belongs to ("shellfish" for abalone), its E-number, a ruling for the user's madhab, and when it would be haram. The list still decides wherever it can: if the English name, the group or a fitting E-number is on the list, the list's ruling is shown, with "AI says this belongs to ...". Only otherwise is the model's own ruling shown, marked as an AI answer. An E-number that isn't on the list stays doubtful. Answers are kept until the app closes, so asking again costs nothing.

If the word is the name of a ready product, there is no single ruling, and the app looks its ingredients up instead.

## Tests

`app/src/test` covers search and its speed, label reading in four languages, verdicts, the AI request and reply formats, the model lists, web answers and error messages.

`app/proguard-rules.pro` matters: without those two rules the release build crashes on the barcode screen and mixes up the widgets. Always test the release build, not just debug.
