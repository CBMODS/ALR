package org.alr.ui;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import com.termux.terminal.TerminalColorScheme;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;

import org.alr.R;
import org.alr.core.RuntimeListener;
import org.alr.distro.Distro;
import org.alr.session.Session;

import java.nio.charset.StandardCharsets;
import java.util.List;

public final class TerminalActivity extends AlrActivity implements RuntimeListener {
    public static final String EXTRA_SESSION_ID = "session_id";

    private TerminalView terminalView;
    private LinearLayout tabStrip;
    private LinearLayout keyBar;
    private String currentSessionId;
    private boolean ctrlDown;
    private boolean altDown;
    private TextView ctrlKey;
    private TextView altKey;

    private final TerminalUiClient viewClient = new TerminalUiClient();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_terminal);
        terminalView = findViewById(R.id.terminalView);
        tabStrip = findViewById(R.id.tabStrip);
        keyBar = findViewById(R.id.keyBar);

        applyTerminalStyle();
        terminalView.setTerminalViewClient(viewClient);
        terminalView.setFocusable(true);
        terminalView.setFocusableInTouchMode(true);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        findViewById(R.id.btnNewTab).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseNewSession(); }
        });
        findViewById(R.id.btnMenu).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showMenu(v); }
        });

        buildKeyBar();

        String requested = getIntent().getStringExtra(EXTRA_SESSION_ID);
        List<Session> sessions = runtime.getSessions();
        if (requested != null && runtime.getSession(requested) != null) {
            switchSession(requested);
        } else if (!sessions.isEmpty()) {
            switchSession(sessions.get(0).id);
        } else {
            Toast.makeText(this, R.string.no_sessions_short, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        refreshTabs();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String requested = intent.getStringExtra(EXTRA_SESSION_ID);
        if (requested != null) switchSession(requested);
    }

    @Override
    protected void onResume() {
        super.onResume();
        runtime.addListener(this);
        if (currentSessionId == null || runtime.getSession(currentSessionId) == null) {
            List<Session> sessions = runtime.getSessions();
            if (!sessions.isEmpty()) switchSession(sessions.get(0).id);
            else finish();
        }
        applyTerminalStyle();
        refreshTabs();
    }

    @Override
    protected void onPause() {
        runtime.removeListener(this);
        super.onPause();
    }

    private void switchSession(String id) {
        Session session = runtime.getSession(id);
        if (session == null || session.terminal == null) return;
        currentSessionId = id;
        terminalView.attachSession(session.terminal);
        terminalView.setTextSize(prefs.getFontSize());
        terminalView.setTypeface(typefaceFor(prefs.getFontFamily()));
        terminalView.requestFocus();
        applyTerminalStyle();
        refreshTabs();
    }

    private static Typeface typefaceFor(String family) {
        if (family == null || family.length() == 0 || "default".equals(family)) return null;
        if ("serif".equals(family)) return Typeface.SERIF;
        if ("monospace".equals(family)) return Typeface.MONOSPACE;
        if ("sans".equals(family)) return Typeface.SANS_SERIF;
        return null;
    }

    /** Repaint the terminal (default colors, live session and view) from prefs/theme. */
    private void applyTerminalStyle() {
        int fg = parseColor(prefs.getTerminalFg(), Ui.color(this, R.attr.alrTerminalFg));
        int bg = parseColor(prefs.getTerminalBg(), Ui.color(this, R.attr.alrTerminalBg));
        int cursor = fg;

        TerminalColorScheme scheme = TerminalColors.COLOR_SCHEME;
        scheme.mDefaultColors[TextStyle.COLOR_INDEX_FOREGROUND] = fg;
        scheme.mDefaultColors[TextStyle.COLOR_INDEX_BACKGROUND] = bg;
        scheme.mDefaultColors[TextStyle.COLOR_INDEX_CURSOR] = cursor;

        List<Session> sessions = runtime.getSessions();
        for (int i = 0; i < sessions.size(); i++) {
            Session session = sessions.get(i);
            if (session == null || session.terminal == null) continue;
            TerminalEmulator emulator = session.terminal.getEmulator();
            if (emulator != null) emulator.mColors.reset();
        }

        terminalView.setBackgroundColor(bg);
        terminalView.setTextSize(prefs.getFontSize());
        terminalView.setTypeface(typefaceFor(prefs.getFontFamily()));
        terminalView.invalidate();
    }

    private static int parseColor(String value, int fallback) {
        if (value == null || value.length() == 0) return fallback;
        try {
            return Color.parseColor(value);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private void refreshTabs() {
        tabStrip.removeAllViews();
        List<Session> sessions = runtime.getSessions();
        if (sessions.isEmpty()) {
            finish();
            return;
        }
        boolean currentAlive = false;
        View selectedTab = null;
        for (Session session : sessions) if (session.id.equals(currentSessionId)) currentAlive = true;
        if (!currentAlive) {
            Session first = sessions.get(0);
            currentSessionId = first.id;
            if (first.terminal != null) terminalView.attachSession(first.terminal);
        }

        for (final Session session : sessions) {
            final boolean selected = session.id.equals(currentSessionId);
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.HORIZONTAL);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
            tab.setBackground(selected
                    ? Ui.rounded(this, R.attr.alrAccentDim, 9)
                    : Ui.rounded(this, R.attr.alrSurface2, 9));
            LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tabParams.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            tab.setLayoutParams(tabParams);

            TextView label = Ui.text(this, session.name, 13,
                    session.exited ? R.attr.alrMuted : R.attr.alrText);
            label.setMaxWidth(Ui.dp(this, 150));
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tab.addView(label);

            TextView close = Ui.text(this, "×", 15, R.attr.alrMuted);
            close.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 2), 0);
            tab.addView(close);

            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchSession(session.id); }
            });
            tab.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { sessionMenu(session); return true; }
            });
            close.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmClose(session); }
            });
            tabStrip.addView(tab);
            if (selected) selectedTab = tab;
        }
        final View toReveal = selectedTab;
        tabStrip.post(new Runnable() {
            @Override public void run() {
                View parent = (View) tabStrip.getParent();
                if (parent instanceof HorizontalScrollView && toReveal != null) {
                    HorizontalScrollView scroll = (HorizontalScrollView) parent;
                    int target = Math.max(0, toReveal.getLeft() - Ui.dp(TerminalActivity.this, 8));
                    scroll.smoothScrollTo(target, 0);
                }
            }
        });
    }

    /** Container for the keys of the row currently being built. */
    private LinearLayout keyRow;

    /**
     * Termux default extra-keys layout, kept as two rows so the arrow keys sit where
     * Termux users expect them (bottom row, next to CTRL/ALT) instead of behind a swipe:
     *   row 1: ESC / - HOME UP END PGUP
     *   row 2: TAB CTRL ALT LEFT DOWN RIGHT PGDN | ~ PASTE ⌨
     */
    private void buildKeyBar() {
        keyRow = newRow();
        addKey("ESC", "\u001b");
        addKey("/", "/");
        addKey("-", "-");
        addKey("HOME", "\u001b[H");
        addRepeatingKey("↑", "\u001b[A");
        addKey("END", "\u001b[F");
        addRepeatingKey("PGUP", "\u001b[5~");

        keyRow = newRow();
        addKey("TAB", "\t");
        ctrlKey = addToggleKey("CTRL", new Runnable() {
            @Override public void run() {
                ctrlDown = !ctrlDown;
                updateModifierKeys();
            }
        });
        altKey = addToggleKey("ALT", new Runnable() {
            @Override public void run() {
                altDown = !altDown;
                updateModifierKeys();
            }
        });
        addRepeatingKey("←", "\u001b[D");
        addRepeatingKey("↓", "\u001b[B");
        addRepeatingKey("→", "\u001b[C");
        addRepeatingKey("PGDN", "\u001b[6~");
        addKey("|", "|");
        addKey("~", "~");
        addActionKey("PASTE", new Runnable() {
            @Override public void run() { pasteClipboard(); }
        });
        addActionKey("⌨", new Runnable() {
            @Override public void run() { toggleKeyboard(); }
        });
        updateModifierKeys();
    }

    private LinearLayout newRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 4);
        row.setLayoutParams(lp);
        keyBar.addView(row);
        return row;
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private TextView addKey(String label, final String sequence) {
        final TextView key = Ui.action(this, label, R.attr.alrText);
        key.setTextSize(13);
        key.setMinWidth(Ui.dp(this, 42));
        key.setMinHeight(Ui.dp(this, 38));
        key.setGravity(Gravity.CENTER);
        key.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        key.setLayoutParams(lp);
        key.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        key.setBackground(Ui.rounded(TerminalActivity.this, R.attr.alrAccentDim, 10));
                        if (sequence == null) toggleKeyboard();
                        else sendText(sequence);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        key.setBackground(Ui.rounded(TerminalActivity.this, R.attr.alrSurface2, 10));
                        return true;
                }
                return false;
            }
        });
        keyRow.addView(key);
        return key;
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private TextView addActionKey(String label, final Runnable action) {
        final TextView key = Ui.action(this, label, R.attr.alrText);
        key.setTextSize(13);
        key.setMinWidth(Ui.dp(this, 42));
        key.setMinHeight(Ui.dp(this, 38));
        key.setGravity(Gravity.CENTER);
        key.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        key.setLayoutParams(lp);
        key.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        key.setBackground(Ui.rounded(TerminalActivity.this, R.attr.alrAccentDim, 10));
                        action.run();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        key.setBackground(Ui.rounded(TerminalActivity.this, R.attr.alrSurface2, 10));
                        return true;
                }
                return false;
            }
        });
        keyRow.addView(key);
        return key;
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private TextView addRepeatingKey(String label, final String sequence) {
        final TextView key = Ui.action(this, label, R.attr.alrText);
        key.setTextSize(13);
        key.setMinWidth(Ui.dp(this, 42));
        key.setMinHeight(Ui.dp(this, 38));
        key.setGravity(Gravity.CENTER);
        key.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        key.setLayoutParams(lp);

        key.setOnTouchListener(new View.OnTouchListener() {
            private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
            private Runnable repeatRunnable;
            private boolean isRepeating = false;

            @Override public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        key.setBackground(Ui.rounded(TerminalActivity.this, R.attr.alrAccentDim, 10));
                        sendText(sequence);
                        isRepeating = false;
                        repeatRunnable = new Runnable() {
                            @Override public void run() {
                                isRepeating = true;
                                sendText(sequence);
                                handler.postDelayed(this, 100);
                            }
                        };
                        handler.postDelayed(repeatRunnable, 400);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        key.setBackground(Ui.rounded(TerminalActivity.this, R.attr.alrSurface2, 10));
                        if (repeatRunnable != null) {
                            handler.removeCallbacks(repeatRunnable);
                            repeatRunnable = null;
                        }
                        return true;
                }
                return false;
            }
        });
        keyRow.addView(key);
        return key;
    }

    private TextView addToggleKey(String label, final Runnable action) {
        TextView key = Ui.action(this, label, R.attr.alrText);
        key.setTextSize(11);
        key.setTypeface(key.getTypeface(), Typeface.BOLD);
        key.setMinWidth(Ui.dp(this, 52));
        key.setMinHeight(Ui.dp(this, 38));
        key.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        key.setLayoutParams(lp);
        key.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        keyRow.addView(key);
        return key;
    }

    private void updateModifierKeys() {
        if (ctrlKey != null) {
            ctrlKey.setBackground(ctrlDown
                    ? Ui.rounded(this, R.attr.alrAccentDim, 10)
                    : Ui.rounded(this, R.attr.alrSurface2, 10));
            ctrlKey.setTextColor(Ui.color(this, ctrlDown ? R.attr.alrAccent : R.attr.alrText));
        }
        if (altKey != null) {
            altKey.setBackground(altDown
                    ? Ui.rounded(this, R.attr.alrAccentDim, 10)
                    : Ui.rounded(this, R.attr.alrSurface2, 10));
            altKey.setTextColor(Ui.color(this, altDown ? R.attr.alrAccent : R.attr.alrText));
        }
    }

    private void sendText(String text) {
        Session session = current();
        if (session == null || session.terminal == null) return;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        session.terminal.write(bytes, 0, bytes.length);
    }

    private Session current() {
        return currentSessionId == null ? null : runtime.getSession(currentSessionId);
    }

    private void toggleKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm == null) return;
        if (imm.isAcceptingText()) imm.hideSoftInputFromWindow(terminalView.getWindowToken(), 0);
        else {
            terminalView.requestFocus();
            imm.showSoftInput(terminalView, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void showKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            terminalView.requestFocus();
            imm.showSoftInput(terminalView, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void chooseNewSession() {
        final List<Distro> installed = runtime.getInstalledDistros();
        if (installed.isEmpty()) {
            Toast.makeText(this, R.string.no_distros, Toast.LENGTH_LONG).show();
            return;
        }
        String[] names = new String[installed.size()];
        for (int i = 0; i < installed.size(); i++) names[i] = installed.get(i).displayName;
        new AlertDialog.Builder(this)
                .setTitle(R.string.choose_distro)
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        createSessionDialog(installed.get(which));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void createSessionDialog(final Distro distro) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        int count = 1;
        for (Session s : runtime.getSessions()) if (s.distroId.equals(distro.id)) count++;
        input.setText(distro.displayName.split(" ")[0] + " " + count);
        input.selectAll();
        new AlertDialog.Builder(this)
                .setTitle(distro.displayName)
                .setView(input)
                .setPositiveButton(R.string.start, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        try {
                            Session s = runtime.createSession(distro.id, input.getText().toString(), null);
                            switchSession(s.id);
                        } catch (Exception e) {
                            Toast.makeText(TerminalActivity.this, e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 1, 0, R.string.new_session);
        popup.getMenu().add(0, 2, 1, R.string.rename);
        popup.getMenu().add(0, 3, 2, R.string.restart);
        popup.getMenu().add(0, 4, 3, R.string.close);
        popup.getMenu().add(0, 5, 4, R.string.copy_all);
        popup.getMenu().add(0, 6, 5, R.string.paste);
        popup.getMenu().add(0, 7, 6, R.string.font_size_plus);
        popup.getMenu().add(0, 8, 7, R.string.font_size_minus);
        popup.getMenu().add(0, 9, 8, R.string.keyboard);
        popup.getMenu().add(0, 10, 9, R.string.stop_all);
        popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override public boolean onMenuItemClick(MenuItem item) {
                Session session = current();
                switch (item.getItemId()) {
                    case 1: chooseNewSession(); return true;
                    case 2: if (session != null) renameDialog(session); return true;
                    case 3: if (session != null) restart(session); return true;
                    case 4: if (session != null) confirmClose(session); return true;
                    case 5: copyAll(session); return true;
                    case 6: pasteClipboard(); return true;
                    case 7: changeFont(1); return true;
                    case 8: changeFont(-1); return true;
                    case 9: toggleKeyboard(); return true;
                    case 10: stopAll(); return true;
                }
                return false;
            }
        });
        popup.show();
    }

    private void sessionMenu(final Session session) {
        String[] items = {getString(R.string.rename), getString(R.string.restart), getString(R.string.close)};
        new AlertDialog.Builder(this)
                .setTitle(session.name)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) renameDialog(session);
                        else if (which == 1) restart(session);
                        else confirmClose(session);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void renameDialog(final Session session) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(session.name);
        input.selectAll();
        new AlertDialog.Builder(this)
                .setTitle(R.string.rename)
                .setView(input)
                .setPositiveButton(R.string.save, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        runtime.renameSession(session.id, input.getText().toString());
                        refreshTabs();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void restart(Session session) {
        try {
            Session fresh = runtime.restartSession(session.id);
            switchSession(fresh.id);
        } catch (Exception e) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void confirmClose(final Session session) {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.close_session_title, session.name))
                .setMessage(R.string.close_terminal_message)
                .setPositiveButton(R.string.close, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        runtime.closeSession(session.id);
                        if (session.id.equals(currentSessionId)) currentSessionId = null;
                        refreshTabs();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void stopAll() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.stop_all)
                .setMessage(R.string.stop_all_message)
                .setPositiveButton(R.string.stop_all, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        runtime.stopAll();
                        finish();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void copyAll(Session session) {
        if (session == null) return;
        String text = session.readTranscript();
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("ALR", text));
            Toast.makeText(this, R.string.contents_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void pasteClipboard() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null || !clipboard.hasPrimaryClip()) return;
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return;
        CharSequence text = clip.getItemAt(0).coerceToText(this);
        if (text != null) sendText(text.toString());
    }

    private void changeFont(int delta) {
        int size = Math.max(8, Math.min(32, prefs.getFontSize() + delta));
        prefs.setFontSize(size);
        terminalView.setTextSize(size);
        Toast.makeText(this, getString(R.string.font_value, size), Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------ RuntimeListener

    @Override public void onRuntimeReady() { }

    @Override public void onDistroInstallProgress(String distroId, String stage, int percent, long done, long total) { }

    @Override public void onDistroInstalled(String distroId) { }

    @Override public void onDistroInstallError(String distroId, String message) { }

    @Override public void onSessionCreated(Session session) { refreshTabs(); }

    @Override public void onSessionsChanged() { refreshTabs(); }

    @Override public void onSessionOutput(String sessionId) {
        if (sessionId.equals(currentSessionId)) terminalView.onScreenUpdated();
    }

    @Override public void onSessionFinished(String sessionId) {
        refreshTabs();
        if (sessionId.equals(currentSessionId)) {
            Toast.makeText(this, R.string.process_finished, Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onPasteRequested(String sessionId) {
        if (sessionId.equals(currentSessionId)) pasteClipboard();
    }

    @Override public void onRuntimeError(String message, Throwable error) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------ TerminalViewClient

    private final class TerminalUiClient implements TerminalViewClient {
        @Override public float onScale(float scale) {
            if (scale < 0.9f || scale > 1.1f) {
                changeFont(scale > 1.0f ? 1 : -1);
                return 1.0f;
            }
            return scale;
        }

        @Override public void onSingleTapUp(MotionEvent e) { showKeyboard(); }

        @Override public boolean shouldBackButtonBeMappedToEscape() { return false; }

        @Override public boolean shouldEnforceCharBasedInput() { return false; }

        @Override public boolean shouldUseCtrlSpaceWorkaround() { return false; }

        @Override public boolean isTerminalViewSelected() { return true; }

        @Override public void copyModeChanged(boolean copyMode) { }

        @Override public boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession session) {
            if ((ctrlDown || e.isCtrlPressed()) && (keyCode == KeyEvent.KEYCODE_V || keyCode == 50)) {
                pasteClipboard();
                return true;
            }
            return false;
        }

        @Override public boolean onKeyUp(int keyCode, KeyEvent e) { return false; }

        @Override public boolean onLongPress(MotionEvent event) { return false; }

        @Override public boolean readControlKey() { return ctrlDown; }

        @Override public boolean readAltKey() { return altDown; }

        @Override public boolean readShiftKey() { return false; }

        @Override public boolean readFnKey() { return false; }

        @Override public boolean onCodePoint(int codePoint, boolean ctrlDown, TerminalSession session) {
            if (ctrlDown && (codePoint == 'v' || codePoint == 'V' || codePoint == 22)) {
                pasteClipboard();
                return true;
            }
            return false;
        }

        @Override public void onEmulatorSet() { }

        @Override public void logError(String tag, String message) { android.util.Log.e(tag, message); }
        @Override public void logWarn(String tag, String message) { android.util.Log.w(tag, message); }
        @Override public void logInfo(String tag, String message) { android.util.Log.i(tag, message); }
        @Override public void logDebug(String tag, String message) { android.util.Log.d(tag, message); }
        @Override public void logVerbose(String tag, String message) { android.util.Log.v(tag, message); }
        @Override public void logStackTraceWithMessage(String tag, String message, Exception e) { android.util.Log.e(tag, message, e); }
        @Override public void logStackTrace(String tag, Exception e) { android.util.Log.e(tag, "stack", e); }
    }
}
