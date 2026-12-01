package com.binlab.app;

import android.text.Editable;
import android.text.InputFilter;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.graphics.Typeface;
import android.widget.EditText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class TagProtectedHelper {

    public static final class Range {
        public final int start;
        public final int end;
        public final ScriptTag tag;

        Range(int start, int end, ScriptTag tag) {
            this.start = start;
            this.end = end;
            this.tag = tag;
        }
    }

    public static final class Guard {
        private final EditText editText;
        private final List<ScriptTag> tags;
        private boolean bypass = false;

        Guard(EditText editText, List<ScriptTag> tags) {
            this.editText = editText;
            this.tags = tags;
        }

        public void insertAtCursor(String token) {
            if (token == null || token.isEmpty()) return;
            bypass = true;
            try {
                Editable ed = editText.getText();
                int s = Math.max(0, editText.getSelectionStart());
                int e = Math.max(0, editText.getSelectionEnd());
                int lo = Math.min(s, e), hi = Math.max(s, e);
                ed.replace(lo, hi, token);
                editText.setSelection(lo + token.length());
            } finally {
                bypass = false;
            }
        }

        public boolean deleteTagNearCursor() {
            Editable ed = editText.getText();
            String str = ed.toString();
            int pos = Math.max(0, editText.getSelectionStart());
            List<Range> ranges = findTagRanges(str, tags);
            for (int i = ranges.size() - 1; i >= 0; i--) {
                Range r = ranges.get(i);
                if ((pos > r.start && pos <= r.end) || (pos == r.start)) {
                    bypass = true;
                    try {
                        ed.delete(r.start, r.end);
                    } finally {
                        bypass = false;
                    }
                    return true;
                }
            }
            if (!ranges.isEmpty()) {
                Range last = ranges.get(ranges.size() - 1);
                bypass = true;
                try {
                    ed.delete(last.start, last.end);
                } finally {
                    bypass = false;
                }
                return true;
            }
            return false;
        }

        public void setTextSafely(String text) {
            bypass = true;
            try {
                editText.setText(text != null ? text : "");
                editText.setSelection(editText.getText().length());
            } finally {
                bypass = false;
            }
        }
    }

    private TagProtectedHelper() {
    }

    public static Guard attach(final EditText editText, final List<ScriptTag> tags, final Runnable onTextChanged) {
        final Guard guard = new Guard(editText, tags);
        InputFilter filter = (source, start, end, dest, dstart, dend) -> {
            if (guard.bypass) return null;
            List<Range> ranges = findTagRanges(dest.toString(), tags);
            for (Range r : ranges) {
                boolean inside = dstart > r.start && dstart < r.end;
                boolean overlapsDelete = dend > dstart && dstart < r.end && dend > r.start;
                if (inside || overlapsDelete) {
                    return dest.subSequence(dstart, dend);
                }
            }
            return null;
        };
        editText.setFilters(new InputFilter[]{filter});
        editText.addTextChangedListener(new TextWatcher() {
            private boolean styling = false;
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (styling) return;
                styling = true;
                Object[] oldFg = s.getSpans(0, s.length(), ForegroundColorSpan.class);
                for (Object sp : oldFg) s.removeSpan(sp);
                applyTagSpans(s, tags);
                styling = false;
                if (onTextChanged != null) onTextChanged.run();
            }
        });
        return guard;
    }

    public static SpannableStringBuilder formatDisplay(String text, List<ScriptTag> tags, Map<String, String> glossary) {
        SpannableStringBuilder ssb = new SpannableStringBuilder(text != null ? text : "");
        applyGlossarySpans(ssb, glossary);
        applyTagSpans(ssb, tags);
        return ssb;
    }

    public static List<Range> findTagRanges(String text, List<ScriptTag> tags) {
        List<Range> out = new ArrayList<>();
        if (text == null || tags == null || tags.isEmpty()) return out;
        int idx = 0;
        while (idx < text.length()) {
            int open = text.indexOf('<', idx);
            if (open < 0) break;
            int close = text.indexOf('>', open + 1);
            if (close < 0) break;
            String inner = text.substring(open + 1, close);
            ScriptTag found = null;
            for (ScriptTag t : tags) {
                if (t.name.equalsIgnoreCase(inner)) { found = t; break; }
            }
            if (found != null) {
                out.add(new Range(open, close + 1, found));
                idx = close + 1;
            } else {
                idx = open + 1;
            }
        }
        return out;
    }

    private static void applyTagSpans(Editable ssb, List<ScriptTag> tags) {
        Object[] oldBg = ssb.getSpans(0, ssb.length(), BackgroundColorSpan.class);
        for (Object sp : oldBg) ssb.removeSpan(sp);
        List<Range> ranges = findTagRanges(ssb.toString(), tags);
        for (Range r : ranges) {
            ssb.setSpan(new BackgroundColorSpan(r.tag.color), r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.setSpan(new ForegroundColorSpan(0xFFFFFFFF), r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static void applyGlossarySpans(SpannableStringBuilder ssb, Map<String, String> glossary) {
        if (glossary == null || glossary.isEmpty()) return;
        String lower = ssb.toString().toLowerCase(Locale.US);
        for (String term : glossary.keySet()) {
            if (term == null || term.trim().isEmpty()) continue;
            String needle = term.toLowerCase(Locale.US);
            int idx = 0, hit;
            while ((hit = lower.indexOf(needle, idx)) >= 0) {
                ssb.setSpan(new ForegroundColorSpan(0xFF56D364), hit, hit + needle.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new StyleSpan(Typeface.BOLD), hit, hit + needle.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                idx = hit + needle.length();
            }
        }
    }
}
