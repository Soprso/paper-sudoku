package com.paper.sudoku.domain.championship

/** Display projection only. Never persist this as the synchronized gameplay baseline. */
fun displayedLifetime(gameplay: Long, credits: Long): Int {
    require(gameplay >= 0)
    val ceiling = Int.MAX_VALUE.toLong()
    return (gameplay.coerceAtMost(ceiling) + credits.coerceIn(-ceiling, ceiling)).coerceIn(0L, ceiling).toInt()
}
