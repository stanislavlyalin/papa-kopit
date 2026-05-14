package com.stanislavlyalin.budget_planner

import java.time.LocalDate

enum class TransactionType {
    INCOME,
    EXPENSE
}

enum class Periodicity {
    NONE,
    DAY,
    WEEK,
    MONTH,
    YEAR
}

data class BudgetTransaction(
    val id: Long = 0,
    val type: TransactionType,
    val name: String,
    val amount: Double,
    val startDate: LocalDate,
    val periodicity: Periodicity,
    val endDate: LocalDate? = null,
)

data class OccurrenceOverride(
    val id: Long = 0,
    val transactionId: Long,
    val date: LocalDate,
    val replacement: BudgetTransaction? = null,
)

data class TransactionOccurrence(
    val transaction: BudgetTransaction,
    val date: LocalDate,
    val sourceTransactionId: Long = transaction.id,
)

data class FeedEntry(
    val occurrence: TransactionOccurrence?,
    val balance: Double,
)

enum class EditMode {
    SINGLE,
    ALL,
    SUBSEQUENT,
}
