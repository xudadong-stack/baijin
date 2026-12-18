# 主角四向行走与盘腿

## Blender 盘腿下身

男女主角的地图人物沿用下文的手绘三头身公仔、发髻、青灰交领与灰青绿交领。盘腿时把同一朝向的手绘上半身和头部、身体及手部护具移到坐姿高度，叠加 Blender 烘焙的四向盘腿下身。按当前足部装备读取对应坐姿脚部，已装备的武器放在身前。头像、眉眼和发髻直接来自原帧。

由 [seated_traveller.py](../../tools/town-art/seated_traveller.py) 生成男女两份可编辑 Blender 工程及裸鞋、软底布鞋的下身帧，由 [pack_seated_traveller.py](../../tools/town-art/pack_seated_traveller.py) 输出带细描边的透明图层。使用[小镇的现有 Blender 与 Python 依赖](town-well.md#blender-室外地图)，从项目根目录渲染并打包。

```powershell
$output = Join-Path (Get-Location) '.tmp/town-blender/seated'
& $blender --background --factory-startup --python-exit-code 1 --python tools/town-art/seated_traveller.py -- $output
if ($LASTEXITCODE -ne 0) { throw '盘腿帧渲染失败' }
python tools/town-art/pack_seated_traveller.py $output 'app/src/main/assets/seated-travellers'
if ($LASTEXITCODE -ne 0) { throw '盘腿帧打包失败' }
```

## 手绘源图记录

按用户提供的[走路.png 动作参考](images/hero-walk-motion-reference.png)提取四向三帧结构，只参考迈腿与反向摆臂，不使用其像素画风、配色、服装或武器。男女主角继续使用现有身份与手绘淡彩画风。初版素材经用户指定的 Grsai API、`gpt-image-2.6` 生成。复核发现多组迈步帧重复使用同一条前腿，2026-12-18 以原手绘图集为参考，用本机可用的内置 imagegen 重绘八组左右迈步，定向复绘东向和背向反向摆臂。保留男女八张原收脚帧。[完整提示词](prompts/hero-walk.txt)

![男女主角四向行走帧预览，依次为正面、左侧、右侧、背面](images/baijin-hero-walking.gif)

## 素材与帧序

重绘源图各为 887 × 1774 的两列四行透明图集，并补充三个横排行走姿势。拆分后校正透明边缘，通过站姿头部位置对齐人物，统一身高和脚底，保存为 [hero_walk_male.webp](../../app/src/main/res/drawable-nodpi/hero_walk_male.webp)、[hero_walk_female.webp](../../app/src/main/res/drawable-nodpi/hero_walk_female.webp)。每张 768 × 1280，3 列 × 4 行，每格 256 × 320；头顶 y=20、脚底 y=300，人物高度约 280 像素。

| 行 | 朝向 | 三列姿势 |
| --- | --- | --- |
| 1 | 南，正面 | 收脚、画面右脚向前、画面左脚向前 |
| 2 | 西，左侧 | 收脚、近侧左脚向前、远侧右脚向前 |
| 3 | 东，右侧 | 收脚、远侧左脚向前、近侧右脚向前 |
| 4 | 北，背面 | 收脚、画面左脚向前且右脚露鞋底、画面右脚向前且左脚露鞋底 |

## 游戏内播放

男女主角在地图上的站姿以民居和小店的门洞为比例参照，脚下的阴影和定位圈随人物等比缩小。验收时在门边比较人物从脚底到头顶与门槛到门楣的高度。

成功移动的一格中，起步和落脚使用收脚帧，中段使用迈步帧；相邻两步交替换脚，组成「收脚→左步→收脚→右步」。位置插值沿用 133 ms，身体只保留很小起伏。人物朝向读取当前状态，南北左右分别选行，左右不再仅靠静态立绘镜像。

松开后当前一步完成即收脚，撞墙不触发新步态；穿门、隐藏地图、切后台和系统关闭动画时停止步态并显示对应朝向的收脚帧。绘制帧属于界面临时状态，不写存档、不推进时间。地图移动规则和存档版本保持原值。

两位主角均齐备四向站立、左右迈步。逐组对比两张迈步原帧，核对前脚、后脚和左右摆臂确实互换，再以实际地图尺寸核对比例、透明边缘、帧间落脚和遮挡。重绘源图、打包预览和构建证据保存在 `.tmp/hero-walk/`。[验收记录](../task-overview.md#主角四向行走验收)

## 钓鱼动作

南郊鱼塘和镇东河埠共用约 4.2 秒的地图钓鱼动作。男女主角转向所在钓位的水面，以原人物站立、迈步帧及随装备图层表现挥杆、持杆等候与提竿时的身体重心变化。钓杆轴沿已有持物图的手部锚点弯曲，杆梢、鱼线、浮漂和水花使用地图投影，鱼线进入实际水面。收竿时人物脚底仍留在钓位。

| 动作 | 地图表现 |
| --- | --- |
| 抛竿 | 抬起钓杆再向前挥出，浮漂沿钓线落水并荡起水纹 |
| 等候 | 钓杆伸向水面，浮漂轻轻上下浮动 |
| 上钩 | 浮漂下沉，水花扩散，钓线绷紧、杆体弯曲 |
| 收竿 | 钓中鲤鱼时鱼跃出水面并挂在线上，其他渔获显示对应物体；空竿收回浮漂和空钩，跑鱼及背包满时表现拉扯后收回空钩 |

[钓鱼渔获模型](../../tools/town-art/fishing_catches.py)以室外 Blender 镜头和材质渲染鲤鱼、河虾、河蚌、油纸包、漂流瓶和沉底木匣，素材保存至 `app/src/main/assets/fishing-art`。人物的钓杆使用现有竹竿持物贴图，弯曲动作沿同一透明贴图动态变形。男女主角和护具沿用原图集。

```powershell
& $blender --background --python tools/town-art/fishing_catches.py -- (Join-Path (Get-Location) 'app/src/main/assets/fishing-art')
```

有效抛竿的渔获和资源变化保存成功后开始播放，钓杆只在钓鱼动作期间出现，完成收竿后隐藏，并显示渔获弹框。关闭系统动画时直接呈现已保存的结果。

## 装备外观

探索地图、人物页、装备页和战斗头像按当前装备位的稳定物品 ID 合成外观。正式物品表与旧版兼容装备共 122 件，每件均有自己的透明物品图标及对应的角色装备素材。兵器按名称制作刃形、长度、材质和柄部，包括剑刀、棍杖、鞭绳、针、扇、剪、钩、拂尘和白玉萧。男女主角各用四向三帧的右手握点，朝西及北向右手前摆时武器绘于人物后面，其余帧让手指遮住握柄。钓杆占手部装备位，只在钓鱼动作期间绘制于人物手中。日常站立、行走、盘腿和各页人物立像均隐藏钓杆，装备位仍显示钓杆名称和图标。

护具按男女主角对应帧的衣褶、发式、手腕和鞋部轮廓制作，延续原来的墨线淡彩。每件头饰、衣甲、护手和鞋各有男女四向三帧图层，按 256 × 320 原人物帧的坐标定位；足部另有男女四向盘腿素材。绘制顺序为原帧、衣服、护手、鞋、头饰及武器握点遮挡。重绘步态后按新的衣褶、袖口和鞋部轮廓生成护具图层，右手和钓杆握点逐帧重新定位。空槽使用人物原始外观。

素材在 [equipment-art](../../app/src/main/assets/equipment-art/) 中按物品 ID 存放。每件有 `icon.webp`；兵器和钓杆共用实际图形的 `held.webp`；护具使用 `male.webp`、`female.webp`；鞋另有 `seated-male.webp`、`seated-female.webp`。重建时由 [designs.py](../../tools/equipment-art/designs.py) 登记款式，用 [build.py](../../tools/equipment-art/build.py) 读取原始男女图集、`hero_armour_male.webp`、`hero_armour_female.webp` 和盘腿素材，生成透明 WebP 及 `.tmp/equipment-art/` 中的分类预览。源护具图集宽 768，每格按完整 256 像素宽度叠放头部、衣服、腕部和足部的坐标条，容纳迈出的靴尖和手臂。使用本机 Python、Pillow 和 NumPy，从项目根目录运行 `python tools/equipment-art/build.py`。物品表增加装备时同步补齐设计，应用测试核对全目录的独立图标和穿戴资源。
