package com.manzilflow.common.util;

public final class PhoneNumbers {

    private PhoneNumbers() {}

    /** Digits with country code, so "98765 43210" and "+919876543210" compare equal. */
    public static String digits(String phoneNumber) {
        String digits = phoneNumber == null ? "" : phoneNumber.replaceAll("\\D", "");
        if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        return digits.length() == 10 ? "91" + digits : digits;
    }
}
