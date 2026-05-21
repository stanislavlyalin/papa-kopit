package com.stanislavlyalin.budget_planner

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate
import java.time.LocalDateTime

class BudgetDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL,
                name TEXT NOT NULL,
                amount REAL NOT NULL,
                start_date TEXT NOT NULL,
                periodicity TEXT NOT NULL,
                end_date TEXT,
                reminder_at TEXT
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE occurrence_overrides (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                transaction_id INTEGER NOT NULL,
                date TEXT NOT NULL,
                replacement_type TEXT,
                replacement_name TEXT,
                replacement_amount REAL,
                replacement_start_date TEXT,
                replacement_periodicity TEXT,
                replacement_end_date TEXT,
                replacement_reminder_at TEXT,
                UNIQUE(transaction_id, date),
                FOREIGN KEY(transaction_id) REFERENCES transactions(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        createGroupingsTable(db)
        createSettingsTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createGroupingsTable(db)
        }
        if (oldVersion < 3) {
            createSettingsTable(db)
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE transactions ADD COLUMN reminder_at TEXT")
            db.execSQL("ALTER TABLE occurrence_overrides ADD COLUMN replacement_reminder_at TEXT")
        }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    fun getTransactions(): List<BudgetTransaction> = readableDatabase.query(
        "transactions",
        null,
        null,
        null,
        null,
        null,
        "start_date ASC, name ASC",
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    BudgetTransaction(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        type = TransactionType.valueOf(cursor.getString(cursor.getColumnIndexOrThrow("type"))),
                        name = cursor.getString(cursor.getColumnIndexOrThrow("name")),
                        amount = cursor.getDouble(cursor.getColumnIndexOrThrow("amount")),
                        startDate = LocalDate.parse(cursor.getString(cursor.getColumnIndexOrThrow("start_date"))),
                        periodicity = Periodicity.valueOf(cursor.getString(cursor.getColumnIndexOrThrow("periodicity"))),
                        endDate = cursor.getStringOrNull("end_date")?.let(LocalDate::parse),
                        reminderAt = cursor.getStringOrNull("reminder_at")?.let(LocalDateTime::parse),
                    ),
                )
            }
        }
    }

    fun getOverrides(): List<OccurrenceOverride> = readableDatabase.query(
        "occurrence_overrides",
        null,
        null,
        null,
        null,
        null,
        "date ASC",
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                val replacementName = cursor.getStringOrNull("replacement_name")
                add(
                    OccurrenceOverride(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        transactionId = cursor.getLong(cursor.getColumnIndexOrThrow("transaction_id")),
                        date = LocalDate.parse(cursor.getString(cursor.getColumnIndexOrThrow("date"))),
                        replacement = if (replacementName == null) {
                            null
                        } else {
                            BudgetTransaction(
                                id = cursor.getLong(cursor.getColumnIndexOrThrow("transaction_id")),
                                type = TransactionType.valueOf(cursor.getString(cursor.getColumnIndexOrThrow("replacement_type"))),
                                name = replacementName,
                                amount = cursor.getDouble(cursor.getColumnIndexOrThrow("replacement_amount")),
                                startDate = LocalDate.parse(cursor.getString(cursor.getColumnIndexOrThrow("replacement_start_date"))),
                                periodicity = Periodicity.valueOf(cursor.getString(cursor.getColumnIndexOrThrow("replacement_periodicity"))),
                                endDate = cursor.getStringOrNull("replacement_end_date")?.let(LocalDate::parse),
                                reminderAt = cursor.getStringOrNull("replacement_reminder_at")?.let(LocalDateTime::parse),
                            )
                        },
                    ),
                )
            }
        }
    }

    fun getGroupings(): List<TransactionGrouping> = readableDatabase.query(
        "transaction_groupings",
        null,
        null,
        null,
        null,
        null,
        "transaction_id ASC",
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    TransactionGrouping(
                        transactionId = cursor.getLong(cursor.getColumnIndexOrThrow("transaction_id")),
                        period = GroupingPeriod.valueOf(cursor.getString(cursor.getColumnIndexOrThrow("period"))),
                    ),
                )
            }
        }
    }

    fun insertTransaction(transaction: BudgetTransaction): Long {
        return writableDatabase.insert("transactions", null, transactionValues(transaction))
    }

    fun updateTransaction(transaction: BudgetTransaction) {
        writableDatabase.update(
            "transactions",
            transactionValues(transaction),
            "id = ?",
            arrayOf(transaction.id.toString()),
        )
    }

    fun deleteTransaction(transactionId: Long) {
        writableDatabase.delete("transactions", "id = ?", arrayOf(transactionId.toString()))
    }

    fun upsertOverride(override: OccurrenceOverride) {
        val values = ContentValues().apply {
            put("transaction_id", override.transactionId)
            put("date", override.date.toString())
            if (override.replacement == null) {
                putNull("replacement_type")
                putNull("replacement_name")
                putNull("replacement_amount")
                putNull("replacement_start_date")
                putNull("replacement_periodicity")
                putNull("replacement_end_date")
                putNull("replacement_reminder_at")
            } else {
                put("replacement_type", override.replacement.type.name)
                put("replacement_name", override.replacement.name)
                put("replacement_amount", override.replacement.amount)
                put("replacement_start_date", override.replacement.startDate.toString())
                put("replacement_periodicity", override.replacement.periodicity.name)
                put("replacement_end_date", override.replacement.endDate?.toString())
                put("replacement_reminder_at", override.replacement.reminderAt?.toString())
            }
        }
        writableDatabase.insertWithOnConflict(
            "occurrence_overrides",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun deleteOverridesForTransaction(transactionId: Long) {
        writableDatabase.delete("occurrence_overrides", "transaction_id = ?", arrayOf(transactionId.toString()))
    }

    fun upsertGrouping(transactionId: Long, period: GroupingPeriod) {
        val values = ContentValues().apply {
            put("transaction_id", transactionId)
            put("period", period.name)
        }
        writableDatabase.insertWithOnConflict(
            "transaction_groupings",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun deleteGrouping(transactionId: Long) {
        writableDatabase.delete("transaction_groupings", "transaction_id = ?", arrayOf(transactionId.toString()))
    }

    fun getCurrentBalance(): CurrentBalance? {
        val amount = getSetting(KEY_CURRENT_BALANCE)?.toLongOrNull() ?: return null
        val date = getSetting(KEY_CURRENT_BALANCE_DATE)?.let(LocalDate::parse)
        return CurrentBalance(amount, date)
    }

    fun setCurrentBalance(balance: Long, date: LocalDate) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            upsertSetting(db, KEY_CURRENT_BALANCE, balance.toString())
            upsertSetting(db, KEY_CURRENT_BALANCE_DATE, date.toString())
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun getSetting(key: String): String? = readableDatabase.query(
        "app_settings",
        arrayOf("value"),
        "key = ?",
        arrayOf(key),
        null,
        null,
        null,
    ).use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow("value")) else null
    }

    private fun upsertSetting(db: SQLiteDatabase, key: String, value: String) {
        val values = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        db.insertWithOnConflict(
            "app_settings",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    private fun createGroupingsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS transaction_groupings (
                transaction_id INTEGER PRIMARY KEY,
                period TEXT NOT NULL,
                FOREIGN KEY(transaction_id) REFERENCES transactions(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
    }

    private fun createSettingsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS app_settings (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            )
            """.trimIndent(),
        )
    }

    private fun transactionValues(transaction: BudgetTransaction): ContentValues = ContentValues().apply {
        put("type", transaction.type.name)
        put("name", transaction.name)
        put("amount", transaction.amount)
        put("start_date", transaction.startDate.toString())
        put("periodicity", transaction.periodicity.name)
        put("end_date", transaction.endDate?.toString())
        put("reminder_at", transaction.reminderAt?.toString())
    }

    private fun android.database.Cursor.getStringOrNull(column: String): String? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getString(index)
    }

    companion object {
        const val DB_NAME = "papakopit.db"
        private const val DB_VERSION = 4
        private const val KEY_CURRENT_BALANCE = "current_balance"
        private const val KEY_CURRENT_BALANCE_DATE = "current_balance_date"
    }
}
