# 北市与三清观室内布局

五处房间沿用主角家的 Blender 开顶样式。镜头正交、上北下南，门槛、家具占地和人物交互格与游戏格图对齐。从北市四个店面或三清观东侧门槛进屋，沿室内南门回到原来入口前的路上。[街门与返程坐标](../modules/world/town.md#场景拆分) · [开顶室内样板](player-home.md)

![北市客栈、杂货店、兵器铺、当铺和三清观伙房的 Blender 室内总览](images/npc-interiors-preview.jpg)

| 室内 | 布置与通行 | 人物占位 → 交互格 |
| --- | --- | --- |
| 北市客栈 `market_inn` | 13 × 10 格。大厅两处饭桌和账柜分居主过道两侧。隔屏后留客席，东侧有石地灶间、双灶、备菜台和上菜通道 | 茅十七 `(2,2) → (3,2)`，店小二 `(4,7) → (5,7)`，厨师 `(10,2) → (9,2)`，神秘人 `(9,6) → (8,6)` |
| 北市杂货店 `market_general_store` | 11 × 8 格。北侧成排货架，主柜摆账本和小秤，侧柜旁留鱼篓、货箱和通行位置 | 杂货贩 `(4,3) → (5,3)`，荷西 `(8,3) → (7,3)` |
| 北市兵器铺 `market_weapon_shop` | 11 × 8 格。北墙陈列兵器，东侧为铁砧与修配案，门内主线留空 | 何铁手 `(7,2) → (6,2)` |
| 北市当铺 `market_pawnshop` | 9 × 8 格。高估价柜把等候区和存货区隔开，柜上有秤盘与票据，后侧有带锁木箱 | 葛朗台 `(5,2) → (6,2)` |
| 三清观伙房 `sanqing_kitchen` | 9 × 8 格。石地灶间两口锅，水缸和备餐案分列两侧，门旁有柴薪和粮袋，中央留出端碗通道 | 烧饭道童 `(3,3) → (4,3)` |

以上 9 个角色已在座席、柜台和工作位置就位，从相邻交互格朝 NPC 推摇杆或点人物可直接打开人物菜单。店小二售口粮，杂货贩和何铁手按进度经营，葛朗台受理回收。荷西的鲤鱼换剑和厨师的猪肉换刀可在专属事项查看线索。烧饭道童的战斗入口显示练习示范。[分区 NPC 接入档案](../modules/npcs/preparation/README.md)

## Blender 烘焙

室内壳材和工具链沿用开顶主角家。五处的陈设脚本独立于场景入口配置。室外门牌、门槛和彩色遮挡层使用现有北市与三清观外院工程作底图。三清观主殿设「三清观」主匾，东侧可进入的伙房设「伙房」门匾，两块均与北市四处店面采用统一木匾组件。[开顶室内样板](player-home.md) · [全图建筑招牌](town-well.md#全图建筑招牌) · [门牌烘焙脚本](../../tools/town-art/bake_service_entries.py)

在仓库根目录使用[小镇烘焙工具链](town-well.md#blender-室外地图)。`$marketSource` 和 `$sanqingSource` 指向相应场景的既有 `.blend` 源文件。每处最终资源包含 `color.webp`、`projection.json` 和 `occlusion.bin`。

```powershell
$output = '.tmp/npc-interiors/bakes'
$rooms = 'market_inn', 'market_general_store', 'market_weapon_shop', 'market_pawnshop', 'sanqing_kitchen'
& $blender --background --factory-startup --python-exit-code 1 --python tools/town-art/interior.py -- $output @rooms
& $blender --background --factory-startup --python-exit-code 1 --python tools/town-art/bake_service_entries.py -- north_market $marketSource "$output/north_market" $font
& $blender --background --factory-startup --python-exit-code 1 --python tools/town-art/bake_service_entries.py -- wudang_sanqing $sanqingSource "$output/wudang_sanqing" $font
foreach ($site in ($rooms + @('north_market', 'wudang_sanqing'))) {
    python tools/town-art/pack.py "$output/$site" "app/src/main/assets/town-art/$site"
}
```
