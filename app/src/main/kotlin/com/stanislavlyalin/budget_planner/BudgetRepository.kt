package com.stanislavlyalin.budget_planner

import java.time.LocalDate

interface BudgetRepository {
    fun getTransactions(): List<BudgetTransaction>
    fun getOverrides(): List<OccurrenceOverride>
    fun getGroupings(): List<TransactionGrouping>
    fun getCurrentBalance(): CurrentBalance?
    fun insertTransaction(transaction: BudgetTransaction): Long
    fun updateTransaction(transaction: BudgetTransaction)
    fun deleteTransaction(transactionId: Long)
    fun upsertOverride(override: OccurrenceOverride)
    fun deleteOverridesForTransaction(transactionId: Long)
    fun upsertGrouping(transactionId: Long, period: GroupingPeriod)
    fun deleteGrouping(transactionId: Long)
    fun setCurrentBalance(balance: Long, date: LocalDate)
    fun close()
}
