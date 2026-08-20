package com.InventoryOps.payroll.util;

import java.math.BigDecimal;

public final class NumberToWordsUtil {

    private static final String[] UNITS = {
            "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
            "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
            "Seventeen", "Eighteen", "Nineteen"
    };

    private static final String[] TENS = {
            "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    };

    private NumberToWordsUtil() {}

    public static String convertToIndianCurrencyWords(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) == 0) {
            return "Rupees Zero Only";
        }

        long rupees = amount.longValue();
        int paise = amount.remainder(BigDecimal.ONE).movePointRight(2).intValue();

        StringBuilder result = new StringBuilder("Rupees ");
        result.append(convertNumberToWords(rupees));

        if (paise > 0) {
            result.append(" and ").append(convertNumberToWords(paise)).append(" Paise");
        }

        result.append(" Only");
        return result.toString();
    }

    private static String convertNumberToWords(long n) {
        if (n == 0) {
            return "Zero";
        }

        StringBuilder sb = new StringBuilder();

        if (n >= 10000000) { // Crores
            sb.append(convertNumberToWords(n / 10000000)).append(" Crore ");
            n %= 10000000;
        }

        if (n >= 100000) { // Lakhs
            sb.append(convertNumberToWords(n / 100000)).append(" Lakh ");
            n %= 100000;
        }

        if (n >= 1000) { // Thousands
            sb.append(convertNumberToWords(n / 1000)).append(" Thousand ");
            n %= 1000;
        }

        if (n >= 100) { // Hundreds
            sb.append(convertNumberToWords(n / 100)).append(" Hundred ");
            n %= 100;
        }

        if (n > 0) {
            if (n < 20) {
                sb.append(UNITS[(int) n]).append(" ");
            } else {
                sb.append(TENS[(int) (n / 10)]).append(" ");
                if (n % 10 > 0) {
                    sb.append(UNITS[(int) (n % 10)]).append(" ");
                }
            }
        }

        return sb.toString().trim();
    }
}
