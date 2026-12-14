#!/usr/bin/env python3
"""Builds the in-app Help and the help web page from docs/wiki (the same pages as the GitHub wiki).

- Embeds the pages into web/index.html (the app's Help screen, works offline).
- Writes web/help.html (a stand-alone help page, also bundled in the phone apps).
- Embeds web/ftce-links.json (each test's official FTCE page links, from tools/ftce-links.py) into web/index.html.
- Embeds the built-in FTCE content from content/*.md (competencies, study guides, practice questions) into web/index.html.

Run from the repo root:  python3 tools/build-help.py
The build workflows run it too, so editing docs/wiki on GitHub updates every version.
"""
import json, re, pathlib, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
WIKI = ROOT / "docs" / "wiki"
WEB = ROOT / "web"
TOOLS = ROOT / "tools"
BLOCK = re.compile(r'(<script type="application/json" id="helpData">)(.*?)(</script>)', re.S)
LINKS = re.compile(r'(<script type="application/json" id="ftceLinks">)(.*?)(</script>)', re.S)
PRELOAD = re.compile(r'(<script type="application/json" id="preload">)(.*?)(</script>)', re.S)
CONTENT = ROOT / "content"


def parse_content(path):
    """content/<code>.md → competencies with study guides, practice questions, passages and essay prompts.

    # 083 | Professional Education
    ## 1 | Competency title (exact, as on the official worksheet) | percent
    overview: …
    * Skill in your own words
      means: …   know: a; b; c   mistake: …
    ### Questions
    Q: stem (more lines allowed; [[text]] is shown underlined)
    Dir: directions (optional)        Passage: id (reading)
    A) choice   B) choice *   (a trailing * marks the answer)
    Why: explanation   Trap: the trick | step; step   Level: 2 or 3
    Tool: id, id (math toolkit cards)   Hint: one per line, in order   Step: what to do | why
    ## Passages   →   P: id | Title, paragraphs, /P
    ## Essay prompts   →   - prompt
    ## Toolkit   →   intro: …, then T: id | Name, key: value lines (comp, see, use, why, tip, sheet,
                     calc, try, example, ans, step (repeat), check, trap), /T
    """
    import hashlib
    lines = path.read_text(encoding="utf-8").splitlines()
    code = path.stem
    comps, qs, passages, essays = [], [], {}, []
    tools, tool, intro = [], None, ""
    comp = q = skill = None
    section = None
    pid = None
    pbuf = []

    def finish_q():
        nonlocal q
        if not q:
            return
        if len(q["ch"]) < 2 or q["a"] < 0:
            sys.exit(f"{path.name}: question without choices or answer: {q['q'][:60]}")
        q["q"] = q["q"].strip()
        q["id"] = "p" + code + "_" + hashlib.sha1((q["q"] + "|" + "|".join(q["ch"])).encode()).hexdigest()[:8]
        qs.append(q)
        q = None

    for raw in lines + ["## END"]:
        line = raw.rstrip()
        t = line.strip()
        if section == "passage" and pid:
            if t == "/P":
                passages[pid]["text"] = "\n\n".join(p for p in "\n".join(pbuf).split("\n\n") if p.strip()).strip()
                pid, pbuf, section = None, [], "passages"
            else:
                pbuf.append(t)
            continue
        if t.startswith("# ") and not t.startswith("## "):
            continue
        if t.startswith("## "):
            finish_q()
            head = t[3:].strip()
            m = re.match(r"(\d+)\s*\|\s*(.+?)\s*\|\s*(\d+)\s*$", head)
            if m:
                comp = next((c for c in comps if c["num"] == int(m.group(1))), None)
                if not comp:
                    comp = {"num": int(m.group(1)), "title": m.group(2), "w": int(m.group(3)), "skills": [], "guide": {"overview": "", "skills": []}}
                    comps.append(comp)
                section = "comp"
            elif head.lower().startswith("passages"):
                section = "passages"
            elif head.lower().startswith("essay"):
                section = "essays"
            elif head.lower().startswith("toolkit"):
                section = "tools"
            else:
                section = None
            continue
        if t.startswith("### "):
            finish_q()
            section = "questions" if "question" in t.lower() else section
            continue
        if section == "passages":
            m = re.match(r"P:\s*([\w-]+)\s*\|\s*(.+)", t)
            if m:
                pid = m.group(1)
                passages[pid] = {"title": m.group(2).strip(), "text": ""}
                section = "passage"
            continue
        if section == "tools":
            if t.startswith("intro:"):
                intro = t[6:].strip()
            elif t.startswith("T:"):
                tid, _, name = t[2:].partition("|")
                tool = {"id": tid.strip(), "n": name.strip(), "steps": []}
                tools.append(tool)
            elif t == "/T":
                tool = None
            elif tool and re.match(r"[a-z]+:", t):
                k, _, v = t.partition(":")
                v = v.strip()
                if k == "step":
                    a, _, w = v.partition("|")
                    tool["steps"].append({"t": a.strip(), "w": w.strip()})
                elif k == "comp":
                    tool["comp"] = int(v)
                elif k == "try":
                    tool["try"] = [x.strip() for x in v.split(",") if x.strip()]
                elif k == "sheet":
                    tool["sheet"] = "" if v.lower() == "no" else re.sub(r"^yes:?\s*", "", v, flags=re.I) or "yes"
                elif k in ("see", "use", "why", "tip", "calc", "example", "ans", "check", "trap"):
                    tool[k] = v
                else:
                    sys.exit(f"{path.name}: unknown toolkit field {k}: in {tool['id']}")
            continue
        if section == "essays":
            if t.startswith("- "):
                essays.append(t[2:].strip())
            continue
        if section == "comp" and comp:
            if t.startswith("overview:"):
                comp["guide"]["overview"] = t[9:].strip()
            elif t.startswith("* "):
                skill = {"skill": t[2:].strip(), "means": "", "know": [], "mistake": ""}
                comp["skills"].append(skill["skill"])
                comp["guide"]["skills"].append(skill)
            elif skill and t.startswith("means:"):
                skill["means"] = t[6:].strip()
            elif skill and t.startswith("know:"):
                skill["know"] = [k.strip() for k in t[5:].split(";") if k.strip()]
            elif skill and t.startswith("mistake:"):
                skill["mistake"] = t[8:].strip()
            continue
        if section == "questions" and comp:
            m = re.match(r"([A-D])\)\s*(.+?)\s*$", t)
            if t.startswith("Q:"):
                finish_q()
                q = {"cn": comp["num"], "q": t[2:].strip(), "ch": [], "a": -1}
            elif q and m:
                text = m.group(2)
                if text.endswith(" *"):
                    q["a"] = len(q["ch"])
                    text = text[:-2].rstrip()
                q["ch"].append(text)
            elif q and t.startswith("Why:"):
                q["aiExp"] = t[4:].strip()
            elif q and t.startswith("Dir:"):
                q["dir"] = t[4:].strip()
            elif q and t.startswith("Passage:"):
                q["pid"] = t[8:].strip()
            elif q and t.startswith("Trap:"):
                trap, _, how = t[5:].partition("|")
                q["aiTrick"] = {"level": q.get("aiTrick", {}).get("level", 2), "trap": trap.strip(), "how": [h.strip() for h in how.split(";") if h.strip()]}
            elif q and t.startswith("Tool:"):
                q["tools"] = [x.strip() for x in t[5:].split(",") if x.strip()]
            elif q and t.startswith("Hint:"):
                q.setdefault("hints", []).append(t[5:].strip())
            elif q and t.startswith("Step:"):
                a, _, w = t[5:].partition("|")
                q.setdefault("steps", []).append({"t": a.strip(), "w": w.strip()})
            elif q and t.startswith("Level:"):
                q.setdefault("aiTrick", {"trap": "", "how": []})["level"] = int(t[6:].strip())
            elif q and t and not q["ch"]:
                q["q"] += "\n" + t
    ids = {x["id"] for x in tools}
    for x in qs:
        for tid in x.get("tools", []):
            if tid not in ids:
                sys.exit(f"{path.name}: unknown tool {tid} in: {x['q'][:60]}")
        if tools and not (x.get("tools") and x.get("steps")):
            sys.exit(f"{path.name}: every question needs Tool: and Step: lines when the exam has a toolkit: {x['q'][:60]}")
    for x in tools:
        for k in ("comp", "see", "use", "why", "example", "ans"):
            if k not in x:
                sys.exit(f"{path.name}: toolkit card {x['id']} is missing {k}:")
        if not x["steps"]:
            sys.exit(f"{path.name}: toolkit card {x['id']} has no step: lines")
    import hashlib
    slots = []
    for k, x in enumerate(qs):
        for p in filter(None, x.get("pid", "").split(",")):
            if p.strip() not in passages:
                sys.exit(f"{path.name}: unknown passage {p}")
        if not slots:  # every 4 questions use each answer position once, in a scrambled order
            slots = sorted(range(4), key=lambda i: hashlib.sha1(f"{code}-{k}-{i}".encode()).hexdigest())
        shuffle_choices(x, slots.pop())
    out = {"comps": comps, "qs": qs, "passages": passages, "essays": essays}
    if tools:
        out["tools"] = tools
        out["toolIntro"] = intro
    return code, out


