package com.stanislavlyalin.budget_planner

import java.time.LocalDate

object OccurrenceCalculator {
    fun getOccurrencesInRange(
        transactions: List<BudgetTransaction>,
        startRange: LocalDate,
        endRange: LocalDate,
        overrides: List<OccurrenceOverride>,
    ): List<TransactionOccurrence> {
        val overrideByKey = overrides.associateBy { it.transactionId to it.date }
        val occurrences = mutableListOf<TransactionOccurrence>()

        for (transaction in transactions) {
            for (occurrence in generateOccurrences(transaction, startRange, endRange)) {
                val override = overrideByKey[transaction.id to occurrence.date]
                when {
                    override == null -> occurrences += occurrence
                    override.replacement != null -> {
                        occurrences += TransactionOccurrence(
                            transaction = override.replacement,
                            date = override.date,
                            sourceTransactionId = transaction.id,
                        )
                    }
                }
            }
        }

        return occurrences.sortedWith(compareBy<TransactionOccurrence> { it.date }.thenBy { it.transaction.name })
    }

    private fun generateOccurrences(
        transaction: BudgetTransaction,
        startRange: LocalDate,
        endRange: LocalDate,
    ): List<TransactionOccurrence> {
        val occurrences = mutableListOf<TransactionOccurrence>()
        var occurrenceDate = transaction.startDate

        if (transaction.periodicity == Periodicity.NONE) {
            if (!occurrenceDate.isBefore(startRange) && !occurrenceDate.isAfter(endRange)) {
                occurrences += TransactionOccurrence(transaction, occurrenceDate)
            }
            return occurrences
        }

        while (occurrenceDate.isBefore(startRange)) {
            occurrenceDate = nextOccurrence(occurrenceDate, transaction.periodicity)
            if (transaction.endDate != null && occurrenceDate.isAfter(transaction.endDate)) return occurrences
        }

        while (!occurrenceDate.isAfter(endRange)) {
            if (transaction.endDate != null && occurrenceDate.isAfter(transaction.endDate)) break
            occurrences += TransactionOccurrence(transaction, occurrenceDate)
            occurrenceDate = nextOccurrence(occurrenceDate, transaction.periodicity)
        }

        return occurrences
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
}
