package com.binlab.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SearchFilterCriteria {

    public enum TypeFilter {
        ALL,
        NUMBER,
        TEXT
    }

    public static final class Chip {
        public final String label;
        public final boolean isExclude;
        private final Runnable removeAction;

        public Chip(String label, boolean isExclude, Runnable removeAction) {
            this.label = label;
            this.isExclude = isExclude;
            this.removeAction = removeAction;
        }

        public void remove() {
            if (removeAction != null) removeAction.run();
        }
    }

    public TypeFilter type = TypeFilter.ALL;
    public Long minOffset = null;
    public Long maxOffset = null;
    public int minLength = 0;
    public final List<String> mustContain = new ArrayList<>();
    public final List<String> mustNotContain = new ArrayList<>();

    public void clear() {
        type = TypeFilter.ALL;
        minOffset = null;
        maxOffset = null;
        minLength = 0;
        mustContain.clear();
        mustNotContain.clear();
    }

    public boolean isEmpty() {
        return type == TypeFilter.ALL && minOffset == null && maxOffset == null
                && minLength <= 0 && mustContain.isEmpty() && mustNotContain.isEmpty();
    }

    public boolean matches(long offset, int length, boolean isNumber, boolean isText, String searchableText) {
        if (type == TypeFilter.NUMBER && !isNumber) return false;
        if (type == TypeFilter.TEXT && !isText) return false;
        if (minOffset != null && offset < minOffset) return false;
        if (maxOffset != null && offset > maxOffset) return false;
        if (minLength > 0 && length < minLength) return false;

        String lower = (searchableText == null) ? "" : searchableText.toLowerCase(Locale.US);
        for (int i = 0; i < mustContain.size(); i++) {
            if (!lower.contains(mustContain.get(i))) return false;
        }
        for (int i = 0; i < mustNotContain.size(); i++) {
            if (lower.contains(mustNotContain.get(i))) return false;
        }
        return true;
    }

    public List<Chip> buildActiveChips() {
        List<Chip> chips = new ArrayList<>();
        if (type == TypeFilter.NUMBER) {
            chips.add(new Chip("Type: Number", false, () -> type = TypeFilter.ALL));
        } else if (type == TypeFilter.TEXT) {
            chips.add(new Chip("Type: Text", false, () -> type = TypeFilter.ALL));
        }
        if (minOffset != null) {
            chips.add(new Chip(String.format(Locale.US, "MinOff: 0x%X", minOffset), false, () -> minOffset = null));
        }
        if (maxOffset != null) {
            chips.add(new Chip(String.format(Locale.US, "MaxOff: 0x%X", maxOffset), false, () -> maxOffset = null));
        }
        if (minLength > 0) {
            chips.add(new Chip("MinLen: " + minLength, false, () -> minLength = 0));
        }
        for (int i = 0; i < mustContain.size(); i++) {
            final String word = mustContain.get(i);
            chips.add(new Chip("+" + word, false, () -> mustContain.remove(word)));
        }
        for (int i = 0; i < mustNotContain.size(); i++) {
            final String word = mustNotContain.get(i);
            chips.add(new Chip("-" + word, true, () -> mustNotContain.remove(word)));
        }
        return chips;
    }

    public void setMustContainWords(String raw) {
        setWords(mustContain, raw);
    }

    public void setMustNotContainWords(String raw) {
        setWords(mustNotContain, raw);
    }

    public static String joinWords(List<String> words) {
        if (words == null || words.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(words.get(i));
        }
        return sb.toString();
    }

    public static Long parseOptionalHexOffset(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        if (trimmed.startsWith("0x") || trimmed.startsWith("0X")) {
            trimmed = trimmed.substring(2);
        }
        long val = Long.parseLong(trimmed, 16);
        if (val < 0) throw new NumberFormatException("Negative offset");
        return val;
    }

    public static int parseOptionalMinLength(String raw) {
        if (raw == null) return 0;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return 0;
        int val = Integer.parseInt(trimmed);
        if (val < 0) throw new NumberFormatException("Negative length");
        return val;
    }

    public static boolean isNumericToken(String text) {
        if (text == null) return false;
        String t = text.trim();
        if (t.isEmpty()) return false;
        if (t.matches("[+-]?[0-9]+(\\.[0-9]+)?")) return true;
        return t.matches("0[xX][0-9a-fA-F]+");
    }

    private static void setWords(List<String> target, String raw) {
        target.clear();
        if (raw == null || raw.trim().isEmpty()) return;
        String[] parts = raw.split("[,\\n;]+");
        for (String p : parts) {
            String w = p.trim().toLowerCase(Locale.US);
            if (!w.isEmpty() && !target.contains(w)) {
                target.add(w);
            }
        }
    }
}
