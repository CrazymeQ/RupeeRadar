package com.expensetracker.capture

/**
 * Package names whose notifications the listener will process.
 *
 * [DEFAULT_ALLOWED] is the hard-coded seed set (§3b).
 * In Step 6 the Settings screen lets the user toggle individual packages;
 * the active set is persisted in SharedPreferences and read via
 * [NotificationPackages.loadAllowed].
 */
object NotificationPackages {

    const val PREF_FILE = "notification_packages"
    const val PREF_KEY  = "allowed_set"

    /** Shipped defaults — all major Indian UPI / payment apps. */
    val DEFAULT_ALLOWED: Set<String> = setOf(
        "com.google.android.apps.nbu.paisa.user",   // Google Pay
        "net.one97.paytm",                           // Paytm
        "com.phonepe.app",                           // PhonePe
        "in.org.npci.upiapp",                        // BHIM
        "com.amazon.mShop.android.shopping",         // Amazon Pay
        "com.freecharge.android",                    // FreeCharge
        "com.mobikwik_new",                          // MobiKwik
        "com.csam.icici.bank.imobile",               // ICICI iMobile
        "com.sbi.SBIFreedomPlus",                    // SBI YONO
        "com.snapwork.hdfc",                         // HDFC MobileBanking
        "com.axis.mobile",                           // Axis Mobile
    )

    /**
     * Returns the allowed set from SharedPreferences, falling back to
     * [DEFAULT_ALLOWED] if nothing has been saved yet.
     *
     * Called from [ExpenseNotificationListener.onNotificationPosted].
     * Uses plain SharedPreferences (package names are not sensitive).
     */
    fun loadAllowed(context: android.content.Context): Set<String> {
        val prefs = com.expensetracker.security.EncryptedPrefs.get(context, PREF_FILE)
        val saved = prefs.getStringSet(PREF_KEY, null)
        return saved ?: DEFAULT_ALLOWED
    }

    fun saveAllowed(context: android.content.Context, packages: Set<String>) {
        com.expensetracker.security.EncryptedPrefs.get(context, PREF_FILE)
            .edit()
            .putStringSet(PREF_KEY, packages)
            .apply()
    }
}
