package com.baijin.game.core

import kotlin.random.Random

/** The approved lines and original candidate counts in docs/modules/npcs/dialogue.md. */
internal object PlatinumDialogue {
    data class ExchangeLines(val question: String, val thanks: String)

    val topics: Map<Int, List<String>> = mapOf(
        1 to listOf("客官也是来吃豆腐的？", "我的豆腐又白又嫩，客官可想尝一尝？"),
        2 to listOf("我最爱吃糖葫芦，你也爱吃吗？", "昨天捡到个亮闪闪的东西，一戴就晕头转向，真好玩。"),
        5 to listOf("奇怪，案上的肉不见了，锅还等着呢！"),
        9 to listOf("这位客官，买花吗？"),
        11 to listOf("柜上高价收货，价钱公道，老少无欺。"),
        12 to listOf("善恶只在一念之间，施主须仔细思量。", "色即是空，空即是色。"),
        13 to listOf("豆腐店掌柜做的豆腐真好吃。", "我每回去豆腐店，总要买一斤二两。"),
        17 to listOf("听说有个六芒星阵，能在不同时空之间往来。", "要打开六芒星阵，须集齐六块三角石板。"),
        19 to listOf("客官，来挑件使得顺手的兵器吧。"),
        20 to listOf("你也爱钓鱼吗？南郊鱼塘里有好多鱼。"),
        24 to listOf("人生得意须尽欢，莫使金樽空对月。"),
        26 to listOf("行走江湖，身上总该备些伤药吧？"),
        27 to listOf("又大又甜的糖葫芦，来一串吧！"),
        28 to listOf("顾先生说过，寸金难买寸光阴。", "顾先生真有学问，光毛笔就有一大堆，我昨天还捡到一支。", "人之初，性本善……上大人，孔乙己……后头是什么来着？"),
        29 to listOf("这位客官，想做身衣裳吗？"),
        30 to listOf("老花镜找不着了，活计都做不了啦。"),
        34 to listOf("嘿，少了我胡屠户，你们就只好吃混毛猪啦！"),
        35 to listOf("客官进来喝杯茶，歇歇脚吧！", "想来点什么？别看店小，吃食可不少。"),
        37 to listOf("那些官吏个个贪钱，几个小钱便能让他们服服帖帖。"),
        38 to listOf("居家过日子，要不要买些杂货？"),
        47 to listOf("都是那个贼人把我害成这样，我一直记得他！", "我家小爷那书少了两页，难怪看不懂。那两页就在贼人身上。"),
        53 to listOf("正宗的十八学士茶花，只有我们大理才有。"),
        64 to listOf("我家主人好学问，那日吟的《清心普善咒》，字字都深得很。", "可惜当时没带纸笔，没能把那篇《清心普善咒》记下来。"),
        65 to listOf("我家尊主武艺精深，文采也了得。", "我们四姐妹从小跟着尊主，一直形影不离。"),
        68 to listOf("公子往日常吟「小红低唱我吹萧」，如今萧在，人却不在了。", "这里的人待我都好，可是我……"),
        86 to listOf("来了这么些天，还没见着花讽院主。莫非我带的礼物太少了？"),
        90 to listOf("为了吃，我一整天都在忙。", "我一顿能吃十个包子，够不够去争个吃包子的纪录？", "师父总不让我吃饱，嘿嘿，我偷偷拿了他的……"),
        112 to listOf("天冷，喝碗酥油茶暖暖身子吧。"),
        124 to listOf("&\$\$^&^^(^("),
        125 to listOf("小兔崽子儿，我看你是不想活了。"),
    )

    val exchanges: Map<Int, ExchangeLines> = mapOf(
        2 to ExchangeLines("太好了！拿糖葫芦换这副眼镜，好不好？", "你给我的糖葫芦真好吃！"),
        5 to ExchangeLines("我拿祖传菜刀换你一份猪肉，换吗？", "多谢！我家这把祖传刀还顺手吧？"),
        13 to ExchangeLines("正好！可愿把你的白玉豆腐给我吃？", "嘻嘻，这件衣裳穿上好看吧？"),
        20 to ExchangeLines("客官身上的鲤鱼可愿给我？", "前日我钓上一把旧剑，留着也无用，送给客官了。"),
        30 to ExchangeLines("你手头的老花镜可肯给老裁缝顶用？", "多谢，这件精制布衣便送你穿吧。"),
        37 to ExchangeLines("我钻研炼丹多年，可否把你的海外仙丹给我研究？", "大恩难报。这件金锁子甲是赵云遗物，便送给你了。"),
        47 to ExchangeLines("这两页纸眼熟得很，能给我看看吗？", "你看，补上这两页便是一本全书了！"),
        64 to ExchangeLines("你有毛笔？太好了，借我一用好吗？", "我还记得清楚，这就默写一册给你。"),
        68 to ExchangeLines("这支白玉萧是公子的旧物，可愿留给我作个纪念？", "门主送我的这把红拂，我无意学武，便送给你了。"),
        90 to ExchangeLines("包子！把包子给我，这册书便跟你换。", "呵呵，你的包子真好吃！"),
    )

    val common = listOf(
        "{name}睁大眼睛望着你，显然不知道你在说什么。",
        "{name}打了个哈哈，今天的天气真是，哈哈。",
        "{name}看了你一眼，又转身忙自己的事情去了。",
        "「没看到我在忙吗，你还是找别人 CHAT 去吧。」",
        "「我什么也不知道，就算知道也不说，打死你我也不说。」",
    )

    fun opening(number: Int, name: String, random: Random): String =
        topics[number]?.random(random) ?: common.random(random).replace("{name}", name)
}
