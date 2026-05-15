package com.stanislavlyalin.budget_planner

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

class TransactionEditorActivity : Activity() {
    private lateinit var typeSpinner: Spinner
    private lateinit var nameInput: EditText
    private lateinit var amountInput: EditText
    private lateinit var periodicitySpinner: Spinner
    private lateinit var dateButton: Button
    private lateinit var reminderCheckBox: CheckBox
    private lateinit var reminderButton: Button
    private var selectedDate: LocalDate = LocalDate.now()
    private var selectedReminderTime: LocalTime? = null
    private var editingId: Long = 0
    private var editingEndDate: LocalDate? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val source = intent.getTransactionOrNull()
        if (source != null) {
            editingId = source.id
            selectedDate = source.startDate
            editingEndDate = source.endDate
            selectedReminderTime = source.reminderAt?.toLocalTime()
        }
        setContentView(buildContent(source))
    }

    private fun buildContent(source: BudgetTransaction?): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            setBackgroundColor(android.graphics.Color.WHITE)

            addView(TextView(context).apply {
                text = if (source == null) "Добавить запись" else "Редактировать запись"
                textSize = 22f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))

            typeSpinner = spinner(listOf("Доход", "Расход"))
            typeSpinner.setSelection(if (source?.type == TransactionType.EXPENSE) 1 else 0)
            addLabeled("Тип", typeSpinner)

            nameInput = EditText(context).apply {
                hint = "Например, зарплата или аренда"
                setText(source?.name.orEmpty())
                setSingleLine(true)
            }
            addLabeled("Название", nameInput)

            amountInput = EditText(context).apply {
                hint = "0,00"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or
                    android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
                setText(source?.amount?.toString().orEmpty())
                setSingleLine(true)
            }
            addLabeled("Сумма", amountInput)

            periodicitySpinner = spinner(listOf("Нет", "День", "Неделя", "Месяц", "Год"))
            periodicitySpinner.setSelection(source?.periodicity?.ordinal ?: 0)
            addLabeled("Периодичность", periodicitySpinner)

            dateButton = Button(context).apply {
                text = dateLabel()
                setOnClickListener { pickDate() }
            }
            addLabeled("Дата начала", dateButton)

            reminderCheckBox = CheckBox(context).apply {
                text = "Прислать уведомление"
                isChecked = selectedReminderTime != null
                setOnCheckedChangeListener { _, checked ->
                    if (checked && selectedReminderTime == null) {
                        selectedReminderTime = defaultReminderTime()
                    }
                    updateReminderButton()
                }
            }
            addView(reminderCheckBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))

            reminderButton = Button(context).apply {
                setOnClickListener { pickReminderTime() }
            }
            updateReminderButton()
            addLabeled("Время уведомления", reminderButton)

            addView(Button(context).apply {
                text = "Сохранить"
                setOnClickListener { save() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply {
                topMargin = dp(20)
            })
        }
    }

    private fun LinearLayout.addLabeled(label: String, view: android.view.View) {
        addView(TextView(context).apply {
            text = label
            textSize = 13f
            gravity = Gravity.BOTTOM
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)))
        addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)))
    }

    private fun spinner(items: List<String>): Spinner {
        return Spinner(this).apply {
            adapter = ArrayAdapter(this@TransactionEditorActivity, android.R.layout.simple_spinner_dropdown_item, items)
        }
    }

    private fun pickDate() {
        DatePickerDialog(
            this,
            { _, year, month, day ->
                selectedDate = LocalDate.of(year, month + 1, day)
                dateButton.text = dateLabel()
                updateReminderButton()
            },
            selectedDate.year,
            selectedDate.monthValue - 1,
            selectedDate.dayOfMonth,
        ).show()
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

    private fun updateReminderButton() {
        if (!::reminderButton.isInitialized) return
        reminderButton.isEnabled = reminderCheckBox.isChecked
        reminderButton.text = selectedReminderTime?.format(REMINDER_TIME_FORMATTER) ?: "Выбрать время"
    }

    private fun save() {
        val name = nameInput.text.toString().trim()
        val amount = amountInput.text.toString().replace(',', '.').toDoubleOrNull()
        if (name.isBlank()) {
            Toast.makeText(this, "Введите название", Toast.LENGTH_SHORT).show()
            return
        }
        if (amount == null || amount <= 0) {
            Toast.makeText(this, "Введите положительную сумму", Toast.LENGTH_SHORT).show()
            return
        }
        val reminderAt = selectedReminderTime?.let { selectedDate.atTime(it) }
        if (reminderCheckBox.isChecked && reminderAt == null) {
            Toast.makeText(this, "Выберите время уведомления", Toast.LENGTH_SHORT).show()
            return
        }
        if (
            reminderCheckBox.isChecked &&
            periodicitySpinner.selectedItemPosition == Periodicity.NONE.ordinal &&
            reminderAt?.isAfter(LocalDateTime.now()) != true
        ) {
            Toast.makeText(this, "Выберите будущие дату и время уведомления", Toast.LENGTH_SHORT).show()
            return
        }

        val transaction = BudgetTransaction(
            id = editingId,
            type = if (typeSpinner.selectedItemPosition == 0) TransactionType.INCOME else TransactionType.EXPENSE,
            name = name,
            amount = amount,
            startDate = selectedDate,
            periodicity = Periodicity.values()[periodicitySpinner.selectedItemPosition],
            endDate = editingEndDate,
            reminderAt = reminderAt.takeIf { reminderCheckBox.isChecked },
        )
        setResult(RESULT_OK, Intent().putTransaction(transaction))
        finish()
    }

    private fun dateLabel(): String = selectedDate.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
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
