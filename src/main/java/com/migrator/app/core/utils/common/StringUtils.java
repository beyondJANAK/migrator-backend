package com.migrator.app.core.utils.common;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class StringUtils {

    public static String toUpperUnderscore(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        return input.replaceAll("([a-z])([A-Z])", "$1_$2")
                .replaceAll("([A-Z])([A-Z][a-z])", "$1_$2")
                .toUpperCase();
    }

    public static String toTitleSpaced(String input) {
        if (input == null || input.isBlank()) return "";
        String normalized = input.replaceAll("[-_]", " ");
        normalized = normalized
                .replaceAll("([a-z])([A-Z])", "$1 $2")
                .replaceAll("([A-Z])([A-Z][a-z])", "$1 $2");
        String[] words = normalized.split("\\s+");
        StringBuilder result = new StringBuilder();

        for (String word : words) {
            if (word.matches("[A-Z]{2,}")) {
                result.append(word);
            } else if (word.length() > 1) {
                result.append(Character.toUpperCase(word.charAt(0)))
                        .append(word.substring(1).toLowerCase());
            } else {
                result.append(word.toUpperCase());
            }
            result.append(" ");
        }
        return result.toString().trim();
    }

    public static String toCamelCase(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }

        StringBuilder result = new StringBuilder();
        boolean capitalizeNext = false;

        for (char ch : input.toCharArray()) {
            if (ch == '_') {
                capitalizeNext = true;
            } else {
                if (capitalizeNext) {
                    result.append(Character.toUpperCase(ch));
                    capitalizeNext = false;
                } else {
                    result.append(Character.toLowerCase(ch));
                }
            }
        }
        return result.toString();
    }
    public static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public static String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    public static List<String> splitCsv(String value) {
        return value == null ? List.of() : Arrays.stream(value.split(","))
                .map(String::trim).filter(part -> !part.isEmpty()).toList();
    }

    public static List<String> splitCsvStripped(String value) {
        return value == null ? List.of() : Arrays.stream(value.split(","))
                .map(String::strip).filter(part -> !part.isEmpty()).toList();
    }

    public static String normaliseCsv(String value) {
        List<String> parts = splitCsv(value);
        return parts.isEmpty() ? null : String.join(", ", parts);
    }
    public static String extensionOf(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
