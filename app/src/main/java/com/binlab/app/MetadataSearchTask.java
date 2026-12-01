package com.binlab.app;

import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MetadataSearchTask {

    public interface Callback {
        void onResult(List<String> lines, int totalMatchedLines, boolean truncated);
        void onError(String message);
    }

    private static final int MAX_DISPLAY_LINES = 1500;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private AtomicBoolean activeCancel;

    public void filterAsync(final File dumpFile, final String query, final Callback callback) {
        if (activeCancel != null) {
            activeCancel.set(true);
        }
        final AtomicBoolean cancelFlag = new AtomicBoolean(false);
        activeCancel = cancelFlag;

        final String needle = (query == null) ? "" : query.trim().toLowerCase(Locale.US);
        executor.execute(() -> {
            List<String> results = new ArrayList<>();
            int matched = 0;
            boolean truncated = false;
            String currentClass = null;
            boolean classEmitted = false;

            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(new FileInputStream(dumpFile), StandardCharsets.UTF_8), 32768)) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (cancelFlag.get()) {
                        return;
                    }
                    if (needle.isEmpty()) {
                        matched++;
                        if (results.size() < MAX_DISPLAY_LINES) {
                            results.add(line);
                        } else {
                            truncated = true;
                        }
                        continue;
                    }

                    if (line.startsWith("class ")) {
                        currentClass = line;
                        classEmitted = false;
                    }

                    if (line.toLowerCase(Locale.US).contains(needle)) {
                        matched++;
                        if (results.size() < MAX_DISPLAY_LINES) {
                            if (currentClass != null && !classEmitted && !line.startsWith("class ")) {
                                results.add(currentClass);
                                classEmitted = true;
                            }
                            if (results.size() < MAX_DISPLAY_LINES) {
                                results.add(line);
                            }
                            if (line.startsWith("class ")) {
                                classEmitted = true;
                            }
                        } else {
                            truncated = true;
                        }
                    }
                }
                final int finalMatched = matched;
                final boolean finalTruncated = truncated;
                mainHandler.post(() -> {
                    if (!cancelFlag.get()) {
                        callback.onResult(results, finalMatched, finalTruncated);
                    }
                });
            } catch (final IOException e) {
                mainHandler.post(() -> {
                    if (!cancelFlag.get()) {
                        callback.onError("Filter failed: " + e.getMessage());
                    }
                });
            }
        });
    }

    public void shutdown() {
        if (activeCancel != null) {
            activeCancel.set(true);
        }
        executor.shutdownNow();
    }
}
