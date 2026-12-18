# 白金版人物查看与战后钱物

[五批对照](../modules/npcs/platinum-interactions.md#十项互动核对) · [原始算法](nc2000.md#nc2000-人物武艺与出手) · [场次结算](../modules/combat.md#各类场次与战后结算) · [寻物表](npc-commissions.md#中年妇人的寻物表)

编号直达 NC2000 白金版固定提交的对应档案。人物采用本作已确认称呼，保留原名和原地点供查证。年龄取十岁档起点。原档善恶 `npc_daode` 按有符号字节读取。穿戴取前三格中有装备标记的物品，钱物列则记录前四格中的物品原号，包括穿戴和未穿戴的物品。随包身份和善恶取自内容版本 5，`—` 表示没有独立记录。正式接入以原档善恶为准。[原档字段](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/h/gmud.h#L343-L371) · [查看](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/npc.s#L281-L322) · [结算循环](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/npc.s#L328-L434) · [随包配置](../../app/src/main/assets/content/sample.json)

## 随包身份与善恶差异

共 127 份固定档案，即 124 个常规身份和 3 份终局专档。常规身份在随包中已有 116 人，其中同名 108 人，沿用本作别名 4 人，有旧名待更正 4 人。缺少 021 流氓、022 流氓头、024 李也白、060 入画、073 褚红灯、087 大口木子、105 土匪和 106 土匪头领。125 号按轮生成，单独按[追缉结算](../modules/combat.md#临时追缉目标的战后结算)验收。

116 名已对应的常规人物中，115 名善恶数值不同，仅雪豹同为 `0`。以下 9 人还跨了正、负或零的分类。对同一批人物按同名集合比较随包登记初装与原版穿戴，有 113 人不同，游方郎中、顾炎武和雪豹均为双方空装。116 人的气血／内力上限组合均不同。正式接入时按同一范围逐档核对[气血、内力上限与旧首装](#气血与内力上限)。实际出手与难度另行验收。

| 原档善恶到随包善恶 | 人物 |
| --- | --- |
| 零到正 | 001 豆腐店掌柜、013 西门广、017 神秘人、019 何铁手、034 胡屠户、063 李师师 |
| 零到负 | 011 葛朗台、026 游方郎中 |
| 负到正 | 037 盐商 |

## 常规人物

001～124 是常规身份。正式战斗战胜本人后，放过和击杀都结算本场铜钱及物品。再次遇到被放过的人物时，按原始档案重新载入。077 三角石板按持有者门派每档只记一次。已离场者不重复出现。125 为当轮追缉目标，不套固定档案。这里只登记原版和正式接入依据，内容版本 5 的首胜、演示和独立试艺另作旧档核对。

### 平安镇

| 人物号 | 人物 | 原地点 | 年龄档起点 | 查看所列穿戴 | 档案铜钱 | 原档前四格的非空物品及物号 | 原档善恶 | 随包善恶 | 随包身份（内容版本 5） |
| --- | --- | --- | ---: | --- | ---: | --- | ---: | ---: | --- |
| [001](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1-L28) | 豆腐店掌柜（原名潘小莲） | 豆腐店 | 30 | 粉红绸衫、绣花小鞋 | 1000 | 045 粉红绸衫、047 绣花小鞋 | 0 | +10 | 已用本作称呼 · `town_tofu_keeper` |
| [002](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L29-L49) | 小顽童 | 老婆婆家 | 10 | 布衣 | 10 | 042 布衣 | +1 | +25 | 同名 · `town_child` |
| [003](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L50-L73) | 捕快 | 衙门 | 40 | 长剑、布衣 | 1500 | 017 长剑、042 布衣 | +3 | +40 | 同名 · `town_constable` |
| [004](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L74-L97) | 采花大盗 | 平安镇北郊 | 30 | 夜行衣 | 10000 | 053 夜行衣 | -5 | -42 | 同名 · `pingan_flower_thief` |
| [005](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L98-L121) | 厨师 | 客栈 | 30 | 布衣 | 100 | 042 布衣 | +1 | +31 | 同名 · `pingan_inn_cook` |
| [006](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L122-L144) | 村长 | 村长家 | 40 | 布衣 | 100 | 042 布衣 | +1 | +55 | 同名 · `town_chief` |
| [007](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L145-L174) | 独行大侠 | 客栈 | 30 | 长剑、布衣 | 0 | 017 长剑、042 布衣 | +5 | +25 | 同名 · `town_public_teacher` |
| [008](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L175-L198) | 独脚大盗 | 平安镇南郊 | 40 | 布衣 | 10000 | 042 布衣 | -3 | -31 | 同名 · `unplaced_single_leg_bandit` |
| [009](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L199-L226) | 卖花妞 | 商业街 | 10 | 园工剪、布衣 | 300 | 020 园工剪、042 布衣 | +1 | +35 | 同名 · `pingan_flower_seller` |
| [010](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L227-L250) | 中年妇人 | 村长家 | 30 | 布衣 | 300 | 042 布衣 | +1 | +45 | 同名 · `town_seamstress` |
| [011](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L251-L276) | 葛朗台 | 当铺 | 40 | 钢杖、布衣 | 2 | 021 钢杖、042 布衣 | 0 | -20 | 同名 · `pingan_ge_langtai` |
| [012](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L277-L297) | 道德和尚 | 平安镇西 | 50 | 布衣 | 10 | 042 布衣 | +5 | +40 | 镇内正身 · `town_monk` |
| [013](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L298-L321) | 西门广 | 商业街 | 20 | 檀香扇、布衣 | 500 | 014 檀香扇、042 布衣 | 0 | +6 | 同名 · `pingan_ximen_guang` |
| [014](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L322-L345) | 石料管事 | 平安镇东郊 | 30 | 布衣 | 1500 | 042 布衣 | +1 | +35 | 同名 · `quarry_steward` |
| [015](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L346-L369) | 工地管事 | 平安镇南郊 | 30 | 布衣 | 1500 | 042 布衣 | +1 | +50 | 同名 · `roadwork_steward` |
| [016](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L370-L394) | 官兵 | 商业街 | 30 | 钢刀、布衣 | 100 | 011 钢刀、042 布衣 | +3 | +38 | 同名 · `pingan_constabulary_guard` |
| [017](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L395-L416) | 神秘人 | 客栈 | 30 | 布衣 | 100 | 042 布衣 | 0 | +8 | 同名 · `pingan_unknown_guest` |
| [018](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L417-L442) | 黑衣大盗 | 平安镇北郊 | 30 | 黑衣 | 30000 | 039 黑衣 | -2 | -54 | 同名 · `pingan_black_clad_bandit` |
| [019](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L443-L478) | 何铁手 | 兵器行 | 30 | 护手钩、布衣 | 1000 | 015 护手钩、042 布衣 | 0 | +13 | 同名 · `pingan_he_tieshou` |
| [020](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L479-L504) | 荷西 | 杂货店 | 30 | — | 100 | — | +1 | +30 | 同名 · `pingan_hexi` |
| [021](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L505-L528) | 流氓 | 平安镇西郊 | 20 | 布衣 | 100 | 042 布衣 | -3 | — | 缺人物 |
| [022](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L529-L552) | 流氓头 | 平安镇西郊 | 30 | 布衣 | 1500 | 042 布衣 | -4 | — | 缺人物 |
| [023](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L553-L577) | 茅十七 | 客栈 | 30 | 布衣 | 10000 | 042 布衣 | +1 | +26 | 同名 · `pingan_mao_shiqi` |
| [024](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L578-L602) | 李也白 | 平安镇东 | 30 | 长剑、布衣 | 500 | 017 长剑、042 布衣、078 女儿红 | 0 | — | 缺人物 |
| [025](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L603-L626) | 老婆婆 | 老婆婆家 | 60 | 布衣 | 100 | 042 布衣 | +3 | +60 | 同名 · `sample_granny` |
| [026](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L627-L653) | 游方郎中（原名平一指） | 药店 | 40 | — | 10000 | — | 0 | -20 | 已用本作称呼 · `town_physician` |
| [027](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L654-L679) | 小商贩 | 商业街 | 40 | 布衣 | 100 | 042 布衣 | +1 | +12 | 同名 · `pingan_sweet_vendor` |
| [028](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L680-L700) | 小书童 | 武馆 | 10 | 布衣 | 5 | 042 布衣、072 毛笔 | +1 | +35 | 同名 · `pingan_little_scribe` |
| [029](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L701-L723) | 小裁缝 | 裁缝店 | 10 | 布衣 | 100 | 042 布衣 | +1 | +30 | 同名 · `town_tailor_apprentice` |
| [030](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L724-L747) | 老裁缝 | 裁缝店 | 50 | 布衣 | 200 | 042 布衣 | +1 | +10 | 同名 · `town_tailor_elder` |
| [031](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L748-L769) | 顾炎武 | 武馆 | 40 | — | 50000 | — | +5 | +40 | 同名 · `town_scholar` |
| [032](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L770-L792) | 挑夫 | 平安镇东郊 | 30 | 布衣 | 50 | 042 布衣 | +1 | +24 | 同名 · `pingan_porter` |
| [033](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L793-L816) | 民团团丁 | 平安镇东 | 30 | 布衣 | 500 | 042 布衣 | +2 | +42 | 同名 · `pingan_militia_watch` |
| [034](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L817-L842) | 胡屠户 | 商业街 | 30 | 杀猪刀、牛皮束带、布衣 | 100 | 016 杀猪刀、075 牛皮束带、042 布衣 | 0 | +8 | 旧名张屠夫 · `pingan_butcher` |
| [035](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L843-L866) | 店小二 | 客栈 | 10 | — | 100 | — | +1 | +29 | 同名 · `pingan_inn_attendant` |
| [036](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L867-L890) | 寻捕 | 衙门 | 30 | 长剑、布衣 | 100 | 017 长剑、042 布衣 | +3 | +50 | 同名 · `pingan_search_officer` |
| [037](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L891-L912) | 盐商 | 商业街 | 30 | 布衣 | 500 | 042 布衣 | -3 | +25 | 同名 · `pingan_salt_merchant` |
| [038](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L913-L938) | 杂货贩 | 杂货店 | 30 | 布衣 | 6000 | 042 布衣 | +1 | +12 | 同名 · `pingan_general_merchant` |

### 商家堡

| 人物号 | 人物 | 原地点 | 年龄档起点 | 查看所列穿戴 | 档案铜钱 | 原档前四格的非空物品及物号 | 原档善恶 | 随包善恶 | 随包身份（内容版本 5） |
| --- | --- | --- | ---: | --- | ---: | --- | ---: | ---: | --- |
| [039](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L939-L969) | 商宝震 | 商家堡客房三 | 20 | 钢刀、布衣 | 100 | 011 钢刀、042 布衣 | +1 | +50 | 同名 · `shang_baozhen` |
| [040](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L970-L995) | 武师教头 | 商家堡客房二 | 30 | 布衣 | 500 | 042 布衣 | +1 | +18 | 同名 · `shang_drill_leader` |
| [041](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L996-L1019) | 马春花 | 商家堡客房一 | 20 | 布衣 | 200 | 042 布衣 | +1 | +18 | 同名 · `shang_ma_chunhua` |
| [042](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1020-L1043) | 护院武师 | 商家堡客房二 | 40 | 钢刀、布衣 | 2000 | 011 钢刀、042 布衣 | +1 | +15 | 同名 · `shang_courtyard_guard` |
| [043](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1044-L1071) | 王剑杰 | 商家堡大厅 | 30 | 布衣 | 1000 | 042 布衣 | +1 | +12 | 同名 · `shang_wang_jianjie` |
| [044](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1072-L1102) | 商剑鸣 | 商家堡二楼 | 40 | 紫金刀、布衣 | 100 | 024 紫金刀、042 布衣 | +1 | +12 | 同名 · `shang_shang_jianming` |
| [045](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1103-L1130) | 王剑英 | 商家堡大厅 | 30 | 布衣 | 50000 | 042 布衣 | +1 | +10 | 同名 · `shang_wang_jianying` |
| [046](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1131-L1160) | 商老太 | 商家堡客房三 | 50 | 钢刀、布衣 | 100 | 011 钢刀、042 布衣 | +1 | +12 | 同名 · `shang_matriarch` |
| [047](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1161-L1183) | 平阿四 | 商家堡 | 40 | 布衣 | 100 | 042 布衣 | +3 | +20 | 同名 · `shang_ping_asi` |
| [048](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1184-L1215) | 王维扬 | 商家堡大厅 | 50 | 钢刀、布衣 | 100 | 011 钢刀、042 布衣、077 三角石板 | +3 | +20 | 同名 · `shang_wang_weiyang` |
| [049](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1217-L1242) | 马行空 | 商家堡客房一 | 50 | 布衣 | 30000 | 042 布衣 | +1 | +14 | 同名 · `shang_ma_xingkong` |
| [050](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1243-L1268) | 徐铮 | 商家堡客房一 | 20 | 钢刀、布衣 | 3000 | 011 钢刀、042 布衣 | +1 | +10 | 同名 · `shang_xu_zheng` |
| [051](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1269-L1295) | 阎基 | 商家堡 | 30 | 鬼头刀、布衣 | 500 | 023 鬼头刀、042 布衣、069 焦黄纸页 | -5 | -15 | 同名 · `shang_yan_ji` |
| [052](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1296-L1319) | 庄丁 | 商家堡 | 20 | 布衣 | 50 | 042 布衣 | +1 | +14 | 同名 · `shang_gate_runner` |

### 玉女峰

| 人物号 | 人物 | 原地点 | 年龄档起点 | 查看所列穿戴 | 档案铜钱 | 原档前四格的非空物品及物号 | 原档善恶 | 随包善恶 | 随包身份（内容版本 5） |
| --- | --- | --- | ---: | --- | ---: | --- | ---: | ---: | --- |
| [053](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1320-L1348) | 茶花女 | 玉女峰 | 20 | 布衣 | 10 | 042 布衣 | +1 | +22 | 同名 · `yunv_camellia_gardener` |
| [054](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1349-L1378) | 公孙大娘 | 玉女峰 | 30 | 钢刀、布衣 | 30000 | 011 钢刀、042 布衣 | +1 | +16 | 同名 · `yunv_gongsun_daniang` |
| [055](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1379-L1406) | 红拂女 | 玉女峰 | 20 | 红拂、布衣 | 100 | 028 红拂、042 布衣、010 海外仙丹 | +1 | +5 | 同名 · `yunv_red_tassel_keeper` |
| [056](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1407-L1434) | 绿珠 | 玉女峰 | 20 | 布衣 | 100 | 042 布衣 | +1 | +25 | 同名 · `yunv_lv_zhu` |
| [057](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1435-L1463) | 平婆婆 | 玉女峰 | 60 | 布衣 | 100 | 042 布衣 | +1 | +50 | 同名 · `ping_granny` |
| [058](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1464-L1494) | 桑轻虹 | 玉女峰 | 20 | 长鞭、宝蓝缎衫、洒花缎鞋 | 100 | 022 长鞭、052 宝蓝缎衫、051 洒花缎鞋 | +1 | +16 | 同名 · `yunv_sang_qinghong` |
| [059](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1495-L1527) | 李青照 | 玉女峰 | 30 | 梨花鞭、宝蓝缎衫 | 100 | 025 梨花鞭、052 宝蓝缎衫、077 三角石板 | +3 | +20 | 同名 · `yunv_li_qingzhao` |
| [060](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1528-L1555) | 入画 | 玉女峰 | 20 | 轻花绸衫、洒花缎鞋 | 100 | 050 轻花绸衫、051 洒花缎鞋 | +1 | — | 缺人物 |
| [061](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1556-L1582) | 瑞婆婆 | 玉女峰 | 50 | 布衣 | 100 | 042 布衣 | +1 | +32 | 同名 · `yunv_granny_rui` |
| [062](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1583-L1610) | 柳如是 | 玉女峰 | 20 | 布衣、茶花 | 100 | 026 拂尘、042 布衣、049 茶花 | +1 | +14 | 同名 · `yunv_liu_rushi` |
| [063](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1611-L1636) | 李师师 | 玉女峰 | 20 | 柳玉刀、布衣、茶花 | 100 | 027 柳玉刀、042 布衣、049 茶花 | 0 | +18 | 同名 · `yunv_li_shishi` |
| [064](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1637-L1664) | 侍书 | 玉女峰 | 20 | 轻花绸衫、洒花缎鞋 | 100 | 050 轻花绸衫、051 洒花缎鞋 | +1 | +20 | 同名 · `yunv_library_keeper` |
| [065](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1665-L1688) | 司棋 | 玉女峰 | 10 | 轻花绸衫 | 100 | 050 轻花绸衫 | +1 | +10 | 同名 · `yunv_si_qi` |
| [066](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1689-L1712) | 听琴 | 玉女峰 | 10 | 轻花绸衫 | 100 | 050 轻花绸衫 | +1 | +23 | 同名 · `yunv_ting_qin` |
| [067](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1713-L1744) | 唐晚词 | 玉女峰 | 20 | 钢刀、轻花绸衫、洒花缎鞋 | 100 | 011 钢刀、050 轻花绸衫、051 洒花缎鞋 | +1 | +12 | 同名 · `yunv_tang_wanci` |
| [068](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1745-L1768) | 小红 | 玉女峰 | 20 | 白玉萧、布衣 | 100 | 029 白玉萧、042 布衣 | +1 | +17 | 同名 · `yunv_xiaohong` |
| [069](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1769-L1796) | 薛涛 | 玉女峰 | 20 | 布衣 | 100 | 042 布衣 | +1 | +12 | 旧名薜涛 · `yunv_xue_tao` |
| [070](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1797-L1824) | 聂隐娘 | 玉女峰 | 20 | 钢刀、轻纱长裙 | 10000 | 011 钢刀、055 轻纱长裙 | +1 | +8 | 同名 · `yunv_nie_yinniang` |

### 五指山

| 人物号 | 人物 | 原地点 | 年龄档起点 | 查看所列穿戴 | 档案铜钱 | 原档前四格的非空物品及物号 | 原档善恶 | 随包善恶 | 随包身份（内容版本 5） |
| --- | --- | --- | ---: | --- | ---: | --- | ---: | ---: | --- |
| [071](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1825-L1852) | 白衣教众 | 红莲教 | 30 | 精钢杖 | 100 | 032 精钢杖 | +1 | +20 | 同名 · `wuzhi_white_member` |
| [072](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1853-L1880) | 王璁儿 | 红莲教 | 20 | — | 100 | 021 钢杖 | +1 | +18 | 同名 · `wuzhi_wang_conger` |
| [073](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1881-L1910) | 褚红灯 | 五指山 | 30 | 钢杖、白罗袍 | 100 | 021 钢杖、060 白罗袍 | +1 | — | 缺人物 |
| [074](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1911-L1942) | 方长老 | 红莲教 | 50 | 钢杖、白罗袍 | 100 | 021 钢杖、060 白罗袍 | +1 | +50 | 同名 · `fang_elder` |
| [075](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1943-L1970) | 韩长老 | 红莲教 | 40 | 白罗袍 | 100 | 060 白罗袍 | +1 | +28 | 同名 · `wuzhi_elder_han` |
| [076](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1971-L1998) | 黑衣教众 | 红莲教 | 20 | 铁拐 | 100 | 034 铁拐 | +1 | +12 | 同名 · `wuzhi_black_member` |
| [077](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L1999-L2026) | 红衣教众 | 红莲教 | 20 | 铁拐 | 100 | 034 铁拐 | +1 | +22 | 同名 · `wuzhi_red_member` |
| [078](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2027-L2054) | 蓝衣教众 | 红莲教 | 20 | 铁拐 | 100 | 034 铁拐 | +1 | +13 | 同名 · `wuzhi_blue_member` |
| [079](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2055-L2082) | 齐林天 | 五指山 | 30 | 白罗袍 | 2000 | 060 白罗袍 | +1 | +10 | 同名 · `wuzhi_qi_lintian` |
| [080](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2083-L2110) | 唐思儿 | 红莲教 | 20 | 钢杖、渌水罗衣 | 100 | 021 钢杖、054 渌水罗衣 | +1 | +19 | 同名 · `wuzhi_tang_sier` |
| [081](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2111-L2142) | 余鸿儒 | 红莲教 | 60 | 精钢杖、布衣 | 100 | 032 精钢杖、042 布衣、077 三角石板 | +3 | +15 | 同名 · `wuzhi_yu_hongru` |

### 冰火岛

| 人物号 | 人物 | 原地点 | 年龄档起点 | 查看所列穿戴 | 档案铜钱 | 原档前四格的非空物品及物号 | 原档善恶 | 随包善恶 | 随包身份（内容版本 5） |
| --- | --- | --- | ---: | --- | ---: | --- | ---: | ---: | --- |
| [082](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2143-L2170) | 十兵卫 | 冰火岛 | 30 | 钢刀、布衣、黑眼罩 | 100 | 011 钢刀、042 布衣、056 黑眼罩 | +1 | +18 | 同名 · `island_shibei` |
| [083](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2171-L2196) | 大熊 | 冰火岛西厢 | 20 | 布衣 | 100 | 042 布衣 | +1 | +24 | 同名 · `island_daxiong` |
| [084](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2197-L2224) | 未知火舞 | 冰火岛 | 20 | 花蝶扇、布衣 | 100 | 030 花蝶扇、042 布衣 | +1 | +19 | 同名 · `island_island_fan_performer` |
| [085](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2225-L2248) | 浪人甲 | 冰火岛渡口 | 30 | 布衣 | 200 | 042 布衣 | +1 | +7 | 同名 · `island_drifter_a` |
| [086](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2249-L2272) | 浪人乙 | 冰火岛渡口 | 30 | 布衣 | 10000 | 042 布衣 | +1 | +17 | 同名 · `island_drifter_b` |
| [087](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2273-L2298) | 大口木子 | 冰火岛东厢 | 20 | 布衣 | 100 | 042 布衣 | +1 | — | 缺人物 |
| [088](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2299-L2329) | 花十郎（原名陈美娜） | 冰火岛西厢 | 30 | 钢刀、布衣 | 100 | 011 钢刀、042 布衣 | +1 | +22 | 已用本作称呼 · `island_hua_shilang` |
| [089](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2330-L2357) | 孙悟菜 | 冰火岛西厢外 | 20 | 河豚毒、布衣 | 1000 | 031 河豚毒、042 布衣 | +1 | +12 | 同名 · `island_sun_wucai` |
| [090](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2359-L2384) | 食野太郎 | 冰火岛东厢 | 20 | 布衣 | 1000 | 042 布衣 | +1 | +17 | 同名 · `island_shiye_taro` |
| [091](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2385-L2415) | 藤王丸 | 冰火岛东厢 | 30 | 布衣 | 100 | 042 布衣 | +1 | +50 | 同名 · `teng_wangwan` |
| [092](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2416-L2443) | 天津虾 | 冰火岛东厢 | 20 | 武道服、披风 | 1000 | 058 武道服、057 披风 | +1 | +22 | 同名 · `island_tianjin_xia` |
| [093](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2444-L2468) | 野比 | 冰火岛西厢 | 20 | 布衣 | 100 | 042 布衣 | +1 | +27 | 同名 · `island_yebi` |
| [094](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2469-L2496) | 枳右京 | 冰火岛东厢外 | 30 | 钢刀、布衣 | 100 | 011 钢刀、042 布衣 | +1 | +22 | 同名 · `island_zhi_youjing` |
| [095](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2497-L2527) | 何仲阳（原名和仲阳） | 冰火岛 | 60 | 钢刀、布衣 | 100 | 011 钢刀、042 布衣、077 三角石板 | +3 | +25 | 已用本作称呼 · `island_he_zhongyang` |

### 武当山

| 人物号 | 人物 | 原地点 | 年龄档起点 | 查看所列穿戴 | 档案铜钱 | 原档前四格的非空物品及物号 | 原档善恶 | 随包善恶 | 随包身份（内容版本 5） |
| --- | --- | --- | ---: | --- | ---: | --- | ---: | ---: | --- |
| [096](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2528-L2557) | 采药道人 | 武当山脚 | 30 | 铁剑、白罗袍 | 5000 | 035 铁剑、060 白罗袍 | +1 | +24 | 同名 · `wudang_herb_collector` |
| [097](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2558-L2587) | 苍月道长 | 武当山 | 40 | 道袍 | 100 | 059 道袍 | +1 | +32 | 同名 · `wudang_cangyue` |
| [098](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2588-L2615) | 古松道长 | 武当山 | 40 | 道袍 | 100 | 059 道袍 | +1 | +29 | 同名 · `wudang_gusong` |
| [099](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2616-L2643) | 谷虚道长 | 武当山 | 30 | 青锋剑、降魔袍 | 100 | 033 青锋剑、063 降魔袍 | +1 | +26 | 同名 · `wudang_guxu` |
| [100](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2644-L2671) | 明月 | 武当山 | 20 | 白罗袍 | 100 | 060 白罗袍 | +1 | +28 | 同名 · `wudang_mingyue` |
| [101](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2672-L2701) | 清风 | 武当山 | 20 | 铁剑、白罗袍 | 100 | 035 铁剑、060 白罗袍 | +1 | +24 | 同名 · `wudang_qingfeng` |
| [102](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2702-L2734) | 清虚道长 | 武当山 | 60 | 长剑、道袍 | 100 | 017 长剑、059 道袍、077 三角石板 | +4 | +50 | 同名 · `qingxu_daozhang` |
| [103](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2735-L2757) | 烧饭道童 | 武当山 | 10 | — | 100 | — | +1 | +48 | 同名 · `wudang_kitchen_novice` |
| [104](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2758-L2780) | 桃花 | 武当山 | 20 | 白罗袍 | 100 | 060 白罗袍 | +1 | +22 | 同名 · `wudang_taohua` |
| [105](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2781-L2804) | 土匪 | 山间盆地 | 20 | 铁剑 | 5000 | 035 铁剑 | -3 | — | 缺人物 |
| [106](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2805-L2830) | 土匪头领 | 山间盆地 | 30 | 铁剑、金锁子甲 | 10 | 035 铁剑、062 金锁子甲 | -4 | — | 缺人物 |
| [107](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2831-L2856) | 进香客 | 山间盆地 | 30 | 绸袍 | 100 | 061 绸袍 | +1 | +28 | 同名 · `wudang_incense_visitor` |
| [108](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2857-L2884) | 迎客道童 | 山间盆地 | 10 | 白罗袍 | 100 | 060 白罗袍 | +1 | +26 | 旧名迎客道长 · `wudang_guest_daoist` |
| [109](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2885-L2914) | 知客道长 | 山间盆地 | 30 | 铁剑、白罗袍 | 100 | 035 铁剑、060 白罗袍 | +1 | +25 | 同名 · `wudang_registry_daoist` |

### 大雪山

| 人物号 | 人物 | 原地点 | 年龄档起点 | 查看所列穿戴 | 档案铜钱 | 原档前四格的非空物品及物号 | 原档善恶 | 随包善恶 | 随包身份（内容版本 5） |
| --- | --- | --- | ---: | --- | ---: | --- | ---: | ---: | --- |
| [110](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2915-L2944) | 阿绣 | 大雪山西花园 | 20 | 楚妃剑、布衣 | 100 | 036 楚妃剑、042 布衣 | +1 | +18 | 同名 · `snow_a_xiu` |
| [111](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2945-L2975) | 白瑞德 | 大雪山寨 | 50 | 白罗袍 | 100 | 060 白罗袍、077 三角石板 | +3 | +20 | 同名 · `snow_bai_ruide` |
| [112](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L2976-L3001) | 张福来 | 大雪山东花园 | 40 | — | 1000 | — | +1 | +15 | 同名 · `snow_zhang_fulai` |
| [113](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3002-L3031) | 欧阳千善 | 大雪山西客房一 | 20 | 细剑、雪山白袍 | 2000 | 038 细剑、065 雪山白袍 | +1 | +15 | 同名 · `snow_ouyang_qianshan` |
| [114](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3032-L3061) | 马千刚 | 大雪山西客房一 | 20 | 细剑、雪山白袍 | 1500 | 038 细剑、065 雪山白袍 | +1 | +15 | 同名 · `snow_ma_qiangang` |
| [115](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3062-L3091) | 赵千猛 | 大雪山西客房一 | 20 | 雪山白袍 | 100 | 065 雪山白袍 | +1 | +14 | 同名 · `snow_zhao_qianmeng` |
| [116](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3092-L3120) | 薛千柔 | 大雪山东客房一 | 20 | 细剑、渌水罗衣 | 100 | 038 细剑、054 渌水罗衣 | +1 | +18 | 旧名薜千柔 · `snow_xue_qianrou` |
| [117](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3121-L3150) | 史婆婆 | 大雪山西花园 | 50 | 凝碧剑、霓虹羽衣 | 20000 | 037 凝碧剑、064 霓虹羽衣 | +1 | +20 | 同名 · `snow_granny_shi` |
| [118](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3151-L3176) | 花万红 | 大雪山东客房一 | 30 | 雪山白袍 | 100 | 065 雪山白袍 | +1 | +20 | 同名 · `snow_hua_wanhong` |
| [119](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3177-L3206) | 封万剑 | 大雪山西客房二 | 30 | 细剑、雪山白袍 | 100 | 038 细剑、065 雪山白袍 | +1 | +15 | 同名 · `snow_feng_wanjian` |
| [120](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3207-L3236) | 王万轫 | 大雪山西客房二 | 30 | 细剑、亮银甲 | 100 | 038 细剑、066 亮银甲 | +1 | +16 | 同名 · `snow_wang_wanren` |
| [121](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3267-L3294) | 柯万锺 | 大雪山东客房二 | 30 | 亮银甲 | 100 | 066 亮银甲 | +1 | +12 | 同名 · `snow_ke_wanzhong` |
| [122](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3237-L3266) | 齐万翼 | 大雪山东客房二 | 30 | 细剑、雪山白袍 | 100 | 038 细剑、065 雪山白袍 | +1 | +14 | 同名 · `snow_qi_wanyi` |
| [123](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3295-L3323) | 雪山教头 | 大雪山寨 | 40 | 细剑、雪山白袍 | 100 | 038 细剑、065 雪山白袍 | +1 | +50 | 同名 · `snow_drill_instructor` |
| [124](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3324-L3347) | 雪豹 | 大雪山东花园 | 20 | — | 10 | 067 豹皮 | 0 | 0 | 同名 · `snow_leopard` |

## 终局专用

126～128 由[时空的尽头](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/talk.s#L295-L337)择一载入。胜后直接走[终局结算](../modules/combat.md#普通挑战与终局的边界)，表内铜钱和物品仅作原档查阅。128 和镇内 012 是同一角色的不同场次。012 原善恶为 `+5`，随包为 `+40`。128 的原善恶为 `0`，内容版本 5 只有关联 012 的固定旧场，没有独立善恶值或终局人物配置。

| 人物号 | 人物 | 原地点 | 年龄档起点 | 查看所列穿戴 | 档案铜钱 | 原档前四格的非空物品及物号 | 原档善恶 | 随包善恶 | 随包身份（内容版本 5） |
| --- | --- | --- | ---: | --- | ---: | --- | ---: | ---: | --- |
| [126](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3348-L3376) | 我是谁 | 时空的尽头 | 40 | 屠龙刀、金锁子甲 | 10000 | 079 屠龙刀、062 金锁子甲 | 0 | — | 缺终局场 |
| [127](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3377-L3406) | 东方求败 | 时空的尽头 | 30 | 绣花针、黑衣、洒花缎鞋 | 18000 | 080 绣花针、039 黑衣、051 洒花缎鞋 | 0 | — | 缺终局场 |
| [128](https://github.com/mogita/gmud/blob/655fef6b55f3e17d95ce5cf0fbac1672901244b2/src/data/npc_data.gb#L3407-L3434) | 道德和尚 | 时空的尽头 | 50 | 道袍 | 1000 | 059 道袍 | 0 | — | 旧固定场 `seal_gate_trial` · 关联 012 |

## 气血与内力上限

对照上文同号原档的气血、内力两组数值，每组取上限，顺序为气血／内力。正式新场按原档登记上限和上文的穿戴标记核对。旧版两列便于定位差异，取自[内容版本 5](../../app/src/main/assets/content/sample.json)中本人绑定场次的对手配置。这里比较基础数据，实际开战后的增减按各场规则验收。

「空装」表示旧场确实没有登记装备，「—」表示缺少对应的常规身份或独立终局专档。旧固定终局关联镇内 012，不能把该场当成已接入的 128 专档。125 号按[捕快当轮](../modules/quests/design.md#常出没地点与十档场次)生成，另测十档，不列入固定表。

| 编号与人物 | 原版上限 | 版本 5 上限 | 版本 5 登记首装 |
| --- | ---: | ---: | --- |
| 001 豆腐店掌柜 | 370／200 | 37／8 | 空装 |
| 002 小顽童 | 100／0 | 22／5 | 空装 |
| 003 捕快 | 370／200 | 160／130 | 空装 |
| 004 采花大盗 | 320／0 | 125／80 | 贴身行衣、轻尖短刀 |
| 005 厨师 | 320／0 | 75／30 | 交领护衣 |
| 006 村长 | 320／0 | 56／18 | 空装 |
| 007 独行大侠 | 620／1200 | 55／20 | 空装 |
| 008 独脚大盗 | 320／0 | 125／80 | 贴身行衣 |
| 009 卖花妞 | 160／0 | 75／30 | 细缝短褂 |
| 010 中年妇人 | 320／0 | 36／8 | 空装 |
| 011 葛朗台 | 320／0 | 75／30 | 贴身行衣、包铁齐眉棍 |
| 012 道德和尚 | 100／0 | 62／28 | 空装 |
| 013 西门广 | 220／0 | 75／30 | 宽袖轻衫 |
| 014 石料管事 | 320／0 | 58／20 | 空装 |
| 015 工地管事 | 320／0 | 54／20 | 空装 |
| 016 官兵 | 320／0 | 125／80 | 护路皮甲、护手盘刀 |
| 017 神秘人 | 320／0 | 75／30 | 宽袖轻衫 |
| 018 黑衣大盗 | 320／0 | 125／80 | 贴身行衣、反弧短刀 |
| 019 何铁手 | 570／1000 | 125／80 | 护路皮甲、护手盘刀 |
| 020 荷西 | 320／0 | 75／30 | 行脚衣、轻脊铁剑 |
| 021 流氓 | 320／0 | — | — |
| 022 流氓头 | 320／0 | — | — |
| 023 茅十七 | 320／0 | 125／80 | 交领护衣、轻木棍 |
| 024 李也白 | 395／300 | — | — |
| 025 老婆婆 | 320／0 | 32／6 | 空装 |
| 026 游方郎中 | 320／0 | 44／20 | 空装 |
| 027 小商贩 | 320／0 | 75／30 | 行脚衣 |
| 028 小书童 | 100／0 | 40／20 | 行脚衣（演示） |
| 029 小裁缝 | 140／0 | 30／8 | 空装 |
| 030 老裁缝 | 320／0 | 36／9 | 空装 |
| 031 顾炎武 | 620／2000 | 42／12 | 空装 |
| 032 挑夫 | 320／0 | 75／30 | 行脚衣、轻木棍 |
| 033 民团团丁 | 370／200 | 75／30 | 夹棉衣、平刃木刀 |
| 034 胡屠户 | 320／0 | 75／30 | 细缝短褂、轻尖短刀 |
| 035 店小二 | 180／0 | 75／30 | 行脚衣 |
| 036 寻捕 | 420／400 | 125／80 | 夹棉衣、轻脊铁剑 |
| 037 盐商 | 320／0 | 75／30 | 宽袖轻衫 |
| 038 杂货贩 | 320／0 | 75／30 | 宽袖轻衫 |
| 039 商宝震 | 470／600 | 176／145 | 空装 |
| 040 武师教头 | 420／400 | 125／80 | 短袖练衣、平刃木刀 |
| 041 马春花 | 355／300 | 75／30 | 行脚衣 |
| 042 护院武师 | 395／300 | 125／80 | 护路皮甲、护手盘刀 |
| 043 王剑杰 | 570／1000 | 40／20 | 行脚衣、竹脊练剑（演示） |
| 044 商剑鸣 | 570／1000 | 175／150 | 夹棉衣、夹背斩刀 |
| 045 王剑英 | 620／1200 | 75／30 | 交领护衣 |
| 046 商老太 | 470／600 | 175／150 | 宽袖轻衫、夹背斩刀 |
| 047 平阿四 | 320／0 | 75／30 | 细缝短褂 |
| 048 王维扬 | 670／3000 | 175／150 | 藤编护心衣、重柄断山刀 |
| 049 马行空 | 520／800 | 125／80 | 夹棉衣、藤芯长棍 |
| 050 徐铮 | 395／300 | 125／80 | 护路皮甲、宽脊砍刀 |
| 051 阎基 | 445／500 | 125／80 | 护路皮甲、宽脊砍刀 |
| 052 庄丁 | 320／0 | 75／30 | 行脚衣 |
| 053 茶花女 | 280／0 | 75／30 | 细缝短褂 |
| 054 公孙大娘 | 620／1200 | 125／80 | 交领护衣、轻尖短刀 |
| 055 红拂女 | 540／1500 | 125／80 | 贴身行衣、练手绳鞭 |
| 056 绿珠 | 550／1000 | 75／30 | 行脚衣 |
| 057 平婆婆 | 420／400 | 170／160 | 空装 |
| 058 桑轻虹 | 570／1000 | 125／80 | 贴身行衣、编革短鞭、贴踝短靴 |
| 059 李青照 | 670／3400 | 175／150 | 宽袖轻衫、银扣回环鞭 |
| 060 入画 | 335／300 | — | — |
| 061 瑞婆婆 | 395／300 | 75／30 | 宽袖轻衫 |
| 062 柳如是 | 495／700 | 75／30 | 宽袖轻衫 |
| 063 李师师 | 320／0 | 125／80 | 宽袖轻衫、柳脊剑 |
| 064 侍书 | 335／300 | 75／30 | 宽袖轻衫 |
| 065 司棋 | 180／0 | 75／30 | 宽袖轻衫 |
| 066 听琴 | 180／0 | 75／30 | 宽袖轻衫 |
| 067 唐晚词 | 570／1000 | 125／80 | 短袖练衣、方脊练刀 |
| 068 小红 | 240／0 | 75／30 | 宽袖轻衫 |
| 069 薛涛 | 550／1000 | 75／30 | 宽袖轻衫 |
| 070 聂隐娘 | 620／1200 | 125／80 | 贴身行衣、轻尖短刀、贴踝短靴 |
| 071 白衣教众 | 407／350 | 75／30 | 宽袖轻衫、包铁齐眉棍 |
| 072 王璁儿 | 570／1000 | 125／80 | 交领护衣、包铁齐眉棍 |
| 073 褚红灯 | 570／1000 | — | — |
| 074 方长老 | 570／1000 | 195／158 | 空装 |
| 075 韩长老 | 470／600 | 125／80 | 宽袖轻衫 |
| 076 黑衣教众 | 395／300 | 75／30 | 贴身行衣、包铁齐眉棍 |
| 077 红衣教众 | 420／400 | 75／30 | 行脚衣、包铁齐眉棍 |
| 078 蓝衣教众 | 395／300 | 75／30 | 短袖练衣、包铁齐眉棍 |
| 079 齐林天 | 520／800 | 75／30 | 宽袖轻衫 |
| 080 唐思儿 | 420／400 | 125／80 | 贴身行衣、包铁齐眉棍 |
| 081 余鸿儒 | 720／2600 | 175／150 | 联片战衣、包铁齐眉棍 |
| 082 十兵卫 | 645／1300 | 125／80 | 交领护衣、护手盘刀 |
| 083 大熊 | 315／300 | 75／30 | 夹棉衣 |
| 084 未知火舞 | 565／1300 | 125／80 | 宽袖轻衫 |
| 085 浪人甲 | 320／0 | 75／30 | 行脚衣、平刃木刀 |
| 086 浪人乙 | 320／0 | 75／30 | 细缝短褂 |
| 087 大口木子 | 335／300 | — | — |
| 088 花十郎 | 570／1000 | 125／80 | 行脚衣、方脊练刀 |
| 089 孙悟菜 | 500／800 | 75／30 | 贴身行衣 |
| 090 食野太郎 | 220／0 | 75／30 | 行脚衣 |
| 091 藤王丸 | 570／1000 | 165／150 | 空装 |
| 092 天津虾 | 500／800 | 125／80 | 短袖练衣 |
| 093 野比 | 220／0 | 40／20 | 行脚衣（演示） |
| 094 枳右京 | 595／1100 | 75／30 | 交领护衣、短锋练剑 |
| 095 何仲阳 | 695／3000 | 175／150 | 夹棉衣、夹背斩刀 |
| 096 采药道人 | 620／1200 | 125／80 | 贴身行衣、轻脊铁剑 |
| 097 苍月道长 | 570／1000 | 125／80 | 宽袖轻衫 |
| 098 古松道长 | 520／800 | 125／80 | 宽袖轻衫、藤芯长棍 |
| 099 谷虚道长 | 520／800 | 175／150 | 宽袖轻衫、轻脊铁剑 |
| 100 明月 | 335／300 | 75／30 | 宽袖轻衫 |
| 101 清风 | 335／300 | 75／30 | 短袖练衣、短锋练剑 |
| 102 清虚道长 | 745／3700 | 190／160 | 空装 |
| 103 烧饭道童 | 200／0 | 40／20 | 行脚衣（演示） |
| 104 桃花 | 260／0 | 75／30 | 层缝短衣 |
| 105 土匪 | 320／0 | — | — |
| 106 土匪头领 | 395／800 | — | — |
| 107 进香客 | 320／0 | 75／30 | 宽袖轻衫 |
| 108 迎客道童 | 200／0 | 125／80 | 宽袖轻衫、轻脊铁剑 |
| 109 知客道长 | 395／300 | 125／80 | 宽袖轻衫、轻脊铁剑 |
| 110 阿绣 | 485／900 | 40／20 | 夹棉衣、柳脊剑（演示） |
| 111 白瑞德 | 695／2500 | 175／150 | 夹棉衣、灯纹细剑 |
| 112 张福来 | 320／0 | 75／30 | 夹棉衣 |
| 113 欧阳千善 | 420／400 | 75／30 | 夹棉衣、短锋练剑 |
| 114 马千刚 | 475／700 | 75／30 | 夹棉衣、轻脊铁剑 |
| 115 赵千猛 | 475／700 | 75／30 | 夹棉衣 |
| 116 薛千柔 | 280／0 | 75／30 | 层缝短衣 |
| 117 史婆婆 | 570／1000 | 125／80 | 层缝短衣、折脊长剑 |
| 118 花万红 | 470／600 | 75／30 | 夹棉衣 |
| 119 封万剑 | 570／1000 | 175／150 | 夹棉衣、轻脊铁剑 |
| 120 王万轫 | 545／900 | 125／80 | 联片战衣、轻脊铁剑、扎腕护手 |
| 121 柯万锺 | 570／1000 | 75／30 | 联片战衣、厚布护腕 |
| 122 齐万翼 | 695／1500 | 75／30 | 夹棉衣、轻脊铁剑 |
| 123 雪山教头 | 420／400 | 180／155 | 空装 |
| 124 雪豹 | 420／0 | 125／80 | 空装 |
| 126 我是谁 | 1600／4000 | — | — |
| 127 东方求败 | 1972／822 | — | — |
| 128 道德和尚 | 2500／5000 | — | — |
