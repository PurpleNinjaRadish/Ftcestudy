#!/usr/bin/env python3
"""Builds the in-app Help and the help web page from docs/wiki (the same pages as the GitHub wiki).

- Embeds the pages into web/index.html (the app's Help screen, works offline).
- Writes web/help.html (a stand-alone help page, also bundled in the phone apps).
- Embeds web/ftce-links.json (each test's official FTCE page links, from tools/ftce-links.py) into web/index.html.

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
    app.write_text(page, encoding="utf-8")
    tpl = (TOOLS / "help-template.html").read_text(encoding="utf-8")
    tpl = tpl.replace("/*HELP_RENDER*/", (TOOLS / "help-render.js").read_text(encoding="utf-8"))
    (WEB / "help.html").write_text(embed(tpl, data), encoding="utf-8")
    print(f"Help: {len(data['pages'])} pages → web/index.html and web/help.html")


if __name__ == "__main__":
    main()
