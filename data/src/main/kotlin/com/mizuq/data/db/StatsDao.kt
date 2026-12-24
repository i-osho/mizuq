package com.mizuq.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query

data class SqlKindTotal(
    val kind: String,
    @ColumnInfo(name = "total_paise") val totalPaise: Long,
    val count: Long,
)

data class SqlCategoryTotal(
    @ColumnInfo(name = "category_id") val categoryId: String?,
    @ColumnInfo(name = "category_name") val categoryName: String,
    val kind: String,
    @ColumnInfo(name = "total_paise") val totalPaise: Long,
    val count: Long,
)

data class SqlAccountSpend(
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "expense_paise") val expensePaise: Long,
)

data class SqlMerchantAggregate(
    val merchant: String,
    @ColumnInfo(name = "total_paise") val totalPaise: Long,
    val count: Long,
)

data class SqlExtremeTxn(
    val id: String,
    @ColumnInfo(name = "amount_paise") val amountPaise: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    val merchant: String?,
)

data class SqlDailyExpense(
    @ColumnInfo(name = "local_date") val localDate: String,
    @ColumnInfo(name = "total_paise") val totalPaise: Long,
)

data class SqlHourExpense(
    @ColumnInfo(name = "local_hour") val localHour: Int,
    @ColumnInfo(name = "total_paise") val totalPaise: Long,
)

data class SqlMonthlyBucket(
    val bucket: Int,
    @ColumnInfo(name = "income_paise") val incomePaise: Long,
    @ColumnInfo(name = "expense_paise") val expensePaise: Long,
)

data class SqlRecurringCandidate(
    val merchant: String,
    val kind: String,
    @ColumnInfo(name = "amount_paise") val amountPaise: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
)

/**
 * Indexed SQL `GROUP BY` statistics DAO.
 * Callers resolve active account IDs first so every query uses a simple `account_id IN (...)`
 * filter with no `OR` branches, letting SQLite seek directly on `idx_tx_time(occurred_at)`.
 */
@Dao
interface StatsDao {
    @Query(
        """
        SELECT kind, SUM(amount_paise) AS total_paise, COUNT(*) AS count
        FROM transactions INDEXED BY idx_tx_stats_cover
        WHERE occurred_at >= :startMs AND occurred_at < :endMs
          AND kind IN ('income', 'expense')
          AND account_id IN (:accountIds)
        GROUP BY kind
        """,
    )
    suspend fun getKindTotals(
        startMs: Long,
        endMs: Long,
        accountIds: List<String>,
    ): List<SqlKindTotal>

    @Query(
        """
        SELECT t.category_id AS category_id,
               COALESCE(c.name, 'Uncategorized') AS category_name,
               t.kind AS kind,
               SUM(t.amount_paise) AS total_paise,
               COUNT(*) AS count
        FROM transactions t
        LEFT JOIN categories c ON c.id = t.category_id
        WHERE t.occurred_at >= :startMs AND t.occurred_at < :endMs
          AND t.kind IN ('income', 'expense')
          AND t.account_id IN (:accountIds)
        GROUP BY t.category_id, c.name, t.kind
        """,
    )
    suspend fun getCategoryTotals(
        startMs: Long,
        endMs: Long,
        accountIds: List<String>,
    ): List<SqlCategoryTotal>

    @Query(
        """
        SELECT account_id, SUM(amount_paise) AS expense_paise
        FROM transactions INDEXED BY idx_tx_stats_cover
        WHERE occurred_at >= :startMs AND occurred_at < :endMs
          AND kind = 'expense'
          AND account_id IN (:accountIds)
        GROUP BY account_id
        """,
    )
    suspend fun getAccountSpend(
        startMs: Long,
        endMs: Long,
        accountIds: List<String>,
    ): List<SqlAccountSpend>

    @Query(
        """
        SELECT merchant, SUM(amount_paise) AS total_paise, COUNT(*) AS count
        FROM transactions
        WHERE occurred_at >= :startMs AND occurred_at < :endMs
          AND kind = 'expense'
          AND merchant IS NOT NULL AND merchant != ''
          AND account_id IN (:accountIds)
        GROUP BY merchant
        """,
    )
    suspend fun getMerchantAggregates(
        startMs: Long,
        endMs: Long,
        accountIds: List<String>,
    ): List<SqlMerchantAggregate>

    @Query(
        """
        SELECT id, amount_paise, occurred_at, merchant
        FROM transactions
        WHERE occurred_at >= :startMs AND occurred_at < :endMs
          AND kind = :kind
          AND account_id IN (:accountIds)
        ORDER BY amount_paise DESC, occurred_at DESC
        LIMIT 1
        """,
    )
    suspend fun getExtremeByKind(
        startMs: Long,
        endMs: Long,
        kind: String,
        accountIds: List<String>,
    ): SqlExtremeTxn?

