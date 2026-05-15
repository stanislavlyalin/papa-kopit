package com.stanislavlyalin.budget_planner

import android.graphics.Color

object UiConfig {
    const val REQUEST_ADD = 10
    const val REQUEST_EDIT = 11
    const val REQUEST_IMPORT_DB = 12
    const val REQUEST_NOTIFICATIONS = 13

    const val FEED_EXTENSION_DAYS = 30L
    const val SCROLL_PREFETCH_ROWS = 4

    const val TOOLBAR_HEIGHT_DP = 56
    const val SEARCH_HEIGHT_DP = 52
    const val HEADER_HEIGHT_DP = 36
    const val ROW_HEIGHT_DP = 36
    const val FAB_SIZE_DP = 56
    const val FAB_MARGIN_DP = 20
    const val FAB_RADIUS_DP = 10

    const val COLUMN_DATE = 22
    const val COLUMN_NAME = 34
    const val COLUMN_AMOUNT = 22
    const val COLUMN_TOTAL = 22
    const val COLUMN_BALANCE_LABEL = 56

    const val GROUP_PREFIX = "[G]"
    const val BALANCE_PLACEHOLDER = "5000"

    val blue: Int = Color.rgb(33, 150, 243)
    val lightBlue: Int = Color.rgb(234, 246, 255)
    val stripeBlue: Int = Color.rgb(248, 252, 255)
    val text: Int = Color.rgb(22, 33, 43)
    val income: Int = Color.rgb(34, 139, 80)
    val expense: Int = Color.rgb(211, 47, 47)
}
