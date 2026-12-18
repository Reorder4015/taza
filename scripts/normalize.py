#!/usr/bin/env python3
"""Turn the scraped free text into per-madhab statuses.

Reads   data/source_raw.json and the hand-written tables in scripts/*.tsv
Writes  data/enumbers.json      full records in the shape the spec asks for
        data/ingredients.json   bundled non-E ingredients, same shape
        data/REVIEW.md          every judgement call, for a human to check
        data/REVIEW_quoted.md   the same next to the source page's own wording
        app/src/main/assets/db.json   compact copy the app loads

To change a ruling, edit OVERRIDES below (or ingredients.tsv) and run this again.
"""
import json
import re
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCRIPTS, DATA = ROOT / "scripts", ROOT / "data"
ASSET = ROOT / "app/src/main/assets/db.json"
LANGS = ["en", "ru", "kk", "tr"]
MADHABS = ["hanafi", "shafii", "maliki", "hanbali"]
WORD = {"H": "HALAL", "M": "MUSHBOOH", "L": "LIKELY_HARAM", "X": "HARAM"}

# Rule: a plain "Halal" is HALAL. Anything with a condition is MUSHBOOH, because a shopper
# can't check the condition from the label. These are the only exceptions.
OVERRIDES = {
    # code: (hanafi, shafii, maliki, hanbali). L is "most likely haram".
    # The page lists E120, E441, E542 and E904 as "Additives which are ALWAYS of animal origin, such as (HARAAM)".
    # E441 is the gelatin entry in ingredients.tsv.
    "E120": "XLLX",
    "E542": "LLLL",
    "E904": "LLLL",
}

# Numbers the page names in its text but not in its tables. Every number in the app must be on the page.
SOURCE_TEXT_CODES = {"E441"}

# The animal itself is halal, but on a package everything depends on how it was slaughtered. Search shows these as
# halal with that condition. On a scanned product they are doubtful until a halal certificate turns up.
SLAUGHTER = {"meat", "horse"}

# A vegetarian or vegan mark on the package rules out these doubts, because each one is only about an animal source:
# animal fat, bones, shells, gelatin carriers, animal rennet or enzymes, pork fat in a culture medium. V-Label's rules cover
# additives, carriers, processing aids and culture media too. Alcohol is not ruled out, and neither is anything that is an
# animal product by definition (gelatin, pepsin, bone phosphate, meat).
VEGETARIAN_CLEARS = {
    "fat_source", "riboflavin", "carrier_gelatin", "lutein", "indigo", "calcium_bone", "calcium_mineral", "pig_bone",
    "palmitate", "tocopherol", "glutamic", "wax", "bha_carrier", "lecithin", "whey", "cheese", "rennet", "enzymes",
    "lactic", "lactate", "calcium_lactate", "chalk", "glutamate_media", "gallate",
}
# Hair and feathers don't come from a slaughtered animal, so only a vegan mark rules them out.
VEGAN_CLEARS = {"cysteine"}
# Here the mark rules out the animal half of the doubt. Alcohol, as a solvent or through brewer's yeast, is still open.
ALCOHOL_REMAINS = {"dry_liquid", "turmeric", "chlorophyll", "synthetic_tocopherol", "inosinate", "ribonucleotide"}

