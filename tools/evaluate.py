#!/usr/bin/env python3
"""Build the landmark visibility / accuracy report from the harness output.

  evaluate.py results.json manifest.csv [--truth truth.json] [-o report.md]

manifest.csv columns: image,tags,person   (tags are ';' separated, person is yes/no)
truth.json: {"image.jpg": {"11": [x, y], ...}}  normalized, hand annotated
"""
import argparse, csv, json, math, statistics

TAGS = ["normal_light", "low_light", "backlight", "near", "far", "partial_body", "challenging_pose"]
RELIABLE = 0.5  # same visibility cut the project plan uses for scoring
REQUIRED_IMAGES = 50

def mean(values):
    return statistics.fmean(values) if values else None

def fmt(v, digits=3):
    return "n/a" if v is None else f"{v:.{digits}f}"

def point_errors(row, truth):
    """PCK needs a body size: torso = mid-shoulder to mid-hip, in pixels, from the annotation."""
    w, h = row["imageWidth"], row["imageHeight"]
    px = {int(k): (v[0] * w, v[1] * h) for k, v in truth.items()}
    torso = None
    if all(i in px for i in (11, 12, 23, 24)):
        mid = lambda a, b: ((px[a][0] + px[b][0]) / 2, (px[a][1] + px[b][1]) / 2)
        torso = math.dist(mid(11, 12), mid(23, 24))
    errors, pck = [], []
    by_index = {l["index"]: l for l in row["landmarks"]}
    for i, target in px.items():
        if i not in by_index:  # undetected points count against PCK
            if torso: pck.append(0.0)
            continue
        d = math.dist((by_index[i]["x"] * w, by_index[i]["y"] * h), target)
        errors.append(d / torso if torso else None)
        if torso: pck.append(1.0 if d <= 0.2 * torso else 0.0)
    return [e for e in errors if e is not None], pck

def summarize(rows, truth):
    people = [r for r in rows if r["person"]]
    empty = [r for r in rows if not r["person"]]
    ok = [r for r in people if r["detected"]]
    errs, pck = [], []
    for r in people:
        if r["image"] in truth:
            e, p = point_errors(r, truth[r["image"]]); errs += e; pck += p
    points = [l for r in ok for l in r["landmarks"]]
    return {
        "images": len(rows),
        "detection_rate": len(ok) / len(people) if people else None,
        "false_positives": sum(r["detected"] for r in empty),
        "mean_visibility": mean([l["visibility"] for l in points]),
        "unreliable_share": mean([l["visibility"] < RELIABLE for l in points]),
        "median_ms": statistics.median([r["processingTimeMs"] for r in rows if r["processingTimeMs"] is not None])
                     if any(r["processingTimeMs"] is not None for r in rows) else None,
        "error_over_torso": mean(errs),
        "pck_0.2": mean(pck),
    }

def validate(row):
    problems = []
    if row["detected"] and len(row["landmarks"]) != 33:
        problems.append(f"{len(row['landmarks'])} landmarks")
    for l in row["landmarks"]:
        if not all(math.isfinite(l[k]) for k in ("x", "y", "z", "visibility")):
            problems.append(f"non-finite at {l['index']}")
    if row.get("error"): problems.append(row["error"])
    return problems

def build_report(results, manifest, truth):
    meta = {m["image"]: m for m in manifest}
    missing = sorted(set(meta) - {r["image"] for r in results})
    unlabelled = sorted({r["image"] for r in results} - set(meta))
    rows = [dict(r, tags=[t.strip() for t in meta[r["image"]]["tags"].split(";") if t.strip()],
                 person=meta[r["image"]]["person"].strip().lower() == "yes")
            for r in results if r["image"] in meta]
    out = ["# Pose evaluation", ""]
    if len(rows) < REQUIRED_IMAGES:
        out.append(f"**INCOMPLETE: {len(rows)} of {REQUIRED_IMAGES} required images.**")
    if not truth:
        out.append("**No ground truth supplied: accuracy is NOT measured. Visibility is the model's own estimate.**")
    if missing: out.append(f"In manifest but not in results: {', '.join(missing)}")
    if unlabelled: out.append(f"In results but not in manifest (excluded): {', '.join(unlabelled)}")
    cols = ["images", "detection_rate", "false_positives", "mean_visibility", "unreliable_share",
            "median_ms", "error_over_torso", "pck_0.2"]
    out += ["", "| group | " + " | ".join(cols) + " |", "|" + "---|" * (len(cols) + 1)]
    for tag in ["all"] + TAGS:
        group = rows if tag == "all" else [r for r in rows if tag in r["tags"]]
        s = summarize(group, truth)
        cells = [str(s[c]) if c in ("images", "false_positives") else fmt(s[c]) for c in cols]
        out.append(f"| {tag} | " + " | ".join(cells) + " |")
    out += ["", "## Per image", "", "| image | detected | landmarks | mean visibility | unreliable points | ms | problems |",
            "|---|---|---|---|---|---|---|"]
    for r in rows:
        vis = [l["visibility"] for l in r["landmarks"]]
        low = ", ".join(str(l["index"]) for l in r["landmarks"] if l["visibility"] < RELIABLE) or "-"
        out.append(f"| {r['image']} | {'yes' if r['detected'] else 'no'} | {len(vis)} | {fmt(mean(vis))} | {low} | "
                   f"{fmt(r['processingTimeMs'], 1)} | {'; '.join(validate(r)) or '-'} |")
    out += ["", "## Per landmark (detected person images)", "", "| index | mean visibility |", "|---|---|"]
    for i in range(33):
        out.append(f"| {i} | {fmt(mean([l['visibility'] for r in rows if r['person'] for l in r['landmarks'] if l['index'] == i]))} |")
    return "\n".join(out) + "\n"

def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("results"); ap.add_argument("manifest")
    ap.add_argument("--truth"); ap.add_argument("-o", "--out", default="report.md")
    a = ap.parse_args()
    with open(a.results, encoding="utf-8") as f: results = json.load(f)
    with open(a.manifest, encoding="utf-8-sig", newline="") as f: manifest = list(csv.DictReader(f))
    truth = {}
    if a.truth:
        with open(a.truth, encoding="utf-8") as f: truth = json.load(f)
    with open(a.out, "w", encoding="utf-8") as f: f.write(build_report(results, manifest, truth))
    print("wrote", a.out)

if __name__ == "__main__":
    main()
