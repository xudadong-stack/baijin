# 开场主角家美术

主角家采用 Blender 开顶美术，9 × 9 格内安排两间错开的卧房，以及木地板堂屋和石地灶房。东南角外墙收进一格。主角在主卧床边出生，室内站姿以床、矮凳和陶缸为比例参照。墙高、开顶和门槛按上北下南的游戏视角绘制。[当前格图](../modules/world/player-home.md)

## 齐套清单

| 素材组 | 已有素材与用途 | 摆放检查 |
| --- | --- | --- |
| 室内边界 | 木板地面、灰米抹灰墙、旧木梁、灰石墙基 | 横段、竖段、内外转角、端头的墙帽和墙基连续 |
| 门洞 | 窄木门槛、东门石台 | 三个室内门洞与通行格对齐，室内东门与室外入口配对 |
| 家具 | 木床、木箱、方桌、灶台、水缸、矮凳、地席 | 家具落脚位置与占地对应，地席上可走，过道与门口留空 |

七处可进入的场景共用木框、暖白灰泥、青灰石基与日光。主角家按现有墙线搭设卧房门、灶房侧门与东门。老婆婆家保留灶台和柴堆，豆腐店与裁缝店分别以豆腐案和叠布辨认，武馆用石铺场心和墙边陶罐，衙门以石地和长案辨认。室内镜头使整间房完整入画。主角和 NPC 以各自的脚底为锚点，按当前窗口中的街景尺度绘制。验收时对照进门前后的人物高度，并检查门洞、床边与桌案的遮挡。

村长家进门右侧有换鞋凳、布鞋、斗笠和竹篓，扫帚靠东墙。会客处摆木椅、村务簿册和笔砚，窗下的茶案摆青釉壶、两只杯和一罐茶叶。村长站在会客席西侧。西南卧房以矮墙和木门槛分隔，配木床、衣箱和陶罐。中年妇人在独立的小桌旁整理补布、针线。门前和东侧过道留出通路。[室内门位与交互格](../modules/world/town.md#场景拆分)

`interior.py` 读取随包格图及家具锚点，生成可编辑 Blender 工程、彩色底图和前景深度。用[室外美术](town-well.md#blender-室外地图)一节中的 Blender、Python 依赖及 `$blender` 后，从项目根目录重建室内资源。

```powershell
$output = Join-Path (Get-Location) '.tmp/town-blender/rooms'
& $blender --background --factory-startup --python-exit-code 1 --python tools/town-art/interior.py -- $output
if ($LASTEXITCODE -ne 0) { throw '室内渲染失败' }
foreach ($site in 'player_home', 'granny_home', 'tofu_shop', 'tailor_shop', 'training_yard', 'town_hall', 'chief_home') {
    python tools/town-art/pack.py (Join-Path $output $site) "app/src/main/assets/town-art/$site"
    if ($LASTEXITCODE -ne 0) { throw '室内资源打包失败' }
}
```

在 16:9 和 20:9 游戏画面核对墙角、门槛、床边和探索界面，走查两间卧房、堂屋、灶房和东门。[验收规则](../acceptance.md#真机验证)
