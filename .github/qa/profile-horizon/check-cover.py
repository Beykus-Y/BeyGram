"""Verify exact frame motion confinement and steady controls on native Android captures."""
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image, ImageChops

PROOF = Path("proof")
PHONE = (720, 1560)
LABELS = ("Лена Волкова", "в сети", "Перейти в чат", "Тест: пауза / продолжить")
LIVE = "playing resumed saver-restored foreground-restored".split()
STILL = "tapped-pause reduced saver paused buffering other-owner other-account other-file no-track covered motion-off".split()
api = int(sys.argv[1])
if api == 30:
    STILL, LIVE = ["playing", "no-track"], []
assert api in (30, 34)

def geometry(stem):
    nodes = list(ET.parse(PROOF / f"{stem}.xml").iter("node"))
    actual = {}
    for label in LABELS:
        bounds = {
            tuple(map(int, re.findall(r"\d+", node.get("bounds", ""))))
            for node in nodes
            if label in (node.get("text"), node.get("content-desc")) and node.get("bounds")
        }
        assert len(bounds) == 1, (stem, label, bounds)
        left, top, right, bottom = bounds.pop()
        assert 0 <= left < right <= PHONE[0] and 0 <= top < bottom <= PHONE[1], (label, left, top, right, bottom)
        actual[label] = [left, top, right, bottom]
    return actual

def read(stem):
    with Image.open(PROOF / f"{stem}.png") as frame:
        assert frame.size == PHONE, (stem, frame.size)
        return frame.convert("RGB")

def pixels(rgb, threshold):
    reds, greens, blues = rgb.split()
    return sum(ImageChops.lighter(ImageChops.lighter(reds, greens), blues).histogram()[threshold:])

reference = geometry("cover-playing-1")
title_top = reference[LABELS[0]][1]
assert 180 < title_top < 500, title_top
# Exclude Android status/gesture bars, but don't mask any profile text or actions.
body = (0, 64, PHONE[0], PHONE[1] - 76)
art = (0, 64, PHONE[0], title_top)
identity = (0, title_top, PHONE[0], PHONE[1] - 76)
metrics = {"api": api, "full_png_size": PHONE, "geometry": reference, "art_bbox": art, "body_bbox": body, "scenes": {}}
for scenario in LIVE + STILL:
    stems = [f"cover-{scenario}-{index}" for index in (1, 2, 3)]
    for stem in stems:
        assert geometry(stem) == reference, (stem, "profile identity geometry changed")
    frames = [read(stem) for stem in stems]
    samples = []
    for first, later in zip(frames, frames[1:]):
        diff = ImageChops.difference(first, later)
        sample = {"art_changed_2plus": pixels(diff.crop(art), 2), "body_changed": pixels(diff.crop(body), 1),
                  "identity_and_controls_changed": pixels(diff.crop(identity), 1)}
        assert sample["identity_and_controls_changed"] == 0, (scenario, sample)
        samples.append(sample)
    metrics["scenes"][scenario] = samples
    # Save partial metrics before failing so bad output is debuggable without claiming success.
    (PROOF / "cover-pixel-metrics.json").write_text(json.dumps(metrics, ensure_ascii=False, indent=2) + "\n")
    if scenario in LIVE:
        assert all(s["art_changed_2plus"] >= 192 for s in samples), (scenario, "insufficient real artwork motion", samples)
    else:
        assert all(s["body_changed"] == 0 for s in samples), (scenario, "art was not completely still", samples)

static = read("cover-no-track-1")
for scenario in STILL:
    sample = pixels(ImageChops.difference(static, read(f"cover-{scenario}-1")).crop(body), 1)
    assert sample == 0, (scenario, "static fallback is not exactly the default still frame", sample)
print(f"PROFILE_HORIZON_COVER_PIXEL_PASS api={api} live={len(LIVE)} still={len(STILL)}")
