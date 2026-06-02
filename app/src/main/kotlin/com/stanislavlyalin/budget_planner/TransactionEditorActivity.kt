package com.stanislavlyalin.budget_planner

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class TransactionEditorActivity : Activity() {
    private lateinit var incomeSegment: LinearLayout
    private lateinit var expenseSegment: LinearLayout
    private lateinit var incomeSegmentLabel: TextView
    private lateinit var expenseSegmentLabel: TextView
    private lateinit var incomeSegmentIcon: ImageView
    private lateinit var expenseSegmentIcon: ImageView
    private lateinit var nameInput: EditText
    private lateinit var amountInput: EditText
    private lateinit var periodicityValue: TextView
    private lateinit var dateValue: TextView
    private lateinit var reminderSwitch: Switch
    private lateinit var reminderTimeButton: TextView

    private var selectedType: TransactionType = TransactionType.INCOME
    private var selectedPeriodicity: Periodicity = Periodicity.NONE
    private var selectedDate: LocalDate = LocalDate.now()
    private var selectedReminderTime: LocalTime? = null
    private var reminderEnabled: Boolean = true
    private var editingId: Long = 0
    private var editingEndDate: LocalDate? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureWindow()
        val source = intent.getTransactionOrNull()
        if (source != null) {
            editingId = source.id
            selectedType = source.type
            selectedPeriodicity = source.periodicity
            selectedDate = source.startDate
            editingEndDate = source.endDate
            selectedReminderTime = source.reminderAt?.toLocalTime()
            reminderEnabled = selectedReminderTime != null
        }
        setContentView(buildContent(source))
    }

    private fun buildContent(source: BudgetTransaction?): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiConfig.background)
        }

        root.addView(toolbar(source), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(UiConfig.TOOLBAR_HEIGHT_DP)))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(UiConfig.SCREEN_PADDING_DP), 0, dp(UiConfig.SCREEN_PADDING_DP), dp(24))
        }
        content.addView(typeToggle(), spacedParams(dp(UiConfig.SEGMENT_HEIGHT_DP), top = dp(2), bottom = dp(10)))
        content.addView(nameCard(source), spacedParams(dp(UiConfig.EDITOR_CARD_HEIGHT_DP), bottom = dp(9)))
        content.addView(amountCard(source), spacedParams(dp(120), bottom = dp(9)))
        content.addView(periodicityRow(), spacedParams(dp(UiConfig.EDITOR_ROW_HEIGHT_DP), bottom = dp(7)))
        content.addView(dateRow(), spacedParams(dp(UiConfig.EDITOR_ROW_HEIGHT_DP), bottom = dp(7)))
        content.addView(reminderRow(), spacedParams(dp(UiConfig.EDITOR_ROW_HEIGHT_DP), bottom = dp(7)))
        content.addView(reminderTimeRow(), spacedParams(dp(UiConfig.EDITOR_ROW_HEIGHT_DP), bottom = dp(13)))
        content.addView(saveButton(), spacedParams(dp(64)))

        root.addView(ScrollView(this).apply {
            setBackgroundColor(UiConfig.background)
            clipToPadding = false
            addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        updateTypeSegments()
        updateReminderButton()
        return root
    }

    private fun toolbar(source: BudgetTransaction?): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(UiConfig.background)
            setPadding(dp(4), 0, dp(UiConfig.SCREEN_PADDING_DP), 0)

            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_arrow_back)
                setColorFilter(UiConfig.text)
                contentDescription = "Назад"
                background = null
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setOnClickListener { finish() }
            }, LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.MATCH_PARENT))

            addView(TextView(context).apply {
                text = if (source == null) "Добавить запись" else "Редактировать запись"
                setTextColor(UiConfig.text)
                textSize = 25f
                gravity = Gravity.CENTER_VERTICAL
                includeFontPadding = false
                setTypeface(typeface, Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }

    private fun typeToggle(): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = roundedBackground(UiConfig.card, dp(UiConfig.EDITOR_CARD_RADIUS_DP), UiConfig.cardBorder)
            elevation = dp(2).toFloat()

            incomeSegment = typeSegment(TransactionType.INCOME, R.drawable.ic_trend_up, "Доход")
            expenseSegment = typeSegment(TransactionType.EXPENSE, R.drawable.ic_trend_down, "Расход")
            addView(incomeSegment, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            addView(expenseSegment, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }

    private fun typeSegment(type: TransactionType, iconRes: Int, title: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedBackground(Color.TRANSPARENT, dp(14))
            setOnClickListener {
                selectedType = type
                updateTypeSegments()
            }

            val icon = ImageView(context).apply {
                setImageResource(iconRes)
            }
            val label = TextView(context).apply {
                text = title
                textSize = 18f
                includeFontPadding = false
                setTypeface(typeface, Typeface.BOLD)
            }
            if (type == TransactionType.INCOME) {
                incomeSegmentIcon = icon
                incomeSegmentLabel = label
            } else {
                expenseSegmentIcon = icon
                expenseSegmentLabel = label
            }
            addView(icon, LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                rightMargin = dp(12)
            })
            addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

    private fun nameCard(source: BudgetTransaction?): View =
        fieldCard(
            iconRes = R.drawable.ic_note,
            iconColor = UiConfig.iconMuted,
        ) { column ->
            column.addView(cardLabel("Название"), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)))
            nameInput = EditText(this).apply {
                hint = "Например, зарплата или аренда"
                setText(source?.name.orEmpty())
                setSingleLine(true)
                textSize = 20f
                setTextColor(UiConfig.text)
                setHintTextColor(UiConfig.textMuted)
                background = null
                setPadding(0, 0, 0, 0)
            }
            column.addView(nameInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)))
        }

    private fun amountCard(source: BudgetTransaction?): View =
        fieldCard(
            iconRes = R.drawable.ic_calculator,
            iconColor = UiConfig.iconMuted,
            iconBackground = UiConfig.blueSoft,
        ) { column ->
            column.addView(cardLabel("Сумма"), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)))
            column.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                amountInput = EditText(context).apply {
                    hint = "0"
                    inputType = InputType.TYPE_CLASS_NUMBER or
                        InputType.TYPE_NUMBER_FLAG_DECIMAL or
                        InputType.TYPE_NUMBER_FLAG_SIGNED
                    setText(source?.amount?.let(::formatAmountInput).orEmpty())
                    setSingleLine(true)
                    textSize = 42f
                    setTextColor(UiConfig.text)
                    setHintTextColor(UiConfig.text)
                    background = null
                    includeFontPadding = false
                    setPadding(0, 0, 0, 0)
                }
                addView(amountInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
                addView(TextView(context).apply {
                    text = "₽"
                    textSize = 42f
                    includeFontPadding = false
                    setTextColor(UiConfig.text)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(62)))
        }

    private fun periodicityRow(): View {
        periodicityValue = valueText(periodicityLabel(selectedPeriodicity))
        return selectionRow(
            iconRes = R.drawable.ic_repeat,
            iconColor = UiConfig.repeat,
            iconBackground = UiConfig.repeatSoft,
            title = "Периодичность",
            valueView = periodicityValue,
        ) { pickPeriodicity() }
    }

    private fun dateRow(): View {
        dateValue = valueText(dateLabel())
        return selectionRow(
            iconRes = R.drawable.ic_calendar,
            iconColor = UiConfig.blue,
            iconBackground = UiConfig.blueSoft,
            title = "Дата начала",
            valueView = dateValue,
        ) { pickDate() }
    }

    private fun reminderRow(): View {
        reminderSwitch = Switch(this).apply {
            showText = false
            isChecked = reminderEnabled
            setOnCheckedChangeListener { _, checked ->
                reminderEnabled = checked
                updateReminderButton()
            }
        }
        return settingRow(
            iconRes = R.drawable.ic_bell,
            iconColor = UiConfig.warning,
            iconBackground = UiConfig.warningSoft,
            title = "Прислать уведомление",
            subtitle = "Напомним вам о записи",
            trailing = reminderSwitch,
        )
    }

    private fun reminderTimeRow(): View {
        reminderTimeButton = TextView(this).apply {
            text = "Выбрать"
            gravity = Gravity.CENTER
            textSize = 16f
            includeFontPadding = false
            setTextColor(UiConfig.blue)
            setTypeface(typeface, Typeface.BOLD)
            background = roundedBackground(UiConfig.blueSoft, dp(12))
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { openReminderTimePicker() }
        }
        return settingRow(
            iconRes = R.drawable.ic_clock,
            iconColor = UiConfig.blue,
            iconBackground = UiConfig.blueSoft,
            title = "Время уведомления",
            trailing = reminderTimeButton,
            trailingWide = true,
        ).apply {
            setOnClickListener { openReminderTimePicker() }
        }
    }

    private fun selectionRow(
        iconRes: Int,
        iconColor: Int,
        iconBackground: Int,
        title: String,
        valueView: TextView,
        action: () -> Unit,
    ): View {
        val chevron = ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_right)
            setColorFilter(UiConfig.iconMuted)
        }
        return settingRow(
            iconRes = iconRes,
            iconColor = iconColor,
            iconBackground = iconBackground,
            title = title,
            subtitleView = valueView,
            trailing = chevron,
        ).apply {
            setOnClickListener { action() }
        }
    }

    private fun settingRow(
        iconRes: Int,
        iconColor: Int,
        iconBackground: Int,
        title: String,
        subtitle: String? = null,
        subtitleView: TextView? = null,
        trailing: View? = null,
        trailingWide: Boolean = false,
    ): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(12), 0)
            background = roundedBackground(UiConfig.card, dp(UiConfig.EDITOR_CARD_RADIUS_DP), UiConfig.cardBorder)
            elevation = dp(2).toFloat()

            addView(iconBubble(iconRes, iconColor, iconBackground), LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                rightMargin = dp(12)
            })

            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = title
                    textSize = 17f
                    includeFontPadding = false
                    setTextColor(UiConfig.text)
                    setTypeface(typeface, Typeface.BOLD)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(if (subtitleView == null && subtitle == null) 34 else 30)))
                if (subtitleView != null || subtitle != null) {
                    val value = subtitleView ?: valueText(subtitle.orEmpty())
                    addView(value, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(24)))
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))

            if (trailing != null) {
                val trailingWidth = if (trailingWide) dp(100) else ViewGroup.LayoutParams.WRAP_CONTENT
                addView(trailing, LinearLayout.LayoutParams(trailingWidth, dp(48)))
            }
        }

    private fun fieldCard(
        iconRes: Int,
        iconColor: Int,
        iconBackground: Int = Color.TRANSPARENT,
        content: (LinearLayout) -> Unit,
    ): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), 0, dp(22), 0)
            background = roundedBackground(UiConfig.card, dp(UiConfig.EDITOR_CARD_RADIUS_DP), UiConfig.cardBorder)
            elevation = dp(2).toFloat()

            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                content(this)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))

            addView(iconBubble(iconRes, iconColor, iconBackground), LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                leftMargin = dp(16)
            })
        }

    private fun iconBubble(iconRes: Int, iconColor: Int, backgroundColor: Int): View =
        FrameLayout(this).apply {
            background = roundedBackground(backgroundColor, dp(24))
            addView(ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(iconColor)
            }, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
        }

    private fun cardLabel(title: String): TextView =
        TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(UiConfig.textMuted)
            includeFontPadding = false
            gravity = Gravity.BOTTOM
        }

    private fun valueText(value: String): TextView =
        TextView(this).apply {
            text = value
            textSize = 16f
            setTextColor(UiConfig.textMuted)
            includeFontPadding = false
            gravity = Gravity.TOP
            maxLines = 1
        }

    private fun saveButton(): View =
        TextView(this).apply {
            text = "СОХРАНИТЬ"
            gravity = Gravity.CENTER
            textSize = 18f
            includeFontPadding = false
            setTextColor(Color.WHITE)
            background = roundedBackground(UiConfig.blue, dp(14))
            elevation = dp(3).toFloat()
            setOnClickListener { save() }
        }

    private fun pickPeriodicity() {
        val labels = Periodicity.values().map(::periodicityLabel).toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Периодичность")
            .setSingleChoiceItems(labels, selectedPeriodicity.ordinal) { dialog, which ->
                selectedPeriodicity = Periodicity.values()[which]
                periodicityValue.text = periodicityLabel(selectedPeriodicity)
                dialog.dismiss()
            }
            .show()
    }

    private fun pickDate() {
        DatePickerDialog(
            this,
            { _, year, month, day ->
                selectedDate = LocalDate.of(year, month + 1, day)
                dateValue.text = dateLabel()
                updateReminderButton()
            },
            selectedDate.year,
            selectedDate.monthValue - 1,
            selectedDate.dayOfMonth,
        ).show()
    }

    private fun openReminderTimePicker() {
        if (!reminderSwitch.isChecked) {
            reminderSwitch.isChecked = true
        }
        pickReminderTime()
    }

    private fun pickReminderTime() {
        val current = selectedReminderTime ?: defaultReminderTime()
        TimePickerDialog(
            this,
            { _, hour, minute ->
                selectedReminderTime = LocalTime.of(hour, minute)
                updateReminderButton()
            },
            current.hour,
            current.minute,
            true,
        ).show()
    }

    private fun updateTypeSegments() {
        if (!::incomeSegment.isInitialized || !::expenseSegment.isInitialized) return
        val incomeSelected = selectedType == TransactionType.INCOME
        incomeSegment.background = roundedBackground(if (incomeSelected) UiConfig.incomeSoft else Color.TRANSPARENT, dp(13))
        expenseSegment.background = roundedBackground(if (!incomeSelected) UiConfig.expenseSoft else Color.TRANSPARENT, dp(13))
        incomeSegmentLabel.setTextColor(if (incomeSelected) UiConfig.income else UiConfig.textMuted)
        expenseSegmentLabel.setTextColor(if (!incomeSelected) UiConfig.expense else UiConfig.textMuted)
        incomeSegmentIcon.setColorFilter(if (incomeSelected) UiConfig.income else UiConfig.textMuted)
        expenseSegmentIcon.setColorFilter(if (!incomeSelected) UiConfig.expense else UiConfig.textMuted)
    }

    private fun updateReminderButton() {
        if (!::reminderSwitch.isInitialized || !::reminderTimeButton.isInitialized) return
        val enabled = reminderSwitch.isChecked
        reminderTimeButton.isEnabled = enabled
        reminderTimeButton.alpha = if (enabled) 1f else 0.55f
        reminderTimeButton.text = selectedReminderTime?.format(REMINDER_TIME_FORMATTER) ?: "Выбрать"
    }

    private fun save() {
        val name = nameInput.text.toString().trim()
        val amount = amountInput.text.toString().replace(" ", "").replace(',', '.').toDoubleOrNull()
        if (name.isBlank()) {
            Toast.makeText(this, "Введите название", Toast.LENGTH_SHORT).show()
            return
        }
        if (amount == null || amount <= 0) {
            Toast.makeText(this, "Введите положительную сумму", Toast.LENGTH_SHORT).show()
            return
        }
        val reminderAt = selectedReminderTime?.let { selectedDate.atTime(it) }
        if (reminderSwitch.isChecked && reminderAt == null) {
            Toast.makeText(this, "Выберите время уведомления", Toast.LENGTH_SHORT).show()
            return
        }
        if (
            reminderSwitch.isChecked &&
            selectedPeriodicity == Periodicity.NONE &&
            reminderAt?.isAfter(LocalDateTime.now()) != true
        ) {
            Toast.makeText(this, "Выберите будущие дату и время уведомления", Toast.LENGTH_SHORT).show()
            return
        }

        val transaction = BudgetTransaction(
            id = editingId,
            type = selectedType,
            name = name,
            amount = amount,
            startDate = selectedDate,
            periodicity = selectedPeriodicity,
            endDate = editingEndDate,
            reminderAt = reminderAt.takeIf { reminderSwitch.isChecked },
        )
        setResult(RESULT_OK, Intent().putTransaction(transaction))
        finish()
    }

    private fun dateLabel(): String = selectedDate.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))

    private fun periodicityLabel(periodicity: Periodicity): String =
        when (periodicity) {
            Periodicity.NONE -> "Нет"
            Periodicity.DAY -> "День"
            Periodicity.WEEK -> "Неделя"
            Periodicity.MONTH -> "Месяц"
            Periodicity.YEAR -> "Год"
        }

    private fun formatAmountInput(amount: Double): String {
        val rounded = amount.roundToLong()
        return if (amount == rounded.toDouble()) rounded.toString() else amount.toString()
    }

    private fun spacedParams(height: Int, top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height).apply {
            topMargin = top
            bottomMargin = bottom
        }

    private fun configureWindow() {
        window.statusBarColor = UiConfig.background
        window.navigationBarColor = UiConfig.background
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private val REMINDER_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        fun intent(context: Context, transaction: BudgetTransaction? = null): Intent {
            return Intent(context, TransactionEditorActivity::class.java).apply {
                if (transaction != null) putTransaction(transaction)
            }
        }

        fun readTransaction(intent: Intent): BudgetTransaction = intent.getTransactionOrNull()
            ?: error("Transaction data is missing")
    }

    private fun defaultReminderTime(): LocalTime =
        LocalDateTime.now().plusHours(1).withSecond(0).withNano(0).toLocalTime()
}

private fun Intent.putTransaction(transaction: BudgetTransaction): Intent {
    putExtra("id", transaction.id)
    putExtra("type", transaction.type.name)
    putExtra("name", transaction.name)
    putExtra("amount", transaction.amount)
    putExtra("startDate", transaction.startDate.toString())
    putExtra("periodicity", transaction.periodicity.name)
    putExtra("endDate", transaction.endDate?.toString())
    putExtra("reminderAt", transaction.reminderAt?.toString())
    return this
}

private fun Intent.getTransactionOrNull(): BudgetTransaction? {
    if (!hasExtra("name")) return null
    return BudgetTransaction(
        id = getLongExtra("id", 0),
        type = TransactionType.valueOf(getStringExtra("type") ?: TransactionType.INCOME.name),
        name = getStringExtra("name").orEmpty(),
        amount = getDoubleExtra("amount", 0.0),
        startDate = LocalDate.parse(getStringExtra("startDate")),
        periodicity = Periodicity.valueOf(getStringExtra("periodicity") ?: Periodicity.NONE.name),
        endDate = getStringExtra("endDate")?.let(LocalDate::parse),
        reminderAt = getStringExtra("reminderAt")?.let(LocalDateTime::parse),
    )
}
