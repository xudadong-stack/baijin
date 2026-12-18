"""Build the individual icons and pose-aligned equipment layers from the approved hero art.

Run from the project root with Pillow and NumPy. The original walk, armour and
seated atlases are the source of the hand-painted folds, highlights and anchors.
"""

import hashlib
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageColor, ImageFont

from designs import BODY, FEET, HANDS, HEAD, WEAPONS


ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'app/src/main/res/drawable-nodpi'
ASSETS = ROOT / 'app/src/main/assets'
OUTPUT = ASSETS / 'equipment-art'
PREVIEW = ROOT / '.tmp/equipment-art'
INK = '#493d32'
SCALE = 3
SIZE = (256, 320)
LAYER_REGIONS = {'HEAD': (0, 156), 'BODY': (128, 280), 'HANDS': (162, 242), 'FEET': (240, 310)}
# The four source layers are stacked in draw-coordinate strips for each pose.
# Use the full 256 px cell width, including shoes and arms at the ends of a stride.
SOURCE_OFFSETS = {'HEAD': 0, 'BODY': 156, 'HANDS': 308, 'FEET': 388}
SOURCE_ROW_HEIGHT = 458
WEAPON_SIZE = (192, 248)
GRIP = (96, 176)


def rgb(colour):
    return ImageColor.getrgb(colour)


def shade(colour, multiplier):
    return tuple(round(max(0, min(255, value * multiplier))) for value in rgb(colour))


class Sketch:
    """Antialiased ink outlines with the existing warm, low-saturation palette."""

    def __init__(self, size):
        self.image = Image.new('RGBA', (size[0] * SCALE, size[1] * SCALE))
        self.draw = ImageDraw.Draw(self.image)
        self.size = size

    @staticmethod
    def points(points):
        return [(round(x * SCALE), round(y * SCALE)) for x, y in points]

    def line(self, points, fill=INK, width=2):
        self.draw.line(self.points(points), fill=fill, width=max(1, round(width * SCALE)), joint='curve')

    def polygon(self, points, fill, outline=INK, width=2):
        self.draw.polygon(self.points(points), fill=fill)
        if outline:
            self.line([*points, points[0]], outline, width)

    def ellipse(self, box, fill, outline=INK, width=2):
        self.draw.ellipse(tuple(round(value * SCALE) for value in box), fill=fill,
                          outline=outline, width=max(1, round(width * SCALE)))

    def rounded(self, box, radius, fill, outline=INK, width=2):
        self.draw.rounded_rectangle(tuple(round(value * SCALE) for value in box),
                                    radius=round(radius * SCALE), fill=fill, outline=outline,
                                    width=max(1, round(width * SCALE)))

    def finish(self):
        return self.image.resize(self.size, Image.Resampling.LANCZOS)


def save(image, item_id, filename):
    directory = OUTPUT / item_id
    directory.mkdir(parents=True, exist_ok=True)
    image.save(directory / filename, 'WEBP', lossless=True, method=4)


def wash(image):
    """Soft directional wash inside the inked shapes, matching the existing illustrated icons."""
    pixels = np.asarray(image, dtype=np.float32).copy()
    h, w = pixels.shape[:2]
    y, x = np.mgrid[0:h, 0:w]
    light = .98 + .09 * np.cos((x / w * .8 + y / h * .55) * math.pi)
    light += .018 * np.sin(x / 12 + y / 23)
    luminance = pixels[:, :, :3] @ np.array([.299, .587, .114])
    weight = np.clip((luminance - 55) / 60, 0, 1)
    pixels[:, :, :3] *= (1 + (light - 1) * weight)[:, :, None]
    return Image.fromarray(np.clip(pixels, 0, 255).astype(np.uint8), 'RGBA')


