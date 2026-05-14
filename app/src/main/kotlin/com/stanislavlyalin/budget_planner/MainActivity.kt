package com.stanislavlyalin.budget_planner

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class MainActivity : Activity() {
    private lateinit var database: BudgetDatabase
    private lateinit var adapter: FeedAdapter
    private lateinit var searchInput: EditText
    private lateinit var listView: ListView

    private var transactions = emptyList<BudgetTransaction>()
    private var overrides = emptyList<OccurrenceOverride>()
    private var groupings = emptyList<TransactionGrouping>()
    private var currentBalanceOverride: Long? = null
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

        when (requestCode) {
            REQUEST_IMPORT_DB -> importDatabase(data.data)
            REQUEST_ADD -> {
                database.insertTransaction(TransactionEditorActivity.readTransaction(data))
                reloadData()
            }
            REQUEST_EDIT -> {
                saveEditedTransaction(TransactionEditorActivity.readTransaction(data))
                reloadData()
            }
        }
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
                val entry = entries.getOrNull(position)
                if (entry?.occurrence == null) {
                    showCurrentBalanceDialog(entry?.balance ?: 0.0)
                } else {
                    showEditModeDialog(entry.occurrence)
                }
            }
            setOnItemLongClickListener { _, _, position, _ ->
                entries.getOrNull(position)?.let(::showGroupingDialog)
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
                    gravity = Gravity.CENTER_VERTICAL
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f),
            )
            addView(toolbarIcon(android.R.drawable.ic_menu_share, "Экспорт") {
                exportDatabase()
            })
            addView(toolbarIcon(android.R.drawable.ic_menu_upload, "Импорт") {
                openDatabaseImport()
            })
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

    private fun toolbarIcon(iconRes: Int, description: String, action: () -> Unit): ImageButton =
        ImageButton(this).apply {
            setImageResource(iconRes)
            contentDescription = description
            setColorFilter(Color.WHITE)
            background = null
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT)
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
        it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36))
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
        background = roundedBackground(Color.rgb(33, 150, 243), dp(10))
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
        groupings = database.getGroupings()
        currentBalanceOverride = database.getCurrentBalance()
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
        var balance = currentBalanceOverride?.toDouble() ?: past.sumOf { signedAmount(it.transaction) }
        val future = OccurrenceCalculator.getOccurrencesInRange(transactions, today, currentEndDate, overrides)
        val feed = mutableListOf(FeedEntry(null, balance))
        val groupingByTransactionId = groupings.associate { it.transactionId to it.period }
        val visibleFutureEntries = buildFutureEntries(future, groupingByTransactionId)

        for (entry in visibleFutureEntries) {
            balance += signedAmount(entry)
            val name = entry.occurrence?.transaction?.name.orEmpty()
            if (searchQuery.isBlank() || name.contains(searchQuery, ignoreCase = true)) {
                feed += entry.copy(balance = balance)
            }
        }

        entries = feed
        adapter.notifyDataSetChanged()
    }

    private fun buildFutureEntries(
        occurrences: List<TransactionOccurrence>,
        groupingByTransactionId: Map<Long, GroupingPeriod>,
    ): List<FeedEntry> {
        val grouped = occurrences
            .filter { groupingByTransactionId.containsKey(it.sourceTransactionId) }
            .groupBy {
                val period = groupingByTransactionId.getValue(it.sourceTransactionId)
                GroupBucket(it.sourceTransactionId, period, bucketStart(it.date, period))
            }
            .map { (bucket, bucketOccurrences) -> groupedEntry(bucket.period, bucketOccurrences) }

        val regular = occurrences
            .filterNot { groupingByTransactionId.containsKey(it.sourceTransactionId) }
            .map { FeedEntry(occurrence = it, balance = 0.0) }

        return (regular + grouped).sortedWith(
            compareBy<FeedEntry> { it.occurrence?.date ?: LocalDate.MAX }
                .thenBy { it.occurrence?.transaction?.name.orEmpty() },
        )
    }

    private fun groupedEntry(period: GroupingPeriod, occurrences: List<TransactionOccurrence>): FeedEntry {
        val ordered = occurrences.sortedBy { it.date }
        val first = ordered.first()
        val signedTotal = ordered.sumOf { signedAmount(it.transaction) }
        val type = if (signedTotal >= 0) TransactionType.INCOME else TransactionType.EXPENSE
        val groupedTransaction = first.transaction.copy(
            type = type,
            amount = kotlin.math.abs(signedTotal),
            startDate = first.date,
            periodicity = Periodicity.NONE,
            endDate = null,
        )
        return FeedEntry(
            occurrence = TransactionOccurrence(groupedTransaction, first.date, first.sourceTransactionId),
            balance = 0.0,
            groupedOccurrences = ordered,
            groupingPeriod = period,
        )
    }

    private fun signedAmount(entry: FeedEntry): Double {
        return if (entry.groupedOccurrences.isEmpty()) {
            entry.occurrence?.transaction?.let(::signedAmount) ?: 0.0
        } else {
            entry.groupedOccurrences.sumOf { signedAmount(it.transaction) }
        }
    }

    private fun bucketStart(date: LocalDate, period: GroupingPeriod): LocalDate {
        return when (period) {
            GroupingPeriod.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            GroupingPeriod.MONTH -> date.withDayOfMonth(1)
            GroupingPeriod.YEAR -> date.withDayOfYear(1)
        }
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

    private fun showGroupingDialog(entry: FeedEntry) {
        val occurrence = entry.occurrence ?: return
        if (entry.groupingPeriod == null) {
            AlertDialog.Builder(this)
                .setTitle("Группировать")
                .setItems(arrayOf("за неделю", "за месяц", "за год")) { _, which ->
                    val period = when (which) {
                        0 -> GroupingPeriod.WEEK
                        1 -> GroupingPeriod.MONTH
                        else -> GroupingPeriod.YEAR
                    }
                    database.upsertGrouping(occurrence.sourceTransactionId, period)
                    reloadData()
                }
                .show()
        } else {
            AlertDialog.Builder(this)
                .setTitle("Разгруппировать элементы?")
                .setPositiveButton("Да") { _, _ ->
                    database.deleteGrouping(occurrence.sourceTransactionId)
                    reloadData()
                }
                .setNegativeButton("Отмена", null)
                .show()
        }
    }

    private fun showCurrentBalanceDialog(currentBalance: Double) {
        val input = EditText(this).apply {
            hint = "5000"
            inputType = InputType.TYPE_CLASS_NUMBER
            keyListener = DigitsKeyListener.getInstance("0123456789")
            setSingleLine(true)
            setText(currentBalance.roundToLong().takeIf { it > 0 }?.toString().orEmpty())
            selectAll()
            setPadding(0, dp(6), 0, dp(6))
        }
        val inputContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Текущий баланс, рублей")
            .setView(inputContainer)
            .setPositiveButton("Сохранить", null)
            .setNegativeButton("Отмена", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text.toString().toLongOrNull()
                if (value == null || value <= 0) {
                    input.error = "Введите целое положительное число"
                } else {
                    database.setCurrentBalance(value)
                    currentBalanceOverride = value
                    rebuildEntries()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun exportDatabase() {
        try {
            database.close()
            val source = getDatabasePath(BudgetDatabase.DB_NAME)
            if (!source.exists()) {
                Toast.makeText(this, "База данных пока не создана", Toast.LENGTH_SHORT).show()
                database = BudgetDatabase(this)
                return
            }

            val backupDir = File(cacheDir, "backups").apply { mkdirs() }
            val date = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))
            val backupFile = File(backupDir, "${getString(R.string.app_name)}_${date}_backup.db")
            source.inputStream().use { input ->
                backupFile.outputStream().use { output -> input.copyTo(output) }
            }
            database = BudgetDatabase(this)

            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", backupFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(sendIntent, "Экспорт базы данных"))
        } catch (error: Exception) {
            database = BudgetDatabase(this)
            Toast.makeText(this, "Не удалось экспортировать базу: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openDatabaseImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQUEST_IMPORT_DB)
    }

    private fun importDatabase(uri: Uri?) {
        if (uri == null) return

        try {
            database.close()
            val target = getDatabasePath(BudgetDatabase.DB_NAME)
            target.parentFile?.mkdirs()
            contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Не удалось открыть выбранный файл")
            File("${target.path}-wal").delete()
            File("${target.path}-shm").delete()
            database = BudgetDatabase(this)
            reloadData()
            Toast.makeText(this, "База данных импортирована", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            database = BudgetDatabase(this)
            reloadData()
            Toast.makeText(this, "Не удалось импортировать базу: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun signedAmount(transaction: BudgetTransaction): Double =
        if (transaction.type == TransactionType.INCOME) transaction.amount else -transaction.amount

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun roundedBackground(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = radius.toFloat()
        }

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
                val isGrouped = entry.groupingPeriod != null
                val name = if (isGrouped) "[G] ${transaction.name}" else transaction.name
                row.addCell(dateFormatter.format(occurrence.date), 22)
                row.addCell(name, 34)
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
            }, LinearLayout.LayoutParams(0, dp(36), weight.toFloat()))
        }

        private fun amountColor(type: TransactionType): Int =
            if (type == TransactionType.INCOME) Color.rgb(34, 139, 80) else Color.rgb(211, 47, 47)

        private fun balanceColor(balance: Double): Int =
            if (balance >= 0) Color.rgb(34, 139, 80) else Color.rgb(211, 47, 47)
    }

    private data class GroupBucket(
        val transactionId: Long,
        val period: GroupingPeriod,
        val date: LocalDate,
    )

    companion object {
        private const val REQUEST_ADD = 10
        private const val REQUEST_EDIT = 11
        private const val REQUEST_IMPORT_DB = 12
    }
}

private fun EditText.addTextChangedListener(afterTextChanged: (CharSequence) -> Unit) {
    addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = afterTextChanged(s?.toString().orEmpty())
        override fun afterTextChanged(s: android.text.Editable?) = Unit
    })
}
