"""Pack the color and orthographic occlusion passes for the Android map."""

import gzip
import json
from argparse import ArgumentParser
from pathlib import Path

import numpy as np
import OpenEXR
from PIL import Image

parser = ArgumentParser()
parser.add_argument("work_dir", type=Path)
parser.add_argument("asset_dir", type=Path)
args = parser.parse_args()
manifest = json.loads((args.work_dir / "projection.json").read_text(encoding="utf-8"))
east, south = manifest["east"], manifest["south"]
assert east[0] > 0 and south[1] > 0 and abs(east[1]) < .005 and abs(south[0]) < .005, \
    "The town grid must project east to screen right and south to screen down"
channels = OpenEXR.File(str(args.work_dir / "passes.exr"), separate_channels=True).channels()
distance = next(channel.pixels for name, channel in channels.items() if ".Depth." in name)
occluders = next(channel.pixels for name, channel in channels.items() if ".IndexOB." in name)
stride = 2
depth_scale = 256
visible_surfaces = occluders[::stride, ::stride] > .5
depth = np.where(visible_surfaces, distance[::stride, ::stride], 0)
assert depth.shape == ((manifest["imageHeight"] + 1) // stride, (manifest["imageWidth"] + 1) // stride)
assert 0 < np.count_nonzero(depth) < depth.size
assert np.isfinite(depth).all() and depth.max() * depth_scale < 65535
encoded = np.rint(depth * depth_scale).astype("<u2")
manifest["depthStride"] = stride
manifest["depthScale"] = depth_scale
args.asset_dir.mkdir(parents=True, exist_ok=True)
with Image.open(args.work_dir / "color.png") as image:
    assert image.size == (manifest["imageWidth"], manifest["imageHeight"])
    image.save(args.asset_dir / "color.webp", quality=92, method=6)
# Android's asset packager treats .gz specially and drops the suffix.
(args.asset_dir / "occlusion.bin").write_bytes(gzip.compress(encoded.tobytes(), mtime=0))
(args.asset_dir / "projection.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
print(f"Packed {args.asset_dir.name}: {manifest['imageWidth']} x {manifest['imageHeight']}, {np.count_nonzero(encoded)} occlusion samples")
