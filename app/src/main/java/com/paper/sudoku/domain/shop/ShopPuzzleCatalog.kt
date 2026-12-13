package com.paper.sudoku.domain.shop

import com.paper.sudoku.domain.model.Difficulty

/**
 * The handpicked Puzzle Shop collection.
 *
 * Every board here was precomputed and independently verified offline:
 * legal 9x9 givens, one solution, and a documented logical solving path
 * through the app's own hint techniques. The technique tags below list
 * only the advanced techniques used on that verified path, so a tag is
 * always backed by solving evidence rather than a hunch.
 *
 * Boards are stored verbatim and never regenerated at runtime.
 */
object ShopPuzzleCatalog {

    val all: List<ShopPuzzle> = listOf(
        ShopPuzzle(
            id = "shop_01_the_cartographer_s_knot",
            title = "The Cartographer's Knot",
            difficulty = Difficulty.DIABOLICAL,
            description = "Hidden Triple, Pointing Triple and Box-Line Reduction are all needed to finish the page. One careful elimination opens the rest.",
            grid = "003060000080200300059014000000000001500007680007030095000920030091056004000000000",
            solution = "173869542684275319259314768936582471512497683847631295465928137391756824728143956",
            techniques = listOf(ShopTechnique.HIDDEN_TRIPLE, ShopTechnique.POINTING_TRIPLE, ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 63
        ),
        ShopPuzzle(
            id = "shop_02_paper_lanterns",
            title = "Paper Lanterns",
            difficulty = Difficulty.DIABOLICAL,
            description = "Hidden Triple and Box-Line Reduction carry this board past every simpler step. Nothing here is guessed; every step is earned.",
            grid = "000002000000700190000040003530100600400000800801600200100000060200080015705000400",
            solution = "358912746642753198917846523539128674426579831871634259184295367263487915795361482",
            techniques = listOf(ShopTechnique.HIDDEN_TRIPLE, ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 90
        ),
        ShopPuzzle(
            id = "shop_03_the_quiet_ledger",
            title = "The Quiet Ledger",
            difficulty = Difficulty.DIABOLICAL,
            description = "Hidden Triple and Pointing Triple carry this board past every simpler step. The easy openings run out early.",
            grid = "700100028630000000000060405000500280000900000000020056009003001010280000840000000",
            solution = "754139628632845917981762435163574289528916743497328156279453861316287594845691372",
            techniques = listOf(ShopTechnique.HIDDEN_TRIPLE, ShopTechnique.POINTING_TRIPLE),
            complexity = 85
        ),
        ShopPuzzle(
            id = "shop_04_margin_notes",
            title = "Margin Notes",
            difficulty = Difficulty.DIABOLICAL,
            description = "Hidden Triple and Naked Triple carry this board past every simpler step. Read the candidates, not the clock.",
            grid = "001043006000000075005906000000000000200000700008000951700800400000210000169000000",
            solution = "871543296946182375325976184517398642294651738638724951752869413483217569169435827",
            techniques = listOf(ShopTechnique.HIDDEN_TRIPLE, ShopTechnique.NAKED_TRIPLE),
            complexity = 67
        ),
        ShopPuzzle(
            id = "shop_05_three_in_a_row",
            title = "Three in a Row",
            difficulty = Difficulty.DIABOLICAL,
            description = "Pointing Triple and Box-Line Reduction carry this board past every simpler step. A patient solve pays off at the end.",
            grid = "080000000000009500700605902500000027000020000160807000200000600410000053000430070",
            solution = "985214736621379584734685912548963127397521468162847395273158649416792853859436271",
            techniques = listOf(ShopTechnique.POINTING_TRIPLE, ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 68
        ),
        ShopPuzzle(
            id = "shop_06_the_long_gallery",
            title = "The Long Gallery",
            difficulty = Difficulty.DIABOLICAL,
            description = "Pointing Triple and Box-Line Reduction carry this board past every simpler step. The crowded boxes hide the cleanest logic.",
            grid = "439000005000005060005010090007209000004500700006000580572003600090150800000002000",
            solution = "439826175781395264265417398857239416914568732326741589572983641693154827148672953",
            techniques = listOf(ShopTechnique.POINTING_TRIPLE, ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 59
        ),
        ShopPuzzle(
            id = "shop_07_folded_corners",
            title = "Folded Corners",
            difficulty = Difficulty.DIABOLICAL,
            description = "Naked Triple and Box-Line Reduction carry this board past every simpler step. Start where the pencil marks are thickest.",
            grid = "020000003000076000006800000090485000600000005050600100300500064008000009960240510",
            solution = "729154683485376921136829457291485376673912845854637192312598764548761239967243518",
            techniques = listOf(ShopTechnique.NAKED_TRIPLE, ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 74
        ),
        ShopPuzzle(
            id = "shop_08_the_linen_press",
            title = "The Linen Press",
            difficulty = Difficulty.DIABOLICAL,
            description = "Naked Triple and Box-Line Reduction carry this board past every simpler step. A calm page with a stubborn centre.",
            grid = "601300009002000600009000025000029000800030007000000400040100000500246030030000150",
            solution = "651372849382495671479861325164729583895634217723518496948153762517246938236987154",
            techniques = listOf(ShopTechnique.NAKED_TRIPLE, ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 75
        ),
        ShopPuzzle(
            id = "shop_09_salt_and_pepper",
            title = "Salt and Pepper",
            difficulty = Difficulty.HARD,
            description = "Naked Triple is the turning point on this deceptively calm page. The centre looks open, but the edges decide.",
            grid = "000632000500001060093080100000009000169000000807160590200000400030007010001800002",
            solution = "418632759572491368693785124345279681169358247827164593286913475934527816751846932",
            techniques = listOf(ShopTechnique.NAKED_TRIPLE),
            complexity = 62
        ),
        ShopPuzzle(
            id = "shop_10_the_night_cartographer",
            title = "The Night Cartographer",
            difficulty = Difficulty.DIABOLICAL,
            description = "Hidden Triple and Box-Line Reduction carry this board past every simpler step. Trust the box before the row.",
            grid = "009010007007506028040030000060009005805060000000700860300002081000000700000800900",
            solution = "629418357137596428548237619462389175875164293913725864394672581281953746756841932",
            techniques = listOf(ShopTechnique.HIDDEN_TRIPLE, ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 62
        ),
        ShopPuzzle(
            id = "shop_11_the_brass_compass",
            title = "The Brass Compass",
            difficulty = Difficulty.DIABOLICAL,
            description = "Hidden Triple and Box-Line Reduction carry this board past every simpler step. Every elimination earns its place.",
            grid = "002000000180000003004600000000001007000000698070900430003000705000047080260080004",
            solution = "752438169186729543394615872439861257521374698678952431843196725915247386267583914",
            techniques = listOf(ShopTechnique.HIDDEN_TRIPLE, ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 59
        ),
        ShopPuzzle(
            id = "shop_12_the_paper_tiger",
            title = "The Paper Tiger",
            difficulty = Difficulty.HARD,
            description = "Box-Line Reduction is the turning point on this deceptively calm page. The last few cells take the longest.",
            grid = "060507004000083000500060078010700800804090001630000000000010000900006000400200609",
            solution = "368527194147983265592164378219735846874692531635841927786319452921456783453278619",
            techniques = listOf(ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 68
        ),
        ShopPuzzle(
            id = "shop_13_sea_glass",
            title = "Sea Glass",
            difficulty = Difficulty.HARD,
            description = "Box-Line Reduction is the turning point on this deceptively calm page. Look twice before placing anything.",
            grid = "000015200500000000000270036007040009830000000050100063009007082000400010000900000",
            solution = "793615248526834197481279536617543829832796451954128763149357682378462915265981374",
            techniques = listOf(ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 63
        ),
        ShopPuzzle(
            id = "shop_14_the_archivist",
            title = "The Archivist",
            difficulty = Difficulty.DIABOLICAL,
            description = "Hidden Triple is the turning point on this deceptively calm page. A small deduction with a long reach.",
            grid = "560000003900000010000700020005004000670580001090000630100009000000006104000300080",
            solution = "567192843923648517481735926315964278672583491894217635158479362739826154246351789",
            techniques = listOf(ShopTechnique.HIDDEN_TRIPLE),
            complexity = 99
        ),
        ShopPuzzle(
            id = "shop_15_the_understudy",
            title = "The Understudy",
            difficulty = Difficulty.HARD,
            description = "Box-Line Reduction is the turning point on this deceptively calm page. The corners hold the first clue.",
            grid = "908000004000050107001300800304006980020100000000000000100060000000070030296080700",
            solution = "958617324432859167761342859314726985529138476687495213173264598845971632296583741",
            techniques = listOf(ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 63
        ),
        ShopPuzzle(
            id = "shop_16_the_clockmaker",
            title = "The Clockmaker",
            difficulty = Difficulty.HARD,
            description = "Box-Line Reduction is the turning point on this deceptively calm page. A tidy page that refuses to be rushed.",
            grid = "000000274200060050000002093500000000060105900090020430070951006000000540005703000",
            solution = "156839274239467158847512693582394761364175982791628435478951326913286547625743819",
            techniques = listOf(ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 59
        ),
        ShopPuzzle(
            id = "shop_17_the_orchard_gate",
            title = "The Orchard Gate",
            difficulty = Difficulty.HARD,
            description = "Pointing Triple is the turning point on this deceptively calm page. Follow the line until the box gives way.",
            grid = "000740000709080006000000053060000010002304000000027035010070000500000090003200001",
            solution = "135746829729583146684192753367859412952314687841627935218975364576431298493268571",
            techniques = listOf(ShopTechnique.POINTING_TRIPLE),
            complexity = 71
        ),
        ShopPuzzle(
            id = "shop_18_the_cartwheel",
            title = "The Cartwheel",
            difficulty = Difficulty.DIABOLICAL,
            description = "Hidden Triple is the turning point on this deceptively calm page. The grid rewards a second pass.",
            grid = "000400000047206005000000027050080900030100000062000008100300800000060000005890032",
            solution = "329475681847216395516938427451682973738159264962743518194327856283561749675894132",
            techniques = listOf(ShopTechnique.HIDDEN_TRIPLE),
            complexity = 76
        ),
        ShopPuzzle(
            id = "shop_19_the_ferryman",
            title = "The Ferryman",
            difficulty = Difficulty.DIABOLICAL,
            description = "Hidden Triple is the turning point on this deceptively calm page. One pattern is enough to turn the page.",
            grid = "000820745000450006001000000080000000003190000000000521097036082000000000600040000",
            solution = "369821745728459316541367298186275439253194867974683521497536182835912674612748953",
            techniques = listOf(ShopTechnique.HIDDEN_TRIPLE),
            complexity = 76
        ),
        ShopPuzzle(
            id = "shop_20_winter_ledger",
            title = "Winter Ledger",
            difficulty = Difficulty.HARD,
            description = "Box-Line Reduction is the turning point on this deceptively calm page. Quiet logic, no guesswork.",
            grid = "000000020705100004934000160500000800200700000603004000000030000009027000070810042",
            solution = "861543729725196384934278165547362891298751436613984257152439678489627513376815942",
            techniques = listOf(ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 58
        ),
        ShopPuzzle(
            id = "shop_21_the_lighthouse",
            title = "The Lighthouse",
            difficulty = Difficulty.HARD,
            description = "Pointing Triple is the turning point on this deceptively calm page. The answer is always in the candidates.",
            grid = "080020009700605000605040008000000000403008007970050006020300090006000700500000010",
            solution = "384127569792685431615943278251736984463298157978451326127364895836519742549872613",
            techniques = listOf(ShopTechnique.POINTING_TRIPLE),
            complexity = 60
        ),
        ShopPuzzle(
            id = "shop_22_the_pilot_s_log",
            title = "The Pilot's Log",
            difficulty = Difficulty.HARD,
            description = "Box-Line Reduction is the turning point on this deceptively calm page. A puzzle for a slow afternoon.",
            grid = "300000600060018040001900800000000000105063090200480100030050000600040970007000400",
            solution = "328574619769318542541926837476195328185263794293487156834759261652841973917632485",
            techniques = listOf(ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 65
        ),
        ShopPuzzle(
            id = "shop_23_the_quiet_storm",
            title = "The Quiet Storm",
            difficulty = Difficulty.HARD,
            description = "Box-Line Reduction is the turning point on this deceptively calm page. The middle is where the work begins.",
            grid = "007080000090100070040000096106008009030500000000030040000009007300020960000304002",
            solution = "217986453695143278843257196156478329734592681928631745462819537381725964579364812",
            techniques = listOf(ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 60
        ),
        ShopPuzzle(
            id = "shop_24_the_last_page",
            title = "The Last Page",
            difficulty = Difficulty.HARD,
            description = "Box-Line Reduction is the turning point on this deceptively calm page. Finish it one deduction at a time.",
            grid = "004005000000006000006243800000000900003020060090000001020054010007000600609010040",
            solution = "934875126582196473176243895261537984843921567795468231328654719417389652659712348",
            techniques = listOf(ShopTechnique.BOX_LINE_REDUCTION),
            complexity = 61
        ),
    )

    private val byId: Map<String, ShopPuzzle> = all.associateBy { it.id }
    private val byGrid: Map<String, ShopPuzzle> = all.associateBy { it.grid }

    fun byId(id: String): ShopPuzzle? = byId[id]

    fun requirePuzzle(id: String): ShopPuzzle = byId[id]
        ?: error("Unknown Puzzle Shop challenge: $id")

    /** Looks a shop board up by its 81-character givens (used for session restore). */
    fun findByGrid(grid: String): ShopPuzzle? = byGrid[grid]
}