def shuffle_choices(q, target=None):
    """Spread correct answers evenly across A–D. Numbers are put in increasing order; "No change is necessary" stays last."""
    import hashlib
    ch, right = q["ch"], q["ch"][q["a"]]
    fixed = [c for c in ch if re.match(r"(no change|all of the above|none of the above|there is no error)", c, re.I)]
    rest = [c for c in ch if c not in fixed]
    if sum(1 for c in rest if re.match(r"(Immediately|Step)\b", c)) >= len(rest) - 1:
        return  # choices that follow a sequence keep their order
    def num(c):
        m = re.fullmatch(r"[-−]?\$?[\d,]*\.?\d+\s*(%|[a-zA-Z ]{0,20})?", c.strip())
        return float(re.sub(r"[^\d.\-]", "", c.replace("−", "-"))) if m and re.search(r"\d", c) else None
    nums = [num(c) for c in rest]
    if all(n is not None for n in nums) and len(set(nums)) == len(nums):
        rest = [c for _, c in sorted(zip(nums, rest))]
    else:
        others = sorted((c for c in rest if c != right), key=lambda c: hashlib.sha1((q["id"] + c).encode()).hexdigest())
        t = (target if target is not None else 0) % len(rest) if right in rest else None
        rest = others[:t] + [right] + others[t:] if t is not None else others
    q["ch"] = rest + fixed
    q["a"] = q["ch"].index(right)


