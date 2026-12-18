"""Build the supplied and hand-drawn Ping'an Town sprites as transparent WebP assets."""

from argparse import ArgumentParser
from dataclasses import dataclass
from io import BytesIO
from pathlib import Path

from PIL import Image
from resvg import render, usvg

from import_npcs import SOURCE_PORTRAITS, save_sprite


@dataclass(frozen=True)
class Design:
    tunic: str
    shade: str
    trim: str
    hair: str
    complexion: str
    silhouette: str
    prop: str


DESIGNS = {
    "seamstress": Design("A47C85", "77515E", "394E67", "342B2A", "E8AF88", "kerchief", "cloth"),
    "physician": Design("77816A", "4B5C49", "A68752", "413735", "DCAD88", "whiskers", "medicine"),
    "master": Design("566F7D", "3C4D58", "B4AA90", "524D47", "D5A683", "topknot", "none"),
    "sparring_partner": Design("788990", "505C68", "844E47", "42322C", "DEAB84", "ribbon", "guard"),
    "trial_opponent": Design("9C7656", "6F4F3A", "463F3C", "3D3432", "D5A17C", "cropped", "guard"),
    "tofu_keeper": Design("A87573", "805955", "DDD0B0", "402C30", "F1BC94", "headcloth", "tofu"),
    "child": Design("B29758", "886938", "604B4E", "43312B", "F0B48A", "child", "spool"),
    "scholar": Design("788B96", "526B7A", "D8C9AE", "393032", "E2B18F", "scholar", "book"),
    "chief": Design("967268", "6C4947", "C0A88A", "746963", "DDAC85", "chief", "register"),
    "constable": Design("445970", "303D50", "A67B53", "392E2A", "D7A37E", "constable", "badge"),
    "flower_seller": Design("77927A", "527360", "AB7755", "423331", "EBB48D", "braids", "flowers"),
    "tailor_elder": Design("777E6B", "525C51", "B3A487", "9A9084", "D3A382", "elder", "ruler"),
    "tailor_apprentice": Design("718EA0", "536D7B", "A98867", "3D3430", "EAB58E", "ribbon", "sewing"),
    "monk": Design("B28A58", "895B3D", "E0BF89", "584337", "DEAD84", "monk", "beads"),
    "qingxu": Design("617977", "394F56", "D5C8A7", "736F67", "DDB18A", "daoist", "register"),
}

INK = "#392f2c"


class Drawing:
    def __init__(self):
        self.elements = []

    def path(self, d, fill="none", stroke=INK, width=2.2, opacity=1):
        self.elements.append(f'<path d="{d}" fill="{fill}" stroke="{stroke}" stroke-width="{width}" opacity="{opacity}"/>')

    def ellipse(self, cx, cy, rx, ry, fill, stroke="none", width=1):
        self.elements.append(
            f'<ellipse cx="{cx}" cy="{cy}" rx="{rx}" ry="{ry}" fill="{fill}" stroke="{stroke}" stroke-width="{width}"/>'
        )

    def svg(self, defs):
        return ('<svg xmlns="http://www.w3.org/2000/svg" width="400" height="504" viewBox="0 0 200 252" '
                'stroke-linecap="round" stroke-linejoin="round"><defs>' + defs + '</defs>'
                + "".join(self.elements) + '</svg>')


