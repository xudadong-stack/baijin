# 白金世界地图图册

![世界地图全览](../../art/world-atlas/overview.png)

统一上北、下南、左西、右东。全览记录区域方位和道路连接，各区格图记录通行、建筑分区、入口和 NPC 站位。可走场景、当地建筑和实际入口见[镇外探索地图](regions.md)。

## 对照参考图与先前地图

| 参照与先前地图的差异 | 图册落位 |
| --- | --- |
| 总图以平安镇为中心，当前工程主要实现镇内、郊野和镇北终局支线 | 北、东、西、南四路从平安镇出发。北市通镇北旧关与合印门后的路线单独保留，六枚信物及验印沿用当前流程。[世界参考图](../../adr/地图全览.jpg) |
| 武当山位于镇西，先前从北市东端直接切进三清观 | 从镇西走果园和西岭山道，经松涧桥到三清观。三清观是独立场景，清虚道长仍在原交互格旁，外院西口接西岭山道。[武当山参考](../../adr/武当山.jpg) |
| 大雪山寨在西北，商家堡在北，沿北路还有李也白出没地 | 从北市林径过北渡桥，到出没地岔口再往北去商家堡、往西去雪山。出没地的剧情点预留在路旁棚亭。[大雪山参考](../../adr/大雪山.jpg) · [总图](../../adr/地图全览.jpg) |
| 冰火岛在东北海岸外，先前东路已通河埠与桥亭 | 镇东经田埂、河埠分支到东北岸渡口。渡位与岛上南湾配对，桥亭仍走河埠现有入口。[冰火岛参考](../../adr/冰火岛.jpg) |
| 五指山在西南，玉女峰在正南，时空的尽头在东南。先前南路覆盖工地与药坡等近郊场景 | 经南郊和南渡桥到南岸三岔。西支进五指山、南支去玉女峰、东支抵时空的尽头的预留界址。界址的剧情与开放条件待定。[五指山参考](../../adr/五指山全图.jpg) · [玉女峰参考](../../adr/玉女峰.jpg) |

`docs/adr` 共核对六张地图图片。商家堡、李也白出没地与时空的尽头在总图有地名，本地这批参考缺少三处的分区详图，本图册给三处设计了原创格图。平安镇另核对[平安镇全图](../../art/images/平安镇全图.jpg)与[现行场景配置](../../../app/src/main/assets/content/sample.json)。

## 逐区地图

