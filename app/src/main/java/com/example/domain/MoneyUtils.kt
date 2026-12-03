package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

data class CurrencySpec(
    val code: String,
    val symbol: String,
    val displayName: String
)

object MoneyUtils {
    val supportedCurrencies = listOf(
        CurrencySpec("USD", "$", "US Dollar (USD)"),
        CurrencySpec("EUR", "€", "Euro (EUR)"),
        CurrencySpec("GBP", "£", "British Pound (GBP)"),
        CurrencySpec("PKR", "Rs", "Pakistani Rupee (PKR)"),
        CurrencySpec("INR", "₹", "Indian Rupee (INR)"),
        CurrencySpec("AED", "AED", "UAE Dirham (AED)"),
        CurrencySpec("SAR", "SAR", "Saudi Riyal (SAR)"),
        CurrencySpec("CAD", "C$", "Canadian Dollar (CAD)"),
        CurrencySpec("AUD", "A$", "Australian Dollar (AUD)"),
        CurrencySpec("TRY", "₺", "Turkish Lira (TRY)"),
        CurrencySpec("MYR", "RM", "Malaysian Ringgit (MYR)"),
        CurrencySpec("JPY", "¥", "Japanese Yen (JPY)")
    )

    fun symbolFor(currencyCode: String): String {
        return supportedCurrencies.firstOrNull {
            it.code.equals(currencyCode.trim(), ignoreCase = true)
        }?.symbol ?: currencyCode.uppercase(Locale.ROOT)
    }

    /**
     * Parses a user-entered decimal string (e.g. "100", "1,250.50") into integer minor units (cents)
     * using exact BigDecimal arithmetic (never Double or Float).
     * Returns null if malformed, negative, or more than 2 decimal places.
     */
    fun parseAmountToCents(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd.signum() < 0) return null
            val stripped = bd.stripTrailingZeros()
            if (stripped.scale() > 2) return null
            bd.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun parseExchangeRate(input: String): BigDecimal? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd <= BigDecimal.ZERO) null else bd
        } catch (_: Exception) {
            null
        }
    }

    fun convertToBaseCents(originalCents: Long, exchangeRate: BigDecimal): Long {
        val baseDecimal = BigDecimal.valueOf(originalCents, 2)
            .multiply(exchangeRate)
            .setScale(2, RoundingMode.HALF_UP)
        return baseDecimal.movePointRight(2).longValueExact()
    }

    fun centsToDecimalString(cents: Long): String {
        return BigDecimal.valueOf(cents, 2).toPlainString()
    }

    fun formatCents(cents: Long, currencyCode: String, includeSign: Boolean = false): String {
        val symbol = symbolFor(currencyCode)
        val absCents = kotlin.math.abs(cents)
        val bd = BigDecimal.valueOf(absCents, 2)
        val symbols = DecimalFormatSymbols(Locale.US)
        val formatter = DecimalFormat("#,##0.00", symbols)
        val formattedNumber = formatter.format(bd)
        val prefix = when {
            cents < 0 -> "-"
            includeSign && cents > 0 -> "+"
            else -> ""
        }
        val spacer = if (symbol.length > 1) " " else ""
        return "$prefix$symbol$spacer$formattedNumber"
    }
}
