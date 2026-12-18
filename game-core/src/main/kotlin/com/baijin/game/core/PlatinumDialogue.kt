package com.baijin.game.core

import kotlin.random.Random

/** The approved lines and original candidate counts in docs/modules/npcs/dialogue.md. */
internal object PlatinumDialogue {
    const val COMMISSION_DONE = "你完成了任务，去顾炎武处领赏吧！"

    data class ExchangeLines(val question: String, val thanks: String)

    val topics: Map<Int, List<String>> = mapOf(
        1 to listOf("这位客官也是来吃豆腐的么？", "我的豆腐又白又嫩，你不想尝尝？"),
        2 to listOf(
            "我最爱吃糖葫芦了，你喜欢吃吗？",
            "嘻嘻，昨天捡到个亮闪闪的东西，戴上去晕头转向，真好玩。",
        ),
        5 to listOf("真奇怪，我条案上的肉不见了，真是急人！"),
        9 to listOf("客官买花吗？"),
        11 to listOf("高价收购，价格公道，童叟无欺。"),
        12 to listOf("善恶常在一念之间，施主要好生把握。", "色即是空，空即是色。"),
        13 to listOf("豆腐店掌柜的豆腐真好吃。", "每次去豆腐店，总要买上一斤二两。"),
        17 to listOf("听说有一个六芒星阵，可以任意转换时空。", "打开六芒星阵，需要六块三角石板。"),
        19 to listOf("挑件趁手的兵器吧。"),
        20 to listOf("你也喜欢钓鱼吗，南郊有个鱼塘，里面有好多鱼呀！"),
        24 to listOf("人生得意须尽欢，莫使金樽空对月。"),
        26 to listOf("终日在江湖上混，身边总要备些伤药吧。"),
        27 to listOf("又大又甜的糖葫芦呦。"),
        28 to listOf(
            "顾先生说过，寸金难买寸光阴呦。",
            "顾先生真有学问，光毛笔就一大堆，我昨天还捡了一支。",
            "人之初性本善……上大人孔已己……下面是……",
        ),
        29 to listOf("这位客官，想做身衣服吗？"),
        30 to listOf("真是不巧，我的老花镜不见了，现在什么都做不了……唉！"),
        34 to listOf("嘿嘿，没了我胡屠户，就只能吃混毛猪。"),
        35 to listOf("这位客官进来喝杯茶歇歇腿吧！", "客官想来点什么，别看我们店小，东西可不少！"),
        37 to listOf("这些官没一个不贪的，几个小钱就能让他们比孙子还听话！"),
        38 to listOf("居家过日子，买点杂货？"),
        47 to listOf(
            "都是那个贼人，把我害成这个样子，我……我一直记得他！",
            "我家小爷的书缺了两页，所以总是说瞧不懂，那两页就在那贼人身上。",
        ),
        53 to listOf("正宗的十八学士茶花，只有我们大理才有。"),
        64 to listOf(
            "我家主人真是学识渊博，那天她吟诵的清心普善咒真是博大精深。",
            "真可惜，当时没有纸笔，没办法将那篇清心普善咒记录下来。",
        ),
        65 to listOf("我门尊主不但武功精深，文采更是不凡。", "我们四姐妹从小就跟随尊主，一直行影不离。"),
        68 to listOf("以前公子常吟诵「小红低唱我吹萧」，如今萧在人无，唉！", "这里大家都对我很好，可是我……"),
        86 to listOf("唉！来了这么多天也没能见到花讽院主，你说是不是我带的礼物太少了？"),
        90 to listOf(
            "为了吃，为了吃，一天都在忙。",
            "我一顿能吃10个包子，是不是该申请急你死记录？",
            "师傅总是不给我吃饱，嘻嘻……我偷了他的……",
        ),
        112 to listOf("天气寒冷，喝碗酥油茶暖暖身子吧。"),
        124 to listOf("&\$\$^&^^(^("),
        125 to listOf("小兔崽子儿，我看你是不想活了。"),
    )

    val exchanges: Map<Int, ExchangeLines> = mapOf(
        2 to ExchangeLines("太棒了，你用糖葫芦跟我换了吧！", "你给我的糖葫芦真好吃。"),
        5 to ExchangeLines("我用这把祖传的宝刀换你身上的猪肉，你换吗？", "真是谢谢你啊，我的祖传宝刀还好用吗？"),
        13 to ExchangeLines("太好了，我可以吃你的豆腐吗？", "嘻嘻，穿上很漂亮吧。"),
        20 to ExchangeLines(
            "这位客官身上的鱼可以送给小人吗？",
            "我前天钓鱼钓上来一把破剑，留着也是无用，就送给客官了！",
        ),
        30 to ExchangeLines(
            "你身上的老花镜反正也用不到，送给他吗？",
            "太感谢了，看你也是穷小子，这件精制布衣就送给你了！",
        ),
        37 to ExchangeLines(
            "老夫一生致力于炼丹，你身上的仙丹可否让我研究研究！",
            "大恩不言谢，这件【金锁子甲】乃赵云遗物，老夫就送给你了！",
        ),
        47 to ExchangeLines("你身上这两页纸好眼熟，能给我看看吗？", "你看，加上这两页，就是一本书了！"),
        64 to ExchangeLines("你有笔，太好了，借我用一下吧！", "我现在还记得清清楚楚，现在就默写下来给你。"),
        68 to ExchangeLines(
            "你身上的白玉萧是我家公子以前身上之物，可否送给我以作纪念？",
            "门主送给我一把【红拂】，我无意学武，就送给你了！",
        ),
        90 to ExchangeLines(
            "包子！我最爱吃的包子！不管那么多了，你给我包子，我就用这本书跟你换了！",
            "你的包子真好吃，呵呵！",
        ),
    )

    val common = listOf(
        "{name}睁大眼睛望着你，显然不知道你在说什么。",
        "{name}打了个哈哈：今天的天气真是，哈哈。",
        "{name}看了你一眼，又转身忙自己的事情去了。",
        "「没看到我在忙吗，你还是找别人 CHAT 去吧。」",
        "「我什么也不知道，就算知道也不说，打死你我也不说。」",
    )

    fun opening(number: Int, name: String, random: Random): String =
        topics[number]?.random(random) ?: common.random(random).replace("{name}", name)
}
