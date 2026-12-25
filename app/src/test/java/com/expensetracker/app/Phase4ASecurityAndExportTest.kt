package com.expensetracker.app

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.BudgetEntity
import com.expensetracker.app.data.local.entity.BudgetPeriodType
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.InvestmentHoldingEntity
import com.expensetracker.app.data.local.entity.InvestmentKind
import com.expensetracker.app.data.local.entity.LoanEntity
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.data.local.entity.LoanWithPayments
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.SavingsGoalEntity
import com.expensetracker.app.data.local.entity.SavingsGoalWithContributions
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.AccountWithBalance
import com.expensetracker.app.domain.export.AiSummaryBuilder
import com.expensetracker.app.domain.export.AiSummaryFormat
import com.expensetracker.app.domain.export.AiSummaryInput
import com.expensetracker.app.domain.export.AiSummaryOptions
import com.expensetracker.app.domain.export.AiSummaryPeriod
import com.expensetracker.app.domain.export.CorruptedBackupEnvelopeException
import com.expensetracker.app.domain.export.EncryptedBackupCodec
import com.expensetracker.app.domain.export.EncryptedBackupEnvelope
import com.expensetracker.app.domain.export.InvalidBackupPasswordException
import com.expensetracker.app.domain.finance.BudgetCalculator
import com.expensetracker.app.domain.finance.FiCalculator
import com.expensetracker.app.domain.finance.LoanCalculator
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.RecurringScheduleCalculator
import com.expensetracker.app.domain.security.PinAttemptResult
import com.expensetracker.app.domain.security.PinHasher
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64

class Phase4ASecurityAndExportTest {

    private val testJson = Json { ignoreUnknownKeys = true }

    // ---- 1. EncryptedBackupCodec Tests ----

    @Test
    fun encryptedBackupRoundTripPreservesUtf8AndUntrimmedPassword() {
        val plain = """{"schemaVersion":5,"note":"ข้าวผัด ฿120.50 🍜","accounts":[]}"""
        val spacedPassword = "  my secret pass 123  "

        val envelope = EncryptedBackupCodec.encrypt(
            plainJson = plain,
            password = spacedPassword,
            iterations = 20_000,
        )

        assertTrue(EncryptedBackupCodec.isEncryptedEnvelope(envelope))
        val decrypted = EncryptedBackupCodec.decrypt(envelope, spacedPassword)
        assertEquals(plain, decrypted)

        // Trimmed password must NOT decrypt an untrimmed-password backup
        try {
            EncryptedBackupCodec.decrypt(envelope, spacedPassword.trim())
            fail("Expected InvalidBackupPasswordException for trimmed password")
        } catch (_: InvalidBackupPasswordException) {
            // Expected
        }
    }

    @Test
    fun encryptedBackupRejectsWrongPasswordAndCorruptedEnvelopes() {
        val plain = """{"schemaVersion":5,"transactions":[]}"""
        val envelopeJson = EncryptedBackupCodec.encrypt(plain, "correct-pass", iterations = 15_000)

        // Wrong password
        try {
            EncryptedBackupCodec.decrypt(envelopeJson, "wrong-pass")
            fail("Expected InvalidBackupPasswordException")
        } catch (_: InvalidBackupPasswordException) {
            // Expected
        }

        // Tampered ciphertext byte -> GCM authentication tag failure
        val parsed = testJson.decodeFromString<EncryptedBackupEnvelope>(envelopeJson)
        val rawCipher = Base64.getDecoder().decode(parsed.cipherB64)
        rawCipher[0] = (rawCipher[0].toInt() xor 0xFF).toByte()
        val tampered = testJson.encodeToString(parsed.copy(cipherB64 = Base64.getEncoder().encodeToString(rawCipher)))
        try {
            EncryptedBackupCodec.decrypt(tampered, "correct-pass")
            fail("Expected InvalidBackupPasswordException for tampered ciphertext")
        } catch (_: InvalidBackupPasswordException) {
            // Expected
        }

        // Invalid salt length (< 16 bytes)
        val shortSalt = testJson.encodeToString(
            parsed.copy(saltB64 = Base64.getEncoder().encodeToString(ByteArray(8))),
        )
        try {
            EncryptedBackupCodec.decrypt(shortSalt, "correct-pass")
            fail("Expected CorruptedBackupEnvelopeException for invalid salt length")
        } catch (_: CorruptedBackupEnvelopeException) {
            // Expected
        }

        // Invalid IV length (!= 12 bytes)
        val badIv = testJson.encodeToString(
            parsed.copy(ivB64 = Base64.getEncoder().encodeToString(ByteArray(16))),
        )
        try {
            EncryptedBackupCodec.decrypt(badIv, "correct-pass")
            fail("Expected CorruptedBackupEnvelopeException for invalid IV length")
        } catch (_: CorruptedBackupEnvelopeException) {
            // Expected
        }

        // Out-of-bounds PBKDF2 iterations (too low & too high)
        val lowIter = testJson.encodeToString(parsed.copy(iterations = 5_000))
        val highIter = testJson.encodeToString(parsed.copy(iterations = 2_000_000))
        try {
            EncryptedBackupCodec.decrypt(lowIter, "correct-pass")
            fail("Expected CorruptedBackupEnvelopeException for low iterations")
        } catch (_: CorruptedBackupEnvelopeException) {
            // Expected
        }
        try {
            EncryptedBackupCodec.decrypt(highIter, "correct-pass")
            fail("Expected CorruptedBackupEnvelopeException for excessive iterations")
        } catch (_: CorruptedBackupEnvelopeException) {
            // Expected
        }
    }

