"""Pack the Blender frames and checked habitat locations for Android Canvas."""
import json
import sys
from pathlib import Path
from PIL import Image

frames, habitats, output = map(Path, sys.argv[1:])
metadata = json.loads((frames / "sprites.json").read_text(encoding="utf8"))
size = metadata["frameSize"]
species = metadata["species"]
sheet = Image.new("RGBA", (size * max(species.values()), size * len(species)))
for row, (name, count) in enumerate(species.items()):
    bounds = []
    for frame in range(count):
        image = Image.open(frames / f"{name}-{frame}.png").convert("RGBA")
        assert image.size == (size, size)
        box = image.getbbox()
        assert box and min(box[:2]) > 0 and max(box[2:]) < size, (name, frame, box)
        bounds.append(box)
        sheet.paste(image, (frame * size, row * size))
    species[name] = {"row": row, "frames": count, "bounds": [
        min(b[0] for b in bounds), min(b[1] for b in bounds),
        max(b[2] for b in bounds), max(b[3] for b in bounds)]}
metadata["scenes"] = json.loads(habitats.read_text(encoding="utf8"))
assert all(item["species"] in species for items in metadata["scenes"].values() for item in items)
output.mkdir(parents=True, exist_ok=True)
sheet.save(output / "sprites.webp", lossless=True, method=6)
(output / "habitats.json").write_text(json.dumps(metadata, ensure_ascii=False, separators=(",", ":"))+"\n",encoding="utf8")
