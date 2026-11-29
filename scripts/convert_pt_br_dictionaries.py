import json, sys, pathlib, unicodedata
src = pathlib.Path(sys.argv[1]); out = pathlib.Path(sys.argv[2])
def plain(w):
    return "".join(c for c in unicodedata.normalize("NFD", w) if unicodedata.category(c) != "Mn")
for name, target in [("commonWords", "pt_br_common_words"), ("firstnames", "pt_br_first_names"), ("lastnames", "pt_br_last_names"), ("wikipedia", "pt_br_wikipedia")]:
    data = json.loads((src / f"{name}.json").read_text(encoding="utf-8"))
    seen, words = set(), []
    for w in data:
        w = plain(str(w).strip().lower())
        if w and w not in seen and all(ch.isalnum() and ord(ch) < 128 for ch in w):
            seen.add(w); words.append(w)
    (out / f"{target}.txt").write_text("\n".join(words) + "\n", encoding="utf-8")
    print(target, len(words))