def clothes(d, style):
    d.path("M68 178 Q81 174 104 180 L109 206 101 223 87 225 78 211 70 201Z", "#514d4a")
    d.path("M104 182 Q124 175 136 185 L137 209 126 226 111 223 105 210Z", "#59514d")
    d.path("M80 209 Q92 214 104 209 L101 228 83 231Z", "#76675a")
    d.path("M111 212 Q123 217 134 211 L133 230 113 232Z", "#76675a")
    d.path("M81 222 Q93 227 102 223 L102 233 Q94 239 75 237 68 235 74 229Z", "#463934")
    d.path("M112 225 Q120 228 132 222 L137 230 Q147 233 145 238 138 244 114 241Z", "#453733")
    d.path("M78 228 100 224 M80 233 100 229 M113 229 133 226 M117 235 137 231",
           stroke="#b1a18b", width=1.18, opacity=.69)
    if style.silhouette == "monk":
        d.path("M84 103 Q69 106 59 120 L53 152 Q59 164 73 161 L66 212 Q69 223 95 227 "
               "Q116 217 139 224 L137 166 Q150 161 151 149 L144 124 Q134 110 122 103Z", "url(#fabric)")
        d.path("M84 107 Q87 123 100 137 L77 154 71 203 92 217 117 154 135 123 126 111 "
               "Q115 126 106 130 Q97 126 92 103Z", f"#{style.trim}", width=1.6)
        d.path("M121 159 Q117 182 119 208 M80 187 L75 208 M138 149 134 132",
               stroke="#795740", width=1.4, opacity=.62)
        return
    if style.silhouette == "chief":
        d.path("M77 150 Q105 156 134 148 L144 200 Q128 212 109 207 L102 194 "
               "L95 208 Q78 212 65 202Z", "url(#fabric)")
        d.path("M75 194 Q85 201 96 198 M114 198 Q129 201 139 194",
               stroke=f"#{style.trim}", width=1.62, opacity=.76)
    d.path("M84 104 Q69 106 62 119 L54 151 Q55 160 67 164 L76 154 71 182 Q84 197 103 184 "
           "Q116 194 137 188 L134 157 Q145 163 151 151 L144 125 Q140 110 121 104Z", "url(#fabric)")
    d.path("M75 133 71 157 M133 126 Q135 143 139 153 M75 173 Q82 171 85 168 "
           "M109 166 Q113 181 111 187 M130 167 132 181", stroke="#493b38", width=1.35, opacity=.53)
    if style.silhouette == "braids":
        d.path("M80 110 Q100 129 124 109 L128 116 Q102 135 78 118Z", f"#{style.trim}", width=1.5)
        d.path("M76 154 Q106 160 136 151 L136 163 Q108 171 75 165Z", f"#{style.shade}", width=1.6)
        d.path("M109 157 118 160 120 181 115 184 108 169 101 177 98 171Z", f"#{style.trim}", width=1.5)
        return
    d.path("M80 111 Q92 110 104 105 L124 108 111 124 100 131 93 126Z", f"#{style.complexion}")
    d.path("M80 111 L90 107 109 124 130 111 137 117 105 143 83 158 76 151 95 132Z",
           f"#{style.trim}", width=1.56)
    d.path("M76 154 Q103 163 136 151 L136 163 Q108 174 75 165Z", f"#{style.shade}", width=1.65)
    d.path("M112 159 122 161 127 187 119 193 112 173 106 186 101 182Z",
           f"#{style.trim}", width=1.6)
    d.path("M78 120 Q80 133 76 142 M126 172 Q124 181 129 185 M63 128 60 143",
           stroke="#eee0be", width=1.12, opacity=.5)
    if style.prop in {"cloth", "tofu"}:
        d.path("M89 159 Q108 165 128 157 L135 187 Q110 194 86 188Z",
               "#dbceb1" if style.prop == "tofu" else "#516477", width=1.46)
        d.path("M96 170 93 184 M123 168 126 185", stroke="#5d5148", width=1.1, opacity=.42)


