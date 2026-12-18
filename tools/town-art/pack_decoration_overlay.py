"""Composite Blender decoration pixels and depth onto an approved map bake."""

import gzip
import json
from argparse import ArgumentParser
from pathlib import Path

import numpy as np
import OpenEXR
from PIL import Image, ImageFilter

parser = ArgumentParser(description=__doc__)
parser.add_argument("work_dir", type=Path)
parser.add_argument("original", type=Path)
parser.add_argument("destination", type=Path)
args = parser.parse_args()

meta = json.loads((args.original/"projection.json").read_text(encoding="utf-8"))
assert meta == json.loads((args.work_dir/"projection.json").read_text(encoding="utf-8"))
width, height = meta["imageWidth"], meta["imageHeight"]
stride, depth_scale = meta["depthStride"], meta["depthScale"]
old_depth = np.frombuffer(gzip.decompress((args.original/"occlusion.bin").read_bytes()), dtype="<u2").copy()
old_depth = old_depth.reshape(((height + stride - 1)//stride, (width + stride - 1)//stride))
full_old_depth = np.repeat(np.repeat(old_depth, stride, axis=0), stride, axis=1)[:height, :width] / depth_scale
channels = OpenEXR.File(str(args.work_dir/"detail-mask.exr"), separate_channels=True).channels()
distance = next(channel.pixels for name,channel in channels.items() if ".Depth." in name)
indices = next(channel.pixels for name,channel in channels.items() if ".IndexOB." in name)
added = (indices > 1.5) & (indices < 3.5)
visible = added & ((full_old_depth == 0) | (distance < full_old_depth + .035))
assert visible.any(), "No visible new decoration pixels"

# A narrow antialiased edge and contact-shadow halo blend the actual Blender render into the
# approved color pass. Existing foreground surfaces and all distant pixels are preserved.
mask_image = Image.fromarray(visible.astype(np.uint8)*255)
edge = np.asarray(mask_image.filter(ImageFilter.MaxFilter(3)).filter(ImageFilter.GaussianBlur(.65)), dtype=np.float32)
shadow = np.asarray(mask_image.filter(ImageFilter.MaxFilter(9)).filter(ImageFilter.GaussianBlur(2)), dtype=np.float32)*.36
alpha = np.maximum(edge, shadow)
alpha[visible] = 255
alpha[(full_old_depth > 0) & ~visible] = 0
alpha = np.rint(alpha).astype(np.uint8)
base = Image.open(args.original/"color.webp").convert("RGB")
render = Image.open(args.work_dir/"color.png").convert("RGB")
assert base.size == render.size == (width,height)
color = Image.composite(render, base, Image.fromarray(alpha))

new_surface = visible[::stride,::stride] & (indices[::stride,::stride] > 2.5)
new_distance = np.where(new_surface, distance[::stride,::stride], 0)
assert np.isfinite(new_distance).all() and new_distance.max()*depth_scale < 65535
new_depth = np.rint(new_distance*depth_scale).astype("<u2")
closer = (new_depth > 0) & ((old_depth == 0) | (new_depth < old_depth))
old_depth[closer] = new_depth[closer]

args.destination.mkdir(parents=True, exist_ok=True)
color.save(args.destination/"color.webp", lossless=True, method=6)
(args.destination/"occlusion.bin").write_bytes(gzip.compress(old_depth.tobytes(), mtime=0))
(args.destination/"projection.json").write_text(json.dumps(meta, indent=2)+"\n", encoding="utf-8")
print(f"Preserved {args.original.name}: {np.count_nonzero(alpha)} decoration and shadow pixels, {np.count_nonzero(closer)} new foreground samples")
