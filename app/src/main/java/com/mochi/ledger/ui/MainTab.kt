package com.mochi.ledger.ui

import com.mochi.ledger.R

enum class MainTab(val labelRes: Int, val glyph: String) {
    HOME(R.string.nav_home, "home"),
    STATS(R.string.nav_stats, "chart"),
    ASSETS(R.string.nav_assets, "wallet"),
    ME(R.string.nav_me, "settings"),
}