def head(d, style):
    silhouette = style.silhouette
    hair = f"#{style.hair}"
    if silhouette in {"topknot", "child", "braids", "elder", "chief"}:
        d.path("M85 39 Q74 27 82 17 Q88 8 101 12 Q117 12 118 24 L111 39Z", hair)
        d.path("M89 29 Q93 17 106 19 M94 33 Q102 25 111 28", stroke="#c3b2a2", width=1.25, opacity=.45)
    if silhouette == "braids":
        d.path("M72 74 Q64 105 59 128 Q58 136 66 139 Q76 128 82 107 L85 75Z M122 74 Q139 98 143 124 "
               "Q143 131 135 133 L121 114 117 88Z", hair)
        d.path("M62 127 71 132 M135 120 141 119", stroke="#ab7755", width=4)
        d.path("M64 76 Q59 42 81 33 Q111 18 133 42 Q147 54 142 81 Q141 97 129 104 "
               "Q109 109 94 105 Q71 104 64 76Z", hair)
        d.path("M135 79 Q146 77 145 86 Q143 93 136 92Z", "url(#skin)", width=1.4)
        d.path("M72 66 Q77 40 100 36 M79 86 Q93 51 110 34 M94 94 Q107 64 119 42 "
               "M123 93 Q133 75 132 56", stroke="#bbaea0", width=1.35, opacity=.49)
        d.path("M88 40 Q103 35 112 40", stroke="#ab7755", width=4)
        return
    if silhouette == "monk":
        d.path("M68 75 Q61 56 73 42 Q85 24 108 27 Q126 27 137 43 Q149 60 141 85 "
               "Q139 101 122 111 Q105 118 87 111 Q74 107 70 94 Q59 94 60 83 Q59 75 68 75Z", "url(#skin)")
        d.path("M76 53 Q87 37 106 37 M79 59 Q91 48 105 47", stroke="#b68161", width=1.15, opacity=.51)
    else:
        d.path("M63 73 Q57 42 77 31 Q102 17 125 36 Q145 47 145 75 L135 100 "
               "Q123 109 101 108 L77 107 Q62 99 63 73Z", hair)
        d.path("M69 65 Q67 55 76 46 Q93 34 118 41 Q135 45 141 59 L141 81 "
               "Q140 102 122 112 Q105 120 87 112 Q74 107 70 94 "
               "Q60 94 60 84 Q58 75 69 77Z", "url(#skin)")
    d.path("M65 83 Q70 80 71 88 M111 81 Q115 88 109 90 M107 100 Q115 104 123 98",
           stroke="#985b48", width=1.5)
    for x, y, size in [(90, 76, 10), (127, 72, 8)]:
        d.path(f"M{x-size} {y-2} q{size} -9 {2*size} -3 q-2 11 -{size} 12 q-{size} -1 -{size} -9Z",
               "#f5e4ca", width=1.5)
        d.ellipse(x+1, y, size*.48, size*.70, "#62463b")
        d.ellipse(x+1.5, y-.4, size*.24, size*.49, "#2d2525")
        d.ellipse(x-.8, y-2.2, 1.7, 1.9, "#fff7e4")
        d.path(f"M{x-size+1} {y-13} q{size} -4 {2*size-2} -1", stroke=hair, width=2.35)
    if silhouette in {"whiskers", "scholar", "master", "constable", "cropped", "topknot", "elder", "chief", "daoist"}:
        d.path("M113 92 Q105 92 100 96 Q105 100 114 96 Q123 97 128 93 Q120 91 113 92Z", hair, width=.9)
    if silhouette in {"whiskers", "scholar", "topknot", "elder", "chief"}:
        d.path("M104 108 Q116 113 128 102 Q129 113 114 123 Q107 120 104 108Z", hair, width=1.2)
    if silhouette == "daoist":
        d.path("M99 105 Q114 110 129 100 Q128 116 117 132 Q106 124 99 105Z", "#cac1ac", width=1.35)
        d.path("M108 112 Q112 120 117 126", stroke="#83786a", width=1.1)
    if silhouette == "monk":
        return
    d.path("M66 78 Q61 69 63 55 Q66 44 77 37  Q87 27 103 31 Q127 29 138 48 "
           "Q144 54 143 64 Q132 61 123 51 Q119 61 112 65 Q113 59 112 55 "
           "Q98 65 91 64 Q94 59 93 55 Q83 65 79 78 L73 82 70 75Z", hair)
    d.path("M69 63 Q73 44 94 38 M79 57 Q90 43 101 39 M97 54 Q109 45 118 47 M125 43 Q137 50 139 56",
           stroke="#bbaea0", width=1.37, opacity=.50)
    d.path("M83 92 87 91 M89 94 93 93 M129 87 133 86", stroke="#b76e56", width=1.0, opacity=.62)
    if silhouette in {"elder", "chief"}:
        d.path("M77 78 80 81 M76 83 81 86 M95 86 Q98 88 100 91 M131 82 135 84 "
               "M93 98 Q91 101 91 104", stroke="#8b604f", width=1.28)
    if silhouette in {"kerchief", "headcloth", "ribbon"}:
        tie = f"#{style.trim}" if silhouette != "headcloth" else "#b9a184"
        d.path("M61 56 Q63 35 78 29 Q102 18 121 29 Q132 35 136 45 "
               "Q116 36 99 41 Q76 42 61 56Z", tie, width=1.8)
        d.path("M66 50 Q67 55 65 61 L53 73 55 58 47 55 60 47Z", tie, width=1.55)
        d.path("M68 43 Q83 29 104 31 M77 44 Q96 35 113 35", stroke="#ddd0bc", width=1.15, opacity=.52)
    if silhouette in {"scholar", "constable"}:
        cap = "#555b61" if silhouette == "scholar" else "#303e4f"
        d.path("M60 49 Q67 43 72 42 L78 20 Q90 12 113 16 130 19 133 43 L144 44 "
               "Q148 48 143 52 Q105 47 61 55Z", cap)
        d.path("M75 42 Q101 37 133 44 M83 24 Q102 20 118 25", stroke="#c2ae8e", width=1.5, opacity=.61)
        if silhouette == "constable":
            d.path("M92 24 Q100 22 106 24 L104 34 95 35Z", "#a78355", width=1.3)
    if silhouette == "chief":
        d.path("M64 53 Q72 38 87 35 Q112 28 134 41 L138 50 Q113 41 91 47 Q76 49 64 56Z",
               f"#{style.trim}", width=1.6)
        d.path("M68 51 60 55 55 65 65 63 71 54Z", f"#{style.trim}", width=1.35)
        d.path("M77 46 Q94 35 120 41", stroke="#e4ceab", width=1.23, opacity=.71)
    if silhouette == "daoist":
        d.path("M67 49 Q73 40 82 40 L85 17 Q100 8 116 16 L125 42 Q133 44 139 51 L132 55 Q102 47 67 56Z", "#435555")
        d.path("M77 46 Q104 39 130 48 M91 23 Q103 18 112 23", stroke="#c2ad82", width=1.55)
        d.path("M103 19 L103 36", stroke="#e6d1a3", width=2.1)