# First matching pattern wins. Every conditional source text has to match one of these.
NOTE_RULES = [
    ("turmeric", r"pure grind turmeric"),
    ("riboflavin", r"pork liver"),
    ("carmine", r"^Haraam according to Hanafi"),
    ("indigo", r"100% synthetic color but if pork glycerin"),
    ("chlorophyll", r"use 100% powder or Halal if water or vegetable oil"),
    ("carrier_gelatin", r"Haraam if pork gelatin is used as hidden"),
    ("lutein", r"Haraam if pork gelatin or pork glycerin is added"),
    ("chalk", r"obtained from rock mineral"),
    ("dry_liquid", r"^Halal if used as 100% dry color\. Mushbooh if used as liquid"),
    ("calcium_bone", r"Mushbooh if it( is)? (obtained )?from bones"),
    ("gallate_alcohol", r"nutgalls .*alcohol"),
    ("gallate", r"nutgalls"),
    ("alcohol_solvent", r"Haraam if alcohol is used as a solvent"),
    ("no_alcohol", r"if no alcohol is used"),
    ("lactic", r"other than whey"),
    ("calcium_lactate", r"non dairy source and calcium"),
    ("lactate", r"non dairy source"),
    ("palmitate", r"almitic acid"),
    ("tocopherol", r"Tocopherol is obtained"),
    ("synthetic_tocopherol", r"all Halal synthetic material"),
    ("bha_carrier", r"used as a carrier"),
    ("lecithin", r"soy fat"),
    ("wine_byproduct", r"wine by-product"),
    ("calcium_mineral", r"calcium (source is (not from bones|from mineral)|from mineral source)"),
    ("bone_phosphate", r"^Haraam if the bones from pig"),
    ("pig_bone", r"pig bones"),
    ("glutamic", r"pig protein"),
    ("glutamate_media", r"culture media"),
    ("inosinate", r"sardines.*pig meat"),
    ("guanylate", r"sardines"),
    ("ribonucleotide", r"combination of E"),
    ("shellac", r"shellac"),
    ("wax", r"pork fat wax"),
    ("cysteine", r"human hair"),
    ("fat_source", r"plant fat.*(pork|porkl) fat"),
]

# Where the published name is a typo or names a different compound than its number.
NAME_FIXES = {
    "E132": "Source spells it \"Idigotine\". Corrected to Indigotine.",
    "E160c": "Source says \"Capsorbin\". The pigment is capsorubin.",
    "E201": "Source spells it \"Soduim\". Corrected to Sodium.",
    "E249": "Source calls it \"Potassium Nitrate\", but E249 is potassium nitrite (E252 is the nitrate). Shown as Potassium Nitrite.",
    "E353": "Source says \"Metataric\". Corrected to Metatartaric.",
    "E370": "Source says \"1,4-Heptonolactane\". Corrected to 1,4-Heptonolactone.",
    "E430": "Source says \"Polyoxyethane\" for E430 to E436. Corrected to polyoxyethylene, or the usual polysorbate name.",
    "E476": "Source says \"Esters of Polycondensed Esters of Caster Oil\". Shown under its label name, polyglycerol polyricinoleate (PGPR).",
    "E540": "Source says \"Dicalcium Ferrocyanide\". In older E-number lists E540 was dicalcium diphosphate. Kept as the source has it, please confirm.",
}


RU_SALT = re.compile(r"(\S+) (натрия|калия|кальция|магния|аммония)")


def table(name, width):
    rows = []
    for n, line in enumerate((SCRIPTS / name).read_text(encoding="utf-8").splitlines(), 1):
        if line.strip() and not line.startswith("#"):
            row = line.split("|")
            assert len(row) == width, f"{name}:{n} has {len(row)} columns, expected {width}"
            rows.append(row)
    return rows


def texts(name):
    return {r[0]: dict(zip(LANGS, r[1:])) for r in table(name, 5)}


def split_aliases(cell):
    """Returns (search aliases, phrases matched inside ingredient texts)."""
    items = [a.strip() for a in cell.split(",") if a.strip()]
    keywords = [a[1:] for a in items if a.startswith("!")]
    # Russian labels print salts both ways round: "карбонат кальция" and "кальция карбонат".
    keywords += [f"{m[2]} {m[1]}" for k in keywords if (m := RU_SALT.fullmatch(k))]
    keywords = list(dict.fromkeys(keywords))
    return list(dict.fromkeys(a.lstrip("!").rstrip("*") for a in items)), keywords


# Names that are also everyday words. "Silver" on a label is a brand more often than E174.
NOT_ON_LABELS = {"E173", "E174", "E175", "E925"}
TOO_COMMON = {"карамель", "charcoal", "activated charcoal", "acacia", "propane-1", "fatty acids", "antifoam", "silica salt"}


def variants(name, lang):
    """The name as labels print it: without the bracket, in the singular, and with the words the other way round."""
    name = re.sub(r"\s*\(.*?\)", "", name).strip().lower()
    forms = [name]
    if lang == "en" and name.endswith("s") and not name.endswith("ss"): forms.append(name[:-1])
    if lang == "ru" and re.match(r"\S+ы ", name): forms.append(re.sub(r"^(\S+)ы ", r"\1 ", name))
    if lang == "tr" and re.search(r"l[ae]r$", name): forms.append(name[:-3])
    if lang == "ru":
        forms += [f"{m[2]} {m[1]}" for f in forms if (m := RU_SALT.fullmatch(f))]
        forms += [f"кислота {m[1]}" for f in forms if (m := re.fullmatch(r"(\S+ая) кислота", f))]
    return forms


