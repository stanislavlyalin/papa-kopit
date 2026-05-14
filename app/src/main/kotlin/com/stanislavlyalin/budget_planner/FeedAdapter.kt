package com.stanislavlyalin.budget_planner

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.TextView
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class FeedAdapter(private val context: Context) : BaseAdapter() {
    var entries: List<FeedEntry> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    private val dateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val moneyFormatter = NumberFormat.getNumberInstance(Locale("ru", "RU")).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }

    override fun getCount(): Int = entries.size
    override fun getItem(position: Int): FeedEntry = entries[position]
    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val row = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
        }
        row.removeAllViews()

        val entry = getItem(position)
        val occurrence = entry.occurrence
        if (occurrence == null) {
            row.setBackgroundColor(Color.WHITE)
            row.addCell("На текущий момент", UiConfig.COLUMN_BALANCE_LABEL, true)
            row.addCell("", UiConfig.COLUMN_AMOUNT)
            row.addCell(moneyFormatter.format(entry.balance), UiConfig.COLUMN_TOTAL, true, balanceColor(entry.balance))
        } else {
            val transaction = occurrence.transaction
            row.setBackgroundColor(if (position % 2 == 0) Color.WHITE else UiConfig.stripeBlue)
            val prefix = if (entry.groupingPeriod != null) "${UiConfig.GROUP_PREFIX} " else ""
            row.addCell(dateFormatter.format(occurrence.date), UiConfig.COLUMN_DATE)
            row.addCell("$prefix${transaction.name}", UiConfig.COLUMN_NAME)
            row.addCell(moneyFormatter.format(transaction.amount), UiConfig.COLUMN_AMOUNT, textColor = amountColor(transaction.type))
            row.addCell(moneyFormatter.format(entry.balance), UiConfig.COLUMN_TOTAL, textColor = balanceColor(entry.balance))
        }

        return row
    }

    private fun LinearLayout.addCell(
        value: String,
        weight: Int,
        bold: Boolean = false,
        textColor: Int = UiConfig.text,
    ) {
        addView(TextView(context).apply {
            text = value
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(textColor)
            textSize = 14f
            maxLines = 2
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, dp(UiConfig.ROW_HEIGHT_DP), weight.toFloat()))
    }

    private fun amountColor(type: TransactionType): Int =
        if (type == TransactionType.INCOME) UiConfig.income else UiConfig.expense

    private fun balanceColor(balance: Double): Int =
        if (balance >= 0) UiConfig.income else UiConfig.expense

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()
}

