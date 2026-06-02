package com.stanislavlyalin.budget_planner

import android.graphics.Color

object UiConfig {
    const val REQUEST_ADD = 10
    const val REQUEST_EDIT = 11
    const val REQUEST_IMPORT_DB = 12
    const val REQUEST_NOTIFICATIONS = 13

    const val FEED_EXTENSION_DAYS = 30L
    const val SCROLL_PREFETCH_ROWS = 4

    const val TOOLBAR_HEIGHT_DP = 72
    const val SEARCH_HEIGHT_DP = 56
    const val SCREEN_PADDING_DP = 10
    const val BALANCE_CARD_HEIGHT_DP = 75
    const val BALANCE_CARD_RADIUS_DP = 18
    const val ROW_CARD_HEIGHT_DP = 66
    const val ROW_CARD_RADIUS_DP = 14
    const val ROW_CARD_VERTICAL_MARGIN_DP = 3
    const val EDITOR_CARD_RADIUS_DP = 16
    const val EDITOR_CARD_HEIGHT_DP = 92
    const val EDITOR_ROW_HEIGHT_DP = 76
    const val SEGMENT_HEIGHT_DP = 58
    const val FAB_SIZE_DP = 56
    const val FAB_MARGIN_DP = 20
    const val FAB_RADIUS_DP = 28

    const val COLUMN_DATE = 22
    const val COLUMN_NAME = 34
    const val COLUMN_AMOUNT = 22
    const val COLUMN_TOTAL = 22
    const val COLUMN_BALANCE_LABEL = 56

    const val GROUP_PREFIX = "[G]"
    const val BALANCE_PLACEHOLDER = "5000"

    val background: Int = Color.rgb(251, 252, 255)
    val card: Int = Color.WHITE
    val cardBorder: Int = Color.rgb(235, 239, 247)
    val blue: Int = Color.rgb(26, 124, 246)
    val blueSoft: Int = Color.rgb(232, 241, 255)
    val lightBlue: Int = Color.rgb(234, 246, 255)
    val stripeBlue: Int = Color.rgb(248, 252, 255)
    val text: Int = Color.rgb(7, 24, 64)
    val textMuted: Int = Color.rgb(114, 124, 151)
    val iconMuted: Int = Color.rgb(84, 96, 125)
    val income: Int = Color.rgb(0, 163, 80)
    val incomeSoft: Int = Color.rgb(233, 248, 240)
    val expense: Int = Color.rgb(239, 27, 42)
    val expenseSoft: Int = Color.rgb(253, 235, 238)
    val repeat: Int = Color.rgb(111, 57, 245)
    val repeatSoft: Int = Color.rgb(242, 236, 255)
    val warning: Int = Color.rgb(245, 143, 22)
    val warningSoft: Int = Color.rgb(255, 246, 235)
}