    @Query(
        """
        SELECT COUNT(*)
        FROM transactions
        WHERE occurred_at >= :startMs AND occurred_at < :endMs
          AND kind = 'expense'
          AND account_id IN (:accountIds)
        """,
    )
    suspend fun countExpenses(
        startMs: Long,
        endMs: Long,
        accountIds: List<String>,
    ): Long

    @Query(
        """
        SELECT amount_paise
        FROM transactions
        WHERE occurred_at >= :startMs AND occurred_at < :endMs
          AND kind = 'expense'
          AND account_id IN (:accountIds)
        ORDER BY amount_paise ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getExpenseAmountsSlice(
        startMs: Long,
        endMs: Long,
        accountIds: List<String>,
        limit: Int,
        offset: Long,
    ): List<Long>

    @Query(
        """
        SELECT strftime('%Y-%m-%d', (occurred_at + :zoneOffsetMs) / 1000, 'unixepoch') AS local_date,
               SUM(amount_paise) AS total_paise
        FROM transactions
        WHERE occurred_at >= :startMs AND occurred_at < :endMs
          AND kind = 'expense'
          AND account_id IN (:accountIds)
        GROUP BY local_date
        """,
    )
    suspend fun getDailyExpenses(
        startMs: Long,
        endMs: Long,
        zoneOffsetMs: Long,
        accountIds: List<String>,
    ): List<SqlDailyExpense>

    @Query(
        """
        SELECT CAST(strftime('%H', (occurred_at + :zoneOffsetMs) / 1000, 'unixepoch') AS INTEGER) AS local_hour,
               SUM(amount_paise) AS total_paise
        FROM transactions
        WHERE occurred_at >= :startMs AND occurred_at < :endMs
          AND kind = 'expense'
          AND source IN ('sms', 'manual')
          AND account_id IN (:accountIds)
        GROUP BY local_hour
        """,
    )
    suspend fun getHourlyExpensesWithRealTimes(
        startMs: Long,
        endMs: Long,
        zoneOffsetMs: Long,
        accountIds: List<String>,
    ): List<SqlHourExpense>

    @Query(
        """
        SELECT
            CASE
                WHEN occurred_at < :b6 THEN
                    CASE
                        WHEN occurred_at < :b3 THEN
                            CASE WHEN occurred_at < :b1 THEN 0 WHEN occurred_at < :b2 THEN 1 ELSE 2 END
                        WHEN occurred_at < :b4 THEN 3
                        WHEN occurred_at < :b5 THEN 4
                        ELSE 5
                    END
                ELSE
                    CASE
                        WHEN occurred_at < :b9 THEN
                            CASE WHEN occurred_at < :b7 THEN 6 WHEN occurred_at < :b8 THEN 7 ELSE 8 END
                        WHEN occurred_at < :b10 THEN 9
                        WHEN occurred_at < :b11 THEN 10
                        ELSE 11
                    END
            END AS bucket,
            SUM(CASE WHEN kind = 'income' THEN amount_paise ELSE 0 END) AS income_paise,
            SUM(CASE WHEN kind = 'expense' THEN amount_paise ELSE 0 END) AS expense_paise
        FROM transactions INDEXED BY idx_tx_stats_cover
        WHERE occurred_at >= :startMs AND occurred_at < :endMs
          AND kind IN ('income', 'expense')
          AND account_id IN (:accountIds)
        GROUP BY bucket
        """,
    )
    @Suppress("LongParameterList")
    suspend fun getMonthlyTrendBuckets(
        startMs: Long,
        endMs: Long,
        b1: Long,
        b2: Long,
        b3: Long,
        b4: Long,
        b5: Long,
        b6: Long,
        b7: Long,
        b8: Long,
        b9: Long,
        b10: Long,
        b11: Long,
        accountIds: List<String>,
    ): List<SqlMonthlyBucket>

    @Query(
        """
        WITH recurring_merchants AS (
            SELECT merchant
            FROM transactions
            WHERE kind = 'expense'
              AND merchant IS NOT NULL AND merchant != ''
              AND account_id IN (:accountIds)
            GROUP BY merchant
            HAVING COUNT(*) >= 3
               AND MAX(amount_paise) * 9 <= MIN(amount_paise) * 11
               AND (MAX(occurred_at) - MIN(occurred_at)) >= (COUNT(*) - 1) * 475200000
        )
        SELECT t.merchant AS merchant, t.kind AS kind, t.amount_paise AS amount_paise, t.occurred_at AS occurred_at
        FROM transactions t
        INNER JOIN recurring_merchants r ON r.merchant = t.merchant
        WHERE t.kind = 'expense'
          AND t.account_id IN (:accountIds)
        ORDER BY t.merchant ASC, t.occurred_at ASC
        """,
    )
    suspend fun getRecurringCandidates(accountIds: List<String>): List<SqlRecurringCandidate>
}
