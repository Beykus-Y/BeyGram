#!/usr/bin/env python3
"""Fail closed on missing samples; summarize two identical synthetic A/A blocks."""
import json
import math
import statistics
import sys
from pathlib import Path

ITERATIONS = 10
EXPECTED = {
    "coldFixtureDisplay": "timeToInitialDisplayMs",
    "scrollChatList": "frameDurationCpuMs",
    "openChatAndReturn": "frameDurationCpuMs",
    "scrollTextHistory": "frameDurationCpuMs",
}
CLASS = "com.beykus.beygram.macrobenchmark.SyntheticUiBaselineBenchmark"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def measure(values):
    require(bool(values) and all(isinstance(v, (int, float)) and math.isfinite(v) for v in values),
            "Nonfinite or empty metric")
    values = sorted(values)
    return {
        "samples": len(values),
        "p50": round(statistics.median(values), 4),
        "p95": round(values[math.ceil(0.95 * len(values)) - 1], 4),
    }


def runs(record, metric, sampled):
    key = "sampledMetrics" if sampled else "metrics"
    data = record.get(key, {}).get(metric, {}).get("runs", [])
    require(len(data) == ITERATIONS, f"{record['name']} {metric}: expected {ITERATIONS} measured iterations")
    return data


def read_block(path):
    results = list(path.rglob("*benchmarkData.json"))
    require(len(results) == 1, f"{path}: expected exactly one AndroidX result JSON, found {len(results)}")
    traces = list(path.rglob("*.perfetto-trace"))
    required_traces = ITERATIONS * len(EXPECTED)
    require(len(traces) == required_traces and all(p.stat().st_size > 1024 for p in traces),
            f"{path}: expected {required_traces} real Perfetto traces, found {len(traces)}")
    records = json.loads(results[0].read_text(encoding="utf-8"))["benchmarks"]
    out = {}
    for record in records:
        if record.get("className") != CLASS:
            continue
        name = record["name"].removeprefix("EMULATOR_").split("[", 1)[0]
        if name not in EXPECTED:
            raise ValueError(f"{path}: unexpected benchmark name {record['name']!r}")
        require(name not in out, f"{path}: duplicated benchmark {name}")
        main = EXPECTED[name]
        if main == "timeToInitialDisplayMs":
            out[name] = {main: measure(runs(record, main, False))}
            continue
        frame_runs = runs(record, main, True)
        require(all(isinstance(frames, list) and frames for frames in frame_runs),
                f"{path}: {name} has a no-frame iteration")
        frames = [n for row in frame_runs for n in row]
        report = {main: measure(frames), "iterations": len(frame_runs)}
        if "frameOverrunMs" in record.get("sampledMetrics", {}):
            overruns = runs(record, "frameOverrunMs", True)
            require(all(isinstance(row, list) and row for row in overruns),
                    f"{path}: {name} has a no-overrun-samples iteration")
            values = [n for row in overruns for n in row]
            report["frameOverrunMs"] = measure(values)
            report["deadlineMissPct"] = round(100 * sum(v > 0 for v in values) / len(values), 4)
        out[name] = report
    require(out.keys() == EXPECTED.keys(), f"{path}: incomplete scenario set: {list(out)}")
    return out


def evaluate(root):
    a, b = read_block(root / "A1"), read_block(root / "A2")
    spreads = {}
    for scenario, metric in EXPECTED.items():
        one, two = a[scenario][metric], b[scenario][metric]
        spreads[scenario] = {}
        for percentile in ("p50", "p95"):
            x, y = one[percentile], two[percentile]
            difference = abs(x - y)
            midpoint = (x + y) / 2
            spreads[scenario][percentile] = {
                "abs_ms": round(difference, 4),
                "percent_of_pair_mean": round(100 * difference / midpoint, 4) if midpoint else None,
            }
        if "deadlineMissPct" in a[scenario] and "deadlineMissPct" in b[scenario]:
            spreads[scenario]["deadlineMiss_percentage_points"] = round(
                abs(a[scenario]["deadlineMissPct"] - b[scenario]["deadlineMissPct"]), 4)
        spreads[scenario]["primary_metric"] = metric
    return {
        "scope": "Synthetic account-free fixture on a GitHub-hosted AVD; not physical-device performance.",
        "A1": a,
        "A2": b,
        "baseline_noise": spreads,
    }


if __name__ == "__main__":
    print(json.dumps(evaluate(Path(sys.argv[1])), indent=2))
