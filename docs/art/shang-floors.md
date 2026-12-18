# 商家堡大厅与二楼

从商家堡北侧后厅门面进到一层大厅。大厅保留中轴会客区，两侧各有一座木楼梯通往二楼。二楼北廊设刀谱案，东西两侧分设四间客房。所有室内采用北向上的 Blender 开顶镜头。布局按本作通行尺度设计，两处楼梯与四间客房的关系参考掌机版资料。[镇外入口](../modules/world/regions.md) · [掌机版楼层记录](../reference/nc2000.md#nc2000-建筑楼层)

![商家堡大厅、二楼和四间客房的 Blender 预览](images/shang-floors-preview.jpg)

| 路线 | A 端门格与内侧落点 | B 端门格与内侧落点 |
| --- | --- | --- |
| 外院与大厅 | `world_shang (27,2) / (27,3)` | `shang_main_hall (7,10) / (7,9)` |
| 西楼梯 | `shang_main_hall (2,1) / (2,2)` | `shang_upper_hall (2,9) / (2,8)` |
| 东楼梯 | `shang_main_hall (12,1) / (12,2)` | `shang_upper_hall (12,9) / (12,8)` |
| 客房一 · 西廊北门 | `shang_upper_hall (0,3) / (1,3)` | `shang_guest_room_1 (8,4) / (7,4)` |
| 客房二 · 西廊南门 | `shang_upper_hall (0,6) / (1,6)` | `shang_guest_room_2 (8,4) / (7,4)` |
| 客房三 · 东廊北门 | `shang_upper_hall (14,3) / (13,3)` | `shang_guest_room_3 (0,4) / (1,4)` |
| 客房四 · 东廊南门 | `shang_upper_hall (14,6) / (13,6)` | `shang_guest_room_4 (0,4) / (1,4)` |

大厅为 15 × 11 格，二楼为 15 × 10 格，客房各 9 × 8 格。暖灰石板属于大厅，二楼和客房用木地板。客房一备行旅衣箱和茶几，客房二有书案和笔砚，客房三放练刀架与洗漱盆，客房四用隔屏和寝具分区。每间客房的回门落点都对应自己在二楼的门外格。

商剑鸣站在二楼北侧 `(7,2)`。从南侧 `(7,3)` 朝他走或点人物可打开互动栏，选择交谈、查看、发起正式交战或查看「刀谱与师承」。挑战沿用其稳定 ID、夹棉衣与夹背斩刀，八卦门的正式入门仍由外院的商宝震办理。旧档如果已在外院与商剑鸣交战，从二楼对应交互格继续同一场。[商剑鸣档案](../modules/npcs/preparation/shang-fort.md)

## Blender 烘焙

室内建模由 [`shang_interiors.py`](../../tools/town-art/shang_interiors.py) 读取随包场景中的门格和家具。外院门牌沿用 `world_shang.blend` 的视角及场景构件，南门楼题写「商家堡」，后厅入口题写「商家堡大厅」。大厅及二楼的双楼梯设上楼、下楼木牌，四间客房分别标明客房编号和返回二楼方向。全部沿用[统一木匾组件](../../tools/town-art/building_signs.py)。三个通过 `pack.py` 导出的成品文件随游戏打包。[小镇烘焙工具链](town-well.md#blender-室外地图)

从仓库根目录运行。`$fortSource` 指向商家堡外院的原 `.blend` 工程。

```powershell
$output = '.tmp/shang-floors/bakes'
$rooms = 'shang_main_hall', 'shang_upper_hall', 'shang_guest_room_1', 'shang_guest_room_2', 'shang_guest_room_3', 'shang_guest_room_4'
& $blender --background --factory-startup --python-exit-code 1 --python tools/town-art/interior.py -- $output @rooms
if ($LASTEXITCODE -ne 0) { throw '商家堡室内烘焙失败' }
& $blender --background --factory-startup --python-exit-code 1 --python tools/town-art/bake_service_entries.py -- world_shang $fortSource "$output/world_shang" $font
if ($LASTEXITCODE -ne 0) { throw '商家堡大厅门面烘焙失败' }
foreach ($site in ($rooms + @('world_shang'))) {
    python tools/town-art/pack.py "$output/$site" "app/src/main/assets/town-art/$site"
    if ($LASTEXITCODE -ne 0) { throw "打包失败 $site" }
}
```
