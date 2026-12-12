package org.alr.ui;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.alr.R;
import org.alr.core.LinuxRuntime;
import org.alr.distro.Distro;
import org.alr.util.IOUtils;
import org.alr.util.LocaleHelper;
import org.alr.util.Prefs;
import org.alr.util.StorageHelper;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

public final class SettingsActivity extends AlrActivity {
    private static final String[] LANGUAGE_VALUES = {
            Prefs.LANGUAGE_SYSTEM, Prefs.LANGUAGE_ENGLISH, Prefs.LANGUAGE_SPANISH
    };
    private Switch swLight, swRestore, swCompat, swKeepAwake, swApi;
    private EditText editPort;
    private TextView txtToken, txtStorage, txtAbout, txtApiHint, txtStorageAccess;
    private Button btnStorageAccess;
    private Spinner spLanguage;
    private final ExecutorService storageExecutor = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "ALR-Storage");
            thread.setDaemon(true);
            return thread;
        }
    });

    @Override
    protected boolean refreshOnLocaleChange() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        swLight = findViewById(R.id.swLight);
        swRestore = findViewById(R.id.swRestore);
        swCompat = findViewById(R.id.swCompat);
        swKeepAwake = findViewById(R.id.swKeepAwake);
        swApi = findViewById(R.id.swApi);
        editPort = findViewById(R.id.editPort);
        txtToken = findViewById(R.id.txtToken);
        txtStorage = findViewById(R.id.txtStorage);
        txtAbout = findViewById(R.id.txtAbout);
        txtApiHint = findViewById(R.id.txtApiHint);
        setupLanguage();
        setupStorageAccess();

        findViewById(R.id.rowStyles).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, StylesActivity.class));
            }
        });

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        swLight.setChecked(prefs.isLightTheme());
        swLight.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.setLightTheme(isChecked);
                recreate();
            }
        });
        swRestore.setChecked(prefs.restoreSessions());
        swRestore.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.setRestoreSessions(isChecked);
            }
        });
        swCompat.setChecked(prefs.compatMode());
        swCompat.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.setCompatMode(isChecked);
                restartRunningSessions();
            }
        });
        swKeepAwake.setChecked(prefs.keepAwake());
        swKeepAwake.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.setKeepAwake(isChecked);
            }
        });

        final TextView txtFont = findViewById(R.id.txtFontSize);
        txtFont.setText(String.valueOf(prefs.getFontSize()));
        findViewById(R.id.btnFontMinus).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int size = Math.max(8, prefs.getFontSize() - 1);
                prefs.setFontSize(size);
                txtFont.setText(String.valueOf(size));
            }
        });
        findViewById(R.id.btnFontPlus).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int size = Math.min(32, prefs.getFontSize() + 1);
                prefs.setFontSize(size);
                txtFont.setText(String.valueOf(size));
            }
        });

        swApi.setChecked(runtime.isHttpApiRunning());
        editPort.setText(String.valueOf(prefs.getApiPort()));
        swApi.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
            if (isChecked) {
                int port = parsePort(editPort.getText().toString());
                if (port < 0) {
                    Toast.makeText(SettingsActivity.this, R.string.invalid_port, Toast.LENGTH_LONG).show();
                    swApi.setChecked(false);
                    return;
                }
                prefs.setApiPort(port);
                try {
                    runtime.startHttpApi();
                    Toast.makeText(SettingsActivity.this, getString(R.string.api_started, port), Toast.LENGTH_SHORT).show();
                } catch (IOException e) {
                    Toast.makeText(SettingsActivity.this, getString(R.string.api_start_error, e.getMessage()), Toast.LENGTH_LONG).show();
                    swApi.setChecked(false);
                }
            } else {
                runtime.stopHttpApi();
            }
            updateApiHint();
            }
        });
        editPort.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                if (!hasFocus) applyPort();
            }
        });

        findViewById(R.id.btnCopyToken).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("ALR token", runtime.getApiToken()));
                    Toast.makeText(SettingsActivity.this, R.string.token_copied, Toast.LENGTH_SHORT).show();
                }
            }
        });
        findViewById(R.id.btnRegenToken).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                runtime.regenerateApiToken();
                txtToken.setText(runtime.getApiToken());
                Toast.makeText(SettingsActivity.this, R.string.token_regenerated, Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btnClearDownloads).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle(R.string.clear_downloads)
                        .setMessage(R.string.clear_downloads_message)
                        .setPositiveButton(R.string.clear, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                runtime.getStorage().deleteDownloads();
                                refreshStorage();
                            }
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .show();
            }
        });

        findViewById(R.id.btnLicenses).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showLicenses(); }
        });

        txtToken.setText(runtime.getApiToken());
        refreshStorage();
        updateApiHint();
        txtAbout.setText(getString(R.string.about_text, LinuxRuntime.VERSION));
    }

    private void setupLanguage() {
        spLanguage = findViewById(R.id.spLanguage);
        String[] labels = {
                getString(R.string.language_system),
                getString(R.string.language_english),
                getString(R.string.language_spanish)
        };
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spLanguage.setAdapter(adapter);

        String current = prefs.getLanguage();
        int selected = 0;
        for (int i = 0; i < LANGUAGE_VALUES.length; i++) {
            if (LANGUAGE_VALUES[i].equals(current)) selected = i;
        }
        spLanguage.setSelection(selected);
        spLanguage.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String value = LANGUAGE_VALUES[position];
                if (value.equals(prefs.getLanguage())) return;
                prefs.setLanguage(value);
                LocaleHelper.markChanged();
                recreate();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private int parsePort(String text) {
        try {
            int port = Integer.parseInt(text.trim());
            if (port < 1024 || port > 65535) return -1;
            return port;
        } catch (Exception e) {
            return -1;
        }
    }

    private void applyPort() {
        int port = parsePort(editPort.getText().toString());
        if (port < 0) {
            editPort.setText(String.valueOf(prefs.getApiPort()));
            return;
        }
        if (port == prefs.getApiPort()) return;
        prefs.setApiPort(port);
        if (runtime.isHttpApiRunning()) {
            runtime.stopHttpApi();
            try {
                runtime.startHttpApi();
            } catch (IOException e) {
                Toast.makeText(this, getString(R.string.api_restart_error, e.getMessage()), Toast.LENGTH_LONG).show();
            }
        }
        updateApiHint();
    }

    private void updateApiHint() {
        if (runtime.isHttpApiRunning()) {
            txtApiHint.setText(getString(R.string.api_active_hint, runtime.getHttpApiPort()));
        } else {
            txtApiHint.setText(R.string.api_inactive_hint);
        }
    }

    private void setupStorageAccess() {
        txtStorageAccess = findViewById(R.id.txtStorageAccess);
        btnStorageAccess = findViewById(R.id.btnStorageAccess);
        if (btnStorageAccess != null) {
            btnStorageAccess.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { requestStorageAccess(); }
            });
        }
        updateStorageAccess();
    }

    private boolean hasStorageAccess() {
        return new StorageHelper(this).hasAccess();
    }

    private void updateStorageAccess() {
        if (txtStorageAccess == null) return;
        if (hasStorageAccess()) {
            txtStorageAccess.setText(getString(R.string.storage_access_granted,
                    Environment.getExternalStorageDirectory().getAbsolutePath()));
            btnStorageAccess.setText(R.string.storage_access_open_settings);
        } else {
            txtStorageAccess.setText(R.string.storage_access_denied);
            btnStorageAccess.setText(R.string.grant_storage);
        }
    }

    private void requestStorageAccess() {
        new StorageHelper(this).request();
    }

    /**
     * PRoot arguments are fixed when a session starts, so an already-running session keeps
     * its old environment until it is recreated. Restart every live session off the UI thread.
     */
    private void restartRunningSessions() {
        storageExecutor.execute(new Runnable() {
            @Override public void run() {
                java.util.List<org.alr.session.Session> running = new java.util.ArrayList<>();
                for (org.alr.session.Session session : runtime.getSessionManager().getSessions()) {
                    if (session.isRunning()) running.add(session);
                }
                int restarted = 0;
                for (org.alr.session.Session session : running) {
                    try {
                        runtime.getSessionManager().restartSession(session.id);
                        restarted++;
                    } catch (IOException e) {
                        android.util.Log.w("SettingsActivity", "Could not restart session", e);
                    }
                }
                final int count = restarted;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        if (count == 0) {
                            Toast.makeText(SettingsActivity.this,
                                    R.string.compat_no_sessions, Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(SettingsActivity.this,
                                    getString(R.string.compat_restarted, count),
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (new StorageHelper(this).handles(requestCode)) updateStorageAccess();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStorageAccess();
        updateApiHint();
    }

    @Override
    protected void onDestroy() {
        storageExecutor.shutdownNow();
        super.onDestroy();
    }

    /** Sizes are computed off the UI thread: a full rootfs can contain tens of thousands of files. */
    private void refreshStorage() {
        txtStorage.setText("…");
        storageExecutor.execute(new Runnable() {
            @Override public void run() {
                long roots = 0;
                for (Distro distro : runtime.getInstalledDistros()) {
                    roots += runtime.getStorage().getDistroSize(distro.id);
                }
                long downloads = IOUtils.sizeRecursive(runtime.getStorage().getDownloadsDir());
                long total = IOUtils.sizeRecursive(runtime.getStorage().getBase());
                final String text = getString(R.string.storage_summary,
                        IOUtils.humanSize(roots), IOUtils.humanSize(downloads), IOUtils.humanSize(total));
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (!isFinishing()) txtStorage.setText(text);
                    }
                });
            }
        });
    }

    private void showLicenses() {
        final String[] names = {"PRoot (GPLv2)", "Termux terminal (Apache-2.0)",
                "Apache Commons (Apache-2.0)", "XZ for Java"};
        new AlertDialog.Builder(this)
                .setTitle(R.string.licenses)
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String asset;
                        switch (which) {
                            case 0: asset = "licenses/PROOT_GPLv2.txt"; break;
                            case 1: asset = "licenses/TERMUX_LICENSE.md"; break;
                            case 2: asset = "licenses/APACHE-2.0.txt"; break;
                            default: asset = "licenses/XZ_LICENSE.txt"; break;
                        }
                        showAsset(asset);
                    }
                })
                .setPositiveButton(R.string.close, null)
                .show();
    }

    private void showAsset(String asset) {
        String text;
        java.io.InputStream in = null;
        try {
            in = getAssets().open(asset);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            IOUtils.copy(in, out);
            text = out.toString("UTF-8");
        } catch (Exception e) {
            text = getString(R.string.read_failed, asset);
        } finally {
            IOUtils.closeQuietly(in);
        }
        new AlertDialog.Builder(this)
                .setTitle(asset.substring(asset.lastIndexOf('/') + 1))
                .setMessage(text)
                .setPositiveButton(R.string.close, null)
                .show();
    }
}
