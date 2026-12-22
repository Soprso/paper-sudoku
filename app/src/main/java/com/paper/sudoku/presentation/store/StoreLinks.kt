package com.paper.sudoku.presentation.store

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

const val PAPER_SUDOKU_PLAY_URL =
    "https://play.google.com/store/apps/details?id=com.paper.sudoku"

fun openPaperSudokuListing(context: Context): Boolean {
    val packageUri = Uri.parse("market://details?id=com.paper.sudoku")
    val webUri = Uri.parse(PAPER_SUDOKU_PLAY_URL)
    return try {
        context.startActivity(Intent(Intent.ACTION_VIEW, packageUri))
        true
    } catch (_: ActivityNotFoundException) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
        }.isSuccess
    }
}
