#!/usr/bin/env python3
"""Scrape the Muslim Consumer Group E-number tables into data/source_raw.json.

Run once at build time. The app never touches this page at runtime.

    python3 scripts/scrape.py                 # download and parse
    python3 scripts/scrape.py saved_page.html # parse a saved copy

Text is kept exactly as published (only whitespace is collapsed), so the
review file can show what every judgement was based on. The page carries hidden
SEO spam links positioned off screen; anything inside such an element is dropped.
"""
import json
import re
import sys
import urllib.request
from html.parser import HTMLParser
from pathlib import Path

URL = "https://special.worldofislam.info/Food/numbers.html"
OUT = Path(__file__).resolve().parent.parent / "data" / "source_raw.json"
VOID = {"br", "img", "hr", "meta", "link", "input"}


class Tables(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.tables, self.hidden = [], 0
        self.cell = None

    def handle_starttag(self, tag, attrs):
        style = (dict(attrs).get("style") or "").replace(" ", "").lower()
        if self.hidden:
            if tag not in VOID:
                self.hidden += 1
            return
        if re.search(r"left:-\d{3,}px|display:none", style):
            self.hidden = 1
            return
        if tag == "table":
            self.tables.append([])
            self.cell = None
        elif tag == "tr" and self.tables:
            self.tables[-1].append([])
            self.cell = None  # the page leaves some cells unclosed
        elif tag == "td" and self.tables and self.tables[-1]:
            self.tables[-1][-1].append("")
            self.cell = True
        elif tag == "br" and self.cell:
            self.handle_data(" ")

    def handle_endtag(self, tag):
        if self.hidden:
            if tag not in VOID:
                self.hidden -= 1
        elif tag == "td":
            self.cell = None

    def handle_data(self, data):
        if not self.hidden and self.cell:
            self.tables[-1][-1][-1] += data


def main():
    if len(sys.argv) > 1:
        raw = Path(sys.argv[1]).read_bytes()
    else:
        req = urllib.request.Request(URL, headers={"User-Agent": "Taza-build/1.0"})
        raw = urllib.request.urlopen(req, timeout=60).read()
    parser = Tables()
    parser.feed(raw.decode("cp1252"))

    entries = []
    for table in parser.tables:
        rows = [[re.sub(r"\s+", " ", c).strip() for c in r] for r in table]
        for row in rows:
            if len(row) != 4:
                continue
            code, name, description, status = row
            if not re.match(r"^E?\d{3}", code):
                continue
            entries.append({
                "code": code, "name": name, "description": description, "status": status,
                "table": "e_numbers" if code.startswith("E") else "no_e_prefix",
            })
    if len(entries) < 220:
        sys.exit(f"Only {len(entries)} rows parsed: the page layout changed, not writing output.")
    OUT.write_text(json.dumps({"url": URL, "credit": "Muslim Consumer Group", "entries": entries},
                              ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(f"{len(entries)} entries -> {OUT}")


if __name__ == "__main__":
    main()
