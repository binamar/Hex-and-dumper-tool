package com.binlab.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQUEST_OPEN_DOCUMENT = 1001;

    private TextView fileInfoText;
    private TextView offsetStatusText;
    private TextView emptyText;
    private LinearLayout loadingBar;
    private TextView loadingText;
    private Button openButton;
    private Button goToButton;
    private HorizontalScrollView hexScrollView;
    private ListView hexListView;

    private final FileCacheCopier copier = new FileCacheCopier();
    private PagedFileReader reader;
    private HexAdapter hexAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0D1117);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setBackgroundColor(0xFF161B22);
        toolbar.setPadding(dp(12), dp(10), dp(12), dp(10));

        TextView title = new TextView(this);
        title.setText("BinLab");
        title.setTextColor(0xFFE6EDF3);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        openButton = makeButton("Open", 0xFF238636);
        openButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchPicker();
            }
        });
        toolbar.addView(openButton);

        goToButton = makeButton("Go To", 0xFF21262D);
        goToButton.setEnabled(false);
        LinearLayout.LayoutParams goParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        goParams.leftMargin = dp(8);
        goToButton.setLayoutParams(goParams);
        goToButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showGoToDialog();
            }
        });
        toolbar.addView(goToButton);
        root.addView(toolbar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout infoBar = new LinearLayout(this);
        infoBar.setOrientation(LinearLayout.VERTICAL);
        infoBar.setBackgroundColor(0xFF161B22);
        infoBar.setPadding(dp(12), 0, dp(12), dp(8));

        fileInfoText = new TextView(this);
        fileInfoText.setText("No file opened.");
        fileInfoText.setTextColor(0xFF8B949E);
        fileInfoText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        infoBar.addView(fileInfoText);

        offsetStatusText = new TextView(this);
        offsetStatusText.setText("Offset: —");
        offsetStatusText.setTextColor(0xFF58A6FF);
        offsetStatusText.setTypeface(Typeface.MONOSPACE);
        offsetStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        infoBar.addView(offsetStatusText);
        root.addView(infoBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        loadingBar = new LinearLayout(this);
        loadingBar.setOrientation(LinearLayout.HORIZONTAL);
        loadingBar.setGravity(Gravity.CENTER_VERTICAL);
        loadingBar.setBackgroundColor(0xFF1F242C);
        loadingBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        loadingBar.setVisibility(View.GONE);
        loadingBar.addView(new ProgressBar(this));

        loadingText = new TextView(this);
        loadingText.setText("Copying to cache...");
        loadingText.setTextColor(0xFFE6EDF3);
        loadingText.setPadding(dp(10), 0, 0, 0);
        loadingBar.addView(loadingText);
        root.addView(loadingBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        emptyText = new TextView(this);
        emptyText.setText("Tap Open to select a binary file (e.g. libil2cpp.so)");
        emptyText.setTextColor(0xFF8B949E);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        root.addView(emptyText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        hexScrollView = new HorizontalScrollView(this);
        hexScrollView.setFillViewport(true);
        hexScrollView.setVisibility(View.GONE);

        hexListView = new ListView(this);
        hexListView.setDivider(null);
        hexListView.setFastScrollEnabled(true);
        hexListView.setBackgroundColor(0xFF0D1117);
        hexListView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                if (reader != null && totalItemCount > 0) {
                    long topOffset = (long) firstVisibleItem * HexAdapter.BYTES_PER_ROW;
                    offsetStatusText.setText(String.format(
                            Locale.US, "Offset: 0x%08X (%d)", topOffset, topOffset
                    ));
                }
            }
        });

        hexScrollView.addView(hexListView, new FrameLayout.LayoutParams(
                computeRowWidthPx(), ViewGroup.LayoutParams.MATCH_PARENT
        ));
        root.addView(hexScrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        setContentView(root);
    }

    private Button makeButton(String label, int bgColor) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextColor(0xFFFFFFFF);
        btn.setBackgroundColor(bgColor);
        btn.setPadding(dp(14), dp(6), dp(14), dp(6));
        return btn;
    }

    private void launchPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQUEST_OPEN_DOCUMENT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_OPEN_DOCUMENT && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                importUri(uri);
            }
        }
    }

    private void importUri(Uri uri) {
        openButton.setEnabled(false);
        goToButton.setEnabled(false);
        loadingBar.setVisibility(View.VISIBLE);
        loadingText.setText("Copying file to cache...");

        copier.copyToCacheAsync(this, uri, new FileCacheCopier.Callback() {
            @Override
            public void onProgress(long bytesCopied, long totalBytes) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (totalBytes > 0) {
                    loadingText.setText("Copying: " + HexLineFormatter.formatSize(bytesCopied)
                            + " / " + HexLineFormatter.formatSize(totalBytes));
                } else {
                    loadingText.setText("Copying: " + HexLineFormatter.formatSize(bytesCopied));
                }
            }

            @Override
            public void onSuccess(File cachedFile, String displayName) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                loadingBar.setVisibility(View.GONE);
                openButton.setEnabled(true);
                openCachedFile(cachedFile, displayName);
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                loadingBar.setVisibility(View.GONE);
                openButton.setEnabled(true);
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void openCachedFile(File cachedFile, String displayName) {
        closeReader();
        try {
            reader = new PagedFileReader(cachedFile);
            long size = reader.getFileSize();
            fileInfoText.setText(displayName + " • " + HexLineFormatter.formatSize(size));
            fileInfoText.setTextColor(0xFFE6EDF3);

            int rowWidth = computeRowWidthPx();
            hexAdapter = new HexAdapter(this, reader, rowWidth);
            hexListView.setLayoutParams(new FrameLayout.LayoutParams(
                    rowWidth, ViewGroup.LayoutParams.MATCH_PARENT
            ));
            hexListView.setAdapter(hexAdapter);

            emptyText.setVisibility(View.GONE);
            hexScrollView.setVisibility(View.VISIBLE);
            goToButton.setEnabled(size > 0);
            offsetStatusText.setText("Offset: 0x00000000 (0)");
        } catch (IOException e) {
            Toast.makeText(this, "Open failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showGoToDialog() {
        if (reader == null || reader.getFileSize() <= 0) {
            return;
        }
        final EditText input = new EditText(this);
        input.setHint("Hex offset (e.g. 1A40 or 0x1A40)");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);

        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        new AlertDialog.Builder(this)
                .setTitle("Go To Offset")
                .setView(box)
                .setPositiveButton("Go", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        jumpToHexOffset(input.getText().toString().trim());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void jumpToHexOffset(String raw) {
        if (reader == null || raw.isEmpty()) {
            return;
        }
        String hex = (raw.startsWith("0x") || raw.startsWith("0X")) ? raw.substring(2) : raw;
        try {
            long offset = Long.parseLong(hex, 16);
            if (offset < 0 || offset >= reader.getFileSize()) {
                Toast.makeText(this, "Offset out of range", Toast.LENGTH_SHORT).show();
                return;
            }
            int row = (int) Math.min(offset / HexAdapter.BYTES_PER_ROW, Integer.MAX_VALUE);
            hexAdapter.setHighlightedRow(row);
            hexListView.setSelection(row);
            offsetStatusText.setText(String.format(Locale.US, "Offset: 0x%08X (%d)", offset, offset));
        } catch (NumberFormatException e) {
            Toast.makeText(this, "Invalid hex offset", Toast.LENGTH_SHORT).show();
        }
    }

    private int computeRowWidthPx() {
        Paint paint = new Paint();
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 12f, getResources().getDisplayMetrics()
        ));
        String sample = "0000000000  00 00 00 00 00 00 00 00  00 00 00 00 00 00 00 00  |................|";
        int measured = (int) Math.ceil(paint.measureText(sample)) + dp(28);
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        return Math.max(screenWidth, measured);
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()
        );
    }

    private void closeReader() {
        if (reader != null) {
            reader.close();
            reader = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        copier.shutdown();
        closeReader();
    }
}
