#!/usr/bin/env python3
"""Writes web/ftce-links.json: for every test, direct links to its official FTCE pages on fl.nesinc.com.

The web app shows them as "Download" links (step 1 of loading the official material). Only addresses are
stored; each student saves the pages on their own device. The FTCE site turns away automated visitors, so
the addresses follow the site's naming, checked by hand on the preparation pages (December 2026):

  test X:            studyguide/TIG_X/print.asp           Worksheets/FLX_FrameworkWorksheet.html
  redesigned test:   studyguide/TIG_X_redev/print.asp     (the list of redesigned tests is in REDEV)
  4-subtest tests:   studyguide/TIG_X_SubtestN_redev/print.asp
  General Knowledge: TIG_GK_ELS_redev, TIG_GK_Reading_redev, TIG_GK_Math_redev; essay page FL_SG_CRI_GK_new.htm
  FELE:              TIG_084_Subtest1_redev, TIG_084_Subtest2_redev; worksheet FL084_redev; written FL_SG_CRI_848/849_redev

Each test's card also links its preparation page, which always has everything.
Run after changing the catalog or when FTCE renames pages:  python3 tools/ftce-links.py
"""
import json, pathlib, re

ROOT = pathlib.Path(__file__).resolve().parent.parent
H = "https://www.fl.nesinc.com"
REDEV = {"020", "010", "060", "013", "047", "061", "015", "017", "019", "026", "014", "025", "028",
         "053", "035", "018", "036", "039", "042", "044"}
SUBTESTS = {
    "060": ["Language Arts and Reading", "Social Science", "Science", "Mathematics"],
    "053": ["Developmental Knowledge", "Language Arts and Reading", "Mathematics", "Science"],
}
ESSAY_PAGES = {"013": "FL_SG_CRI_013_redev.htm"}


def ws(code, suffix=""):
    return {"kind": "skills", "label": "Competencies and skills", "url": f"{H}/Worksheets/FL{code}{suffix}_FrameworkWorksheet.html"}


def qs(folder, label="Sample questions"):
    return {"kind": "questions", "label": label, "url": f"{H}/studyguide/{folder}/print.asp"}


def essay(page, label="Essay section"):
    return {"kind": "essay", "label": label, "url": f"{H}/studyguide/{page}"}


def catalog():
    html = (ROOT / "web" / "index.html").read_text(encoding="utf-8")
    block = html[html.index("const EXAMS=["):html.index("].map(([c,n,g,prep", html.index("const EXAMS=["))]
    return [(m.group(1), m.group(2)) for m in re.finditer(r"\['([\w]+)','([^']+)'", block)]


def files_for(code):
    gk = {"825": [ws("825"), essay("FL_SG_CRI_GK_new.htm")],
          "826": [ws("826"), qs("TIG_GK_ELS_redev")],
          "827": [ws("827"), qs("TIG_GK_Reading_redev")],
          "828": [ws("828"), qs("TIG_GK_Math_redev")]}
    if code in gk:
        return gk[code]
    if code == "FELE":
        return [ws("084", "_redev"),
                qs("TIG_084_Subtest1_redev", "Sample questions: Subtest 1, Foundational Policies and Practices"),
                qs("TIG_084_Subtest2_redev", "Sample questions: Subtest 2, Leadership Practices for Student Learning"),
                essay("FL_SG_CRI_848_redev.htm", "Written section: Subtest 3, Leadership Development"),
                essay("FL_SG_CRI_849_redev.htm", "Written section: Subtest 4, Leadership Communication")]
    if code in SUBTESTS:
        return [ws(code)] + [qs(f"TIG_{code}_Subtest{i + 1}_redev", f"Sample questions: {name}") for i, name in enumerate(SUBTESTS[code])]
    out = [ws(code), qs(f"TIG_{code}_redev" if code in REDEV else f"TIG_{code}")]
    if code in ESSAY_PAGES:
        out.append(essay(ESSAY_PAGES[code], "Written performance section"))
    return out


def main():
    prep = {"825": "GK", "826": "GK", "827": "GK", "828": "GK", "083": "PET", "FELE": "FELE4"}
    tests = {}
    for code, _name in catalog():
        tests[code] = {"prep": f"{H}/prepPage.asp?test={prep.get(code, code)}", "files": files_for(code)}
    data = {"checked": "2026-12", "tests": tests}
    (ROOT / "web" / "ftce-links.json").write_text(json.dumps(data, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Links for {len(tests)} tests → web/ftce-links.json")


if __name__ == "__main__":
    main()
