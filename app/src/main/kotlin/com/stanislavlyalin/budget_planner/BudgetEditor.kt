package com.stanislavlyalin.budget_planner

class BudgetEditor(private val repository: BudgetRepository) {
    fun saveEditedTransaction(occurrence: TransactionOccurrence, mode: EditMode, transaction: BudgetTransaction) {
        when (mode) {
            EditMode.SINGLE -> saveSingleOccurrence(occurrence, transaction)
            EditMode.ALL -> {
                repository.updateTransaction(transaction.copy(id = occurrence.sourceTransactionId))
                repository.deleteOverridesForTransaction(occurrence.sourceTransactionId)
            }
            EditMode.SUBSEQUENT -> {
                val original = repository.getTransactions().firstOrNull { it.id == occurrence.sourceTransactionId } ?: return
                repository.updateTransaction(original.copy(endDate = occurrence.date.minusDays(1)))
                repository.insertTransaction(transaction.copy(id = 0, startDate = occurrence.date))
            }
        }
    }

    fun deleteOccurrence(occurrence: TransactionOccurrence, mode: EditMode) {
        when (mode) {
            EditMode.SINGLE -> repository.upsertOverride(
                OccurrenceOverride(transactionId = occurrence.sourceTransactionId, date = occurrence.date),
            )
            EditMode.ALL -> repository.deleteTransaction(occurrence.sourceTransactionId)
            EditMode.SUBSEQUENT -> {
                val original = repository.getTransactions().firstOrNull { it.id == occurrence.sourceTransactionId } ?: return
                repository.updateTransaction(original.copy(endDate = occurrence.date.minusDays(1)))
            }
        }
    }

    private fun saveSingleOccurrence(occurrence: TransactionOccurrence, transaction: BudgetTransaction) {
        if (occurrence.transaction.periodicity == Periodicity.NONE) {
            repository.updateTransaction(transaction.copy(id = occurrence.sourceTransactionId))
        } else {
            repository.upsertOverride(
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
}