def hands_and_prop(d, style):
    skin = f"#{style.complexion}"
    if style.prop == "none":
        d.path("M56 145 Q64 148 69 153 L66 163 Q55 161 54 155Z", f"#{style.trim}", width=1.4)
        return
    d.path("M57 139 Q64 140 72 148 L70 157 61 160 Q57 157 57 150Z", skin, width=1.6)
    d.path("M135 142 Q145 141 148 148 L146 155 137 159 131 152Z", skin, width=1.6)
    d.path("M60 150 67 153 M139 152 145 150", stroke="#9c6451", width=1.02)
    prop = style.prop
    if prop == "cloth":
        d.path("M68 142 Q89 138 104 142 Q121 141 135 147 L123 156 Q118 174 121 182 "
               "Q103 178 100 181 L91 165 75 168Z", "#b59caa", width=1.48)
        d.path("M75 149 Q89 148 102 147 M99 151 111 173 M111 150 117 155",
               stroke="#e2c9be", width=1.15)
    elif prop == "register":
        d.path("M71 148 108 134 116 152 77 169 Q68 164 71 148Z", "#dccaab", width=1.57)
        d.path("M77 164 113 148 M86 143 95 160", stroke="#875a49", width=1.7)
        d.path("M65 150 Q70 145 76 151 L82 159 Q77 163 71 160Z", skin, width=1.35)
    elif prop == "medicine":
        d.path("M114 155 L132 151 140 173 120 181 113 171Z", "#9a744f", width=1.6)
        d.path("M114 156 125 167 136 157 M124 168 126 172", stroke="#4e3b31", width=1.23)
        d.path("M68 145 79 139 88 148 83 157 71 155Z", "#d7c095", width=1.34)
    elif prop == "guard":
        d.path("M68 140 Q82 133 89 139 L103 146 97 154 88 156 73 152Z", f"#{style.trim}", width=1.44)
        d.path("M140 136 Q126 135 117 142 L101 150 106 157 118 155 138 148Z", f"#{style.trim}", width=1.44)
        d.path("M94 145 Q101 141 105 147 L106 153 98 159 91 153Z M108 146 116 140 122 145 117 151 111 153Z",
               skin, width=1.35)
    elif prop == "tofu":
        d.path("M62 148 Q100 136 143 147 L140 157 Q102 168 66 159Z", "#ad7e50", width=1.55)
        for x,y in [(78,143),(96,140),(114,143)]:
            d.path(f"M{x} {y} l12 -4 10 6 -1 8 -12 4 -9 -7Z", "#e8dcbb", "#9b8568", 1.03)
    elif prop == "spool":
        d.ellipse(69, 155, 9, 10, "#a4764f", INK, 1.45)
        d.path("M62 150 Q69 154 76 151 M62 155 Q64 161 77 158 M72 153 Q86 150 92 144",
               stroke="#ead7b0", width=1.3)
    elif prop == "book":
        d.path("M64 145 Q79 138 95 143 108 147 134 135 L139 153 Q124 165 101 164 77 155 63 160Z",
               "#d8c9a3", width=1.6)
        d.path("M96 144 101 163 M73 148 87 148 M73 152 91 153 M108 152 129 143 M113 156 132 148",
               stroke="#8f806a", width=1.15)
    elif prop == "badge":
        d.path("M126 156 134 154 137 171 131 176 125 171Z", "#ac8450", width=1.38)
        d.path("M131 159 131 168 M128 163 135 163", stroke="#4d3d34", width=1.25)
    elif prop == "ruler":
        d.path("M70 144 L114 150 109 166 70 162Z", "#a29b85", width=1.4)
        d.path("M67 153 L134 141 137 149 69 160Z", "#ba9460", width=1.45)
        for x,y in [(77,152),(87,150),(97,148),(107,147),(117,145),(127,143)]:
            d.path(f"M{x} {y} l.7 3.2", stroke="#675240", width=.9)
    elif prop == "sewing":
        d.path("M66 147 Q92 142 116 143 L137 149 128 160 118 160 118 172 86 168 73 157Z",
               "#d2b2a0", width=1.48)
        d.path("M77 149 Q94 147 112 149 L127 152 M87 154 97 164 M109 153 114 165",
               stroke="#a77368", width=1.25)
        d.ellipse(77, 153, 7, 5, "#a18156", INK, 1.16)
    elif prop == "beads":
        d.path("M85 112 Q92 124 102 132 Q118 130 128 114", stroke="#6e4b36", width=1.8)
        for x,y in [(86,115),(94,124),(102,130),(112,129),(121,124),(128,115)]:
            d.ellipse(x, y, 3.7, 3.7, "#7d563b", INK, 1)
        d.path("M68 151 Q77 173 96 168 Q110 163 124 147", stroke="#624233", width=1.8)
        for x,y in [(72,158),(79,165),(87,168),(96,167),(105,162),(116,155)]:
            d.ellipse(x, y, 3.3, 3.3, "#765239", INK, .9)
    elif prop == "flowers":
        d.path("M119 151 Q117 131 133 131 Q148 131 150 147", stroke="#8b6543", width=2.1)
        d.path("M115 149 Q134 143 153 150 L147 169 Q136 175 120 169Z", "#ac865b", width=1.6)
        for x,y,color in [(120,140,"#ab6d7a"),(128,134,"#d1a2a0"),(138,137,"#be9f69"),(147,142,"#9c6268")]:
            d.path(f"M133 156 Q{x} 147 {x} {y}", stroke="#486956", width=1.37)
            d.ellipse(x, y, 4.5, 3.9, color, INK, .75)
        d.path("M121 157 149 156 M123 164 146 162 M127 151 129 168 M136 150 136 169 M144 152 142 168",
               stroke="#d9b081", width=1.25)


