package com.stanislavlyalin.budget_planner

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class FeedAdapter(private val context: Context) : BaseAdapter() {
    var entries: List<FeedEntry> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    private val dateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val moneyFormatter = NumberFormat.getNumberInstance(Locale("ru", "RU")).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 0
    }

    override fun getCount(): Int = entries.size
    override fun getItem(position: Int): FeedEntry = entries[position]
    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val container = (convertView as? FrameLayout) ?: FrameLayout(context).apply {
            setPadding(0, dp(UiConfig.ROW_CARD_VERTICAL_MARGIN_DP), 0, dp(UiConfig.ROW_CARD_VERTICAL_MARGIN_DP))
            clipToPadding = false
            layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(UiConfig.ROW_CARD_HEIGHT_DP))
        }
        container.removeAllViews()

        val entry = getItem(position)
        val occurrence = entry.occurrence
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(14), 0)
            background = roundedBackground(UiConfig.card, dp(UiConfig.ROW_CARD_RADIUS_DP), UiConfig.cardBorder)
            elevation = dp(1).toFloat()
        }

        if (occurrence == null) {
            card.addTitleColumn("Сегодня", "Текущий баланс")
            card.addAmountColumn("", formatMoney(entry.balance), UiConfig.text, balanceColor(entry.balance))
        } else {
            val transaction = occurrence.transaction
            val prefix = if (entry.groupingPeriod != null) "${UiConfig.GROUP_PREFIX} " else ""
            val signedAmount = signedAmount(transaction)
            card.addTitleColumn(dateFormatter.format(occurrence.date), "$prefix${transaction.name}")
            card.addAmountColumn(
                formatMoney(signedAmount, showPlus = true),
                formatMoney(entry.balance),
                amountColor(transaction.type),
                balanceColor(entry.balance),
            )
        }

        container.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        return container
    }

    private fun LinearLayout.addTitleColumn(
        date: String,
        title: String,
    ) {
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = date
                setTextColor(UiConfig.textMuted)
                textSize = 14f
                includeFontPadding = false
                gravity = Gravity.BOTTOM
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20)))
            addView(TextView(context).apply {
                text = title
                setTextColor(UiConfig.text)
                textSize = 18f
                maxLines = 2
                includeFontPadding = false
                gravity = Gravity.TOP
                setTypeface(typeface, Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    }

    private fun LinearLayout.addAmountColumn(
        amount: String,
        balance: String,
        amountColor: Int,
        balanceColor: Int,
    ) {
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            addView(TextView(context).apply {
                text = amount
                gravity = Gravity.END
                setTextColor(amountColor)
                textSize = 17f
                maxLines = 1
                includeFontPadding = false
                setTypeface(typeface, Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(24)))
            addView(TextView(context).apply {
                text = balance
                gravity = Gravity.END
                setTextColor(balanceColor)
                textSize = 16f
                maxLines = 1
                includeFontPadding = false
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(24)))
        }, LinearLayout.LayoutParams(dp(116), ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun amountColor(type: TransactionType): Int =
        if (type == TransactionType.INCOME) UiConfig.income else UiConfig.expense

    private fun balanceColor(balance: Double): Int =
        if (balance >= 0) UiConfig.income else UiConfig.expense

    private fun signedAmount(transaction: BudgetTransaction): Double =
        if (transaction.type == TransactionType.INCOME) transaction.amount else -transaction.amount

    private fun formatMoney(value: Double, showPlus: Boolean = false): String {
        val rounded = value.roundToLong()
        val prefix = when {
            rounded < 0 -> "-"
            showPlus && rounded > 0 -> "+"
            else -> ""
        }
        return "$prefix${moneyFormatter.format(abs(rounded))} ₽"
    }

    private fun roundedBackground(color: Int, radius: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = radius.toFloat()
            if (strokeColor != null) {
                setStroke(dp(1), strokeColor)
            }
        }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()
}