    @Test
    fun isEncryptedEnvelopeDoesNotMatchPlainBackupNoteContainingFormatString() {
        val plainBackupWithTrickyNote = """
            {
              "schemaVersion": 5,
              "transactions": [
                {
                  "id": 1,
                  "note": "Tested format thb_tracker_encrypted_v1 in plain backup"
                }
              ]
            }
        """.trimIndent()

        assertFalse(EncryptedBackupCodec.isEncryptedEnvelope(plainBackupWithTrickyNote))
        assertFalse(EncryptedBackupCodec.isEncryptedEnvelope("not json at all"))
        assertFalse(EncryptedBackupCodec.isEncryptedEnvelope("""["thb_tracker_encrypted_v1"]"""))
    }

    // ---- 2. AiSummaryBuilder Tests ----

    private fun sampleAiInput(): AiSummaryInput {
        val zone = ZoneId.of("Asia/Bangkok")
        val today = LocalDate.of(2026, 12, 25)
        fun ts(day: Int): Long = LocalDate.of(2026, 12, day).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

        val foodCat = CategoryEntity(
            id = SeedDefaults.FOOD_CATEGORY_ID,
            name = "Food & Dining",
            type = CategoryType.EXPENSE,
            parentCategoryId = null,
            iconName = "food",
            colorHex = "#EA580C",
            sortOrder = 0,
        )
        val coffeeSub = CategoryEntity(
            id = 101L,
            name = "Coffee",
            type = CategoryType.EXPENSE,
            parentCategoryId = foodCat.id,
            iconName = "coffee",
            colorHex = "#EA580C",
            sortOrder = 0,
        )
        val salaryCat = CategoryEntity(
            id = SeedDefaults.SALARY_CATEGORY_ID,
            name = "Salary",
            type = CategoryType.INCOME,
            parentCategoryId = null,
            iconName = "salary",
            colorHex = "#16A34A",
            sortOrder = 0,
        )
        val categories = mapOf(foodCat.id to foodCat, coffeeSub.id to coffeeSub, salaryCat.id to salaryCat)

        val bankAcc = AccountEntity(
            id = 1L,
            name = "Kasikorn Main Bank",
            type = AccountType.BANK,
            openingBalanceMinor = 1_000_000L,
            colorHex = "#0F766E",
            iconName = "bank",
        )

        val txs = listOf(
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 1L,
                    type = TransactionType.INCOME,
                    amountMinor = 5_000_000L, // ฿50,000
                    accountId = 1L,
                    categoryId = salaryCat.id,
                    payeeName = "Acme Corp Payroll",
                    note = "Dec salary",
                    timestampMillis = ts(1),
                ),
            ),
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 2L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 1_000_000L, // ฿10,000
                    accountId = 1L,
                    categoryId = foodCat.id,
                    subCategoryId = coffeeSub.id,
                    payeeName = "Secret \"Cafe\"\nRoasters",
                    note = "Private memo with \"quotes\" & line\nbreak",
                    timestampMillis = ts(5),
                ),
            ),
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 3L,
                    type = TransactionType.REFUND,
                    amountMinor = 200_000L, // ฿2,000 refund -> net Food = ฿8,000
                    accountId = 1L,
                    refundForCategoryId = foodCat.id,
                    payeeName = "Secret \"Cafe\"\nRoasters",
                    note = "Double charge refund",
                    timestampMillis = ts(6),
                ),
            ),
        )

        val budget = BudgetEntity(
            id = 1L,
            name = "Monthly Food",
            categoryId = foodCat.id,
            periodType = BudgetPeriodType.MONTHLY,
            limitMinor = 1_000_000L,
            rolloverEnabled = true,
        )
        val budgetStatus = BudgetCalculator.evaluateBudget(budget, txs, categories, today, zone)

        val recurring = listOf(
            RecurringRuleEntity(
                id = 1L,
                type = TransactionType.EXPENSE,
                amountMinor = 41_900L,
                accountId = 1L,
                categoryId = foodCat.id,
                payeeName = "Netflix Thailand",
                note = "Family plan",
                frequency = RecurringFrequency.MONTHLY,
                nextDueEpochDay = today.plusDays(5).toEpochDay(),
                isSubscription = true,
            ),
        )
        val subSummary = RecurringScheduleCalculator.summarizeSubscriptions(recurring)

        val goals = listOf(
            SavingsGoalWithContributions(
                goal = SavingsGoalEntity(
                    id = 1L,
                    name = "Emergency Fund",
                    targetMinor = 10_000_000L,
                    savedMinor = 4_000_000L,
                    colorHex = "#0F766E",
                    iconName = "goal",
                ),
            ),
        )

        val loan = LoanEntity(
            id = 1L,
            kind = LoanKind.LEND,
            counterpartyName = "Somchai PrivateName",
            principalMinor = 500_000L,
            startEpochDay = today.minusDays(30).toEpochDay(),
        )
        val loanSummary = LoanCalculator.evaluate(LoanWithPayments(loan = loan, payments = emptyList()), today)

        val accountsWithBal = listOf(AccountWithBalance(bankAcc, 5_200_000L))
        val holdings = listOf(
            InvestmentHoldingEntity(
                id = 1L,
                name = "Global ETF",
                kind = InvestmentKind.INDEX_FUND,
                quantity = 10.0,
                currentValueMinor = 2_000_000L,
                costBasisMinor = 1_500_000L,
                currencyCode = "THB",
            ),
        )
        val netWorth = FiCalculator.computeNetWorth(
            accountsWithBalances = accountsWithBal,
            holdings = holdings,
            loanSummaries = listOf(loanSummary),
            includeLoans = true,
            primaryCurrencyCode = "THB",
            ratesByPairKey = emptyMap(),
        )
        val trailing = FiCalculator.estimateTrailingMonthlyAverages(txs, today, zone)

        return AiSummaryInput(
            allTransactions = txs,
            categoriesById = categories,
            accountsWithBalances = accountsWithBal,
            budgetStatuses = listOf(budgetStatus),
            recurringRules = recurring,
            subscriptionSummary = subSummary,
            savingsGoals = goals,
            loanSummaries = listOf(loanSummary),
            investmentHoldings = holdings,
            netWorthSummary = netWorth,
            trailingMonthlyAverages = trailing,
            currencyCode = "THB",
            formatConfig = MoneyFormatConfig(currencySymbol = "฿"),
            today = today,
            zoneId = zone,
        )
    }

    @Test
    fun aiSummaryRefundNettingAndValidJsonWithEscapedQuotesAndNewlines() {
        val input = sampleAiInput()

        val markdown = AiSummaryBuilder.build(
            input = input,
            options = AiSummaryOptions(
                period = AiSummaryPeriod.THIS_MONTH,
                format = AiSummaryFormat.MARKDOWN,
                includeStarterPrompt = true,
            ),
        )
        assertTrue(markdown.contains(AiSummaryBuilder.DEFAULT_STARTER_PROMPT))
        // Income ฿50,000, Net Expense ฿8,000 (10,000 - 2,000 refund), Net Cash Flow ฿42,000, Savings Rate 84%
        assertTrue(markdown.contains("฿50,000"))
        assertTrue(markdown.contains("฿8,000"))
        assertTrue(markdown.contains("฿2,000"))
        assertTrue(markdown.contains("฿42,000"))
        assertTrue(markdown.contains("84%"))

        // JSON mode must produce valid JSON even with quotes and newlines in payee names
        val rawJson = AiSummaryBuilder.build(
            input = input,
            options = AiSummaryOptions(
                period = AiSummaryPeriod.THIS_MONTH,
                format = AiSummaryFormat.JSON,
                includeStarterPrompt = false,
            ),
        )
        val parsed = testJson.parseToJsonElement(rawJson)
        assertTrue(parsed is JsonObject)
        val root = parsed.jsonObject
        assertFalse("starterPrompt" in root)
        val cashFlow = root["cashFlow"]!!.jsonObject
        assertEquals("50000.00", cashFlow["income"]!!.jsonPrimitive.content)
        assertEquals("8000.00", cashFlow["netExpenses"]!!.jsonPrimitive.content)
        assertEquals("2000.00", cashFlow["refunds"]!!.jsonPrimitive.content)
        assertEquals("42000.00", cashFlow["netCashFlow"]!!.jsonPrimitive.content)
        val topPayees = root["topPayees"]!!.jsonArray
        assertEquals("Secret \"Cafe\"\nRoasters", topPayees[0].jsonObject["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun aiSummaryPrivacyMaskingAndPercentagesOnlyLeakZeroCurrencyOrNames() {
        val input = sampleAiInput()

        val maskedMarkdown = AiSummaryBuilder.build(
            input = input,
            options = AiSummaryOptions(
                period = AiSummaryPeriod.THIS_MONTH,
                format = AiSummaryFormat.MARKDOWN,
                excludePayeesAndNotes = true,
                excludeAccountsAndBalances = true,
                percentagesOnly = true,
            ),
        )

        // No payee names, no loan counterparties, no recurring merchants, no account names
        assertFalse(maskedMarkdown.contains("Secret"))
        assertFalse(maskedMarkdown.contains("Roasters"))
        assertFalse(maskedMarkdown.contains("Netflix"))
        assertFalse(maskedMarkdown.contains("Somchai"))
        assertFalse(maskedMarkdown.contains("Kasikorn"))
        assertFalse(maskedMarkdown.contains("Acme"))
        // Percentages-only mode: zero ฿ currency symbols and zero raw money amounts anywhere
        assertFalse(maskedMarkdown.contains("฿"))
        assertFalse(maskedMarkdown.contains("THB"))
        assertFalse(maskedMarkdown.contains("50,000"))
        assertFalse(maskedMarkdown.contains("8,000"))
        assertFalse(maskedMarkdown.contains("5,200,000"))
        assertFalse(maskedMarkdown.contains("4,000,000"))
        // Still includes percentages
        assertTrue(maskedMarkdown.contains("84%"))
        assertTrue(maskedMarkdown.contains("100%"))
        assertTrue(maskedMarkdown.contains("Counterparty #1"))

        val maskedJson = AiSummaryBuilder.build(
            input = input,
            options = AiSummaryOptions(
                period = AiSummaryPeriod.THIS_MONTH,
                format = AiSummaryFormat.JSON,
                excludePayeesAndNotes = true,
                excludeAccountsAndBalances = true,
                percentagesOnly = true,
            ),
        )
        val parsed = testJson.parseToJsonElement(maskedJson).jsonObject
        assertFalse("currency" in parsed)
        assertFalse("topPayees" in parsed)
        assertFalse(maskedJson.contains("฿"))
        assertFalse(maskedJson.contains("Kasikorn"))
        assertFalse(maskedJson.contains("Somchai"))
        assertFalse(maskedJson.contains("Netflix"))
        assertFalse(maskedJson.contains("50000.00"))
    }

    @Test
    fun aiSummaryHandlesZeroIncomeAndZeroExpensesWithoutDivideByZero() {
        val emptyInput = AiSummaryInput(
            allTransactions = emptyList(),
            categoriesById = emptyMap(),
            today = LocalDate.of(2026, 12, 25),
            zoneId = ZoneId.of("Asia/Bangkok"),
        )

        val md = AiSummaryBuilder.build(emptyInput, AiSummaryOptions(format = AiSummaryFormat.MARKDOWN))
        assertTrue(md.contains("Savings Rate:** N/A"))
        assertTrue(md.contains("No net expenses recorded"))

        val jsonStr = AiSummaryBuilder.build(emptyInput, AiSummaryOptions(format = AiSummaryFormat.JSON, percentagesOnly = true))
        val parsed = testJson.parseToJsonElement(jsonStr).jsonObject
        assertEquals(0, parsed["period"]!!.jsonObject["transactionCount"]!!.jsonPrimitive.content.toInt())
        assertFalse(jsonStr.contains("฿"))
    }

    // ---- 3. PinHasher Tests ----

    @Test
    fun pinHasherValidatesFormatSaltsUniquelyAndFailsOpenWhenUnconfigured() {
        assertFalse(PinHasher.isValidPinFormat("123"))
        assertFalse(PinHasher.isValidPinFormat("1234567"))
        assertFalse(PinHasher.isValidPinFormat("12ab"))
        assertTrue(PinHasher.isValidPinFormat("1234"))
        assertTrue(PinHasher.isValidPinFormat("009911"))

        // Safe fail-open if appLockEnabled is true without hash/salt
        assertFalse(PinHasher.isLockActive(appLockEnabled = true, pinHashB64 = null, pinSaltB64 = null))
        assertFalse(PinHasher.isLockActive(appLockEnabled = true, pinHashB64 = "abc", pinSaltB64 = ""))
        assertFalse(PinHasher.isLockActive(appLockEnabled = false, pinHashB64 = "abc", pinSaltB64 = "def"))

        val rec1 = PinHasher.hashPin("4829", iterations = 15_000)
        val rec2 = PinHasher.hashPin("4829", iterations = 15_000)
        assertNotEquals(rec1.saltB64, rec2.saltB64)
        assertNotEquals(rec1.hashB64, rec2.hashB64)
        assertTrue(PinHasher.isLockActive(true, rec1.hashB64, rec1.saltB64))

        assertTrue(PinHasher.verifyPin("4829", rec1.hashB64, rec1.saltB64, iterations = 15_000))
        assertFalse(PinHasher.verifyPin("4820", rec1.hashB64, rec1.saltB64, iterations = 15_000))
    }

    @Test
    fun pinHasherEnforcesFiveMissLockoutAndCapsCooldownAt30Seconds() {
        val record = PinHasher.hashPin("135790", iterations = 15_000)
        var failed = 0
        var lockoutUntil = 0L
        val t0 = 1_700_000_000_000L

        // 4 consecutive wrong attempts do not lock out yet
        for (attempt in 1..4) {
            val res = PinHasher.evaluateAttempt(
                candidatePin = "000000",
                storedHashB64 = record.hashB64,
                storedSaltB64 = record.saltB64,
                currentFailedAttempts = failed,
                lockoutUntilEpochMillis = lockoutUntil,
                nowEpochMillis = t0 + attempt * 1000L,
                iterations = 15_000,
            )
            assertTrue(res is PinAttemptResult.WrongPin)
            val wrong = res as PinAttemptResult.WrongPin
            assertEquals(attempt, wrong.failedAttempts)
            assertEquals(5 - attempt, wrong.attemptsRemainingBeforeLockout)
            assertEquals(0L, wrong.lockoutRemainingMillis)
            failed = wrong.failedAttempts
            lockoutUntil = wrong.lockoutUntilEpochMillis
        }

        // 5th wrong attempt triggers 30s lockout
        val fifth = PinHasher.evaluateAttempt(
            candidatePin = "000000",
            storedHashB64 = record.hashB64,
            storedSaltB64 = record.saltB64,
            currentFailedAttempts = failed,
            lockoutUntilEpochMillis = lockoutUntil,
            nowEpochMillis = t0 + 5_000L,
            iterations = 15_000,
        ) as PinAttemptResult.WrongPin
        assertEquals(PinHasher.LOCKOUT_DURATION_MS, fifth.lockoutRemainingMillis)
        assertEquals(t0 + 5_000L + PinHasher.LOCKOUT_DURATION_MS, fifth.lockoutUntilEpochMillis)
        lockoutUntil = fifth.lockoutUntilEpochMillis

        // During cooldown even the correct PIN is rejected with LockedOut
        val midCooldown = PinHasher.evaluateAttempt(
            candidatePin = "135790",
            storedHashB64 = record.hashB64,
            storedSaltB64 = record.saltB64,
            currentFailedAttempts = 0,
            lockoutUntilEpochMillis = lockoutUntil,
            nowEpochMillis = t0 + 15_000L,
            iterations = 15_000,
        )
        assertTrue(midCooldown is PinAttemptResult.LockedOut)
        assertEquals(20_000L, (midCooldown as PinAttemptResult.LockedOut).lockoutRemainingMillis)

        // Wall-clock jump backwards (e.g., 2 hours earlier) MUST still cap remaining lockout at <= 30,000 ms
        val clockJumpBack = PinHasher.remainingLockoutMillis(
            lockoutUntilEpochMillis = lockoutUntil,
            nowEpochMillis = t0 - 7_200_000L,
        )
        assertEquals(PinHasher.LOCKOUT_DURATION_MS, clockJumpBack)

        // After 30s expires, valid PIN succeeds
        val afterCooldown = PinHasher.evaluateAttempt(
            candidatePin = "135790",
            storedHashB64 = record.hashB64,
            storedSaltB64 = record.saltB64,
            currentFailedAttempts = 0,
            lockoutUntilEpochMillis = lockoutUntil,
            nowEpochMillis = lockoutUntil + 1L,
            iterations = 15_000,
        )
        assertEquals(PinAttemptResult.Success, afterCooldown)
    }
}