def draw(style):
    d = Drawing()
    transform = {
        "topknot": "translate(-12 0) scale(1.12 1)",
        "whiskers": "translate(8 0) scale(.92 1)",
        "cropped": "translate(-16 0) scale(1.16 1)",
        "child": "translate(1 49) scale(.99 .8)",
        "scholar": "translate(7 0) scale(.93 1)",
        "chief": "translate(-5 0) scale(1.055 1)",
    }.get(style.silhouette, "")
    d.elements.append(f'<g transform="{transform}">')
    clothes(d, style)
    hands_and_prop(d, style)
    d.elements.append("</g>")
    if style.silhouette == "child":
        d.elements.append('<g transform="translate(0 25)">')
    head(d, style)
    if style.silhouette == "child":
        d.elements.append("</g>")
    defs = (
        f'<linearGradient id="fabric" x1="0%" y1="0%" x2="100%" y2="100%"><stop offset="0%" stop-color="#{style.tunic}"/>'
        f'<stop offset=".49" stop-color="#{style.tunic}"/><stop offset="1" stop-color="#{style.shade}"/></linearGradient>'
        f'<radialGradient id="skin" cx="35%" cy="30%" r="78%"><stop offset="0%" stop-color="#fae0bc"/>'
        f'<stop offset=".67" stop-color="#{style.complexion}"/><stop offset="1" stop-color="#ba805f"/></radialGradient>'
    )
    tree = usvg.Tree.from_str(d.svg(defs), usvg.Options.default())
    image = Image.open(BytesIO(bytes(render(tree, (1, 0, 0, 0, 1, 0))))).convert("RGBA")
    if style.silhouette in {"ribbon", "constable", "child"}:
        image = image.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    bounds = image.getbbox()
    if bounds is None:
        raise ValueError(f"Empty sprite for {style.silhouette}")
    crop = image.crop(bounds)
    crop.thumbnail((224, 288), Image.Resampling.LANCZOS)
    return crop


def main():
    parser = ArgumentParser()
    parser.add_argument("output", type=Path)
    output = parser.parse_args().output
    output.mkdir(parents=True, exist_ok=True)
    for name, design in DESIGNS.items():
        if name in SOURCE_PORTRAITS:
            save_sprite(name, output)
        else:
            draw(design).save(output / f"town_npc_{name}.webp", lossless=True, method=6)


if __name__ == "__main__":
    main()
