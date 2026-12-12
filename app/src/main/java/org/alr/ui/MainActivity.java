package org.alr.ui;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.alr.R;
import org.alr.core.RuntimeListener;
import org.alr.distro.Distro;
import org.alr.distro.DistroRegistry;
import org.alr.session.Session;
import org.alr.util.IOUtils;
import org.alr.util.StorageHelper;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MainActivity extends AlrActivity implements RuntimeListener {
    private LinearLayout distroList;
    private LinearLayout sessionList;
    private TextView emptySessions;
    private final Map<String, DistroRow> distroRows = new HashMap<>();
    private final Map<String, SessionRow> sessionRows = new HashMap<>();
    /** Distros whose rootfs is being deleted in the background. */
    private final Set<String> removing = new HashSet<>();
    private final java.util.concurrent.ExecutorService sizeExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
                @Override public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable, "ALR-Size");
                    thread.setDaemon(true);
                    return thread;
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        StorageHelper.promptOnLaunch(this);
        distroList = findViewById(R.id.distroList);
        sessionList = findViewById(R.id.sessionList);
        emptySessions = findViewById(R.id.emptySessions);

        findViewById(R.id.btnSettings).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        findViewById(R.id.btnNewSession).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseDistroForSession(); }
        });
        // No refreshAll() here: onResume() runs right after onCreate(), registers the
        // listener and populates the lists. Building every row twice only delayed
        // the first frame.
    }

    @Override
    protected void onResume() {
        super.onResume();
        runtime.addListener(this);
        refreshAll();
    }

    @Override
    protected void onPause() {
        runtime.removeListener(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        sizeExecutor.shutdownNow();
        super.onDestroy();
    }

    private void refreshAll() {
        refreshDistros();
        refreshSessions();
    }

    private void refreshDistros() {
        for (Distro distro : DistroRegistry.all()) {
            DistroRow row = distroRows.get(distro.id);
            if (row == null) {
                row = new DistroRow(distro);
                distroRows.put(distro.id, row);
                distroList.addView(row.root);
            }
            row.update();
        }
    }

    private void refreshSessions() {
        List<Session> sessions = runtime.getSessions();
        Map<String, Session> alive = new HashMap<>();
        for (Session session : sessions) alive.put(session.id, session);
        for (String id : new java.util.ArrayList<>(sessionRows.keySet())) {
            if (!alive.containsKey(id)) {
                SessionRow row = sessionRows.remove(id);
                if (row != null) sessionList.removeView(row.root);
            }
        }
        for (Session session : sessions) {
            SessionRow row = sessionRows.get(session.id);
            if (row == null) {
                row = new SessionRow(session);
                sessionRows.put(session.id, row);
                sessionList.addView(row.root);
            }
            row.update(session);
        }
        emptySessions.setVisibility(sessions.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void chooseDistroForSession() {
        final List<Distro> installed = runtime.getInstalledDistros();
        if (installed.isEmpty()) {
            final List<Distro> all = DistroRegistry.all();
            final String[] names = new String[all.size()];
            for (int i = 0; i < all.size(); i++) names[i] = all.get(i).displayName;
            new AlertDialog.Builder(this)
                    .setTitle(R.string.no_distros)
                    .setMessage(R.string.download_first)
                    .setItems(names, new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int which) {
                            runtime.installDistro(all.get(which).id);
                            refreshDistros();
                        }
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return;
        }
        final String[] names = new String[installed.size()];
        for (int i = 0; i < installed.size(); i++) names[i] = installed.get(i).displayName;
        new AlertDialog.Builder(this)
                .setTitle(R.string.choose_distro)
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        newSessionDialog(installed.get(which), null);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void newSessionDialog(final Distro distro, final String command) {
        final EditText input = new EditText(this);
        input.setHint(R.string.session_name);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        int pad = Ui.dp(this, 20);
        input.setPadding(pad, pad, pad, pad);
        String suggestion = distro.displayName.split(" ")[0] + " " + (countFor(distro.id) + 1);
        input.setText(suggestion);
        input.selectAll();

        new AlertDialog.Builder(this)
                .setTitle(distro.displayName)
                .setView(input)
                .setPositiveButton(R.string.start, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String name = input.getText().toString().trim();
                        try {
                            Session session = runtime.createSession(distro.id, name, command);
                            openTerminal(session.id);
                        } catch (Exception e) {
                            showError(getString(R.string.start_session_error), e);
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private int countFor(String distroId) {
        int count = 0;
        for (Session s : runtime.getSessions()) if (s.distroId.equals(distroId)) count++;
        return count;
    }

    private void openTerminal(String sessionId) {
        Intent intent = new Intent(this, TerminalActivity.class);
        intent.putExtra(TerminalActivity.EXTRA_SESSION_ID, sessionId);
        startActivity(intent);
    }

    private void installDialog(final Distro distro, final boolean force) {
        String size = distro.sizeHint > 0 ? IOUtils.humanSize(distro.sizeHint) : getString(R.string.size_variable);
        new AlertDialog.Builder(this)
                .setTitle(getString(force ? R.string.reinstall_distro_title : R.string.install_distro_title,
                        distro.displayName))
                .setMessage(getString(R.string.install_distro_message, size))
                .setPositiveButton(R.string.install, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        runtime.installDistro(distro.id, force);
                        refreshDistros();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void manageDistro(final Distro distro) {
        final boolean installed = runtime.isDistroInstalled(distro.id);
        final boolean installing = runtime.isDistroInstalling(distro.id);
        java.util.ArrayList<String> items = new java.util.ArrayList<>();
        final java.util.ArrayList<Integer> actions = new java.util.ArrayList<>();
        if (installing) {
            items.add(getString(R.string.cancel_install));
            actions.add(0);
        }
        if (installed) {
            items.add(getString(R.string.reinstall));
            actions.add(1);
            items.add(getString(R.string.remove));
            actions.add(2);
        }
        if (items.isEmpty()) {
            installDialog(distro, false);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(distro.displayName)
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        int action = actions.get(which);
                        if (action == 0) {
                            runtime.cancelInstall(distro.id);
                        } else if (action == 1) {
                            installDialog(distro, true);
                        } else {
                            confirmRemoveDistro(distro);
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmRemoveDistro(final Distro distro) {
        if (removing.contains(distro.id)) return;
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.remove_distro_title, distro.displayName))
                .setMessage(R.string.remove_distro_message)
                .setPositiveButton(R.string.uninstall, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        removeDistroAsync(distro);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * Deleting an installed rootfs (especially Alpine, around 4 GB) walks tens of
     * thousands of files, so it must not run on the UI thread. The row switches to a
     * "removing" state until the background deletion finishes.
     */
    private void removeDistroAsync(final Distro distro) {
        if (!removing.add(distro.id)) return;
        DistroRow row = distroRows.get(distro.id);
        if (row != null) row.update();
        sizeExecutor.execute(new Runnable() {
            @Override public void run() {
                try {
                    runtime.removeDistro(distro.id);
                } catch (Exception e) {
                    final String message = e.getMessage() == null ? e.toString() : e.getMessage();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            removing.remove(distro.id);
                            refreshAll();
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle(R.string.remove_error_title)
                                    .setMessage(message)
                                    .setPositiveButton(R.string.ok, null)
                                    .show();
                        }
                    });
                    return;
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        removing.remove(distro.id);
                        refreshAll();
                        Toast.makeText(MainActivity.this,
                                getString(R.string.distro_removed, distro.displayName),
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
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
                        refreshSessions();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void restart(Session session) {
        try {
            Session fresh = runtime.restartSession(session.id);
            refreshSessions();
            openTerminal(fresh.id);
        } catch (Exception e) {
            showError(getString(R.string.restart_session_error), e);
        }
    }

    private void confirmClose(final Session session) {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.close_session_title, session.name))
                .setMessage(R.string.close_session_message)
                .setPositiveButton(R.string.close, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        runtime.closeSession(session.id);
                        refreshSessions();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showError(String title, Exception e) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(e.getMessage() == null ? e.toString() : e.getMessage())
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    // ------------------------------------------------------------ RuntimeListener

    @Override public void onRuntimeReady() { refreshAll(); }

    @Override public void onDistroInstallProgress(String distroId, String stage, int percent, long done, long total) {
        DistroRow row = distroRows.get(distroId);
        if (row != null) row.setProgress(stage, percent);
    }

    @Override public void onDistroInstalled(String distroId) {
        DistroRow row = distroRows.get(distroId);
        if (row != null) row.clearProgress();
        refreshAll();
        Toast.makeText(this, R.string.distro_installed, Toast.LENGTH_SHORT).show();
    }

    @Override public void onDistroInstallError(String distroId, String message) {
        DistroRow row = distroRows.get(distroId);
        if (row != null) row.clearProgress();
        refreshAll();
        new AlertDialog.Builder(this)
                .setTitle(R.string.install_error_title)
                .setMessage(message)
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    @Override public void onSessionCreated(Session session) { refreshSessions(); }

    @Override public void onSessionsChanged() { refreshSessions(); }

    @Override public void onSessionOutput(String sessionId) { }

    @Override public void onPasteRequested(String sessionId) { }

    @Override public void onSessionFinished(String sessionId) {
        refreshSessions();
        Toast.makeText(this, R.string.session_finished, Toast.LENGTH_SHORT).show();
    }

    @Override public void onRuntimeError(String message, Throwable error) {
        if (error != null) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------ rows

    private final class DistroRow {
        final Distro distro;
        final LinearLayout root;
        final TextView status;
        final TextView action;
        final TextView uninstall;
        final ProgressBar bar;
        long cachedSize = -1;
        boolean sizePending;
        /** Last rendered mode: -1 unknown, 0 removing, 1 installing, 2 installed, 3 not installed. */
        int mode = -1;
        String renderedStatus;
        String renderedAction;
        int renderedPercent = -1;
        /** True while {@link #setProgress} owns the status/action texts. */
        boolean progressActive;

        DistroRow(Distro distro) {
            this.distro = distro;
            root = new LinearLayout(MainActivity.this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackground(Ui.card(MainActivity.this));
            root.setPadding(Ui.dp(MainActivity.this, 14), Ui.dp(MainActivity.this, 12),
                    Ui.dp(MainActivity.this, 12), Ui.dp(MainActivity.this, 12));
            root.setLayoutParams(Ui.margins(0, 0, 0, Ui.dp(MainActivity.this, 10)));

            LinearLayout top = new LinearLayout(MainActivity.this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout texts = new LinearLayout(MainActivity.this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView name = Ui.text(MainActivity.this, distro.displayName, 16, R.attr.alrText);
            name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);
            status = Ui.text(MainActivity.this, "", 12, R.attr.alrMuted);
            texts.addView(name);
            texts.addView(status);
            top.addView(texts);

            action = Ui.action(MainActivity.this, "", R.attr.alrAccent);
            action.setMinWidth(Ui.dp(MainActivity.this, 84));
            top.addView(action);

            uninstall = Ui.action(MainActivity.this, getString(R.string.uninstall), R.attr.alrDanger);
            uninstall.setTextSize(12);
            uninstall.setPadding(Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 7),
                    Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 7));
            LinearLayout.LayoutParams uninstallParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            uninstallParams.leftMargin = Ui.dp(MainActivity.this, 6);
            uninstall.setLayoutParams(uninstallParams);
            uninstall.setVisibility(View.GONE);
            top.addView(uninstall);
            root.addView(top);

            bar = new ProgressBar(MainActivity.this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setVisibility(View.GONE);
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(MainActivity.this, 4));
            barParams.topMargin = Ui.dp(MainActivity.this, 10);
            bar.setLayoutParams(barParams);
            root.addView(bar);

            root.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { manageDistro(distro); return true; }
            });

            // One listener each, allocated once and dispatched on {@link #mode}; the old code
            // allocated two fresh listeners on every refresh pass.
            action.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    switch (mode) {
                        case 1: runtime.cancelInstall(distro.id); break;
                        case 2: newSessionDialog(distro, null); break;
                        case 3: installDialog(distro, false); break;
                        default: break;
                    }
                }
            });
            uninstall.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmRemoveDistro(distro); }
            });
            update();
        }

        /**
         * Renders the row from the runtime state. Everything that depends only on the mode
         * (visibilities, action colour) is applied when the mode actually changes, and an
         * identical render is skipped entirely so the periodic refresh no longer rebuilds
         * texts, colours and listeners on every pass.
         */
        void update() {
            boolean installed = runtime.isDistroInstalled(distro.id);
            boolean installing = runtime.isDistroInstalling(distro.id);
            final int newMode = removing.contains(distro.id) ? 0 : (installing ? 1 : (installed ? 2 : 3));

            // A running install owns the status/action texts; don't clobber its progress.
            if (newMode == 1 && progressActive) return;

            String arch = "arm64";
            final String newStatus;
            final String newAction;
            if (newMode == 0) {
                newStatus = getString(R.string.removing_distro, distro.displayName);
                newAction = "";
            } else if (newMode == 1) {
                newStatus = getString(R.string.preparing);
                newAction = getString(R.string.cancel);
            } else if (newMode == 2) {
                if (cachedSize < 0) {
                    newStatus = getString(R.string.distro_status, distro.version, arch, "…");
                    refreshSizeAsync();
                } else {
                    newStatus = getString(R.string.distro_status, distro.version, arch,
                            IOUtils.humanSize(cachedSize));
                }
                newAction = getString(R.string.open);
            } else {
                newStatus = getString(R.string.distro_status, distro.version, arch,
                        IOUtils.humanSize(distro.sizeHint));
                newAction = getString(R.string.install);
            }

            if (newMode == mode && !progressActive
                    && newStatus.equals(renderedStatus) && newAction.equals(renderedAction)) {
                return;
            }

            final boolean modeChanged = newMode != mode;
            final boolean freshInstall = modeChanged && newMode == 3;
            mode = newMode;
            progressActive = false;
            renderedStatus = newStatus;
            renderedAction = newAction;
            // The cached size belongs to the previous install, so drop it when the distro goes
            // back to "not installed" and let the next install walk the tree again.
            if (freshInstall) cachedSize = -1;

            status.setText(newStatus);
            action.setVisibility(newMode == 0 ? View.GONE : View.VISIBLE);
            action.setText(newAction);
            if (modeChanged) {
                action.setTextColor(Ui.color(MainActivity.this,
                        newMode == 1 ? R.attr.alrDanger : R.attr.alrAccent));
            }
            uninstall.setVisibility(newMode == 2 ? View.VISIBLE : View.GONE);
        }

        /**
         * Walking a full rootfs can touch tens of thousands of files, so it must never run
         * on the UI thread. The result is cached for the lifetime of this row.
         */
        void refreshSizeAsync() {
            if (sizePending) return;
            sizePending = true;
            final String distroId = distro.id;
            sizeExecutor.execute(new Runnable() {
                @Override public void run() {
                    final long size = runtime.getStorage().getDistroSize(distroId);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            cachedSize = size;
                            sizePending = false;
                            update();
                        }
                    });
                }
            });
        }

        void setProgress(String stage, int percent) {
            final int clamped = Math.max(0, Math.min(100, percent));
            final String text = stage + (clamped > 0 ? " · " + clamped + "%" : "");
            // Installs report progress in tight loops; skip identical renders.
            if (progressActive && clamped == renderedPercent && text.equals(renderedStatus)) return;
            progressActive = true;
            mode = 1;
            renderedPercent = clamped;
            renderedStatus = text;
            renderedAction = getString(R.string.cancel);
            if (bar.getVisibility() != View.VISIBLE) bar.setVisibility(View.VISIBLE);
            bar.setProgress(clamped);
            status.setText(text);
            action.setVisibility(View.VISIBLE);
            action.setText(R.string.cancel);
            action.setTextColor(Ui.color(MainActivity.this, R.attr.alrDanger));
        }

        void clearProgress() {
            renderedPercent = -1;
            progressActive = false;
            if (bar.getVisibility() == View.VISIBLE) bar.setVisibility(View.GONE);
            update();
        }
    }

    private final class SessionRow {
        final LinearLayout root;
        final TextView name;
        final TextView detail;
        final TextView close;

        SessionRow(final Session session) {
            root = new LinearLayout(MainActivity.this);
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setBackground(Ui.card(MainActivity.this));
            root.setPadding(Ui.dp(MainActivity.this, 14), Ui.dp(MainActivity.this, 12),
                    Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 12));
            root.setLayoutParams(Ui.margins(0, 0, 0, Ui.dp(MainActivity.this, 8)));

            LinearLayout texts = new LinearLayout(MainActivity.this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            name = Ui.text(MainActivity.this, "", 15, R.attr.alrText);
            name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);
            detail = Ui.text(MainActivity.this, "", 12, R.attr.alrMuted);
            texts.addView(name);
            texts.addView(detail);
            root.addView(texts);

            close = Ui.text(MainActivity.this, "×", 20, R.attr.alrMuted);
            close.setGravity(Gravity.CENTER);
            close.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 40), Ui.dp(MainActivity.this, 40)));
            root.addView(close);

            root.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openTerminal(session.id); }
            });
            root.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { sessionMenu(session); return true; }
            });
            close.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmClose(session); }
            });
            update(session);
        }

        void update(Session session) {
            name.setText(session.name);
            String state;
            if (session.isRunning()) state = getString(R.string.running);
            else if (session.exited) state = getString(R.string.exited) + (session.exitCode != Integer.MIN_VALUE ? " · " + session.exitCode : "");
            else state = getString(R.string.stopped);
            detail.setText(session.distroName + " · " + state);
        }
    }
}
