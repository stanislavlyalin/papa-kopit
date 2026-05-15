package com.stanislavlyalin.budget_planner

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs

class TransactionReminderScheduler(private val context: Context) {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun rescheduleAll(repository: BudgetRepository) {
        cancelKnownReminders()

        val reminders = buildReminders(repository.getTransactions(), repository.getOverrides())
        val requestCodes = mutableSetOf<String>()
        reminders.forEach { reminder ->
            if (schedule(reminder)) {
                requestCodes += reminder.requestCode.toString()
            }
        }
        preferences.edit().putStringSet(KEY_REQUEST_CODES, requestCodes).apply()
    }

    private fun cancelKnownReminders() {
        preferences.getStringSet(KEY_REQUEST_CODES, emptySet()).orEmpty().forEach { value ->
            val requestCode = value.toIntOrNull() ?: return@forEach
            alarmManager.cancel(pendingIntent(requestCode, createIntent(requestCode)))
        }
        preferences.edit().remove(KEY_REQUEST_CODES).apply()
    }

    private fun schedule(reminder: Reminder): Boolean {
        val triggerAt = reminder.reminderAt
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        if (triggerAt <= System.currentTimeMillis()) return false

        val pendingIntent = pendingIntent(
            reminder.requestCode,
            createIntent(reminder.requestCode).apply {
                putExtra(TransactionReminderReceiver.EXTRA_TRANSACTION_TYPE, reminder.type.name)
                putExtra(TransactionReminderReceiver.EXTRA_TRANSACTION_NAME, reminder.name)
            },
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        } else {
            alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        }
        return true
    }

    private fun pendingIntent(requestCode: Int, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun createIntent(requestCode: Int): Intent =
        Intent(appContext, TransactionReminderReceiver::class.java).apply {
            data = Uri.parse("papakopit://transaction-reminder/$requestCode")
        }

    companion object {
        private const val PREFERENCES_NAME = "transaction_reminders"
        private const val KEY_REQUEST_CODES = "request_codes"

        fun buildReminders(
            transactions: List<BudgetTransaction>,
            overrides: List<OccurrenceOverride>,
        ): List<Reminder> {
            val overridesByTransaction = overrides.groupBy { it.transactionId }
            val now = LocalDateTime.now()
            return transactions.mapNotNull { transaction ->
                nextReminderForTransaction(transaction, overridesByTransaction[transaction.id].orEmpty(), now)
            }
        }

        private fun nextReminderForTransaction(
            transaction: BudgetTransaction,
            overrides: List<OccurrenceOverride>,
            now: LocalDateTime,
        ): Reminder? {
            if (transaction.reminderAt == null) {
                return nextOverrideReminder(transaction, overrides, now)
            }

            val overrideByDate = overrides.associateBy { it.date }
            var occurrenceDate = transaction.startDate

            while (occurrenceDate.isBefore(now.toLocalDate()) && transaction.periodicity != Periodicity.NONE) {
                occurrenceDate = nextOccurrence(occurrenceDate, transaction.periodicity)
                if (transaction.endDate != null && occurrenceDate.isAfter(transaction.endDate)) return null
            }

            while (transaction.endDate == null || !occurrenceDate.isAfter(transaction.endDate)) {
                val reminder = reminderForOccurrence(transaction, overrideByDate[occurrenceDate], occurrenceDate)
                if (reminder != null && reminder.reminderAt.isAfter(now)) return reminder
                if (transaction.periodicity == Periodicity.NONE) return null
                occurrenceDate = nextOccurrence(occurrenceDate, transaction.periodicity)
            }

            return null
        }

        private fun nextOverrideReminder(
            transaction: BudgetTransaction,
            overrides: List<OccurrenceOverride>,
            now: LocalDateTime,
        ): Reminder? {
            return overrides.mapNotNull { override ->
                val replacement = override.replacement ?: return@mapNotNull null
                val reminderTime = replacement.reminderAt?.toLocalTime() ?: return@mapNotNull null
                val reminderAt = override.date.atTime(reminderTime)
                if (!reminderAt.isAfter(now)) return@mapNotNull null
                Reminder(
                    requestCode = stableRequestCode("transaction:${transaction.id}:${override.date}"),
                    type = replacement.type,
                    name = replacement.name,
                    reminderAt = reminderAt,
                )
            }.minByOrNull { it.reminderAt }
        }

        private fun reminderForOccurrence(
            transaction: BudgetTransaction,
            override: OccurrenceOverride?,
            occurrenceDate: LocalDate,
        ): Reminder? {
            val effectiveTransaction = when {
                override?.replacement != null -> override.replacement
                override != null -> return null
                else -> transaction
            }
            val reminderTime = effectiveTransaction.reminderAt?.toLocalTime() ?: return null
            return Reminder(
                requestCode = stableRequestCode("transaction:${transaction.id}:$occurrenceDate"),
                type = effectiveTransaction.type,
                name = effectiveTransaction.name,
                reminderAt = occurrenceDate.atTime(reminderTime),
            )
        }

        private fun nextOccurrence(current: LocalDate, periodicity: Periodicity): LocalDate {
            return when (periodicity) {
                Periodicity.NONE -> current
                Periodicity.DAY -> current.plusDays(1)
                Periodicity.WEEK -> current.plusWeeks(1)
                Periodicity.MONTH -> current.plusMonths(1)
                Periodicity.YEAR -> current.plusYears(1)
            }
        }

        private fun stableRequestCode(value: String): Int {
            val hash = value.hashCode()
            return if (hash == Int.MIN_VALUE) 0 else abs(hash)
        }
    }
}

data class Reminder(
    val requestCode: Int,
    val type: TransactionType,
    val name: String,
    val reminderAt: LocalDateTime,
)

class TransactionReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val repository = SqliteBudgetRepository(context)
            try {
                TransactionReminderScheduler(context).rescheduleAll(repository)
            } finally {
                repository.close()
            }
            return
        }

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val type = TransactionType.valueOf(
            intent.getStringExtra(EXTRA_TRANSACTION_TYPE) ?: TransactionType.INCOME.name,
        )
        val name = intent.getStringExtra(EXTRA_TRANSACTION_NAME).orEmpty()
        val text = when (type) {
            TransactionType.EXPENSE -> "Напоминание о расходе \"$name\""
            TransactionType.INCOME -> "Напоминание о доходе \"$name\""
        }

        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Напоминания",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }

        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(intent.data?.lastPathSegment?.toIntOrNull() ?: 0, notification)
        rescheduleNextReminder(context)
    }

    companion object {
        const val EXTRA_TRANSACTION_TYPE = "transaction_type"
        const val EXTRA_TRANSACTION_NAME = "transaction_name"
        private const val CHANNEL_ID = "transaction_reminders"

        private fun rescheduleNextReminder(context: Context) {
            val repository = SqliteBudgetRepository(context)
            try {
                TransactionReminderScheduler(context).rescheduleAll(repository)
            } finally {
                repository.close()
            }
        }
    }
}
