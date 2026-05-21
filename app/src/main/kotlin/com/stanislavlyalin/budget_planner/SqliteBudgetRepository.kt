package com.stanislavlyalin.budget_planner

import android.content.Context
import java.time.LocalDate

class SqliteBudgetRepository(context: Context) : BudgetRepository {
    private var database = BudgetDatabase(context.applicationContext)

    override fun getTransactions(): List<BudgetTransaction> = database.getTransactions()
    override fun getOverrides(): List<OccurrenceOverride> = database.getOverrides()
    override fun getGroupings(): List<TransactionGrouping> = database.getGroupings()
    override fun getCurrentBalance(): CurrentBalance? = database.getCurrentBalance()
    override fun insertTransaction(transaction: BudgetTransaction): Long = database.insertTransaction(transaction)
    override fun updateTransaction(transaction: BudgetTransaction) = database.updateTransaction(transaction)
    override fun deleteTransaction(transactionId: Long) = database.deleteTransaction(transactionId)
    override fun upsertOverride(override: OccurrenceOverride) = database.upsertOverride(override)
    override fun deleteOverridesForTransaction(transactionId: Long) = database.deleteOverridesForTransaction(transactionId)
    override fun upsertGrouping(transactionId: Long, period: GroupingPeriod) = database.upsertGrouping(transactionId, period)
    override fun deleteGrouping(transactionId: Long) = database.deleteGrouping(transactionId)
    override fun setCurrentBalance(balance: Long, date: LocalDate) = database.setCurrentBalance(balance, date)

    override fun close() {
        database.close()
    }
}