def load_content():
    import hashlib
    exams = {}
    for f in sorted(CONTENT.glob("*.md")):
        code, data = parse_content(f)
        exams[code] = data
    blob = json.dumps(exams, sort_keys=True, ensure_ascii=False)
    return {"v": hashlib.sha1(blob.encode()).hexdigest()[:10], "exams": exams}


def plain(md: str) -> str:
    t = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", md)
    return re.sub(r"[*`>#|]", "", t).strip()


def load():
    order, groups, group = [], [], None
    for line in (WIKI / "_Sidebar.md").read_text(encoding="utf-8").splitlines():
        g = re.fullmatch(r"\*\*([^\[\]*]+)\*\*", line.strip())
        if g:
            group = {"name": g.group(1), "slugs": []}
            groups.append(group)
            continue
        for slug in re.findall(r"\]\(([\w-]+)\)", line):
            if slug not in order:
                order.append(slug)
                if group is None:
                    group = {"name": "", "slugs": []}
                    groups.append(group)
                group["slugs"].append(slug)
    extra = [f.stem for f in sorted(WIKI.glob("*.md")) if not f.stem.startswith("_") and f.stem not in order]
    if extra:
        order += extra
        groups.append({"name": "More", "slugs": extra})
    pages = []
    for slug in order:
        f = WIKI / f"{slug}.md"
        if not f.exists():
            sys.exit(f"_Sidebar.md links to {slug}, but docs/wiki/{slug}.md is missing")
        md = f.read_text(encoding="utf-8").strip() + "\n"
        m = re.search(r"^#\s+(.+)$", md, re.M)
        title = m.group(1).strip() if m else slug.replace("-", " ")
        body = md[m.end():] if m else md
        para = next((p for p in re.split(r"\n\s*\n", body) if p.strip() and not p.lstrip().startswith(("#", ">", "|", "-", "1."))), "")
        lead = plain(" ".join(para.split()))
        lead = re.split(r"(?<=[.!?])\s", lead)[0][:140]
        pages.append({"slug": slug, "title": title, "lead": lead, "md": md})
    return {"pages": pages, "groups": groups}


def embed(html: str, data: dict, block=BLOCK) -> str:
    js = json.dumps(data, ensure_ascii=False, separators=(",", ":")).replace("<", "\\u003c")
    if not block.search(html):
        sys.exit("data block not found: " + block.pattern[:60])
    return block.sub(lambda m: m.group(1) + js + m.group(3), html, count=1)


def main():
    data = load()
    app = WEB / "index.html"
    page = embed(app.read_text(encoding="utf-8"), data)
    links = WEB / "ftce-links.json"
    if links.exists():
        page = embed(page, json.loads(links.read_text(encoding="utf-8")), LINKS)
    pre = load_content() if CONTENT.exists() else {"v": "", "exams": {}}
    page = embed(page, pre, PRELOAD)
    print("Built-in content: " + ", ".join(f"{c} ({len(x['comps'])} competencies, {len(x['qs'])} questions)" for c, x in pre["exams"].items()))
    app.write_text(page, encoding="utf-8")
    tpl = (TOOLS / "help-template.html").read_text(encoding="utf-8")
    tpl = tpl.replace("/*HELP_RENDER*/", (TOOLS / "help-render.js").read_text(encoding="utf-8"))
    (WEB / "help.html").write_text(embed(tpl, data), encoding="utf-8")
    print(f"Help: {len(data['pages'])} pages → web/index.html and web/help.html")


if __name__ == "__main__":
    main()
