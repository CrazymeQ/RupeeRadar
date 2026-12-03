package com.expensetracker.data.usecase

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.usecase.LinkRules.DAY
import com.expensetracker.data.usecase.LinkRules.MINUTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkRulesTest {

    private val t0 = 1_700_000_000_000L

    private fun tx(
        id: Long, paise: Long = 50_000, dir: Direction = Direction.DEBIT, at: Long = t0,
        source: String = "SMS", acc: Long? = 1, tail: String? = "4321", ref: String? = null,
        type: TxnType = if (dir == Direction.DEBIT) TxnType.EXPENSE else TxnType.INCOME,
        key: String? = null, edited: Boolean = false, linked: Long? = null,
        status: TxnStatus = TxnStatus.POSTED
    ) = TransactionEntity(
        id = id, rawSource = source, rawSender = "X", rawBody = "b$id", amountPaise = paise,
        occurredAt = at, merchant = null, merchantKey = key, accountTail = tail, accountId = acc,
        categoryId = null, confidence = 1f, needsReview = false, direction = dir, type = type,
        refNo = ref, hash = "h$id", isUserEdited = edited, linkedTxnId = linked, status = status
    )

    private fun incoming(paise: Long = 50_000, at: Long = t0, source: String = "NOTIFICATION",
                         tail: String? = "4321", ref: String? = null, dir: Direction = Direction.DEBIT) =
        LinkRules.Incoming(paise, dir, at, tail, source, ref)

    // ── Dedup ────────────────────────────────────────────────────────────────

    @Test fun sameRefNoIsDuplicateEvenFromSameSource() {
        val row = tx(1, ref = "401234567890", at = t0 - 30 * MINUTE)
        assertEquals(row, LinkRules.duplicateOf(incoming(source = "SMS", ref = "401234567890"), listOf(row)))
    }

    @Test fun smsAndNotificationWithinTwoMinutesMerge() {
        val row = tx(1, at = t0 - MINUTE)
        assertEquals(row, LinkRules.duplicateOf(incoming(), listOf(row)))
    }

    @Test fun twoSmsAreNeverMerged() =
        assertNull(LinkRules.duplicateOf(incoming(source = "SMS"), listOf(tx(1, at = t0 - MINUTE))))

    @Test fun outsideTwoMinutesIsNotDuplicate() =
        assertNull(LinkRules.duplicateOf(incoming(), listOf(tx(1, at = t0 - 3 * MINUTE))))

    @Test fun twoCandidatesIsAmbiguousSoNoMerge() =
        assertNull(LinkRules.duplicateOf(incoming(), listOf(tx(1, at = t0 - MINUTE), tx(2, at = t0 + MINUTE))))

    @Test fun differentAccountIsNotDuplicate() =
        assertNull(LinkRules.duplicateOf(incoming(tail = "9999"), listOf(tx(1))))

    @Test fun differentRefNosAreDifferentPayments() =
        assertNull(LinkRules.duplicateOf(incoming(ref = "111111111111"), listOf(tx(1, ref = "222222222222"))))

    // ── Self-transfer ───────────────────────────────────────────────────────

    @Test fun debitAndCreditInTwoOwnedAccountsPair() {
        val debit = tx(1, acc = 1)
        val credit = tx(2, dir = Direction.CREDIT, acc = 2, at = t0 + 4 * MINUTE)
        assertEquals(credit, LinkRules.selfTransferPartner(debit, listOf(credit), owned = setOf(1, 2)))
    }

    @Test fun sameAccountDoesNotPair() =
        assertNull(LinkRules.selfTransferPartner(tx(1, acc = 1), listOf(tx(2, dir = Direction.CREDIT, acc = 1)), setOf(1)))

    @Test fun beyondTenMinutesDoesNotPair() =
        assertNull(LinkRules.selfTransferPartner(tx(1, acc = 1),
            listOf(tx(2, dir = Direction.CREDIT, acc = 2, at = t0 + 11 * MINUTE)), setOf(1, 2)))

    @Test fun unownedAccountDoesNotPair() =
        assertNull(LinkRules.selfTransferPartner(tx(1, acc = 1), listOf(tx(2, dir = Direction.CREDIT, acc = 2)), setOf(1)))

    @Test fun userEditedRowIsNeverPaired() {
        assertNull(LinkRules.selfTransferPartner(tx(1, acc = 1, edited = true), listOf(tx(2, dir = Direction.CREDIT, acc = 2)), setOf(1, 2)))
        assertNull(LinkRules.selfTransferPartner(tx(1, acc = 1), listOf(tx(2, dir = Direction.CREDIT, acc = 2, edited = true)), setOf(1, 2)))
    }

    @Test fun twoPossiblePartnersIsAmbiguous() =
        assertNull(LinkRules.selfTransferPartner(tx(1, acc = 1),
            listOf(tx(2, dir = Direction.CREDIT, acc = 2), tx(3, dir = Direction.CREDIT, acc = 3)), setOf(1, 2, 3)))

    // ── Card bill payment ───────────────────────────────────────────────────

    @Test fun bankDebitLinksToCardSideCredit() {
        val debit = tx(1, type = TxnType.CC_BILL_PAYMENT)
        val credit = tx(2, dir = Direction.CREDIT, type = TxnType.CC_BILL_PAYMENT, acc = 9, at = t0 + 2 * DAY)
        assertEquals(credit, LinkRules.cardPaymentPartner(debit, listOf(credit)))
    }

    @Test fun cardPaymentNeedsSameAmount() =
        assertNull(LinkRules.cardPaymentPartner(tx(1, type = TxnType.CC_BILL_PAYMENT),
            listOf(tx(2, paise = 49_999, dir = Direction.CREDIT, type = TxnType.CC_BILL_PAYMENT))))

    // ── Refunds ─────────────────────────────────────────────────────────────

    @Test fun refundLinksToSameMerchantExactAmountFirst() {
        val bigger = tx(1, paise = 90_000, key = "zepto", at = t0 - DAY)
        val exact  = tx(2, paise = 29_800, key = "zepto", at = t0 - 5 * DAY)
        val refund = tx(3, paise = 29_800, dir = Direction.CREDIT, type = TxnType.REFUND, key = "zepto")
        assertEquals(exact, LinkRules.refundOriginal(refund, listOf(bigger, exact)))
    }

    @Test fun refundNeverLinksToSmallerOrOlderThan60Days() {
        val refund = tx(3, paise = 29_800, dir = Direction.CREDIT, type = TxnType.REFUND, key = "zepto")
        assertNull(LinkRules.refundOriginal(refund, listOf(
            tx(1, paise = 10_000, key = "zepto", at = t0 - DAY),
            tx(2, paise = 29_800, key = "zepto", at = t0 - 61 * DAY),
            tx(4, paise = 29_800, key = "swiggy", at = t0 - DAY)
        )))
    }

    @Test fun refundWithoutMerchantLinksOnlyToSingleExactAmount() {
        val refund = tx(3, paise = 29_800, dir = Direction.CREDIT, type = TxnType.REFUND, key = null)
        val only = tx(1, paise = 29_800, key = "zepto", at = t0 - 4 * DAY)
        assertEquals(only, LinkRules.refundOriginal(refund, listOf(only, tx(2, paise = 50_000, at = t0 - DAY))))
        assertNull(LinkRules.refundOriginal(refund, listOf(only, tx(4, paise = 29_800, key = "swiggy", at = t0 - DAY))))
    }

    @Test fun incomeCreditWithoutMerchantIsNeverTreatedAsRefund() =
        assertNull(LinkRules.refundOriginal(tx(3, paise = 29_800, dir = Direction.CREDIT, key = null),
            listOf(tx(1, paise = 29_800, at = t0 - DAY))))

    // ── Reversal ────────────────────────────────────────────────────────────

    @Test fun reversalFindsMostRecentSameAmountDebit() {
        val older = tx(1, at = t0 - 3 * DAY); val recent = tx(2, at = t0 - DAY)
        val credit = tx(3, dir = Direction.CREDIT, type = TxnType.REFUND)
        assertEquals(recent, LinkRules.reversalOriginal(credit, listOf(older, recent)))
    }

    @Test fun reversalIgnoresOtherAccounts() =
        assertNull(LinkRules.reversalOriginal(tx(3, dir = Direction.CREDIT, acc = 2), listOf(tx(1, acc = 1, at = t0 - DAY))))

    // ── Owned tails ─────────────────────────────────────────────────────────

    @Test fun ownedTailMatchesThreeDigitMask() {
        assertTrue(LinkRules.isOwnedTail("701", listOf("701")))
        assertTrue(LinkRules.isOwnedTail("701", listOf("1701")))
        assertFalse(LinkRules.isOwnedTail("123", listOf("701", "6060")))
    }
}