def icon_from(image, angle=0):
    if angle:
        image = image.rotate(angle, resample=Image.Resampling.BICUBIC, expand=True)
    image = image.crop(image.getbbox())
    image.thumbnail((112, 112), Image.Resampling.LANCZOS)
    icon = Image.new('RGBA', (128, 128))
    icon.alpha_composite(image, ((128 - image.width) // 2, (128 - image.height) // 2))
    return wash(icon)


def handle(s, x, y, trim, variant, length=36):
    s.rounded((x - 5, y - 9, x + 5, y + length), 3, shade(trim, .72))
    for offset in range(0, length, 7):
        s.line([(x - 4, y + offset), (x + 4, y + offset + 4)], trim, 1.5)
    s.ellipse((x - 7, y + length - 3, x + 7, y + length + 6), trim)
    guard = 13 + variant % 5 * 2
    if variant % 3 == 0:
        s.rounded((x - guard, y - 18, x + guard, y - 9), 3, trim)
    elif variant % 3 == 1:
        s.polygon([(x - guard, y - 22), (x - 7, y - 14), (x + 7, y - 14),
                   (x + guard, y - 22), (x + guard - 2, y - 10), (x - guard + 2, y - 10)], trim)
    else:
        s.ellipse((x - guard, y - 21, x + guard, y - 9), trim)
    if variant >= 8:
        s.ellipse((x - 4, y - 19, x + 4, y - 11), shade(trim, 1.25), width=1.2)


def blade(s, kind, material, trim, length, width, variant):
    x, y = GRIP
    top = y - length
    h = width / 2
    bottom = y - 16
    if kind == 'sword':
        points = [(x, top), (x + h, top + 18), (x + h * .68, bottom),
                  (x - h * .68, bottom), (x - h, top + 18)]
        s.polygon(points, material)
        s.polygon([(x, top + 5), (x + h * .72, top + 21), (x + h * .42, bottom - 2),
                   (x, bottom - 2)], shade(material, 1.16), None)
        s.line([(x, top + 8), (x, bottom - 4)], shade(material, .70), 1.3)
        if variant in (5, 9, 11, 13, 14, 16):
            s.line([(x - 3, top + 24), (x - 3, bottom - 13)], trim, 1.2)
        if variant in (2, 8, 15, 17):
            s.ellipse((x - 2, top + 34, x + 2, top + 38), trim, None)
    elif kind == 'cleaver':
        s.polygon([(x - h * .85, top + 5), (x + h * 1.15, top), (x + h, bottom - 11),
                   (x + h * .2, bottom), (x - h * .6, bottom)], material)
        s.line([(x + h * .86, top + 6), (x + h * .70, bottom - 13), (x + h * .17, bottom - 4)],
               shade(material, 1.25), 2.7)
        s.ellipse((x + h * .35, top + 8, x + h * .65, top + 8 + h * .30), INK, None)
    else:
        bend = (variant % 4 + 1) * 4
        if variant == 6:
            bend = -11
        tip = x + h + bend
        points = [(tip, top), (x - h * .1 + bend, top + 12),
                  (x - h * .72 + bend * .52, top + 27), (x - h * .65, bottom - 22),
                  (x - h * .45, bottom), (x + h * .55, bottom), (x + h, bottom - 21),
                  (x + h + bend * .66, top + 32), (tip + 2, top + 13)]
        s.polygon(points, material)
        s.line([(tip - 1, top + 4), (x + h + bend * .55 - 3, top + 35),
                (x + h - 3, bottom - 22), (x + h * .55 - 2, bottom - 3)], shade(material, 1.25), 2.5)
        if variant >= 8:
            s.line([(x - h * .45 + bend, top + 20), (x - h * .28, bottom - 23)], shade(material, .73), 2)
        if variant in (11, 12, 14, 15):
            for fraction in (.35, .50, .65):
                py = top + (bottom - top) * fraction
                s.ellipse((x - 4, py - 4, x + 4, py + 4), trim, shade(material, .65), 1.1)
    handle(s, x, y, trim, variant, 30 if kind == 'cleaver' else 35)


def staff(s, material, trim, length, width, variant, kind):
    x, y = GRIP
    top, bottom = y - length, y + 56
    s.rounded((x - width / 2, top, x + width / 2, bottom), width / 2, material)
    s.line([(x - width / 5, top + 5), (x - width / 5, bottom - 5)], shade(material, 1.27), 2)
    if variant:
        for py in (top + 8, top + 21, y - 12, bottom - 12):
            s.rounded((x - width / 2 - 1, py - 2, x + width / 2 + 1, py + 4), 2, trim, width=1.3)
    if kind == 'crutch':
        s.rounded((x - 8, top - 3, x + 31, top + 12), 6, trim)
    elif kind == 'rod':
        s.line([(x, top + 1), (x + 12, top + 11), (x + 30, y + 30)], '#b2ab96', 1.4)
        s.line([(x + 30, y + 30), (x + 30, y + 38), (x + 24, y + 38)], INK, 1.5)
        s.ellipse((x + 24, y + 19, x + 33, y + 28), '#a77d68', width=1)


def flexible_weapon(s, kind, material, trim, length, width, variant):
    x, y = GRIP
    top = y - length
    if kind == 'rope':
        for i in range(4):
            s.ellipse((x - 28 + i * 3, top + i * 5, x + 28 + i * 3, y - 4 + i * 3),
                      None, INK, 10)
            s.ellipse((x - 28 + i * 3, top + i * 5, x + 28 + i * 3, y - 4 + i * 3),
                      None, material, 6)
        s.line([(x + 13, y - 1), (x + 5, y + 16), (x - 12, y + 22)], material, 8)
        return
    if kind == 'fuchen':
        staff(s, trim, material, 63, 10, variant + 1, 'staff')
        for strand in range(9):
            offset = (strand - 4) * width / 10
            points = [(x, y - 58), (x + offset * .2, top + 21),
                      (x + offset * .8, top + 8), (x + offset, top - 4 + abs(offset) * .25)]
            s.line(points, INK, 5)
            s.line(points, material if strand % 3 else shade(material, 1.17), 3)
        s.rounded((x - 9, y - 67, x + 9, y - 57), 3, trim)
        return
    # Each lash is carried in a different loose curve, with the real handle in the grip.
    points = []
    for i in range(41):
        t = i / 40
        points.append((x + math.sin(t * (3.9 + variant * .2)) * (12 + variant * 2) * t,
                       y - 10 - (length - 10) * t))
    for index, (a, b) in enumerate(zip(points, points[1:])):
        thickness = max(2.5, width * (1 - index / len(points) * .68))
        s.line([a, b], INK, thickness + 2.5)
    for index, (a, b) in enumerate(zip(points, points[1:])):
        thickness = max(2.5, width * (1 - index / len(points) * .68))
        s.line([a, b], material, thickness)
    for i in range(5, len(points), 5 if variant % 2 else 7):
        px, py = points[i]
        span = width * .43 * (1 - i / len(points) * .68)
        s.line([(px - span, py - 1), (px + span, py + 2)], trim, 2)
    s.rounded((x - 6, y - 13, x + 6, y + 26), 5, shade(trim, .85))
    for py in range(y - 7, y + 23, 8):
        s.line([(x - 5, py), (x + 5, py + 4)], trim, 1.8)
    s.rounded((x - 7, y - 13, x + 7, y - 8), 2, trim, width=1)


def weapon_image(spec):
    kind, material, trim, length, width, variant = spec
    s = Sketch(WEAPON_SIZE)
    x, y = GRIP
    top = y - length
    if kind in ('sword', 'saber', 'cleaver'):
        blade(s, *spec)
    elif kind in ('staff', 'crutch', 'rod'):
        staff(s, material, trim, length, width, variant, kind)
    elif kind in ('whip', 'rope', 'fuchen'):
        flexible_weapon(s, *spec)
    elif kind == 'hook':
        s.line([(x, y - 16), (x, top + 17), (x + 8, top + 5), (x + 23, top + 7),
                (x + 25, top + 25), (x + 16, top + 31)], INK, 12)
        s.line([(x, y - 16), (x, top + 17), (x + 8, top + 5), (x + 23, top + 7),
                (x + 25, top + 25), (x + 16, top + 31)], material, 8)
        handle(s, x, y, trim, 4)
        s.ellipse((x - 23, y - 18, x - 3, y + 21), None, trim, 4)
    elif kind == 'fan':
        spokes = [(x + math.sin(i * math.pi / 8 - math.pi / 2) * width / 2,
                   y - 24 - math.cos(i * math.pi / 8 - math.pi / 2) * (length - 24)) for i in range(9)]
        s.polygon([(x, y + 10), *spokes], material)
        for i, (px, py) in enumerate(spokes):
            s.line([(x, y + 4), (px, py)], trim, 2)
            if variant and i % 2:
                s.ellipse((px - 5, py + 3, px + 5, py + 12), '#e1c69d', trim, 1)
        s.ellipse((x - 5, y + 4, x + 5, y + 14), trim)
    elif kind == 'scissors':
        for sign in (-1, 1):
            s.polygon([(x + sign * 4, y + 3), (x - sign * 16, top + 9),
                       (x - sign * 7, top), (x + sign * 8, y - 1)], material)
            s.ellipse((x + sign * 11 - 11, y - 2, x + sign * 11 + 11, y + 24), None, trim, 6)
        s.ellipse((x - 4, y - 9, x + 4, y - 1), trim)
    elif kind == 'flute':
        s.rounded((x - 7, top, x + 7, y + 31), 4, material)
        for py in range(top + 13, y + 18, 13):
            s.ellipse((x - 3, py - 3, x + 3, py + 3), '#596d63', None)
        for py in (top + 6, y + 23):
            s.rounded((x - 8, py, x + 8, py + 4), 2, trim, width=1)
    elif kind == 'needle':
        s.polygon([(x, top), (x + width / 2, y + 20), (x - width / 2, y + 20)], material)
        s.ellipse((x - 2, y + 9, x + 2, y + 18), INK, None)
        if variant:
            s.line([(x, y + 17), (x + 10, y + 24), (x + 17, y + 35), (x + 9, y + 39)], trim, 3)
    return wash(s.finish())


def tint(image, colour):
    """Recolour a source piece while keeping its original ink, texture and folds."""
    pixels = np.asarray(image, dtype=np.float32).copy()
    alpha = pixels[:, :, 3]
    luminance = pixels[:, :, :3] @ np.array([.299, .587, .114])
    opaque = alpha > 180
    median = np.median(luminance[opaque]) if opaque.any() else 100
    lighting = np.clip(luminance / max(median, 1), .13, 1.48)
    pixels[:, :, :3] = np.array(rgb(colour)) * lighting[:, :, None]
    return Image.fromarray(np.clip(pixels, 0, 255).astype(np.uint8), 'RGBA')


def over(image, layer, mask=None):
    if mask is not None:
        layer.putalpha(ImageChops.multiply(layer.getchannel('A'), mask))
    image.alpha_composite(layer)
    return image


def original_layer(atlas, slot, row, frame):
    top, bottom = LAYER_REGIONS[slot]
    sx, sy = frame * 256, row * SOURCE_ROW_HEIGHT + SOURCE_OFFSETS[slot]
    image = Image.new('RGBA', SIZE)
    image.paste(atlas.crop((sx, sy, sx + 256, sy + bottom - top)), (0, top))
    return image


def face_bounds(base):
    pixels = np.asarray(base)
    red, green, blue, alpha = (pixels[:, :, i].astype(int) for i in range(4))
    skin = (red > 150) & (green > 99) & (red - blue > 35) & (red > green) & (alpha > 180)
    skin[:80] = False
    skin[138:] = False
    ys, xs = np.where(skin)
    return (int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())) if len(xs) else (94, 95, 166, 137)


def petals(s, x, y, scale, colour, trim, variant):
    count = [8, 5, 7, 6][variant % 4]
    s.polygon([(x - scale * .6, y + scale * .4), (x - scale * 1.25, y + scale * .5),
               (x - scale * .75, y - scale * .2)], '#738965', width=1.5)
    s.polygon([(x + scale * .5, y + scale * .2), (x + scale * 1.22, y + scale * .5),
               (x + scale * .72, y - scale * .25)], '#77916b', width=1.5)
    for i in range(count):
        angle = i * math.tau / count
        px, py = x + math.cos(angle) * scale * .52, y + math.sin(angle) * scale * .52
        radius = scale * .53
        s.ellipse((px - radius, py - radius, px + radius, py + radius), colour, shade(colour, .63), 1.3)
    s.ellipse((x - scale * .28, y - scale * .28, x + scale * .28, y + scale * .28), trim, width=1.2)
    if variant in (0, 2):
        s.ellipse((x - scale * .46, y - scale * .23, x + scale * .07, y + scale * .31), colour,
                  shade(colour, .7), 1.2)


def head_piece(item_id, spec, layer, base, row):
    kind, colour, trim, variant = spec
    if item_id == 'cloth_cap':
        return layer
    s = Sketch(SIZE)
    left, top, right, bottom = layer.getbbox()
    x = (left + right) / 2
    half = (right - left) / 2
    if kind == 'cap':
        result = tint(layer, colour)
        s.line([(left + 9, bottom - 14), (x, top + 4), (right - 9, bottom - 14)], trim, 2)
        s.rounded((left + 5, bottom - 16, right - 5, bottom - 4), 3, trim, width=1.5)
        return over(result, s.finish(), layer.getchannel('A'))
    if kind == 'hat':
        s.polygon([(x, top - 5), (left + 12, bottom - 13), (left - 21, bottom - 5),
                   (x, bottom + 10), (right + 21, bottom - 5), (right - 12, bottom - 13)], colour, width=3)
        s.line([(left - 16, bottom - 5), (x, bottom + 4), (right + 16, bottom - 5)], trim, 3)
        for offset in (-.8, -.4, .4, .8):
            s.line([(x, top), (x + offset * half, bottom - 5)], shade(colour, .73), 1.4)
    elif kind == 'band':
        s.rounded((left + 7, bottom - 2, right - 7, bottom + 14), 5, colour, width=2.4)
        s.line([(left + 10, bottom + 2), (right - 10, bottom + 2)], trim, 2)
        s.ellipse((x - 7, bottom - 1, x + 7, bottom + 13), trim, width=1.6)
    elif kind == 'crown':
        s.polygon([(x - 22, top + 33), (x - 17, top + 3), (x, top - 3), (x + 17, top + 3),
                   (x + 22, top + 33)], colour, width=2.5)
        s.line([(x - 31, top + 24), (x + 30, top + 12)], trim, 4)
        s.line([(x - 19, top + 29), (x + 19, top + 29)], trim, 3)
        s.ellipse((x - 5, top + 8, x + 5, top + 18), trim, width=1.5)
    elif kind == 'helm':
        s.polygon([(left - 5, bottom + 21), (left + 2, top + 24), (x - 18, top + 2),
                   (x + 18, top + 2), (right - 2, top + 24), (right + 5, bottom + 21),
                   (right - 10, bottom + 27), (right - 15, bottom - 5),
                   (left + 15, bottom - 5), (left + 10, bottom + 27)], colour, width=3)
        s.line([(x, top + 5), (x, bottom - 6)], trim, 3)
        for px in (left + 10, x, right - 10):
            s.ellipse((px - 3, bottom - 11, px + 3, bottom - 5), trim, width=1)
    elif kind == 'flower':
        side = -1 if row == 1 else 1
        petals(s, x + side * half * .7, top + 35, 14 + variant, colour, trim, variant)
    else:
        face_l, face_t, face_r, _ = face_bounds(base)
        eye_y = min(118, face_t + 33) if row == 0 else 106
        if row == 3:
            # On the back, the glasses temples or eyepatch strap still appear by the ears.
            s.line([(left + 5, bottom + 19), (x, bottom + 22), (right - 5, bottom + 19)], colour, 3)
        elif kind == 'glasses':
            if row == 0:
                a, b = face_l + (face_r - face_l) * .35, face_l + (face_r - face_l) * .75
                radius = 12 + variant
                for px in (a, b):
                    s.ellipse((px - radius, eye_y - radius, px + radius, eye_y + radius),
                              (201, 213, 202, 34), colour, 2.8)
                s.line([(a + radius, eye_y), (b - radius, eye_y)], colour, 2.6)
            else:
                px = face_l + 15 if row == 1 else face_r - 14
                s.ellipse((px - 11, eye_y - 11, px + 11, eye_y + 11), (201, 213, 202, 34), colour, 2.6)
                s.line([(px + (11 if row == 1 else -11), eye_y), (x, eye_y - 5)], colour, 2.5)
        else:
            px = face_l + (32 if row == 0 else 16) if row != 2 else face_r - 15
            s.line([(face_l - 8, eye_y - 8), (face_r + 8, eye_y - 10)], colour, 3)
            s.rounded((px - 13, eye_y - 9, px + 13, eye_y + 10), 6, colour, width=2)
    return s.finish()


def torso_width(layer):
    region = layer.getchannel('A').crop((0, 158, 256, 184)).getbbox()
    return (region[0], region[2]) if region else (100, 156)


def body_piece(item_id, spec, layer, row):
    kind, colour, trim, variant = spec
    if item_id == 'traveler_coat':
        return layer
    a, b = torso_width(layer)
    x = (a + b) / 2
    half = (b - a) / 2
    front = row == 0
    side = row in (1, 2)
    outline = layer.getchannel('A')
    result = tint(layer, colour)
    s = Sketch(SIZE)
    if kind == 'belt':
        # The existing belt is a separate part of the base drawing, at the waist.
        s.rounded((x - half * .75, 193, x + half * .75, 207), 3, colour, width=2)
        s.rounded((x - 8, 193, x + 8, 207), 3, trim, width=1.6)
        s.line([(x - 4, 200), (x + 4, 200)], colour, 2)
        return s.finish()
    if kind == 'cape':
        # A cloak closes at the neck and falls behind the shoulders. The front opening
        # leaves the original tunic and hands readable, while the rear is fully covered.
        width = half * 1.16
        if row == 3:
            s.polygon([(x - half * .78, 151), (x + half * .78, 151),
                       (x + width, 249), (x, 260), (x - width, 249)], colour, width=2.5)
            s.line([(x - half * .43, 159), (x - width * .52, 244)], shade(colour, 1.22), 3)
            s.line([(x + half * .49, 159), (x + width * .53, 244)], shade(colour, .72), 3)
        else:
            near = -1 if row == 2 else 1
            if row == 0:
                near = 1
                s.polygon([(x - half * .52, 149), (x - half * .7, 165), (x - width, 249),
                           (x - width * .49, 254), (x - half * .31, 185)], colour)
            s.polygon([(x + near * half * .52, 149), (x + near * half * .79, 165),
                       (x + near * width, 249), (x + near * width * .45, 258),
                       (x + near * half * .26, 185)], colour)
        s.line([(x - half * .58, 151), (x, 163), (x + half * .58, 151)], trim, 3.8)
        s.ellipse((x - 5, 157, x + 5, 167), trim, width=1.5)
        return s.finish()
    if kind in ('vest', 'armor', 'scale', 'fur'):
        # Expose the sleeves of the undergarment with the fitted vest/armour silhouette.
        clip = Image.new('L', SIZE)
        ImageDraw.Draw(clip).polygon([(x - half * .75, 148), (x + half * .75, 148),
            (x + half * .55, 211), (x + half * .75, 245), (x - half * .75, 245),
            (x - half * .55, 211)], fill=255)
        if kind == 'vest':
            result.putalpha(ImageChops.multiply(result.getchannel('A'), clip))
        if kind == 'armor':
            for py in range(160, 218, 14):
                s.rounded((x - half * .76, py, x + half * .76, py + 13), 4, shade(colour, .9), trim, 2)
                s.line([(x - half * .66, py + 3), (x + half * .66, py + 3)], shade(colour, 1.18), 1.5)
        elif kind == 'scale':
            for py in range(153, 219, 9):
                for i in range(-3, 4):
                    px = x + i * 11 + (py // 9 % 2) * 4
                    s.ellipse((px - 5, py - 4, px + 5, py + 5), None, trim, 1.7)
        elif kind == 'fur':
            for py in range(155, 243, 16):
                for i in range(-2, 3):
                    px = x + i * 17 + (py // 16 % 2) * 5
                    s.ellipse((px - 4, py - 3, px + 3, py + 3), None, trim, 2.5)
        else:
            s.line([(x - half * .62, 151), (x - half * .42, 180), (x - half * .58, 231)], trim, 3)
            s.line([(x + half * .62, 151), (x + half * .42, 180), (x + half * .58, 231)], trim, 3)
            s.line([(x - half * .28, 158), (x - half * .26, 232)], shade(colour, .65), 2)
        return over(result, s.finish(), result.getchannel('A'))
    if kind in ('robe', 'skirt'):
        # A longer hem follows the centre of each individual walking pose.
        tail = Sketch(SIZE)
        width = half * 1.02
        if side:
            width *= .81
        hem = 267
        sway = -7 if row == 1 else 7 if row == 2 else 0
        if kind == 'skirt':
            result = Image.new('RGBA', SIZE)
        tail.polygon([(x - half * .52, 209), (x + half * .52, 209),
                      (x + width + sway, hem - 7), (x + sway, hem), (x - width + sway, hem - 7)], colour, width=2.5)
        tail.line([(x - half * .42, 219), (x - width * .55 + sway, hem - 5)], shade(colour, .78), 2.2)
        tail.line([(x + half * .25, 219), (x + width * .45 + sway, hem - 5)], shade(colour, 1.25), 2.5)
        tail.line([(x - width + sway + 4, hem - 10), (x + sway, hem - 4),
                   (x + width + sway - 4, hem - 10)], trim, 3)
        # The original short coat hem is replaced by the new robe hem. Keeping both
        # would expose the source cutout and its irregular edges on a long pale robe.
        upper_mask = Image.new('L', SIZE)
        ImageDraw.Draw(upper_mask).rectangle((0, 0, 255, 210), fill=255)
        result.putalpha(ImageChops.multiply(result.getchannel('A'), upper_mask))
        result.alpha_composite(wash(tail.finish()))
    if kind == 'short':
        # The sleeve cuffs and lower hem are deliberately shortened on training clothes.
        if variant == 1:
            mask = Image.new('L', SIZE, 255)
            d = ImageDraw.Draw(mask)
            d.rectangle((0, 192, x - half * .62, 219), fill=0)
            d.rectangle((x + half * .62, 192, 255, 219), fill=0)
            result.putalpha(ImageChops.multiply(result.getchannel('A'), mask))
    if kind == 'quilt':
        for px in range(int(x - 54), int(x + 60), 13):
            s.line([(px, 146), (px + 27, 244)], trim, 1.6)
        for px in range(int(x - 30), int(x + 85), 13):
            s.line([(px, 146), (px - 27, 244)], shade(colour, .8), 1.5)
    elif kind in ('silk', 'robe', 'coat', 'short', 'skirt'):
        # Contrasting piping, fastenings, hem embroidery, and woven patterns.
        if front:
            s.line([(x + half * .24, 150), (x - half * .42, 183), (x - half * .48, 191)], trim, 4)
        elif side:
            s.line([(x, 150), (x + (-11 if row == 1 else 11), 190)], trim, 3)
        else:
            s.line([(x - half * .5, 153), (x, 159), (x + half * .5, 153)], trim, 3)
        s.line([(x - half * .87, 236), (x + half * .87, 236)], trim, 3)
        if variant % 3 == 0 or kind == 'silk':
            s.line([(x - half * .8, 228), (x + half * .8, 228)], shade(trim, .87), 1.8)
        if variant in (16, 17, 18, 20, 26, 28, 29, 30):
            for py in (166, 220):
                px = x + half * .27
                s.polygon([(px, py - 5), (px + 5, py), (px, py + 5), (px - 5, py)], trim, width=1)
        if variant in (3, 6, 7, 14, 24, 25):
            s.line([(x - half * .55, 218), (x - half * .63, 241)], shade(trim, .82), 2.3)
    return over(result, s.finish(), result.getchannel('A'))


def small_piece(item_id, spec, layer, slot):
    kind, colour, trim, variant = spec
    if item_id in ('cloth_wristguard', 'cloth_shoes'):
        return layer
    result = tint(layer, colour)
    detail = Sketch(SIZE)
    l, t, r, b = result.getbbox()
    if slot == 'HANDS':
        for py in range(t + 4, b, 9 if kind == 'wrap' else 12):
            detail.line([(l, py), (r, py + (4 if variant == 1 else -1))], trim, 2.5)
        if kind == 'guard':
            for px in range(l + 5, r, 12):
                detail.ellipse((px - 2, (t + b) / 2 - 2, px + 2, (t + b) / 2 + 2), trim, width=1)
    else:
        if kind == 'boot':
            detail.line([(l, t + 4), (r, t + 4)], trim, 5)
        for py in range(t + 10, b - 3, 7 if variant == 1 else 12):
            detail.line([(l, py), (r, py + 2)], trim, 2)
        if variant >= 5:
            for px in range(l + 6, r, 14):
                detail.ellipse((px - 3, b - 10, px + 3, b - 4), trim, width=1)
    return over(result, detail.finish(), layer.getchannel('A'))


def icon_for_armor(slot, spec):
    kind, colour, trim, variant = spec
    s = Sketch((128, 128))
    if slot == 'HEAD':
        if kind == 'flower':
            petals(s, 64, 64, 30, colour, trim, variant)
        elif kind == 'glasses':
            for x in (39, 87):
                s.ellipse((x - 21, 45, x + 21, 83), (184, 207, 201, 60), colour, 4)
            s.line([(60, 61), (66, 57), (69, 61)], trim, 4)
            s.line([(18, 59), (9, 45), (16, 42)], colour, 4)
            s.line([(108, 59), (118, 45), (111, 42)], colour, 4)
            if variant:
                s.line([(29, 47), (49, 47)], trim, 2.5)
        elif kind == 'patch':
            s.ellipse((20, 25, 108, 100), None, colour, 4)
            s.rounded((36, 35, 92, 90), 12, colour)
            s.line([(43, 51), (84, 51)], trim, 3)
        elif kind == 'hat':
            s.polygon([(64, 22), (22, 65), (6, 78), (64, 93), (122, 78), (106, 65)], colour)
            for x in (28, 42, 86, 100):
                s.line([(64, 24), (x, 76)], trim, 2.2)
        elif kind == 'band':
            s.rounded((13, 46, 115, 82), 14, colour)
            s.rounded((29, 53, 99, 75), 10, trim)
            s.ellipse((53, 49, 75, 79), shade(trim, 1.15))
        elif kind == 'crown':
            s.polygon([(32, 91), (40, 32), (64, 20), (88, 32), (96, 91)], colour)
            s.rounded((34, 75, 94, 90), 4, trim)
            s.line([(13, 72), (114, 51)], trim, 5)
            s.ellipse((56, 35, 72, 51), trim)
        else:
            s.polygon([(16, 85), (20, 48), (37, 28), (64, 20), (91, 28), (108, 48), (112, 85)], colour)
            s.rounded((14, 72, 114, 87), 5, trim)
            if kind == 'helm':
                s.polygon([(17, 65), (33, 72), (29, 108), (12, 101)], colour)
                s.polygon([(111, 65), (95, 72), (99, 108), (116, 101)], colour)
            s.line([(64, 24), (64, 71)], shade(colour, .75), 2.6)
    elif slot == 'BODY':
        if kind == 'belt':
            s.ellipse((11, 39, 117, 93), None, INK, 17)
            s.ellipse((11, 39, 117, 93), None, colour, 12)
            s.rounded((48, 77, 82, 98), 4, trim)
            s.rounded((55, 82, 75, 93), 2, colour)
        else:
            hem = 116 if kind in ('robe', 'skirt', 'cape') else 100
            sleeve = 15 if kind == 'vest' else 5 if kind != 'short' else 17
            if kind == 'skirt':
                s.polygon([(40, 22), (88, 22), (111, 112), (17, 112)], colour)
            elif kind == 'cape':
                s.polygon([(39, 17), (56, 30), (72, 30), (89, 17), (121, 109), (78, 116),
                           (64, 51), (50, 116), (7, 109)], colour)
                s.line([(27, 99), (44, 40), (64, 32), (84, 40), (101, 99)], trim, 3)
                s.ellipse((59, 29, 69, 39), trim)
                return icon_from(s.finish())
            elif kind == 'vest':
                s.polygon([(35, 13), (55, 17), (64, 29), (73, 17), (93, 13), (93, 40),
                           (101, 65), (98, hem), (30, hem), (27, 65), (35, 40)], colour)
                s.line([(38, 18), (45, 52), (37, 92)], trim, 3)
                s.line([(90, 18), (83, 52), (91, 92)], trim, 3)
                s.line([(64, 32), (64, hem - 5)], shade(colour, .75), 2)
            else:
                s.polygon([(39, 13), (sleeve + 15, 26), (sleeve, 63), (sleeve + 22, 73),
                           (34, 54), (29, hem), (64, hem + 3), (99, hem), (94, 54),
                           (106 - sleeve, 73), (128 - sleeve, 63), (113 - sleeve, 26), (89, 13)], colour)
                s.polygon([(40, 14), (64, 27), (88, 14), (93, 22), (43, 65), (37, 60), (56, 30)], trim, width=1.5)
            s.rounded((35, 65, 93, 76), 3, shade(trim, .82), width=1.6)
            s.line([(33, hem - 5), (64, hem - 2), (95, hem - 5)], trim, 3)
            if kind in ('armor', 'scale', 'quilt', 'fur'):
                for y in range(31, 61, 9):
                    for x in range(43, 89, 12):
                        if kind == 'armor':
                            s.rounded((x - 7, y - 4, x + 6, y + 4), 2, shade(colour, 1.1), trim, 1)
                        elif kind == 'fur':
                            s.ellipse((x - 4, y - 3, x + 4, y + 3), None, trim, 2.2)
                        else:
                            s.ellipse((x - 5, y - 4, x + 5, y + 5), None, trim, 1.4)
            else:
                for i in range(1 + variant % 3):
                    x = 45 + i * 18
                    s.line([(x, 82), (x - 2, hem - 10)], shade(colour, .75), 2)
                if kind == 'silk' or variant % 4 == 0:
                    s.ellipse((71, 41, 82, 52), trim, width=1.1)
    elif slot == 'HANDS':
        for x, y in ((38, 61), (83, 68)):
            s.polygon([(x - 8, y - 35), (x + 24, y - 22), (x + 7, y + 29), (x - 25, y + 17)], colour, width=2.7)
            s.line([(x - 5, y - 29), (x - 20, y + 13)], shade(colour, 1.25), 2.6)
            for py in range(y - 19, y + 18, 12 if kind == 'guard' else 16):
                offset = (y - py) * .3
                s.polygon([(x - 15 + offset, py - 5), (x + 14 + offset, py + 6),
                           (x + 11 + offset, py + 12), (x - 18 + offset, py + 1)], trim, width=1.1)
            if kind == 'guard':
                s.ellipse((x - 5, y - 5, x + 5, y + 5), trim)
    else:
        for x, y in ((39, 71), (84, 80)):
            top = y - (40 if kind == 'boot' else 12)
            if kind == 'shoe':
                s.polygon([(x - 16, top + 8), (x - 8, top), (x + 10, top + 9), (x + 23, y + 9),
                           (x + 27, y + 16), (x + 25, y + 21), (x + 18, y + 25),
                           (x - 12, y + 23), (x - 19, y + 18)], colour)
                s.line([(x - 9, top + 4), (x + 5, y + 7), (x + 13, y + 6)], shade(colour, .65), 3)
                s.line([(x + 2, y + 9), (x + 16, y + 13), (x + 22, y + 17)], shade(colour, 1.2), 2)
            else:
                s.polygon([(x - 13, top), (x + 12, top), (x + 15, y + 8), (x + 25, y + 18),
                           (x + 17, y + 29), (x - 16, y + 27), (x - 17, y + 11)], colour)
            s.line([(x - 14, y + 23), (x + 18, y + 25)], trim, 4)
            for py in range(top + 7, y + 10, 10 if kind == 'boot' else 15):
                s.line([(x - 11, py), (x + 11, py + 2)], trim, 2.3)
            if variant >= 6:
                s.ellipse((x + 6, y + 12, x + 15, y + 21), trim)
    return icon_from(s.finish())


def seated_shoes(image, spec):
    _, colour, trim, variant = spec
    if variant == 0:
        return image
    pixels = np.asarray(image).astype(np.int16)
    shoe = ((pixels[:, :, 0] > pixels[:, :, 2] + 9) & (pixels[:, :, 0] > pixels[:, :, 1]) &
            (pixels[:, :, 3] > 0))
    mask = Image.fromarray((shoe * 255).astype(np.uint8), 'L')
    tinted = tint(image, colour)
    tinted.putalpha(ImageChops.multiply(tinted.getchannel('A'), mask))
    result = image.copy()
    result.alpha_composite(tinted)
    details = Sketch(image.size)
    for cell in range(4):
        area = mask.crop((cell * 256, 0, (cell + 1) * 256, 112)).getbbox()
        if area:
            l, t, r, b = area
            for y in range(t + 8, b, 9):
                details.line([(cell * 256 + l, y), (cell * 256 + r, y + 2)], trim, 1.8)
    return over(result, details.finish(), mask)


def catalog():
    base = json.loads((ASSETS / 'content/sample.json').read_text(encoding='utf-8'))
    goods = json.loads((ROOT / 'game-core/src/main/resources/content/platinum-goods.json').read_text(encoding='utf-8'))
    items = {item['id']: (item['name'], item['equipment']['slot']) for item in base['items'] if item.get('equipment')}
    items.update({item['id']: (item['name'], item['equipmentSlot']) for item in goods if item.get('equipmentSlot')})
    return items


def build():
    items = catalog()
    designs = {'HEAD': HEAD, 'BODY': BODY, 'HANDS': HANDS, 'FEET': FEET, 'WEAPON': WEAPONS}
    expected = {item_id for item_id, (_, slot) in items.items() if item_id != 'fishing_rod'}
    assert expected == set().union(HEAD, BODY, HANDS, FEET, WEAPONS) - {'fishing_rod'}, 'Equipment design list is incomplete'
    assert all(item_id in designs[slot] or item_id == 'fishing_rod' for item_id, (_, slot) in items.items())
    references = {gender: (Image.open(RES / f'hero_walk_{gender}.webp').convert('RGBA'),
                           Image.open(RES / f'hero_armour_{gender}.webp').convert('RGBA')) for gender in ('male', 'female')}
    for item_id, (name, slot) in items.items():
        if item_id in WEAPONS:
            held = weapon_image(WEAPONS[item_id])
            save(held, item_id, 'held.webp')
            save(icon_from(held, -40), item_id, 'icon.webp')
        else:
            spec = designs[slot][item_id]
            save(icon_for_armor(slot, spec), item_id, 'icon.webp')
            for gender, (walk, armour) in references.items():
                start, end = LAYER_REGIONS[slot]
                packed = Image.new('RGBA', (768, (end - start) * 4))
                for row in range(4):
                    for frame in range(3):
                        base = walk.crop((frame * 256, row * 320, (frame + 1) * 256, (row + 1) * 320))
                        layer = original_layer(armour, slot, row, frame)
                        if slot == 'HEAD':
                            piece = head_piece(item_id, spec, layer, base, row)
                        elif slot == 'BODY':
                            piece = body_piece(item_id, spec, layer, row)
                        else:
                            piece = small_piece(item_id, spec, layer, slot)
                        piece = piece.crop((0, start, 256, end))
                        assert piece.getbbox(), (item_id, gender, row, frame)
                        packed.paste(piece, (frame * 256, row * (end - start)))
                save(packed, item_id, f'{gender}.webp')
                if slot == 'FEET':
                    seated = Image.open(ASSETS / f'seated-travellers/{gender}-shoes.webp').convert('RGBA')
                    save(seated_shoes(seated, spec), item_id, f'seated-{gender}.webp')
    icons = [hashlib.sha256((OUTPUT / item_id / 'icon.webp').read_bytes()).hexdigest() for item_id in items]
    assert len(set(icons)) == len(items), 'Duplicate equipment icon'
    print(f'{len(items)} equipment items with unique icons and matching held/pose assets')
    preview(items, references)


def preview(items, references):
    PREVIEW.mkdir(parents=True, exist_ok=True)
    font = ImageFont.truetype('C:/Windows/Fonts/msyh.ttc', 15)
    for category in ('WEAPON', 'HEAD', 'BODY', 'HANDS', 'FEET'):
        selection = [(item_id, name) for item_id, (name, slot) in items.items() if slot == category]
        columns = 6
        cell_w, cell_h = 212, 182
        chart = Image.new('RGB', (columns * cell_w, math.ceil(len(selection) / columns) * cell_h), '#e3d6bb')
        draw = ImageDraw.Draw(chart)
        for i, (item_id, name) in enumerate(selection):
            x, y = (i % columns) * cell_w, (i // columns) * cell_h
            icon = Image.open(OUTPUT / item_id / 'icon.webp').convert('RGBA').resize((64, 64))
            chart.paste(icon, (x + 4, y + 24), icon)
            for j, gender in enumerate(('male', 'female')):
                walk = references[gender][0].crop((0, 0, 256, 320))
                if category != 'WEAPON' and item_id != 'fishing_rod':
                    start, end = LAYER_REGIONS[category]
                    gear = Image.open(OUTPUT / item_id / f'{gender}.webp').convert('RGBA').crop((0, 0, 256, end - start))
                    walk.alpha_composite(gear, (0, start))
                else:
                    held = Image.open(OUTPUT / item_id / 'held.webp').convert('RGBA')
                    walk.alpha_composite(held, (93 - GRIP[0], 223 - GRIP[1]))
                walk = walk.resize((80, 100), Image.Resampling.LANCZOS)
                chart.paste(walk, (x + 53 + j * 74, y + 40), walk)
            draw.text((x + 7, y + 145), name, font=font, fill='#493d32')
        chart.save(PREVIEW / f'{category.lower()}.png')


if __name__ == '__main__':
    build()