| 次序与分区 | 入口与区内布局 | NPC 站位 |
| --- | --- | --- |
| 01 [平安镇](../../art/world-atlas/pingan.png) | 镇西、镇东连成镇心。北市、西郊果园、东郊田埂和河埠、南郊作为向外换图的接点 | 内容版本 5 有 38 名常驻人物，含 35 名原版对应人物和武馆三人。正式版撤去这三人，补回流氓、流氓头和李也白。调整前后人数相同，验收须逐人比对[正式名单](../npcs/platinum-interactions.md#正式人物范围) |
| 02 [武当山西岭](../../art/world-atlas/wudang.png) · [三清观](../../art/world-atlas/current-wudang_sanqing.png) | 东侧入山。茶歇台、松涧桥、练步坪与观前石庭分区，北端接现有三清观西门 | 清虚道长占 `(11,5)`，南侧 `(11,6)` 交互。山道图另有三个预留位 |
| 03 [李也白出没地](../../art/world-atlas/north-road.png) | 南来北上，岔口西出雪山。西侧棚亭留出独立停留空间 | `P1` 在西侧棚亭，供未来剧情出场 |
| 04 [商家堡](../../art/world-atlas/shang.png) | 南堡门、货运外院、东西两翼，北侧后厅门面进入大厅。[楼梯与客房](../../art/shang-floors.md) | 东翼商宝震 `(29,15) / (29,16)`，二楼商剑鸣 `(7,2) / (7,3)` |
| 05 [大雪山寨](../../art/world-atlas/snow.png) | 东侧门廊进避风雪庭，西上操练台，北台留作进阶授艺，东北设客舍 | 西台雪山教头 `(5,15) / (5,16)` |
| 06 [东北岸渡口](../../art/world-atlas/harbor.png) · [冰火岛](../../art/world-atlas/island.png) | 陆侧有等候坪和北渡位，岛侧南湾接仓廊、会客屋、东岬演练台 | 东岬藤王丸 `(30,10) / (30,11)` |
| 07 [五指山](../../art/world-atlas/wuzhi.png) | 东岭山门到中腰，再上北崖内坛。客院与演武坪分开 | 外台方长老 `(29,6) / (29,7)` |
| 08 [玉女峰](../../art/world-atlas/yunv.png) | 北侧入谷，溪水两岸分花田、听泉小园、歇脚台和讲艺院 | 溪南讲艺院平婆婆 `(24,16) / (24,17)` |
| 09 [时空的尽头](../../art/world-atlas/time-end.png) | 东南支路到界碑和可折返点，东侧留界门 | `P1` 在界碑旁，供未来剧情出场 |
| 10 [镇北旧关](../../art/world-atlas/current-old_pass.png) · [合印门后](../../art/world-atlas/current-seal_gate.png) | 现版从北市林径进旧关。验印后从北侧进合印门后 | 道德和尚的终局事件标记占 `(4,2)`，玩家在 `(4,3)` 发起事件 |
| 11 [琅嬛福地](../../art/world-atlas/langhuan.png) | 逍遥独立传送图。回传坪、研读室、静坐台、自练坪分开，离开返回传送前的格子 | 按秘籍与场地动作规划，当前图中无 NPC |

图上 `E` 是出入口，方框是回程落点。表中的 `H` 编号对应四个镇外接点。红色 `P` 是常驻 NPC，棕色 `P` 旁标有「任务」「剧情」或「预留」。绿圈是玩家交互格。每处站位用 `NPC 占位 / 玩家交互格` 登记，相邻一格，`(0,0)` 在各图左上角。原设 25 个预留位已有五处用于常驻授艺，剩余 20 处待核实人物身份及事务。

细图中的可通行地面包括道路、院坪和实体障碍之间的草地、岩地、雪地等空地。逐图格数及障碍核对见[全图通行核对](regions.md#全图通行核对)。

### 平安镇与周边细图

**正式版与旧图。** 武馆三名旧样例人物与方槐生只作内容版本 5 对照。正式图册武馆显示顾炎武、小书童，南郊显示独脚大盗与工地管事。[五批核验](../../acceptance.md#白金版-npc-互动复核)按身份比对。家中草席是场景物件，不另加一人。

| 片区 | 细图与人物 |
| --- | --- |
| 建角到镇西街 | [主角家](../../art/world-atlas/current-player_home.png) · [镇西](../../art/world-atlas/current-town.png)（道德和尚） |
| 镇西建筑 | [老婆婆家](../../art/world-atlas/current-granny_home.png)（老婆婆、小顽童） · [豆腐店](../../art/world-atlas/current-tofu_shop.png)（豆腐店掌柜） · [裁缝店](../../art/world-atlas/current-tailor_shop.png)（老裁缝、小裁缝） |
| 镇东街及建筑 | [镇东](../../art/world-atlas/current-town_east.png)（游方郎中、民团团丁） · [北侧村长家](../../art/world-atlas/current-chief_home.png)（村长、中年妇人） · [武馆](../../art/world-atlas/current-training_yard.png)（顾炎武、小书童） · [南侧死牢（衙门）](../../art/world-atlas/current-town_hall.png)（左侧捕快、右侧寻捕） |
| 西、北郊 | [西郊果园](../../art/world-atlas/current-west_orchard.png) · [北市街与林径](../../art/world-atlas/current-north_market.png)（独行大侠、卖花妞、盐商、小商贩、西门广、胡屠户（随包旧名张屠夫）、官兵、采花大盗、黑衣大盗） |
| 北市室内 | [客栈](../../art/world-atlas/current-market_inn.png)（茅十七、店小二、厨师、神秘人） · [杂货店](../../art/world-atlas/current-market_general_store.png)（杂货贩、荷西） · [兵器铺](../../art/world-atlas/current-market_weapon_shop.png)（何铁手） · [当铺](../../art/world-atlas/current-market_pawnshop.png)（葛朗台） |
| 东郊 | [东郊田埂](../../art/world-atlas/current-east_fields.png)（挑夫） · [采石场](../../art/world-atlas/current-quarry.png)（石料管事） · [旧窑](../../art/world-atlas/current-old_kiln.png) · [松坡](../../art/world-atlas/current-pine_slope.png) · [镇东河埠](../../art/world-atlas/current-river_wharf.png) · [桥亭](../../art/world-atlas/current-bridge_pavilion.png) |
| 南郊 | [南郊岔路与鱼塘](../../art/world-atlas/current-south_road.png)（独脚大盗、工地管事） · [修路工地](../../art/world-atlas/current-roadwork.png) · [镇南药坡](../../art/world-atlas/current-herb_slope.png) |

道德和尚在镇西和终局出场，两个标记对应同一个人物。旧样例中，方槐生在药材纠纷开启后出现，报案办结且本人存活时读档仍可见。每轮追缉的目标姓名与位置由派单时生成，玩家从捕快对白和任务页获取线索。[追缉搜寻范围](../quests/design.md#常出没地点与十档场次)

### 镇外换图起点

| 镇外口 | 镇侧场景，出口 / 回程格 | 外区落点 |
| --- | --- | --- |
| H1 | 西郊果园，`(0,6)` / `(1,6)` | 武当山西岭 E1，`(32,18)` |
| H2 | 北市街与林径，`(17,0)` / `(17,1)` | 先到北渡桥 `(16,15)`，过桥到李也白出没地 E1，`(14,19)` |
| H3 | 镇东河埠，`(6,0)` / `(6,1)` | 东北岸渡口 E1，`(1,13)` |
| H4 | 南郊岔路，`(8,6)` / `(8,5)` | 先到南渡桥 `(14,1)`。过桥分往五指山 E1 `(34,18)`、玉女峰 E1 `(15,1)`、东南界址 E1 `(1,13)` |

山道至三清观、北路两条支线与两岸渡位的配对，登记在[布局数据](../../art/world-atlas/layout.json)的 `regionLinks`。长道和桥梁在全览中占一个连接段，接入时按分段格图配置沿途入口和回程格。

## Blender 与核对

格图附件使用[布局数据](../../art/world-atlas/layout.json)、[通行格图](../../art/world-atlas/collision.json)和当前玩法配置生成。区域草图包含道路、空地、实体阻挡、出入口和 NPC 预留标记。十处新规划区域各有一个可编辑 Blender 白盒场景，使用北向上的正交镜头，地面、通道、水面、阻挡格及位置标记可以分别编辑。[Blender 工程](../../art/world-atlas/world-atlas.blend)

从仓库根目录运行以下命令。PNG 生成需要 Pillow 和包含简体中文的字体，Windows 默认使用微软雅黑。其他环境可用 `--font` 指定字体。

```powershell
python tools/town-art/world_atlas.py --check
python tools/town-art/world_atlas.py
blender --background --factory-startup --python-exit-code 1 --python tools/town-art/world_atlas_blender.py -- docs/art/world-atlas
```

图册检查覆盖四个镇外接点、当前的双向门、人物占位与相邻交互格，以及预留占位挡路后的可达性。后续每区接入 Android 前，在 Blender 按格核对门洞和遮挡，导入后从入口走到该区各 NPC 并原路返回。在 16:9 与 20:9 横屏验证碰撞打开互动栏、出入和读档。涉及重接三清观时，增加旧存档在观内及旧北市口的回归检查。[横屏与设备验收](../../acceptance.md#真机验证)
