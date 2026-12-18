# 战斗头像

战斗页面参考用户提供的掌机对阵构图。玩家名字、头像与状态位于左上，NPC 名字、头像与状态位于右上，中间显示对战标识和回合，下方通栏展示战报，底部固定操作。战斗页采用[墨青描金视觉规范](ui-style.md)。圆形头像配细金边，朱红气血条和青绿内力条在头像内侧镜像排列。中央用「战」「胜」「败」区分当前状态。[横屏实测](ui-reference.html#fight) · [战斗页面](../modules/combat.md#战斗页面)

## 人物与技术约定

- 主角头像由 `BattlePortraitView` 放大已有男女正面站姿，裁取头肩；显示当前性别、布帽与上身装备，复用 `TravellerArtwork` 的装备图层。
- 陪练和试武对手各使用一张 256 × 256、不透明暖白背景的 WebP，界面以 72 dp 方形展示。头像按稳定 NPC ID 选择，不根据名字猜人物。
- 陪练为年轻、好胜而友善的棕衣练武青年；试武对手为稳重、结实、略有灰发与短髭的青灰衣护路人。画风以[已确认男女主角](images/baijin-opening-travelers.png)为样板，保留公仔圆脸、细墨线与低饱和淡彩。[人物档案](../modules/npcs/training-yard.md)

| NPC ID | 文件 |
| --- | --- |
| `town_sparring_partner` | [陪练头像](../../app/src/main/res/drawable-nodpi/combat_portrait_sparring_partner.webp) |
| `town_trial_opponent` | [试武对手头像](../../app/src/main/res/drawable-nodpi/combat_portrait_trial_opponent.webp) |

## 生成来源

使用用户指定的 Grsai 国内节点、`gpt-image-2.6`、`quality: auto`，以男女主角样板为参考，一次生成两格半身像。任务 ID 为 `16-a8193bcd-a991-4736-b0f8-5a54447372b9`。请求尺寸为 2048 × 1024，下载原图实测为 1774 × 887；按左右两格拆分，陪练水平翻转朝向玩家，再归一化为各 256 × 256。生成图保留暖白背景，不作为透明素材。

[完整提示词](prompts/combat-portraits.txt) · [尺寸、来源与转换记录](combat-portraits-manifest.json)

原始响应、原图、拆图脚本、尺寸报告、联系表与 Android 运行截图保存在 `.tmp/battle-layout/`。这批仅用于战斗头像，未修改地图 NPC 贴图。

## 本轮验证

两张头像均通过 256 × 256 尺寸检查，并核对联系表及游戏内实际显示。Debug 构建、Lint 和 34 项应用单元测试通过。Android 16 模拟器 `emulator-5558` 覆盖 1920 × 1080、2400 × 1080 横屏：左右头像与身份、双方读数、受伤原上限、回合播放与重启恢复、长日志回看和回到最新、胜利战利品及完整日志弹窗。检查结束已恢复模拟器原存档与显示尺寸。手机实际触控仍待单独验证。

构建与检查记录：`.tmp/battle-layout/build.log`、`build-final.log`、`android-checks-final.log`（16:9 回合与重启检查）、`android-checks-extended.log`（20:9、伤势、回看与两种比例结果页）。