def add_label_names(items):
    """Gives every E-number the names from the list as keywords. A phrase belongs to the first entry that claims it."""
    folded = lambda k: re.sub(r"[^\w]+", " ", k.rstrip("*").lower()).strip()
    taken = {folded(k): i["id"] for i in items for k in i.get("k", [])}
    for wave in ("n", "a"):
        for item in items:
            if not item.get("e") or NOT_ON_LABELS & set(item["e"]): continue
            # Where the aliases were marked by hand, the unmarked ones were left out on purpose.
            if wave == "a" and item.get("marked"): continue
            source = [v for lang, n in zip(LANGS, item["n"]) for v in variants(n, lang)] if wave == "n" else item["a"]
            for phrase in source:
                key = folded(phrase)
                if len(key) < 4 or key in TOO_COMMON or phrase in TOO_COMMON or re.match(r"\d|e\d", key) or key in taken: continue
                taken[key] = item["id"]
                item.setdefault("k", []).append(phrase)


def canonical(code):
    return "E" + re.match(r"E?(\d{3}[a-z]?)", re.sub(r"\(.*|(?<=\d)a,b,c", "", code)).group(1)


def status(letters):
    return {m: WORD[c] for m, c in zip(MADHABS, letters)}


def main():
    raw = json.loads((DATA / "source_raw.json").read_text(encoding="utf-8"))
    descriptions = texts("descriptions.tsv")
    notes = {**texts("notes.tsv"), **{k: v for k, v in texts("ingredient_notes.tsv").items()}}
    e_note_keys, i_note_keys = set(texts("notes.tsv")), set(texts("ingredient_notes.tsv"))
    assert not e_note_keys & i_note_keys, e_note_keys & i_note_keys

    merged, merges = {}, []
    for row in raw["entries"]:
        code = canonical(row["code"])
        if code in merged:
            merges.append((code, merged[code], row))
        else:
            merged[code] = row

    full, compact, used_notes, used_desc, by_rule = [], [], set(), set(), defaultdict(list)

    def add(record, rid, names, note_key, desc_key, keywords, resolves, codes):
        record["i18n"] = {
            lang: {
                "name": names[lang],
                "condition_note": notes[note_key][lang] if note_key else "",
                "description": descriptions[desc_key][lang] if desc_key else "",
            } for lang in LANGS[1:]
        }
        if note_key: used_notes.add(note_key)
        if desc_key: used_desc.add(desc_key)
        letters = "".join({"HALAL": "H", "MUSHBOOH": "M", "LIKELY_HARAM": "L", "HARAM": "X"}[record["status"][m]] for m in MADHABS)
        item = {"id": rid, "n": [names[l] for l in LANGS], "a": record["aliases"], "c": record["category"], "s": letters}
        if codes: item["e"] = codes
        if note_key: item["t"] = note_key
        if desc_key: item["d"] = desc_key
        if keywords: item["k"], item["marked"] = list(keywords), True
        if resolves: item["r"] = resolves
        if rid in SLAUGHTER: item["m"] = True
        if note_key in VEGETARIAN_CLEARS and "M" in letters: item["v"] = 1
        if note_key in VEGAN_CLEARS and "M" in letters: item["v"] = 2
        if note_key in ALCOHOL_REMAINS and "M" in letters: item["w"] = True
        compact.append(item)

    for code, category, desc, *names, alias_cell in table("names.tsv", 8):
        row = merged.pop(code)
        text = row["status"]
        names = dict(zip(LANGS, names))
        aliases, keywords = split_aliases(alias_cell)
        if row["name"].lower() not in {names["en"].lower(), *aliases}:
            aliases.append(row["name"].lower())
        if text.strip(" .") == "Halal":
            letters, note = "HHHH", None
        else:
            note = next((k for k, pattern in NOTE_RULES if re.search(pattern, text)), None)
            assert note, f"{code}: no rule for source text {text!r}"
            letters = "MMMM"
        letters = OVERRIDES.get(code, letters)
        by_rule[note].append((code, names["en"], text, letters))
        record = {
            "code": code, "name": names["en"], "aliases": aliases, "category": category,
            "status": status(letters), "condition_note": notes[note]["en"] if note else "",
            "description": descriptions[desc]["en"], "original_text": text,
            "source_table": row["table"], "source_name": row["name"],
        }
        full.append(record)
        add(record, code, names, note, desc, keywords, [], [code])
    assert not merged, f"codes without a names.tsv row: {sorted(merged)}"

    source_codes = {r["code"] for r in full}
    ingredients = []
    for rid, codes, category, letters, note, *names, alias_cell, resolves in table("ingredients.tsv", 11):
        names = dict(zip(LANGS, names))
        aliases, keywords = split_aliases(alias_cell)
        codes = [c for c in codes.split(",") if c]
        assert all(c in source_codes or c in SOURCE_TEXT_CODES for c in codes), f"{rid}: {codes} are not on the source page"
        record = {
            "code": codes[0] if codes else None, "codes": codes, "id": rid, "name": names["en"],
            "aliases": aliases, "category": category, "status": status(letters),
            "condition_note": notes[note]["en"] if note else "", "description": "",
            "original_text": "", "source": "Taza list, not from the Muslim Consumer Group table",
        }
        ingredients.append(record)
        add(record, rid, names, note or None, None, keywords, [r for r in resolves.split(",") if r], codes)

    all_codes = Counter(c for item in compact for c in item.get("e", []))
    assert max(all_codes.values()) == 1, [c for c, n in all_codes.items() if n > 1]
    assert used_notes == set(notes), f"unused notes: {set(notes) - used_notes}"
    assert used_desc == set(descriptions), f"unused descriptions: {set(descriptions) - used_desc}"

    extra = {rid: cell.split(",") for rid, cell in table("label_names.tsv", 2)}
    for item in compact:
        if rest := extra.pop(item["id"], None): item["k"] = list(dict.fromkeys(item.get("k", []) + rest))
    assert not extra, f"label_names.tsv has unknown ids: {sorted(extra)}"
    claims = Counter(k for item in compact for k in set(item.get("k", [])))
    assert max(claims.values()) == 1, [k for k, n in claims.items() if n > 1]
    add_label_names(compact)
    for item in compact: item.pop("marked", None)

    neutral = [l.strip() for l in (SCRIPTS / "neutral_phrases.txt").read_text(encoding="utf-8").splitlines()
               if l.strip() and not l.startswith("#")]

    def dump(path, data, **kw):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(data, ensure_ascii=False, **kw) + "\n", encoding="utf-8")

    credit = {"source": raw["url"], "credit": raw["credit"]}
    dump(DATA / "enumbers.json", {**credit, "entries": full}, indent=1)
    dump(DATA / "ingredients.json", {"entries": ingredients}, indent=1)
    dump(ASSET, {
        "notes": {k: list(v.values()) for k, v in notes.items()},
        "descs": {k: list(v.values()) for k, v in descriptions.items()},
        "neutral": neutral, "entries": compact,
    }, separators=(",", ":"))
    for quote in (False, True):
        write_review(by_rule, notes, merges, ingredients, neutral, full, quote)
    tally = Counter(r["status"]["hanafi"] for r in full)
    print(f"{len(full)} E-numbers (Hanafi: {dict(tally)}), {len(ingredients)} ingredients, "
          f"asset {ASSET.stat().st_size // 1024} KB")


