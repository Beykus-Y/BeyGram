#!/usr/bin/env python3
"""Read measured Compose semantics and fake-repository call counts independently."""
import argparse
import json
import math
import statistics
from pathlib import Path

ITERATIONS = 10
CASES = {"first": "firstContacts", "warm": "warmReturnToContacts"}
FUNCTIONAL = ["accountScope", "cancelReturn", "retry", "scrollBack"]
CLASS = "com.beykus.beygram.macrobenchmark.ContactsTabsBenchmark"


def check(ok, text):
    if not ok:
        raise ValueError(text)


def summary(xs):
    check(bool(xs) and all(math.isfinite(x) for x in xs), "Invalid or empty measurement")
    xs = sorted(xs)
    return {
        "n": len(xs),
        "p50": round(statistics.median(xs), 4),
        "p95": round(xs[math.ceil(0.95 * len(xs)) - 1], 4),
    }


def fields(line):
    return dict(word.split("=", 1) for word in line.split() if "=" in word)


def read_log(path, expect_baseline_reloads=False):
    starts, samples, repo, functional = {}, {"first": [], "warm": []}, [], set()
    for line in path.read_text(encoding="utf-8").splitlines():
        if "BeyGramTabRepo" in line:
            repo.append(fields(line.split(": ", 1)[-1]))
        elif "BeyGramTabUi" in line:
            d = fields(line.split(": ", 1)[-1])
            if d.get("outcome") == "pass":
                functional.add(d["functional"])
                continue
            visit = d["visit"]
            now = int(d["atMs"])
            if d["sample"] == "start":
                check(visit not in starts, f"Missed end for {visit}")
                starts[visit] = now
            else:
                start = starts.pop(visit)
                check(now > start, f"Invalid observation interval: {d}")
                sample = {key: int(d[key]) for key in ("pageMs", "contentMs", "settledContentMs", "progressEntries",
                          "progressMs", "progressSamples", "samples", "maxSampleGapMs")}
                sample["beginAtMs"], sample["endAtMs"] = start, now
                sample["progressWindows"] = d["progressWindows"]
                samples[visit].append(sample)
    check(not starts, "Incomplete observations")
    check(sorted(functional) == FUNCTIONAL, f"Missing functional checks: {functional}")
    for case, event in (("failFirst", "error"), ("cancelFirst", "cancel")):
        check(any(r.get("case") == case and r.get("request") == "1" and r.get("event") == event for r in repo),
              f"Initial request was not observed as {event} for {case}")
        check(any(r.get("case") == case and r.get("request") == "2" and r.get("event") == "ready" for r in repo),
              f"Expected real second fake-repository request to settle for {case}")
    out = {}
    for case, visits in samples.items():
        check(len(visits) == ITERATIONS, f"Expected {ITERATIONS} real {case} visits")
        for sample in visits:
            a, b = sample["beginAtMs"], sample["endAtMs"]
            sample["refreshes"] = sum(
                row.get("case") == "regular" and row.get("event") == "start" and a <= int(row["atMs"]) <= b
                for row in repo
            )
            sample["readyResponses"] = sum(
                row.get("case") == "regular" and row.get("event") == "ready" and a <= int(row["atMs"]) <= b
                for row in repo
            )
            if case == "first" or expect_baseline_reloads:
                check(sample["refreshes"] == sample["readyResponses"] == 1,
                      f"{case} baseline visit must fetch and settle exactly one fixture response")
        out[case] = {
            "visits": len(visits),
            "visitsWithProgress": sum(v["progressEntries"] > 0 for v in visits),
            "totalProgressEntries": sum(v["progressEntries"] for v in visits),
            "refreshCalls": sum(v["refreshes"] for v in visits),
            "readyResponses": sum(v["readyResponses"] for v in visits),
            "pageMs": summary([v["pageMs"] for v in visits]),
            "contentMs": summary([v["contentMs"] for v in visits]),
            "settledContentMs": summary([v["settledContentMs"] for v in visits]),
            "progressMs": summary([v["progressMs"] for v in visits]),
            "maxSampleGapMs": max(v["maxSampleGapMs"] for v in visits),
            "observations": visits,
        }
    return out


def attach_frame_data(root, out):
    filenames = list(root.rglob("*benchmarkData.json"))
    check(len(filenames) == 1, f"{root}: expected one AndroidX result JSON")
    traces = list(root.rglob("*.perfetto-trace"))
    check(len(traces) == len(CASES) * ITERATIONS and all(x.stat().st_size > 1024 for x in traces),
          f"{root}: incomplete raw Perfetto traces")
    records = json.loads(filenames[0].read_text(encoding="utf-8"))["benchmarks"]
    for case, name in CASES.items():
        rows = [r for r in records if r.get("className") == CLASS and
                r["name"].removeprefix("EMULATOR_").split("[", 1)[0] == name]
        check(len(rows) == 1, f"{root}: missing frame data for {name}")
        values = rows[0]["sampledMetrics"]
        for metric in ("frameDurationCpuMs", "frameOverrunMs"):
            if metric not in values and metric == "frameOverrunMs":
                continue
            runs = values[metric]["runs"]
            check(len(runs) == ITERATIONS and all(len(run) > 0 for run in runs),
                  f"{root}: missing measured frame iterations for {name} {metric}")
            flat = [value for run in runs for value in run]
            out[case][metric] = summary(flat)
            if metric == "frameOverrunMs":
                out[case]["deadlineMissPct"] = round(100 * sum(value > 0 for value in flat) / len(flat), 4)


