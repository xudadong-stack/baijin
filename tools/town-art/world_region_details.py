"""Local landmarks, building footprints, and materials for the world regions."""

# ground, brighter ground, path, path aggregate, cliffs, brighter cliffs, vegetation colors
PALETTES = {
    "wudang": ("586D4C", "A2AC78", "817C65", "C5BE9B", "4E5951", "82918B", "2F573F 497451 628259"),
    "north-road": ("817448", "B7A86F", "AA8559", "CFB385", "6A624D", "A0977A", "63613C 965E40 B08147"),
    "shang": ("766A52", "A4926D", "928472", "D1BFA2", "515558", "878477", "4D6549 6E784D 8A8554"),
    "snow": ("A7BBC1", "E7EDE6", "899DAA", "CDD7D7", "485F70", "A2B6C0", "2C4A47 436660 718C74"),
    "harbor": ("8B8F6C", "CCBD86", "9D835F", "D5BA83", "5E7671", "8C9C87", "537E62 71855D 87985D"),
    "island": ("525F56", "84967D", "646C67", "B1B598", "32474D", "758585", "416454 62866F 95A176"),
    "wuzhi": ("87513D", "C48257", "AE7150", "DEAE7A", "693B32", "A25F44", "5E6846 74774D 8D8852"),
    "yunv": ("788B5C", "BAC48F", "A3A789", "E3DBBE", "6A776C", "A3AA91", "4D7858 769460 C08796"),
    "time-end": ("454655", "6F677F", "66647C", "ABA2AD", "2D3549", "6F708B", "536471 727389 8F849B"),
    "langhuan": ("4C635F", "919D79", "738378", "B1C2A0", "344C4C", "647C74", "3F685A 5E8B6E 7FA283"),
    "north-bridge": ("6B7957", "B0AE76", "8A836A", "BFAD86", "51675C", "849282", "426849 627D55 819056"),
    "south-crossing": ("7E8956", "B5B879", "958657", "CAB783", "626853", "9D9D7F", "527B48 729655 90A057"),
}

# Model centers sit beside the walkable zones in the atlas. Width, depth and
# roof rise vary by building use. Larger roofs overhang their solid footprints.
BUILDINGS = {
    "wudang": [
        ("山脚竹茶屋", 28, 21.5, 4.6, 2.2, "straw", "oak", .48),
        ("观前山门楼", 6.4, 2.0, 4.3, 1.8, "jade", "lime", .68),
        ("练步坪松木廊", 7.4, 19.6, 4.0, 1.15, "gray", "wood", .4),
    ],
    "north-road": [
        ("林边歇脚棚", 5.5, 5.9, 3.5, 1.55, "straw", "oak", .48),
        ("北路换马棚", 22.2, 9.0, 3.7, 1.55, "reed", "clay", .55),
    ],
    "shang": [
        ("商家堡后厅", 27.1, 2.0, 7.4, 2.1, "indigo", "clay", .85),
        ("堡内货栈", 7.0, 8.0, 5.9, 1.85, "gray", "oak", .72),
        ("西翼客舍", 6.4, 2.0, 4.5, 1.7, "gray", "lime", .7),
        ("东翼兵器廊", 28.0, 22.2, 7.1, 1.65, "indigo", "wood", .65),
    ],
    "snow": [
        ("雪线授艺堂", 13.7, 2.0, 6.6, 1.65, "snow", "oak", 1.02),
        ("烤火客舍", 28.0, 2.6, 4.2, 1.65, "snow", "wood", .94),
        ("雪庭避风廊", 12.4, 11.1, 1.75, 5.55, "snow", "oak", .62),
        ("西台木桩屋", 6.7, 11.6, 3.3, 1.9, "snow", "wood", .74),
    ],
    "harbor": [
        ("岸上驿棚", 9.5, 15.7, 4.6, 1.3, "jade", "oak", .44),
        ("潮汛仓屋", 24.0, 11.2, 2.6, 4.1, "reed", "wood", .5),
    ],
    "island": [
        ("内台海风堂", 21.0, 3.0, 6.7, 1.9, "amber", "lime", .72),
        ("南湾渔货仓廊", 15.4, 9.9, 5.5, 1.7, "reed", "wood", .52),
        ("岬口护潮亭", 32.3, 7.7, 3.5, 1.65, "gray", "clay", .64),
    ],
    "wuzhi": [
        ("北崖赤莲坛殿", 15.0, 1.95, 7.0, 2.0, "amber", "red", .87),
        ("西翼砖院", 7.8, 10.6, 5.4, 1.85, "amber", "clay", .52),
        ("东岭山门背廊", 29.1, 21.9, 5.7, 1.7, "amber", "red", .7),
        ("演武坪鼓楼", 31.6, 3.4, 2.7, 2.2, "amber", "red", .82),
    ],
    "yunv": [
        ("花谷讲艺院", 23.0, 22.35, 7.4, 2.2, "jade", "lime", .73),
        ("西园白墙水榭", 5.5, 8.2, 3.4, 1.35, "jade", "lime", .58),
        ("东岸理花房", 26.0, 3.6, 3.8, 1.75, "reed", "lime", .46),
    ],
    "langhuan": [
        ("琅嬛藏书龛", 7.3, 3.1, 5.0, 2.6, "jade", "oak", .52),
        ("静坐台檐廊", 23.3, 1.7, 5.0, 1.3, "jade", "wood", .41),
    ],
    "north-bridge": [("北岸验渡棚", 14.0, 4.0, 3.7, 1.8, "reed", "wood", .54)],
    "south-crossing": [("三岔马棚", 9.5, 11.1, 2.7, 1.5, "straw", "oak", .42)],
}

WALKWAYS = {
    "wudang": "stone", "north-road": "gravel", "shang": "stone", "snow": "stone",
    "harbor": "sand", "island": "gravel", "wuzhi": "stone", "yunv": "gravel",
    "time-end": "stone", "langhuan": "stone", "north-bridge": "gravel", "south-crossing": "sand",
}
