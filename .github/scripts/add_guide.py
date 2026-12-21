"""Turns an approved "Submit a guide" issue into an entry of guides.json (run by approve-guide.yml).

The issue text is written by strangers: it is only ever read as text from environment variables.
Run with --test for the self-check.
"""
import json, os, re, sys


def sections(body):
    """GitHub issue forms: "### Label" followed by the answer. The checklist's own lines start with one #."""
    out = {}
    for part in re.split(r"^### ", body.replace("\r\n", "\n"), flags=re.M)[1:]:
        label, _, text = part.partition("\n")
        text = text.strip()
        out.setdefault(label.strip(), "" if text == "_No response_" else text)
    return out


def guide(number, author, body):
    s = sections(body)
    groups = []
    for line in s.get("Checklist", "").split("\n"):
        line = line.strip()
        if not line:
            continue
        if line.startswith("#"):
            groups.append({"name": line.lstrip("# ")[:40], "items": []})
            continue
        name, value, note = ([p.strip() for p in line.split("|", 2)] + ["", ""])[:3]
        if not groups:
            groups.append({"name": "Checklist", "items": []})
        item = {"name": name[:80]}
        if value:
            if not re.fullmatch(r"\+?\d{1,5}([.,]\d{1,2})?", value):
                sys.exit(f"Not a number in the line: {line!r}")
            item["max"] = float(value.lstrip("+").replace(",", "."))
        if note:
            item["note"] = note[:200]
        groups[-1]["items"].append(item)
    groups = [g for g in groups if g["items"]]
    title = s.get("Title", "")[:60]
    if not title or not groups:
        sys.exit("The issue has no title or no checklist items")
    if len(groups) > 20 or any(len(g["items"]) > 60 for g in groups):
        sys.exit("Too long: at most 20 groups with 60 items each")
    return {"id": f"issue-{number}", "title": title, "area": s.get("Part of the game", "")[:30], "author": author, "stat": s.get("Stat it adds up", "")[:30], "groups": groups}


def test():
    body = "### Title\r\n\r\nMax MF\r\n\r\n### Part of the game\r\n\r\nMining\r\n\r\n### Stat it adds up\r\n\r\n_No response_\r\n\r\n### Checklist\r\n\r\n# Armor\r\nHelmet | +30 | five | gems\r\nBoots\r\n\r\n# Empty\r\n"
    assert guide(7, "bob", body) == {"id": "issue-7", "title": "Max MF", "area": "Mining", "author": "bob", "stat": "", "groups": [
        {"name": "Armor", "items": [{"name": "Helmet", "max": 30.0, "note": "five | gems"}, {"name": "Boots"}]}]}
    for bad in ("", body.replace("+30", "lots")):
        try:
            guide(1, "a", bad)
        except SystemExit:
            continue
        raise AssertionError(bad)
    print("ok")


if __name__ == "__main__":
    if "--test" in sys.argv:
        test()
    else:
        new = guide(os.environ["NUMBER"], os.environ["AUTHOR"], os.environ["BODY"])
        with open("guides.json", encoding="utf-8") as f:
            data = json.load(f)
        # approving an issue again replaces its guide
        data["guides"] = [g for g in data["guides"] if g["id"] != new["id"]] + [new]
        with open("guides.json", "w", encoding="utf-8", newline="\n") as f:
            json.dump(data, f, indent=1, ensure_ascii=False)
            f.write("\n")
