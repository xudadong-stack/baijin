"""Bake the supplied NPC PNGs into the game's transparent map textures."""

from argparse import ArgumentParser
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter


SOURCE_DIRECTORY = Path(__file__).resolve().parents[2] / "app/src/main/assets/npc"

SOURCE_PORTRAITS = {
    "chief": "村长",
    "seamstress": "中年妇女",
    "physician": "平一指",
    "monk": "道德和尚",
    "child": "小顽童",
    "tailor_apprentice": "小裁缝",
    "tailor_elder": "老裁缝",
    "tofu_keeper": "潘小莲",
    "scholar": "顾炎武",
    "constable": "捕快",
    "flower_seller": "卖花妞",
    "quarry_steward": "挑夫",
    "roadwork_steward": "工地管事",
    "wanted_han_yueqing": "流氓",
    "wanted_tang_jianqiu": "小混混",
    "wanted_xu_linchuan": "流氓头",
    "herb_carrier_fang": "盐商",
    "public_teacher": "独行大侠",
    "shang_baozhen": "商宝震",
    "snow_drill_instructor": "雪山教头",
    "teng_wangwan": "藤王丸",
    "fang_elder": "方长老",
    "ping_granny": "平婆婆",
}

# The chief is composited over a building in the supplied 1024 px artwork.
# Restrict the texture to the existing figure and his staff.
CHIEF_OUTLINE = [
    (497, 218), (527, 217), (551, 233), (562, 261), (584, 268), (595, 245),
    (607, 220), (623, 218), (633, 231), (625, 253), (615, 280), (604, 298),
    (602, 316), (614, 332), (625, 339), (632, 360), (623, 380), (619, 406),
    (642, 415), (664, 427), (682, 447), (683, 476), (696, 505), (703, 530),
    (712, 564), (716, 591), (723, 614), (719, 650), (720, 678), (709, 704),
    (694, 723), (687, 737), (691, 765), (700, 782), (697, 799), (683, 808),
    (670, 818), (675, 826), (701, 827), (718, 836), (725, 851), (698, 860),
    (611, 863), (583, 865), (536, 866), (486, 869), (441, 859), (401, 859),
    (373, 865), (320, 856), (308, 846), (312, 837), (329, 826), (355, 823),
    (356, 803), (354, 783), (361, 754), (364, 730), (359, 713), (350, 697),
    (343, 669), (334, 657), (331, 629), (326, 602), (322, 582), (305, 567),
    (294, 548), (297, 532), (315, 518), (327, 499), (340, 487), (346, 470),
    (358, 450), (378, 426), (404, 413), (415, 401), (416, 381), (402, 362),
    (403, 339), (417, 333), (426, 317), (426, 298), (413, 278), (418, 249),
    (415, 228), (425, 218), (443, 221), (454, 244), (453, 263), (468, 272),
    (485, 261), (485, 238),
]


def green_matte(image):
    """Key the strongly saturated backdrop while retaining the quieter costume greens."""
    red, green, blue = np.asarray(image, dtype=np.int16).transpose(2, 0, 1)
    excess = green - np.maximum(red, blue)
    coverage = np.clip((174 - excess) / 48, 0, 1)
    return Image.fromarray(np.rint(coverage * 255).astype(np.uint8))


def connected_matte(alpha, source_name):
    """Keep the subject and exclude isolated pixels or background edge fragments."""
    silhouette = alpha.point(lambda coverage: 255 if coverage >= 40 else 0)
    connected = silhouette.filter(ImageFilter.MaxFilter(7))
    center = (alpha.width // 2, alpha.height // 2)
    if connected.getpixel(center) == 0:
        raise ValueError(f"Subject does not cover the center of {source_name}")
    ImageDraw.floodfill(connected, center, 127)
    subject = connected.point(lambda pixel: 255 if pixel == 127 else 0)
    return ImageChops.multiply(alpha, subject)


def load_sprite(path):
    with Image.open(path) as source:
        image = source.convert("RGBA")
        alpha = image.getchannel("A") if "A" in source.getbands() else green_matte(source.convert("RGB"))
    if path.stem == "村长":
        if image.size != (1024, 1024):
            raise ValueError("The chief outline requires the original 1024 × 1024 artwork")
        actor = Image.new("L", image.size)
        ImageDraw.Draw(actor).polygon(CHIEF_OUTLINE, fill=255)
        alpha = ImageChops.multiply(alpha, actor)
    else:
        alpha = connected_matte(alpha, path.name)

    alpha = alpha.point(lambda coverage: 0 if coverage < 16 else coverage)
    bounds = alpha.point(lambda coverage: 255 if coverage >= 96 else 0).getbbox()
    if bounds is None or bounds == (0, 0, image.width, image.height):
        raise ValueError(f"Expected an isolated figure in {path.name}")
    image.putalpha(alpha)
    sprite = image.crop(bounds)
    sprite.thumbnail((288, 288), Image.Resampling.LANCZOS)
    return sprite


def save_sprite(name, output):
    picture = SOURCE_DIRECTORY / f"{SOURCE_PORTRAITS[name]}.png"
    load_sprite(picture).save(output / f"town_npc_{name}.webp", lossless=True, method=6)


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    for name in SOURCE_PORTRAITS:
        save_sprite(name, args.output)


if __name__ == "__main__":
    main()
