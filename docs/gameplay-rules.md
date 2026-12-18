# 玩法模块索引

在下表查找各玩法的细则、数值试算和待定规则。开局、中期和终局按角色在游戏内的进度划分，数值根据实玩调整。[玩法范围](gameplay.md) · [验收规则](acceptance.md)

[白金版 NPC 接入清单](modules/npcs/platinum-interactions.md#原版互动接入清单) · [127 份原档与善恶](reference/npc-battle-register.md) · [三类委托目标](reference/npc-commissions.md) · [联合验收](acceptance.md#白金版-npc-互动复核) · [F1～F8 八项细则](modules/npcs/platinum-interactions.md#白金版八项细则) · [G1～G9 九项细则](modules/npcs/platinum-interactions.md#白金版九项补充) · [十八人课表、五册原书与打坐](modules/npcs/platinum-learning.md)

玩法设计借鉴文曲星掌机版的修炼、生活状态和角色选择。正式门派采用已确认的太极、八卦、雪山、花间、尹贺、红莲、逍遥七派，另保留散人；成长规则和数值按本作决策设计，地图、人物、任务、事件与文案按各自确认方案制作。七派名单不自动决定其他原版内容的采用范围。[师承与路线决策](adr/0009-separate-sect-membership-and-learning-paths.md) · [掌机版玩家攻略](https://zhidao.baidu.com/question/2451865.html?qbl=relate_question_5) · [原版开发参与者访谈](https://www.jiemian.com/article/1144843.html)

**规则版本。** 本轮授艺、识字、原书身份和内力规则采用[白金版细则](modules/npcs/platinum-learning.md)。六派普通请教、追缉生成、属性载入、吸血、反馈、战果、自练及修习条件按[G1～G9](modules/npcs/platinum-interactions.md#白金版九项补充)及[联合验收](acceptance.md#白金版九项调整验收)核对。旧成长、修炼及路线决策中涉及指点、自立入口和旧计算式的部分仅用于核查历史。游戏仍用内容版本 5。

## 玩法模块

| 模块 | 规则和数值 | 验收 |
| --- | --- | --- |
| [角色与补给](modules/character.md) | 四维、[相貌](modules/character.md#相貌)、游戏时间、食物、饮水与自然恢复 | [验收](modules/character.md#验收场景) |
| [任务与经济](modules/quests/README.md) | 委托、发奖、差事、任务设计与报酬 | [验收](modules/quests/README.md#验收场景) |
| [武学成长](modules/martial-arts.md) | [师承与七派、散人规则](modules/martial-arts.md#门派身份师承与公共成长)、[九项基本功](modules/martial-arts.md#棍杖基本功接入)、请教、[自练](modules/martial-arts.md#白金版自练)、[修习条件](modules/character.md#修习与补给)、运用与进阶招式；[原两派试算](modules/martial-arts.md#两条门派路线)待替换 | [验收](modules/martial-arts.md#验收场景) |
| [战斗](modules/combat.md) | [文字战斗页面](modules/combat.md#战斗页面)、回合、[通用攻击与防守底座](modules/combat.md#通用攻击与防守底座)、[通用加力与吸气](modules/combat.md#通用加力与吸气)、[通用暴击基础](modules/combat.md#通用暴击基础)、[通用逃跑](modules/combat.md#通用逃跑)、[条件加力与多击](modules/combat.md#其余17招的条件加力与多击规则)、[17招作用定位](modules/combat.md#其余17招的作用定位)、[失败惩罚与分支取舍](modules/combat.md#失败惩罚与分支取舍)、[三环普通判定与三击](modules/combat.md#三环套月的普通判定与三击结构)、[三环逐击威力与修正](modules/combat.md#三环套月逐击威力模型与专属修正)、[三环首轮倍率与费用](modules/combat.md#三环套月首轮倍率与内力费)、[刀影掌类别与两击](modules/combat.md#八卦刀影掌的类别读取与两击结构)、[刀影掌威力与修正](modules/combat.md#八卦刀影掌逐击威力模型与专属修正)、[刀影掌首轮倍率与费用](modules/combat.md#八卦刀影掌首轮倍率与内力费)、[雪花普通判定与六击](modules/combat.md#雪花六出的普通判定与六击结构)、[雪花逐击威力与修正](modules/combat.md#雪花六出逐击威力模型与专属修正)、[雪花首轮倍率与费用](modules/combat.md#雪花六出首轮倍率与内力费)、[柳浪类别与三击](modules/combat.md#柳浪闻莺的类别读取与三击结构)、[柳浪逐击威力与修正](modules/combat.md#柳浪闻莺逐击威力模型与专属修正)、[柳浪首轮倍率与费用](modules/combat.md#柳浪闻莺首轮倍率与内力费)、[旋风普通判定与三击](modules/combat.md#旋风三连斩的普通判定与三击结构)、[旋风逐击威力与末击渠道](modules/combat.md#旋风三连斩逐击威力模型与末击招架渠道)、[旋风逐击概率修正](modules/combat.md#旋风三连斩逐击命中招架与暴击修正)、[旋风首轮倍率与费用](modules/combat.md#旋风三连斩首轮倍率与内力费)、[迎风普通判定单击与起手](modules/combat.md#迎风一刀斩的普通判定单击与起手结构)、[迎风单击威力与低命中渠道](modules/combat.md#迎风一刀斩单击威力模型与低命中渠道)、[迎风概率修正](modules/combat.md#迎风一刀斩命中招架与暴击修正)、[迎风首轮倍率与费用](modules/combat.md#迎风一刀斩首轮倍率与内力费)、[流星单击与普通判定](modules/combat.md#流星飞掷的单击与普通判定)、[流星本击读取与专属修正](modules/combat.md#流星本击的武器功法读取与专属修正)、[流星实际离手与本次应对](modules/combat.md#流星实际出手的离手与本次应对装备)、[流星原件保留与后续取回](modules/combat.md#流星原件保留与后续取回资格)、[流星未取回可用与持有](modules/combat.md#流星未取回原件的可用与持有统计)、[流星战斗内主动取回](modules/combat.md#流星战斗中主动取回路径)、[流星取回终点与动作性质](modules/combat.md#流星战斗内取回的终点与动作性质)、[流星取回行动费用与预选奖励](modules/combat.md#流星取回行动费用与预选奖励)、[流星取回武器位运用与资源资格](modules/combat.md#流星取回的武器位运用与资源资格)、[玩家流星收招](modules/combat.md#玩家流星收招的触发限制与解除)、[玩家收招场终与同场恢复](modules/combat.md#玩家流星收招的场终与同场恢复)、[玩家存活场终返还](modules/combat.md#玩家流星原件的存活场终返还)、[玩家同场再施与未取回限制](modules/combat.md#玩家流星同场再施与未取回限制)、[流星首轮数值](modules/combat.md#流星首轮内力费与单击威力)、[流星NPC开放范围](modules/combat.md#流星的npc开放范围)、[NPC流星操作政策](modules/combat.md#npc流星的取回入口收招触发与未取回限制)、[NPC取回终点与动作性质](modules/combat.md#npc流星取回的终点与动作性质)、[NPC取回行动与资源成本](modules/combat.md#npc流星取回的行动与资源成本)、[NPC取回武器位与运用资格](modules/combat.md#npc流星取回的武器位与运用资格)、[NPC收招限制与解除](modules/combat.md#npc流星收招的限制与解除)、[NPC收招场终与同场恢复](modules/combat.md#npc流星收招的场终与同场恢复)、[NPC同场再施许可](modules/combat.md#npc流星的同场再施许可)、[NPC同场次数配额](modules/combat.md#npc流星的同场次数配额)、[NPC存活场终返还入口](modules/combat.md#npc流星原件的存活场终自动返还入口)、[NPC存活场终返还结果与资源](modules/combat.md#npc流星存活场终返还的结果与资源)、[NPC被杀未回原件的玩家获得入口](modules/combat.md#npc被杀时未回流星原件的玩家获得入口)、[NPC被杀原件的取得概率与结果](modules/combat.md#npc被杀未回流星原件的取得概率与结果)、[NPC被杀原件的直接入包结算](modules/combat.md#npc被杀未回流星原件的直接入包结算)、[NPC跨场武器与开场装配](modules/combat.md#存活npc跨场武器持有与开场装配)、[NPC开场装配流程与成本](modules/combat.md#存活npc开场装配的流程与成本)、[NPC跨场资源模型](modules/combat.md#存活npc跨场气血内力与伤势模型)、[NPC恢复流程与成本](modules/combat.md#存活npc跨场资源恢复的流程与成本)、[落英缴械与归属](modules/combat.md#落英缤纷的缴械与兵器归属)、[落英费用与伤害](modules/combat.md#落英缤纷首轮费用与伤害)、[四种控制字段](modules/combat.md#四种控制的作用字段)、[神倒单击与触发](modules/combat.md#神倒鬼跌的单击与跌倒触发)、[神倒首轮数值](modules/combat.md#神倒鬼跌首轮费用威力与跌倒幅度)、[跌倒自然时限与重施](modules/combat.md#跌倒自然时限与同招重施)、[跌倒受击与主动解除](modules/combat.md#跌倒受击与主动解除)、[跌倒切换与武器维持](modules/combat.md#跌倒在切换与武器变化后的维持)、[跌倒抗性与场终清理](modules/combat.md#跌倒抗性与场终清理)、[跌倒共存关系](modules/combat.md#跌倒与其他状态的共存)、[非伤害基础规则](modules/combat.md#非伤害强化与牵制的基础规则)、[两版化掌费用与范围](modules/combat.md#两版化掌首轮费用与适用范围)、[两版化掌计算阶段](modules/combat.md#两版化掌增幅计算阶段)、[两版化掌自然时限](modules/combat.md#两版化掌自然时限)、[两版化掌倍率](modules/combat.md#两版化掌单份倍率)、[两版化掌同版重施](modules/combat.md#两版化掌同招份数与重施)、[两版化掌互斥替换](modules/combat.md#两版化掌互斥与跨版替换)、[两版化掌余额维持](modules/combat.md#两版化掌持续费用与余额维持)、[两版化掌受击与主动解除](modules/combat.md#两版化掌受击与主动解除)、[两版化掌运用与武器维持](modules/combat.md#两版化掌运用与武器维持)、[两版化掌实际场终](modules/combat.md#两版化掌实际场终清理)、[两版化掌同场恢复](modules/combat.md#两版化掌同场恢复)、[两版化掌与持有者所受烟幕](modules/combat.md#两版化掌与烟幕的共存)、[两版化掌与对手所受烟幕](modules/combat.md#两版化掌与对手所受烟幕的共存)、[两版化掌持有者受控](modules/combat.md#两版化掌与持有者所受控制的共存)、[两版化掌与对手防守覆盖](modules/combat.md#两版化掌与对手防守覆盖的共存)、[两版化掌与对手进攻增益奖励](modules/combat.md#两版化掌与对手进攻增益奖励的共存)、[化掌与对手凌波覆盖](modules/combat.md#两版化掌与对手凌波覆盖的共存)、[连字与对手防守覆盖](modules/combat.md#连字与对手防守覆盖的共存)、[连字与对手凌波覆盖](modules/combat.md#连字与对手凌波覆盖的共存)、[连字与对手进攻增益奖励](modules/combat.md#连字与对手进攻增益奖励的共存)、[化掌与对手同招覆盖奖励](modules/combat.md#两版化掌与对手同招覆盖奖励的共存)、[连字与对手同招覆盖奖励](modules/combat.md#连字与对手同招覆盖奖励的共存)、[自身凌波六项双份配对](modules/combat.md#连字及两版化掌与自身凌波的双份共存)、[自身凌波覆盖与待用奖的三份共存](modules/combat.md#连字及两版化掌与自身凌波覆盖和待用奖的共存)、[影与凌波旧奖占位](modules/combat.md#影与凌波首次闪避的旧奖励占位)、[连字费用与单份招架增幅](modules/combat.md#连字诀首轮费用与单份招架增幅)、[连字自然时限与重施](modules/combat.md#连字自然时限与同招重施)、[连字受击与主动解除](modules/combat.md#连字受击与主动解除)、[连字运用与武器维持](modules/combat.md#连字运用与武器维持)、[连字持续费用与实际场终](modules/combat.md#连字持续费用与实际场终)、[连字同场恢复](modules/combat.md#连字同场恢复)、[连字烟幕共存](modules/combat.md#连字与烟幕的共存)、[连字与自身受控](modules/combat.md#连字与持有者所受控制的共存)、[连字与对手三牵制](modules/combat.md#连字与对手所受三牵制的共存)、[强化与对手所受控制](modules/combat.md#连字及两版化掌与对手所受控制的共存)、[乱环费用与单份效果](modules/combat.md#乱环诀首轮费用与单份效果)、[乱环自然时限与重施](modules/combat.md#乱环自然时限与同招重施)、[乱环受击与主动解除](modules/combat.md#乱环受击与主动解除)、[乱环切换与武器维持](modules/combat.md#乱环在切换与武器变化后的维持)、[乱环抗性与费用余额维持](modules/combat.md#乱环抗性与费用余额维持)、[乱环场终清理与同场恢复](modules/combat.md#乱环场终清理与同场恢复)、[乱环共存配对](modules/combat.md#乱环与烟幕及自身增益奖励的共存)、[乱环烟幕共同威力与柔缠配对](modules/combat.md#乱环烟幕共同威力与柔劲缠字配对)、[阴阳柔劲费用与幅度](modules/combat.md#阴阳柔劲首轮费用与单份幅度)、[柔劲自然时限与重施](modules/combat.md#柔劲自然时限与同招重施)、[柔劲受击与主动解除](modules/combat.md#柔劲受击与主动解除)、[柔劲切换与武器维持](modules/combat.md#柔劲在切换与武器变化后的维持)、[柔劲抗性与余额维持](modules/combat.md#柔劲抗性与费用余额维持)、[柔劲场终与同场恢复](modules/combat.md#柔劲场终清理与同场恢复)、[后来刚劲与柔缠配对](modules/combat.md#后来刚劲对旧柔劲的影响与柔缠配对)、[阴阳刚劲普通判定与单击](modules/combat.md#阴阳刚劲普通判定与单击)、[阴阳刚劲首轮数值](modules/combat.md#阴阳刚劲首轮费用与单击威力)、[柔劲烟幕及自身增益奖励配对](modules/combat.md#柔劲与烟幕及自身增益奖励的共存)、[缠字费用与单份命中减益](modules/combat.md#缠字诀首轮费用与单份命中减益)、[缠字自然时限与重施](modules/combat.md#缠字自然时限与同招重施)、[缠字受击与主动解除](modules/combat.md#缠字受击与主动解除)、[缠字切换与武器维持](modules/combat.md#缠字在切换与武器变化后的维持)、[缠字抗性与余额维持](modules/combat.md#缠字抗性与费用余额维持)、[缠字场终与同场恢复](modules/combat.md#缠字场终清理与同场恢复)、[缠字烟幕与已定增益奖励配对](modules/combat.md#缠字与烟幕及已定自身增益奖励的共存)、[挤震内功对抗](modules/combat.md#挤字诀与震字诀的内功对抗)、[独立概率与零目标](modules/combat.md#内功对抗概率与零内力目标)、[挤震首轮数值](modules/combat.md#挤字诀与震字诀首轮数值)、命中闪避、招架伤害、伤势和战败 | [验收](modules/combat.md#验收场景) |
| [物品与装备](modules/items.md) | 背包、[73 种装备的属性与取得](modules/equipment.md)、[商贩与货单](modules/items.md#交易)、[本人战斗钱物](modules/combat.md#各类场次与战后结算)、普通掉落与任务必掉 | [验收](modules/items.md#验收场景) |
| [探索与剧情](modules/world.md) | [NPC 人物索引](modules/npcs.md)、区域开放、换物、秘笈、六派信物和结局 | [验收](modules/world.md#验收场景) |

## 角色成长与吃喝

[角色成长与吃喝](modules/character.md#角色成长与吃喝)

## 委托与经济

[委托与经济](modules/quests/README.md#委托与经济)

### 任务必需掉落

[任务必需掉落](modules/items.md#任务必需掉落)

### 任务并行与交付

[任务并行与交付](modules/quests/README.md#任务并行与交付)

### 任务派发与结算

[任务派发与结算](modules/quests/design.md)

## 武学与修炼

[武学与修炼](modules/martial-arts.md#武学与修炼)

## 气血、内力、受伤与疗伤

[气血、内力、受伤与疗伤](modules/combat.md#气血内力受伤与疗伤) · [运功疗伤首轮数值与单次结算](modules/combat.md#运功疗伤首轮数值与单次结算) · [运功疗伤的探索入口与单次操作](modules/combat.md#运功疗伤的探索入口与单次操作)

## 战斗与装备

[战斗与装备](modules/combat.md#战斗规则)

### 普通掉落

[普通掉落](modules/items.md#普通掉落)

### 武器、护具与背包

[武器、护具与背包](modules/items.md#武器护具与背包)

### 战败处置

[战败处置](modules/combat.md#战败处置)

## 多区域探索与支线

[多区域探索与支线](modules/world.md#多区域探索与支线)

### 物品交换

[物品交换](modules/world.md#物品交换)

### 隐藏秘笈

[隐藏秘笈](modules/world.md#隐藏秘笈)

### 六派信物

[六派信物](modules/world.md#六派信物)

## 声望、通缉与结局

[声望、通缉与结局](modules/world.md#声望通缉与结局)

## 配置与完整验收

- 数值配置与平衡试算见对应章节。[武器与护具](modules/items.md#武器与护具) · [普通掉落权重](modules/items.md#普通掉落权重) · [任务奖励](modules/quests/rewards.md#任务奖励)
- 任务的对话入口、目标与交付流程见 [任务设计](modules/quests/design.md)。
- 所有初始样例值、武学门槛、时间间隔、物品价格、掉落权重、声望变化和任务奖励由内容配置提供，按实际玩法检验合法范围与引用。掉落表可包含空结果。
- 完整验收以同一版本覆盖开局、门派成长、探索、支线和终局。从建角到主线通关沿用同一份存档，并分别验证两条门派路线、各项任务交付和读档续玩。
- 任务派发与结算、购买、食用、学习、战斗回合和领取战利品均以完整状态提交。文档中的验收场景可分别用于规则测试和真机验收。[模块边界与架构](architecture.md) · [验收规则](acceptance.md)
