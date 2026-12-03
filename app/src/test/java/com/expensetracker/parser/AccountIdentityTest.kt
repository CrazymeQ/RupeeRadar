package com.expensetracker.parser

import com.expensetracker.data.db.AccountKind
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountIdentityTest {

    @Test fun institution_stripsOperatorPrefix() {
        assertEquals("HDFCBK", AccountIdentity.institution("JD-HDFCBK"))
        assertEquals("HDFCBK", AccountIdentity.institution("vm-hdfcbk"))
        assertEquals("SBIUPI", AccountIdentity.institution("VM-SBIUPI-S"))
    }

    @Test fun institution_keepsBareCodesAndPackages() {
        assertEquals("HDFCBK", AccountIdentity.institution("HDFCBK"))
        assertEquals("com.phonepe.app", AccountIdentity.institution("com.phonepe.app"))
    }

    @Test fun institution_unknownForNullOrBlank() {
        assertEquals(AccountIdentity.UNKNOWN, AccountIdentity.institution(null))
        assertEquals(AccountIdentity.UNKNOWN, AccountIdentity.institution("  "))
    }

    @Test fun kind_detectsCardWalletSavings() {
        assertEquals(AccountKind.CREDIT_CARD, AccountIdentity.kind("Rs.500 spent on ICICI Bank Credit Card XX1234"))
        assertEquals(AccountKind.WALLET, AccountIdentity.kind("Rs.100 paid from Paytm Wallet"))
        assertEquals(AccountKind.SAVINGS, AccountIdentity.kind("Rs.100 debited from a/c XX1234"))
    }
}
