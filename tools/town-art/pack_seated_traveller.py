"""Prepare the transparent leg strips with a thin outline matching the original sprites."""

import sys
from pathlib import Path

from PIL import Image, ImageFilter


source, destination = map(Path, sys.argv[1:])
destination.mkdir(parents=True, exist_ok=True)
for name in ("male", "male-shoes", "female", "female-shoes"):
    with Image.open(source / f"{name}.png") as raw:
        body = raw.convert("RGBA").resize((1024,112), Image.Resampling.LANCZOS)
    for i in range(4):
        alpha = body.getchannel("A").crop((i*256,0,(i+1)*256,112))
        assert alpha.getbbox(), f"Missing pose facing {i} in {name}"
    outline = Image.new("RGBA", body.size, (39,34,30,0))
    outline.putalpha(body.getchannel("A").filter(ImageFilter.MaxFilter(3)))
    Image.alpha_composite(outline, body).save(destination / f"{name}.webp", lossless=True, method=6)
