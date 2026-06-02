package com.expensetracker.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * RupeeRadar Color System
 *
 * Personality: Energetic · Trustworthy · Smart · Indian
 * Inspired by: CRED's premium darks + Zepto's vibrant punch
 *
 * Naming convention:
 *  - `Brand*`     → core brand identity (used in hero gradients, FAB, primary actions)
 *  - `Surface*`   → backgrounds, cards, sheets
 *  - `OnSurface*` → text/icons on surfaces
 *  - `Cat*`       → category-specific accent colors
 *  - `Sem*`       → semantic (success, warning, danger, info)
 */

// ──────────────────────────────────────────────────────────
//  BRAND — used for hero gradient, FAB, primary CTAs
// ──────────────────────────────────────────────────────────
val BrandViolet     = Color(0xFF7C3AED)   // primary
val BrandIndigo     = Color(0xFF5C6BC0)   // primary variant
val BrandMagenta    = Color(0xFFB645D9)   // hero gradient mid-point
val BrandCoral      = Color(0xFFFF5757)   // secondary / urgent
val BrandAmber      = Color(0xFFFFAB40)   // tertiary / warm accent

// ──────────────────────────────────────────────────────────
//  DARK THEME (default — looks the most premium)
// ──────────────────────────────────────────────────────────
val DarkBg                  = Color(0xFF0A0B14)   // app background — near black with violet undertone
val DarkSurface             = Color(0xFF15172A)   // bottom sheets, elevated surfaces
val DarkSurfaceVariant      = Color(0x0AFFFFFF)   // subtle white@4% — cards
val DarkSurfaceVariantHi    = Color(0x14FFFFFF)   // white@8% — pressed/hover
val DarkOutline             = Color(0x14FFFFFF)   // hairline borders
val DarkOutlineStrong       = Color(0x29FFFFFF)   // emphasised borders

val DarkOnSurface           = Color(0xFFFFFFFF)   // primary text
val DarkOnSurfaceMuted      = Color(0xFFA1A1AA)   // secondary text
val DarkOnSurfaceFaint      = Color(0xFF71717A)   // tertiary / hints
val DarkOnSurfaceDisabled   = Color(0xFF52525B)

// ──────────────────────────────────────────────────────────
//  LIGHT THEME (still vibrant — never plain white)
// ──────────────────────────────────────────────────────────
val LightBg                 = Color(0xFFFAF9FF)   // subtle violet-tinted off-white
val LightSurface            = Color(0xFFFFFFFF)
val LightSurfaceVariant     = Color(0xFFF3F1FB)   // card surfaces
val LightSurfaceVariantHi   = Color(0xFFEAE7F5)
val LightOutline            = Color(0x14000000)
val LightOutlineStrong      = Color(0x29000000)

val LightOnSurface          = Color(0xFF0A0B14)
val LightOnSurfaceMuted     = Color(0xFF52525B)
val LightOnSurfaceFaint     = Color(0xFF71717A)
val LightOnSurfaceDisabled  = Color(0xFFA1A1AA)

// ──────────────────────────────────────────────────────────
//  SEMANTIC — success / warning / danger / info
// ──────────────────────────────────────────────────────────
val SemSuccess              = Color(0xFF06D6A0)   // money in / under budget
val SemSuccessSoft          = Color(0x2206D6A0)
val SemWarning              = Color(0xFFFFAB40)   // approaching budget
val SemWarningSoft          = Color(0x22FFAB40)
val SemDanger               = Color(0xFFFF5757)   // money out / over budget
val SemDangerSoft           = Color(0x22FF5757)
val SemInfo                 = Color(0xFF5C6BC0)
val SemInfoSoft             = Color(0x225C6BC0)

// ──────────────────────────────────────────────────────────
//  CATEGORY COLORS — vivid, distinct, 16 system categories
//  Each has a `Soft` variant (≈13% alpha) for icon-circle backgrounds
// ──────────────────────────────────────────────────────────
val CatFoodDelivery         = Color(0xFFF4A261); val CatFoodDeliverySoft       = Color(0x22F4A261)
val CatDining               = Color(0xFFE9856A); val CatDiningSoft             = Color(0x22E9856A)
val CatGroceries            = Color(0xFF2A9D8F); val CatGroceriesSoft          = Color(0x222A9D8F)
val CatShopping             = Color(0xFFE9C46A); val CatShoppingSoft           = Color(0x22E9C46A)
val CatTransport            = Color(0xFFE76F51); val CatTransportSoft          = Color(0x22E76F51)
val CatFuel                 = Color(0xFFFF8A65); val CatFuelSoft               = Color(0x22FF8A65)
val CatUtilities            = Color(0xFF8AB17D); val CatUtilitiesSoft          = Color(0x228AB17D)
val CatSubscriptions        = Color(0xFF7B68EE); val CatSubscriptionsSoft      = Color(0x227B68EE)
val CatEntertainment        = Color(0xFF9C6644); val CatEntertainmentSoft      = Color(0x229C6644)
val CatHealthcare           = Color(0xFFE63946); val CatHealthcareSoft         = Color(0x22E63946)
val CatInvestments          = Color(0xFF457B9D); val CatInvestmentsSoft        = Color(0x22457B9D)
val CatTransferPersonal     = Color(0xFF4ECDC4); val CatTransferPersonalSoft   = Color(0x224ECDC4)
val CatTransferSelf         = Color(0xFF5C6BC0); val CatTransferSelfSoft       = Color(0x225C6BC0)
val CatBankCharges          = Color(0xFFFF5252); val CatBankChargesSoft        = Color(0x22FF5252)
val CatRent                 = Color(0xFF6A4C93); val CatRentSoft               = Color(0x226A4C93)
val CatSalary               = Color(0xFF06D6A0); val CatSalarySoft             = Color(0x2206D6A0)

/**
 * Category color resolver — maps the seeded category `colorHex` strings
 * from the database to the curated palette above. Falls back to
 * `Color(android.graphics.Color.parseColor(hex))` if a user creates a
 * custom category.
 */
fun categoryColorFor(hex: String): Color = when (hex.uppercase()) {
    "#F4A261" -> CatFoodDelivery
    "#E9856A" -> CatDining
    "#2A9D8F" -> CatGroceries
    "#E9C46A" -> CatShopping
    "#E76F51" -> CatTransport
    "#FF8A65" -> CatFuel
    "#8AB17D" -> CatUtilities
    "#7B68EE" -> CatSubscriptions
    "#9C6644" -> CatEntertainment
    "#E63946" -> CatHealthcare
    "#457B9D" -> CatInvestments
    "#4ECDC4" -> CatTransferPersonal
    "#5C6BC0" -> CatTransferSelf
    "#FF5252" -> CatBankCharges
    "#6A4C93" -> CatRent
    "#06D6A0" -> CatSalary
    else      -> runCatching { Color(android.graphics.Color.parseColor(hex)) }
                    .getOrDefault(BrandViolet)
}