def read_block(root, expect_baseline_reloads=False):
    data = read_log(root / "tabs-logcat.txt", expect_baseline_reloads)
    attach_frame_data(root, data)
    return data


COLD_PROBE_ITERATIONS = 12


def read_cold_probe(path):
    intervals, events, pending = [], [], None
    for line in path.read_text(encoding="utf-8").splitlines():
        row = fields(line.split(": ", 1)[-1])
        if "BeyGramTabUi" in line and row.get("cold") == "tap":
            check(pending is None and int(row["visit"]) == len(intervals), "Unexpected cold visit order")
            pending = int(row["atMs"])
        elif "BeyGramTabUi" in line and row.get("cold") == "end":
            check(pending is not None and int(row["visit"]) == len(intervals), "Unexpected cold visit end")
            intervals.append((pending, int(row["atMs"])))
            pending = None
        elif "BeyGramTabRepo" in line and (row.get("case") == "coldPredraw" or row.get("preDraw") == "firstContact"):
            events.append(row)
    check(pending is None and len(intervals) == COLD_PROBE_ITERATIONS, "Incomplete cold visits")
    check(len(events) == COLD_PROBE_ITERATIONS * 3, "Expected exactly one start, result and row per visit")
    out = []
    for visit, (tap, end) in enumerate(intervals):
        clock = [event for event in events if tap <= int(event["atMs"]) <= end]
        check(len(clock) == 3, f"Visit {visit} lost or duplicated a repository or pre-draw event")
        start, ready, predraw = clock
        check(start.get("event") == "start" and ready.get("event") == "ready" and
              start["request"] == ready["request"] == "1" and predraw.get("preDraw") == "firstContact" and
              predraw["readyAtMs"] == ready["atMs"], f"Visit {visit} markers are not from the same real load")
        loaded_at, ready_at, drawn_at = (int(event["atMs"]) for event in clock)
        check(tap <= loaded_at <= ready_at <= drawn_at <= end, "Non-monotonic cold markers")
        out.append({
            "visit": visit, "tapAtMs": tap, "startAtMs": loaded_at, "readyAtMs": ready_at, "preDrawAtMs": drawn_at,
            "tapToStartMs": loaded_at - tap,
            "repoMs": ready_at - loaded_at,
            "readyToPreDrawMs": drawn_at - ready_at,
            "tapToPreDrawMs": drawn_at - tap,
        })
    return {**{metric: summary([row[metric] for row in out]) for metric in
               ("tapToStartMs", "repoMs", "readyToPreDrawMs", "tapToPreDrawMs")},
            "observations": out}


def cold_comparison(root):
    order = ("A1", "B1", "B2", "A2")
    blocks = {block: read_cold_probe(root / block / "tabs-logcat.txt") for block in order}
    gates = {}
    floors = {"tapToPreDrawMs": {"p50": 30, "p95": 60}, "readyToPreDrawMs": {"p50": 17, "p95": 40}}
    for metric, thresholds in floors.items():
        gates[metric] = {}
        for quantile, floor in thresholds.items():
            a = [blocks[name][metric][quantile] for name in ("A1", "A2")]
            b = [blocks[name][metric][quantile] for name in ("B1", "B2")]
            gate = max(floor, 2 * abs(a[0] - a[1]))
            delta = statistics.mean(b) - statistics.mean(a)
            gates[metric][quantile] = {
                "baselineBlockSpreadMs": abs(a[0] - a[1]), "thresholdMs": gate,
                "candidateMeanDeltaMs": delta, "bothCandidateBlocksSlower": min(b) > max(a),
                "repeatableSlowdownAboveGate": min(b) > max(a) and delta > gate,
            }
    return {
        "scope": "Production Contacts route, synthetic offline API34, in-process Compose pre-draw of first laid-out row.",
        "notPhysicalGpuOrPixels": True,
        "previousAccessibilityAAMs": {"p50": [956, 931], "p95": [1144, 1022]},
        "order": order,
        "decisionGates": gates,
        **blocks,
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("proof", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--expect-baseline-reloads", action="store_true")
    mode.add_argument("--paired", action="store_true")
    mode.add_argument("--cold-predraw", action="store_true")
    args = parser.parse_args()
    base = args.proof
    if args.cold_predraw:
        print(json.dumps(cold_comparison(base), indent=2))
        raise SystemExit(0)
    order = ("A1", "B1", "B2", "A2") if args.paired else ("A1", "A2")
    blocks = {block: read_block(base / block, (args.paired or args.expect_baseline_reloads) and block.startswith("A"))
              for block in order}
    if args.paired:
        for block in ("B1", "B2"):
            cold, warm = blocks[block]["first"], blocks[block]["warm"]
            check(cold["visitsWithProgress"] == ITERATIONS, f"{block}: missing first-load progress")
            check(warm["refreshCalls"] == warm["readyResponses"] == warm["totalProgressEntries"] == 0,
                  f"{block}: warmed contacts still refetched or showed progress")
    print(json.dumps({
        "scope": "Production phone routes, synthetic offline AVD, fake TelegramRepository with 650 ms delayed result.",
        "semantics": "Progress visibility sampled; duration uncertainty follows observed sample gap. Frame counters are separate.",
        "order": order,
        **blocks,
    }, indent=2))
