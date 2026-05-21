package com.stanislavlyalin.budget_planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

class FeedBuilder {
    fun build(request: FeedRequest): List<FeedEntry> {
        val today = request.today
        val past = pastOccurrences(request)
        var balance = (request.currentBalance?.amount ?: 0L).toDouble() + past.sumOf { signedAmount(it.transaction) }
        val future = OccurrenceCalculator.getOccurrencesInRange(
            request.transactions,
            today,
            request.endDate,
            request.overrides,
        )
        val feed = mutableListOf(FeedEntry(null, balance))
        val groupingByTransactionId = request.groupings.associate { it.transactionId to it.period }

        for (entry in buildFutureEntries(future, groupingByTransactionId)) {
            balance += signedAmount(entry)
            val name = entry.occurrence?.transaction?.name.orEmpty()
            if (request.searchQuery.isBlank() || name.contains(request.searchQuery, ignoreCase = true)) {
                feed += entry.copy(balance = balance)
            }
        }

        return feed
    }

    private fun pastOccurrences(request: FeedRequest): List<TransactionOccurrence> {
        val startDate = request.currentBalance?.date ?: START_DATE
        val endDate = request.today.minusDays(1)
        if (endDate.isBefore(startDate)) return emptyList()

        return OccurrenceCalculator.getOccurrencesInRange(
            request.transactions,
            startDate,
            endDate,
            request.overrides,
        )
    }

    private fun buildFutureEntries(
        occurrences: List<TransactionOccurrence>,
        groupingByTransactionId: Map<Long, GroupingPeriod>,
    ): List<FeedEntry> {
        val grouped = occurrences
            .filter { groupingByTransactionId.containsKey(it.sourceTransactionId) }
            .groupBy {
                val period = groupingByTransactionId.getValue(it.sourceTransactionId)
                GroupBucket(it.sourceTransactionId, period, bucketStart(it.date, period))
            }
            .map { (bucket, bucketOccurrences) -> groupedEntry(bucket.period, bucketOccurrences) }

        val regular = occurrences
            .filterNot { groupingByTransactionId.containsKey(it.sourceTransactionId) }
            .map { FeedEntry(occurrence = it, balance = 0.0) }

        return (regular + grouped).sortedWith(
            compareBy<FeedEntry> { it.occurrence?.date ?: LocalDate.MAX }
                .thenBy { it.occurrence?.transaction?.name.orEmpty() },
        )
    }

    private fun groupedEntry(period: GroupingPeriod, occurrences: List<TransactionOccurrence>): FeedEntry {
        val ordered = occurrences.sortedBy { it.date }
        val first = ordered.first()
        val signedTotal = ordered.sumOf { signedAmount(it.transaction) }
        val type = if (signedTotal >= 0) TransactionType.INCOME else TransactionType.EXPENSE
        val groupedTransaction = first.transaction.copy(
            type = type,
            amount = kotlin.math.abs(signedTotal),
            startDate = first.date,
            periodicity = Periodicity.NONE,
            endDate = null,
        )
        return FeedEntry(
            occurrence = TransactionOccurrence(groupedTransaction, first.date, first.sourceTransactionId),
            balance = 0.0,
            groupedOccurrences = ordered,
            groupingPeriod = period,
        )
    }

    private fun signedAmount(entry: FeedEntry): Double {
        return if (entry.groupedOccurrences.isEmpty()) {
            entry.occurrence?.transaction?.let(::signedAmount) ?: 0.0
        } else {
            entry.groupedOccurrences.sumOf { signedAmount(it.transaction) }
        }
    }

    private fun signedAmount(transaction: BudgetTransaction): Double =
        if (transaction.type == TransactionType.INCOME) transaction.amount else -transaction.amount

    private fun bucketStart(date: LocalDate, period: GroupingPeriod): LocalDate {
        return when (period) {
            GroupingPeriod.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            GroupingPeriod.MONTH -> date.withDayOfMonth(1)
            GroupingPeriod.YEAR -> date.withDayOfYear(1)
        }
    }

    private data class GroupBucket(
        val transactionId: Long,
        val period: GroupingPeriod,
        val date: LocalDate,
    )

    companion object {
        private val START_DATE: LocalDate = LocalDate.of(2000, 1, 1)
    }
}

data class FeedRequest(
    val transactions: List<BudgetTransaction>,
    val overrides: List<OccurrenceOverride>,
    val groupings: List<TransactionGrouping>,
    val currentBalance: CurrentBalance?,
    val today: LocalDate,
    val endDate: LocalDate,
    val searchQuery: String,
)