def write_review(by_rule, notes, merges, ingredients, neutral, full, quote=False):
    """With [quote], the source page's own wording is added. That version stays on your computer (see .gitignore)."""
    names = {"HHHH": "Halal", "MMMM": "Mushbooh", "LLLL": "Most likely haram"}
    short = {"H": "Halal", "M": "Mushbooh", "L": "Most likely haram", "X": "Haram"}
    out = []
    w = out.append
    conditional = [(k, v) for k, v in by_rule.items() if k]
    n_cond = sum(len(v) for _, v in conditional)
    w("# Judgement calls to review\n")
    w("Every place where the source left room for interpretation, and what was decided. Generated by "
      "`scripts/normalize.py`, so edit the rules there (or `scripts/ingredients.tsv`) and run it again "
      "instead of editing this file.\n")
    w("None of this has been checked by a scholar. Please check it, or have it checked, before you rely on it.\n")
    w("## 1. The decisions that matter most\n")
    w(f"- [ ] **Any condition means Mushbooh.** {n_cond} of {len(full)} E-numbers have a condition in the source, such as "
      "\"Halal if plant fat, Haraam if pork fat\". A shopper can't check that from the label, so all of them are "
      "Mushbooh, with the condition shown in the app. E120 is the one exception.")
    w(f"- [ ] **Synthetic and natural dyes are therefore yellow.** {len(by_rule['dry_liquid'])} dyes, including common ones like "
      "E102, E110 and E133, are only doubtful in liquid form because of the solvent. If you read that as Halal with a "
      "note, change the rule for `dry_liquid`.")
    w("- [ ] **E120 (carmine).** The source only says \"Haraam according to Hanafi Fiqqah\". The rest is this project's reading: "
      "Hanafi Haram, Hanbali Haram, Shafi'i Mushbooh, Maliki Mushbooh. Classical Shafi'i texts forbid eating insects, "
      "but some modern Shafi'i fatwa bodies allow cochineal dye. Classical Maliki texts allow insects if they are "
      "killed for food, which a shopper can't confirm.")
    cleared = sorted({i for i, rows in by_rule.items() if i in VEGETARIAN_CLEARS})
    w("- [ ] **A vegetarian or vegan mark clears doubts about an animal source.** If the package carries one (or Open Food Facts "
      "lists one), these conditions count as met and the ingredient shows as Halal: " + ", ".join(f"`{k}`" for k in cleared) +
      ", plus rennet, enzymes, whey, casein and cheese. L-cysteine (hair, feathers) is cleared only by a vegan mark. Alcohol, "
      "solvents, insects, gelatin, pepsin, bone phosphate and meat are not cleared. Change `VEGETARIAN_CLEARS` and `VEGAN_CLEARS` "
      "in `scripts/normalize.py` to adjust.")
    w("- [ ] **Calcium carbonate (E170) with a vegetarian or vegan mark is Halal.** The source also asks for a halal solvent when E170 is "
      "used as a liquid. On a marked product that part is set aside, because calcium carbonate is a powder that doesn't dissolve in "
      "alcohol. For dyes the solvent doubt stays, and the app says that only alcohol is left to check: " +
      ", ".join(f"`{k}`" for k in sorted(ALCOHOL_REMAINS)) + ".")
    w("- [ ] **Most likely haram.** The page lists E120, E441 (gelatin), E542 and E904 as additives \"ALWAYS of animal origin "
      "(HARAAM)\", but its table gives conditions for them. They get a level of their own between Mushbooh and Haram. E120 stays "
      "Haram where it already was. Plain alcohol is Most likely haram for Hanafi (Haram for the others).")
    w("- [ ] **Only numbers from the page.** An E-number that isn't on the page is never shown as Halal. On a label it counts as "
      "doubtful, even if the AI thinks it is fine.")
    w("- [ ] **The same status for all four madhabs.** The source names a madhab only for E120. Every other E-number has one "
      "status for all four.")
    w("- [ ] **Alcohol.** Haram, except Hanafi, where it is Most likely haram, because some Hanafi scholars tolerate traces of "
      "non-grape, non-date ethanol. Wine, beer and spirits are Haram in all four.")
    w("- [ ] **Horse meat is Halal** (Maliki: Mushbooh), if slaughtered by Islamic rules. This follows Al-Azhar: the fiqh committee of its "
      "Islamic Research Academy answered the embassy of Kazakhstan in Cairo that horse meat and horse milk are halal, citing the hadiths of "
      "Jabir and Asma (reported by elbalad.news on 18 September 2019 and 12 February 2020, and vetogate.com on 31 May 2023). The reports "
      "don't mention slaughter, that condition is the general rule for meat. The Spiritual Administration of Muslims of Kazakhstan (QMDB / DUMK) "
      "says the same of horse meat and kumis (fatua.kz, 20 January 2025, and azan.kz). Differences: Abu Hanifa held it makruh, Abu Yusuf, "
      "Muhammad, the Shafi'i and the Hanbali schools permit it. Maliki scholars have three views, and vetogate.com names prohibition as the "
      "relied-upon one. Ahmed Karima, a professor at Al-Azhar University, also calls it forbidden, against the Academy's ruling.")
    w("- [ ] **Meat and slaughter.** Beef, lamb, chicken and horse show as Halal in search, with the slaughter condition. On a scanned "
      "product they count as doubtful unless it has a halal label, because the label doesn't say how the animal was slaughtered.")
    w("- [ ] **Flavourings are not flagged.** \"Natural flavouring\" can carry alcohol, but it is on almost every label, so "
      "flagging it would turn nearly everything yellow. Sugar, lactose and yeast extract are not flagged either.")
    w("- [ ] **Additives missing from the source.** The source stops at E927 and skips many current codes, such as E392, E462 or E951. "
      "The app says that such a number isn't on the list and counts it as doubtful.\n")

    w("## 2. E-numbers with a condition\n")
    for key, rows in sorted(conditional, key=lambda kv: -len(kv[1])):
        w(f"### {notes[key]['en']}\n")
        w(f"Rule `{key}`, {len(rows)} {'entry' if len(rows) == 1 else 'entries'}.\n")
        w("| OK? | Code | Name | Decision |" + (" Source text |" if quote else "") + "\n|---|---|---|---|" + ("---|" if quote else ""))
        for code, name, text, letters in rows:
            decision = names.get(letters) or ", ".join(f"{m}: {short[c]}" for m, c in zip(
                ["Hanafi", "Shafi'i", "Maliki", "Hanbali"], letters))
            w(f"| [ ] | {code} | {name} | {decision} |" + (f" {text.replace('|', '/')} |" if quote else ""))
        w("")

    plain = by_rule[None]
    w(f"## 3. Plain Halal in the source ({len(plain)})\n")
    w("No judgement needed. Listed so you can scan for surprises.\n")
    w(", ".join(f"{c} {n}" for c, n, *_ in plain) + "\n")

    w("## 4. Names and codes that were changed\n")
    for code, why in NAME_FIXES.items():
        w(f"- [ ] **{code}**: {why}")
    for code, a, b in merges:
        w(f"- [ ] **{code}** is listed twice, as \"{a['name']}\" and \"{b['name']}\". Both are Halal, so they are one entry.")
    w("- [ ] **E150 and E450** are ranges in the source (a-d, and a,b,c). Each is one entry that also answers to its letters. "
      "E451 and E452 point to E450, because older lists called them E450b and E450c.")
    w("- [ ] **The second table has no \"E\".** Those 95 codes (133, 500, 621 and so on) are shown with an E, as on labels. "
      "`source_table` in the JSON records which table each came from.")
    w("- [ ] **Categories** were grouped into short labels. The source files E900 under flavour enhancers; it is shown as a glazing agent.\n")

    w(f"## 5. Ingredients that are not from the source ({len(ingredients)})\n")
    w("These rulings were written with the help of AI, from general knowledge of the four schools. They need the closest look.\n")
    w("| OK? | Ingredient | Codes | Hanafi | Shafi'i | Maliki | Hanbali | Reason shown in the app |\n|---|---|---|---|---|---|---|---|")
    for r in ingredients:
        cells = " | ".join(r["status"][m].capitalize() for m in MADHABS)
        w(f"| [ ] | {r['name']} | {', '.join(r['codes'])} | {cells} | {r['condition_note'] or 'None. Plant, mineral or synthetic.'} |")
    w("\nCarmine, L-cysteine and shellac are not repeated here. They are E120, E920 and E904 in the main table and are "
      "found by those names.\n")

    w("## 6. Translations\n")
    w("- [ ] The Russian, Kazakh and Turkish names, notes and descriptions were written for this app, with the help of AI, and are not from the source. Kazakh additive names vary "
      "between manufacturers, so a native speaker should read `scripts/names.tsv`.\n")
    w("## 7. Phrases that never trigger a warning\n")
    w(", ".join(f"`{p}`" for p in neutral) + "\n")
    (DATA / ("REVIEW_quoted.md" if quote else "REVIEW.md")).write_text("\n".join(out), encoding="utf-8")


if __name__ == "__main__":
    main()
