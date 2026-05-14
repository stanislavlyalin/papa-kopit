package com.stanislavlyalin.budget_planner

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private lateinit var database: BudgetDatabase
    private lateinit var adapter: FeedAdapter
    private lateinit var searchInput: EditText
    private lateinit var listView: ListView

    private var transactions = emptyList<BudgetTransaction>()
    private var overrides = emptyList<OccurrenceOverride>()
    private var entries = emptyList<FeedEntry>()
    private var currentEndDate = LocalDate.now().plusDays(30)
    private var searchQuery = ""
    private var pendingMode = EditMode.ALL
    private var pendingOccurrence: TransactionOccurrence? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        database = BudgetDatabase(this)
        setContentView(buildContent())
        reloadData()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return

        val transaction = TransactionEditorActivity.readTransaction(data)
        when (requestCode) {
            REQUEST_ADD -> database.insertTransaction(transaction)
            REQUEST_EDIT -> saveEditedTransaction(transaction)
        }
        reloadData()
    }

    private fun buildContent(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }

        root.addView(toolbar())

        searchInput = EditText(this).apply {
            hint = "Поиск по названию"
            setSingleLine(true)
            visibility = View.GONE
            setPadding(dp(16), 0, dp(16), 0)
            setOnEditorActionListener { _, _, _ -> false }
            addTextChangedListener(afterTextChanged = {
                searchQuery = it.toString()
                rebuildEntries()
            })
        }
        root.addView(searchInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)))

        root.addView(headerRow())

        adapter = FeedAdapter()
        listView = ListView(this).apply {
            adapter = this@MainActivity.adapter
            divider = null
            setOnItemClickListener { _, _, position, _ ->
                entries.getOrNull(position)?.occurrence?.let(::showEditModeDialog)
            }
            setOnItemLongClickListener { _, _, position, _ ->
                entries.getOrNull(position)?.occurrence?.let(::showDeleteModeDialog)
                true
            }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) = Unit
                override fun onScroll(view: AbsListView?, firstVisibleItem: Int, visibleItemCount: Int, totalItemCount: Int) {
                    if (totalItemCount > 0 && firstVisibleItem + visibleItemCount >= totalItemCount - 4) {
                        currentEndDate = currentEndDate.plusDays(30)
                        rebuildEntries()
                    }
                }
            })
        }
        root.addView(listView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(addButton())
        return frame
    }

    private fun toolbar(): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.rgb(33, 150, 243))
            setPadding(dp(16), 0, dp(8), 0)

            addView(
                TextView(context).apply {
                    text = "ПапаКопит"
                    setTextColor(Color.WHITE)
                    textSize = 20f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f),
            )
            addView(toolbarAction("Поиск") {
                searchInput.visibility = if (searchInput.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            })
        }.also {
            it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56))
        }
    }

    private fun toolbarAction(title: String, action: () -> Unit): TextView = TextView(this).apply {
        text = title
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(12), 0, dp(12), 0)
        setOnClickListener { action() }
    }

    private fun headerRow(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setBackgroundColor(Color.rgb(234, 246, 255))
        setPadding(dp(8), 0, dp(8), 0)
        addHeaderCell("Дата", 22)
        addHeaderCell("Название", 34)
        addHeaderCell("Сумма", 22)
        addHeaderCell("Итог", 22)
    }.also {
        it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
    }

    private fun LinearLayout.addHeaderCell(title: String, weight: Int) {
        addView(TextView(context).apply {
            text = title
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(Color.rgb(22, 33, 43))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight.toFloat()))
    }

    private fun addButton(): View = TextView(this).apply {
        text = "+"
        textSize = 30f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.rgb(33, 150, 243))
        elevation = dp(6).toFloat()
        setOnClickListener {
            startActivityForResult(TransactionEditorActivity.intent(this@MainActivity), REQUEST_ADD)
        }
    }.also {
        val size = dp(56)
        it.layoutParams = FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(20), dp(20))
        }
    }

    private fun reloadData() {
        transactions = database.getTransactions()
        overrides = database.getOverrides()
        rebuildEntries()
    }

    private fun rebuildEntries() {
        val today = LocalDate.now()
        val past = OccurrenceCalculator.getOccurrencesInRange(
            transactions,
            LocalDate.of(2000, 1, 1),
            today.minusDays(1),
            overrides,
        )
        var balance = past.sumOf { signedAmount(it.transaction) }
        val future = OccurrenceCalculator.getOccurrencesInRange(transactions, today, currentEndDate, overrides)
        val feed = mutableListOf(FeedEntry(null, balance))

        for (occurrence in future) {
            balance += signedAmount(occurrence.transaction)
            if (searchQuery.isBlank() || occurrence.transaction.name.contains(searchQuery, ignoreCase = true)) {
                feed += FeedEntry(occurrence, balance)
            }
        }

        entries = feed
        adapter.notifyDataSetChanged()
    }

    private fun saveEditedTransaction(transaction: BudgetTransaction) {
        val occurrence = pendingOccurrence ?: return
        when (pendingMode) {
            EditMode.SINGLE -> {
                if (occurrence.transaction.periodicity == Periodicity.NONE) {
                    database.updateTransaction(transaction.copy(id = occurrence.sourceTransactionId))
                } else {
                    database.upsertOverride(
                        OccurrenceOverride(
                            transactionId = occurrence.sourceTransactionId,
                            date = occurrence.date,
                            replacement = transaction.copy(
                                id = occurrence.sourceTransactionId,
                                startDate = occurrence.date,
                                periodicity = Periodicity.NONE,
                                endDate = null,
                            ),
                        ),
                    )
                }
            }
            EditMode.ALL -> {
                database.updateTransaction(transaction.copy(id = occurrence.sourceTransactionId))
                database.deleteOverridesForTransaction(occurrence.sourceTransactionId)
            }
            EditMode.SUBSEQUENT -> {
                val original = transactions.firstOrNull { it.id == occurrence.sourceTransactionId } ?: return
                database.updateTransaction(original.copy(endDate = occurrence.date.minusDays(1)))
                database.insertTransaction(transaction.copy(id = 0, startDate = occurrence.date))
            }
        }
    }

    private fun showEditModeDialog(occurrence: TransactionOccurrence) {
        AlertDialog.Builder(this)
            .setTitle("Редактировать")
            .setItems(arrayOf("Только эту запись", "Все записи", "Все последующие записи")) { _, which ->
                pendingOccurrence = occurrence
                pendingMode = EditMode.values()[which]
                val editable = occurrence.transaction.copy(startDate = occurrence.date)
                startActivityForResult(TransactionEditorActivity.intent(this, editable), REQUEST_EDIT)
            }
            .show()
    }

    private fun showDeleteModeDialog(occurrence: TransactionOccurrence) {
        AlertDialog.Builder(this)
            .setTitle("Удалить")
            .setItems(arrayOf("Только эту запись", "Все записи", "Все последующие записи")) { _, which ->
                when (EditMode.values()[which]) {
                    EditMode.SINGLE -> database.upsertOverride(
                        OccurrenceOverride(transactionId = occurrence.sourceTransactionId, date = occurrence.date),
                    )
                    EditMode.ALL -> database.deleteTransaction(occurrence.sourceTransactionId)
                    EditMode.SUBSEQUENT -> {
                        val original = transactions.firstOrNull { it.id == occurrence.sourceTransactionId }
                        if (original != null) database.updateTransaction(original.copy(endDate = occurrence.date.minusDays(1)))
                    }
                }
                reloadData()
            }
            .show()
    }

    private fun signedAmount(transaction: BudgetTransaction): Double =
        if (transaction.type == TransactionType.INCOME) transaction.amount else -transaction.amount

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private inner class FeedAdapter : BaseAdapter() {
        private val dateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        private val moneyFormatter = NumberFormat.getNumberInstance(Locale("ru", "RU")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }

        override fun getCount(): Int = entries.size
        override fun getItem(position: Int): FeedEntry = entries[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = (convertView as? LinearLayout) ?: LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), 0, dp(8), 0)
            }
            row.removeAllViews()
            val entry = getItem(position)
            val occurrence = entry.occurrence
            if (occurrence == null) {
                row.setBackgroundColor(Color.WHITE)
                row.addCell("На текущий момент", 56, true)
                row.addCell("", 22)
                row.addCell(moneyFormatter.format(entry.balance), 22, true, balanceColor(entry.balance))
            } else {
                val transaction = occurrence.transaction
                row.setBackgroundColor(if (position % 2 == 0) Color.WHITE else Color.rgb(248, 252, 255))
                row.addCell(dateFormatter.format(occurrence.date), 22)
                row.addCell(transaction.name, 34)
                row.addCell(moneyFormatter.format(transaction.amount), 22, textColor = amountColor(transaction.type))
                row.addCell(moneyFormatter.format(entry.balance), 22, textColor = balanceColor(entry.balance))
            }
            return row
        }

        private fun LinearLayout.addCell(
            value: String,
            weight: Int,
            bold: Boolean = false,
            textColor: Int = Color.rgb(22, 33, 43),
        ) {
            addView(TextView(context).apply {
                text = value
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(textColor)
                textSize = 14f
                maxLines = 2
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, dp(52), weight.toFloat()))
        }

        private fun amountColor(type: TransactionType): Int =
            if (type == TransactionType.INCOME) Color.rgb(34, 139, 80) else Color.rgb(211, 47, 47)

        private fun balanceColor(balance: Double): Int =
            if (balance >= 0) Color.rgb(34, 139, 80) else Color.rgb(211, 47, 47)
    }

    companion object {
        private const val REQUEST_ADD = 10
        private const val REQUEST_EDIT = 11
    }
}

private fun EditText.addTextChangedListener(afterTextChanged: (CharSequence) -> Unit) {
    addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = afterTextChanged(s?.toString().orEmpty())
        override fun afterTextChanged(s: android.text.Editable?) = Unit
    })
}
