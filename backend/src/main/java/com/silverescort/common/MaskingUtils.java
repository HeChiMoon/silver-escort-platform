package com.silverescort.common;

public final class MaskingUtils {

    private MaskingUtils() {
    }

    public static String maskPhone(String phone) {
        if (phone == null) {
            return null;
        }
        String trimmed = phone.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        int len = trimmed.length();
        if (len >= 7) {
            return trimmed.substring(0, 3) + "****" + trimmed.substring(len - 4);
        }
        if (len >= 3) {
            return trimmed.charAt(0) + "****" + trimmed.charAt(len - 1);
        }
        return "****";
    }

    public static String maskIdCard(String idCard) {
        if (idCard == null) {
            return null;
        }
        String trimmed = idCard.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        int len = trimmed.length();
        if (len >= 12) {
            return trimmed.substring(0, 6) + "********" + trimmed.substring(len - 4);
        }
        if (len >= 6) {
            return trimmed.substring(0, 2) + "****" + trimmed.substring(len - 2);
        }
        return "****";
    }
}
