package com.stanislavlyalin.budget_planner

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class MainActivity : Activity() {
    private lateinit var repository: BudgetRepository
    private lateinit var editor: BudgetEditor
    private lateinit var backupService: BackupService
    private lateinit var reminderScheduler: TransactionReminderScheduler
    private val feedBuilder = FeedBuilder()

    private lateinit var feedAdapter: FeedAdapter
    private lateinit var searchInput: EditText
    private lateinit var balanceAmountView: TextView
    private lateinit var balanceTrendContainer: FrameLayout
    private lateinit var balanceTrendIcon: ImageView

    private var transactions = emptyList<BudgetTransaction>()
    private var overrides = emptyList<OccurrenceOverride>()
    private var groupings = emptyList<TransactionGrouping>()
    private var currentBalance: CurrentBalance? = null
    private var displayedBalance = 0.0
    private var currentEndDate = LocalDate.now().plusDays(UiConfig.FEED_EXTENSION_DAYS)
    private var searchQuery = ""
    private var pendingMode = EditMode.ALL
    private var pendingOccurrence: TransactionOccurrence? = null
    private val moneyFormatter = NumberFormat.getNumberInstance(Locale("ru", "RU")).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 0
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureWindow()
        attachRepository()
        backupService = DatabaseBackupService(this)
        reminderScheduler = TransactionReminderScheduler(this)
        requestNotificationPermissionIfNeeded()
        setContentView(buildContent())
        reloadData()
        reminderScheduler.rescheduleAll(repository)
    }

    override fun onDestroy() {
        repository.close()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return

        when (requestCode) {
            UiConfig.REQUEST_IMPORT_DB -> importDatabase(data.data)
            UiConfig.REQUEST_ADD -> {
                repository.insertTransaction(TransactionEditorActivity.readTransaction(data))
                reminderScheduler.rescheduleAll(repository)
                reloadData()
            }
            UiConfig.REQUEST_EDIT -> {
                val occurrence = pendingOccurrence ?: return
                editor.saveEditedTransaction(occurrence, pendingMode, TransactionEditorActivity.readTransaction(data))
                reminderScheduler.rescheduleAll(repository)
                reloadData()
            }
        }
    }

    private fun attachRepository() {
        repository = SqliteBudgetRepository(this)
        editor = BudgetEditor(repository)
    }

    private fun buildContent(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiConfig.background)
        }

        root.addView(toolbar())
        root.addView(searchField())
        root.addView(balanceCard())
        root.addView(listView(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        return FrameLayout(this).apply {
            setBackgroundColor(UiConfig.background)
            addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(addButton())
        }
    }

    private fun toolbar(): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(UiConfig.background)
            setPadding(dp(UiConfig.SCREEN_PADDING_DP), 0, dp(14), 0)

            addView(
                TextView(context).apply {
                    text = getString(R.string.app_name)
                    setTextColor(UiConfig.text)
                    textSize = 26f
                    gravity = Gravity.CENTER_VERTICAL
                    setTypeface(typeface, Typeface.BOLD)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f),
            )
            addView(toolbarIcon(R.drawable.ic_search, "Поиск") {
                searchInput.visibility = if (searchInput.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            })
            addView(toolbarIcon(R.drawable.ic_upload, "Экспорт") { exportDatabase() })
            addView(toolbarIcon(R.drawable.ic_download, "Импорт") { openDatabaseImport() })
        }.also {
            it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(UiConfig.TOOLBAR_HEIGHT_DP))
        }
    }

    private fun searchField(): View {
        searchInput = EditText(this).apply {
            hint = "Поиск по названию"
            setSingleLine(true)
            visibility = View.GONE
            setTextColor(UiConfig.text)
            setHintTextColor(UiConfig.textMuted)
            textSize = 16f
            background = roundedBackground(UiConfig.card, dp(16), UiConfig.cardBorder)
            setPadding(dp(18), 0, dp(18), 0)
            setOnEditorActionListener { _, _, _ -> false }
            addTextChangedListener { value ->
                searchQuery = value.toString()
                rebuildEntries()
            }
        }
        return searchInput.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(UiConfig.SEARCH_HEIGHT_DP)).apply {
                setMargins(dp(UiConfig.SCREEN_PADDING_DP), 0, dp(UiConfig.SCREEN_PADDING_DP), dp(12))
            }
        }
    }

    private fun listView(): ListView {
        feedAdapter = FeedAdapter(this)
        return ListView(this).apply {
            adapter = feedAdapter
            divider = null
            dividerHeight = 0
            cacheColorHint = Color.TRANSPARENT
            setBackgroundColor(UiConfig.background)
            setPadding(dp(UiConfig.SCREEN_PADDING_DP), dp(8), dp(UiConfig.SCREEN_PADDING_DP), dp(104))
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            setOnItemClickListener { _, _, position, _ -> handleEntryClick(feedAdapter.entries.getOrNull(position)) }
            setOnItemLongClickListener { _, _, position, _ ->
                handleEntryLongClick(feedAdapter.entries.getOrNull(position))
                true
            }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) = Unit
                override fun onScroll(view: AbsListView?, firstVisibleItem: Int, visibleItemCount: Int, totalItemCount: Int) {
                    if (totalItemCount > 0 && firstVisibleItem + visibleItemCount >= totalItemCount - UiConfig.SCROLL_PREFETCH_ROWS) {
                        currentEndDate = currentEndDate.plusDays(UiConfig.FEED_EXTENSION_DAYS)
                        rebuildEntries()
                    }
                }
            })
        }
    }

    private fun handleEntryClick(entry: FeedEntry?) {
        val occurrence = entry?.occurrence
        if (occurrence == null) {
            showCurrentBalanceDialog(entry?.balance ?: 0.0)
        } else if (isPeriodicEntry(entry)) {
            showEditModeDialog(entry)
        } else {
            openEditScreen(occurrence, EditMode.SINGLE)
        }
    }

    private fun handleEntryLongClick(entry: FeedEntry?) {
        val occurrence = entry?.occurrence ?: return
        if (isPeriodicEntry(entry)) {
            showDeleteModeDialog(occurrence)
        } else {
            showDeleteConfirmationDialog(occurrence, EditMode.ALL)
        }
    }

    private fun toolbarIcon(iconRes: Int, description: String, action: () -> Unit): ImageButton =
        ImageButton(this).apply {
            setImageResource(iconRes)
            contentDescription = description
            setColorFilter(UiConfig.text)
            background = null
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT)
        }

    private fun balanceCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(24), 0, dp(22), 0)
        background = roundedBackground(UiConfig.card, dp(UiConfig.BALANCE_CARD_RADIUS_DP), UiConfig.cardBorder)
        elevation = dp(4).toFloat()
        setOnClickListener { showCurrentBalanceDialog(displayedBalance) }

        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = "Текущий баланс"
                setTextColor(UiConfig.textMuted)
                textSize = 16f
                includeFontPadding = false
                gravity = Gravity.BOTTOM
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(22)))
            balanceAmountView = TextView(context).apply {
                setTextColor(UiConfig.text)
                textSize = 19f
                includeFontPadding = false
                gravity = Gravity.TOP
                setTypeface(typeface, Typeface.BOLD)
            }
            addView(balanceAmountView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(24)))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))

        balanceTrendContainer = FrameLayout(context).apply {
            background = roundedBackground(UiConfig.expenseSoft, dp(18))
            balanceTrendIcon = ImageView(context).apply {
                setImageResource(R.drawable.ic_trend_down)
                setColorFilter(UiConfig.expense)
            }
            addView(balanceTrendIcon, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
        }
        addView(balanceTrendContainer, LinearLayout.LayoutParams(dp(64), dp(46)))
        updateBalanceCard(0.0)
    }.also {
        it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(UiConfig.BALANCE_CARD_HEIGHT_DP)).apply {
            setMargins(dp(UiConfig.SCREEN_PADDING_DP), 0, dp(UiConfig.SCREEN_PADDING_DP), dp(16))
        }
    }

    private fun addButton(): View = ImageButton(this).apply {
        setImageResource(R.drawable.ic_plus)
        contentDescription = "Добавить запись"
        setColorFilter(Color.WHITE)
        scaleType = ImageView.ScaleType.CENTER
        background = roundedBackground(UiConfig.blue, dp(UiConfig.FAB_RADIUS_DP))
        elevation = dp(6).toFloat()
        setOnClickListener {
            startActivityForResult(TransactionEditorActivity.intent(this@MainActivity), UiConfig.REQUEST_ADD)
        }
    }.also {
        val size = dp(UiConfig.FAB_SIZE_DP)
        it.layoutParams = FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(UiConfig.FAB_MARGIN_DP), dp(UiConfig.FAB_MARGIN_DP))
        }
    }

    private fun reloadData() {
        transactions = repository.getTransactions()
        overrides = repository.getOverrides()
        groupings = repository.getGroupings()
        currentBalance = repository.getCurrentBalance()
        rebuildEntries()
    }

    private fun rebuildEntries() {
        val entries = feedBuilder.build(
            FeedRequest(
                transactions = transactions,
                overrides = overrides,
                groupings = groupings,
                currentBalance = currentBalance,
                today = LocalDate.now(),
                endDate = currentEndDate,
                searchQuery = searchQuery,
            ),
        )
        displayedBalance = entries.firstOrNull { it.occurrence == null }?.balance ?: 0.0
        updateBalanceCard(displayedBalance)
        feedAdapter.entries = entries.filter { it.occurrence != null }
    }

    private fun showEditModeDialog(entry: FeedEntry) {
        val actions = buildEditActions(entry)
        if (actions.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Редактировать")
            .setItems(actions.map { it.title }.toTypedArray()) { _, which ->
                actions[which].run()
            }
            .show()
    }

    private fun buildEditActions(entry: FeedEntry): List<EditAction> {
        val occurrence = entry.occurrence ?: return emptyList()
        if (!isPeriodicEntry(entry)) return emptyList()

        val actions = mutableListOf(
            EditAction("Только эту запись") { openEditScreen(occurrence, EditMode.SINGLE) },
            EditAction("Все записи") { openEditScreen(occurrence, EditMode.ALL) },
            EditAction("Все последующие записи") { openEditScreen(occurrence, EditMode.SUBSEQUENT) },
        )
        if (entry.groupingPeriod != null) {
            actions += EditAction("Разгруппировать") {
                repository.deleteGrouping(occurrence.sourceTransactionId)
                reminderScheduler.rescheduleAll(repository)
                reloadData()
            }
        } else {
            actions += EditAction("Группировать за неделю") { groupOccurrence(occurrence, GroupingPeriod.WEEK) }
            actions += EditAction("Группировать за месяц") { groupOccurrence(occurrence, GroupingPeriod.MONTH) }
            actions += EditAction("Группировать за год") { groupOccurrence(occurrence, GroupingPeriod.YEAR) }
        }
        return actions
    }

    private fun openEditScreen(occurrence: TransactionOccurrence, mode: EditMode) {
        pendingOccurrence = occurrence
        pendingMode = mode
        val editable = editableTransaction(occurrence, mode)
        startActivityForResult(TransactionEditorActivity.intent(this, editable), UiConfig.REQUEST_EDIT)
    }

    private fun editableTransaction(occurrence: TransactionOccurrence, mode: EditMode): BudgetTransaction {
        return when (mode) {
            EditMode.ALL -> transactions.firstOrNull { it.id == occurrence.sourceTransactionId } ?: occurrence.transaction
            EditMode.SINGLE, EditMode.SUBSEQUENT -> occurrence.transaction.copy(startDate = occurrence.date)
        }
    }

    private fun groupOccurrence(occurrence: TransactionOccurrence, period: GroupingPeriod) {
        repository.upsertGrouping(occurrence.sourceTransactionId, period)
        reminderScheduler.rescheduleAll(repository)
        reloadData()
    }

    private fun isPeriodicEntry(entry: FeedEntry): Boolean {
        val occurrence = entry.occurrence ?: return false
        return isPeriodicOccurrence(occurrence)
    }

    private fun showDeleteModeDialog(occurrence: TransactionOccurrence) {
        val modes = arrayOf(EditMode.SINGLE, EditMode.ALL, EditMode.SUBSEQUENT)
        AlertDialog.Builder(this)
            .setTitle("Удалить")
            .setItems(arrayOf("Только эту запись", "Все записи", "Все последующие записи")) { _, which ->
                showDeleteConfirmationDialog(occurrence, modes[which])
            }
            .show()
    }

    private fun showDeleteConfirmationDialog(occurrence: TransactionOccurrence, mode: EditMode) {
        AlertDialog.Builder(this)
            .setTitle("Удалить запись?")
            .setMessage(deleteConfirmationMessage(occurrence, mode))
            .setPositiveButton("Удалить") { _, _ ->
                editor.deleteOccurrence(occurrence, mode)
                reminderScheduler.rescheduleAll(repository)
                reloadData()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun deleteConfirmationMessage(occurrence: TransactionOccurrence, mode: EditMode): String {
        val name = occurrence.transaction.name
        val date = occurrence.date.format(DATE_FORMATTER)
        if (!isPeriodicOccurrence(occurrence)) return "Удалить запись \"$name\"?"

        return when (mode) {
            EditMode.SINGLE -> "Удалить только запись \"$name\" за $date?"
            EditMode.ALL -> "Удалить все записи \"$name\"?"
            EditMode.SUBSEQUENT -> "Удалить запись \"$name\" за $date и все последующие?"
        }
    }

    private fun isPeriodicOccurrence(occurrence: TransactionOccurrence): Boolean {
        val original = transactions.firstOrNull { it.id == occurrence.sourceTransactionId }
        val periodicity = original?.periodicity ?: occurrence.transaction.periodicity
        return periodicity != Periodicity.NONE
    }

    private fun showCurrentBalanceDialog(shownBalance: Double) {
        val input = EditText(this).apply {
            hint = UiConfig.BALANCE_PLACEHOLDER
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            keyListener = DigitsKeyListener.getInstance("0123456789-")
            setSingleLine(true)
            setText(shownBalance.roundToLong().toString())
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
                if (value == null) {
                    input.error = "Введите целое число"
                } else {
                    val today = LocalDate.now()
                    repository.setCurrentBalance(value, today)
                    currentBalance = CurrentBalance(value, today)
                    rebuildEntries()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun exportDatabase() {
        try {
            repository.close()
            val sendIntent = backupService.createExportIntent()
            attachRepository()
            startActivity(Intent.createChooser(sendIntent, "Экспорт базы данных"))
        } catch (error: Exception) {
            attachRepository()
            Toast.makeText(this, "Не удалось экспортировать базу: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openDatabaseImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, UiConfig.REQUEST_IMPORT_DB)
    }

    private fun importDatabase(uri: Uri?) {
        if (uri == null) return

        try {
            repository.close()
            backupService.importDatabase(uri)
            attachRepository()
            reminderScheduler.rescheduleAll(repository)
            reloadData()
            Toast.makeText(this, "База данных импортирована", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            attachRepository()
            reloadData()
            Toast.makeText(this, "Не удалось импортировать базу: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun configureWindow() {
        window.statusBarColor = UiConfig.background
        window.navigationBarColor = UiConfig.background
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), UiConfig.REQUEST_NOTIFICATIONS)
        }
    }

    private fun updateBalanceCard(balance: Double) {
        if (!::balanceAmountView.isInitialized) return
        val color = if (balance >= 0) UiConfig.income else UiConfig.expense
        val softColor = if (balance >= 0) UiConfig.incomeSoft else UiConfig.expenseSoft
        val icon = if (balance >= 0) R.drawable.ic_trend_up else R.drawable.ic_trend_down
        balanceAmountView.text = formatMoney(balance)
        balanceAmountView.setTextColor(color)
        balanceTrendContainer.background = roundedBackground(softColor, dp(18))
        balanceTrendIcon.setImageResource(icon)
        balanceTrendIcon.setColorFilter(color)
    }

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

    private data class EditAction(
        val title: String,
        val run: () -> Unit,
    )

    companion object {
        private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    }
}

private fun EditText.addTextChangedListener(afterTextChanged: (CharSequence) -> Unit) {
    addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = afterTextChanged(s?.toString().orEmpty())
        override fun afterTextChanged(s: android.text.Editable?) = Unit
    })
}
