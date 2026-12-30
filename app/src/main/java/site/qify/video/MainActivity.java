package site.qify.video;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.graphics.Color;
import android.view.View;
import android.view.Gravity;
import android.widget.*;
import android.text.TextUtils;
import org.mozilla.geckoview.*;

public final class MainActivity extends Activity {

    private static final String HOME =
        "https://m.youtube.com/";

    private static final String UBLOCK_ID =
        "uBlock0@raymondhill.net";

    private static final String UBLOCK_URL =
        "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi";

    private static final String ADGUARD_ID =
        "adguardadblocker@adguard.com";

    private static final String ADGUARD_URL =
        "https://addons.mozilla.org/firefox/downloads/latest/adguard-adblocker/latest.xpi";

    private static final String BACKGROUND_FIX_ID =
        "video-bg-play@timdream.org";

    private static final String BACKGROUND_FIX_URL =
        "https://addons.mozilla.org/firefox/downloads/latest/video-background-play-fix/latest.xpi";

    private static GeckoRuntime runtime;

    private GeckoSession session;
    private GeckoView geckoView;
    private LinearLayout toolbar;
    private WebExtensionController extensions;

    private boolean canGoBack;
    private boolean fullscreen;
    private boolean installing;
    private boolean firstSetupShown = false;
    private boolean activityVisible = true;
    private boolean backgroundPlaying = false;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        if (runtime == null) {
            runtime = GeckoRuntime.create(getApplicationContext());
        }

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(Color.parseColor("#131820"));

        toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(12, 4, 12, 4);

        TextView title = new TextView(this);
        title.setText("QIFY Play");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);

        toolbar.addView(title,
            new LinearLayout.LayoutParams(0, -2, 1));

        addButton("Home", () -> session.loadUri(HOME));
        addButton("Reload", () -> session.reload());
        addButton("Settings", this::showPlaySettings);

        layout.addView(toolbar);

        geckoView = new GeckoView(this);

        layout.addView(geckoView,
            new LinearLayout.LayoutParams(-1, 0, 1));

        setContentView(layout);

        session = new GeckoSession(
    new GeckoSessionSettings.Builder()
        .suspendMediaWhenInactive(
    !getSharedPreferences("qify_setup", MODE_PRIVATE)
        .getBoolean("background_enabled", false)
)
        .build()
);

        session.setNavigationDelegate(
            new GeckoSession.NavigationDelegate() {

            @Override
            public GeckoResult<AllowOrDeny> onLoadRequest(
                GeckoSession s, LoadRequest request) {

                if ("about:blank".equals(request.uri)
                    || UrlPolicy.allowsPage(request.uri)) {
                    return GeckoResult.allow();
                }

                toast("External website blocked");
                return GeckoResult.deny();
            }

            @Override
            public void onCanGoBack(
                GeckoSession s, boolean value) {
                canGoBack = value;
            }
        });

        session.setContentDelegate(
            new GeckoSession.ContentDelegate() {

            @Override
            public void onFullScreen(
                GeckoSession s, boolean value) {

                fullscreen = value;

setRequestedOrientation(
    value
        ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
);

                toolbar.setVisibility(
                    value ? View.GONE : View.VISIBLE
                );

                getWindow().getDecorView()
                    .setSystemUiVisibility(
                        value ? 5894 : 0
                    );
            }
        });

        extensions = runtime.getWebExtensionController();

        extensions.setPromptDelegate(
            new WebExtensionController.PromptDelegate() {

            @Override
            public GeckoResult<WebExtension.PermissionPromptResponse>
                onInstallPromptRequest(
                    WebExtension extension,
                    String[] permissions,
                    String[] origins,
                    String[] dataCollectionPermissions) {

                GeckoResult<WebExtension.PermissionPromptResponse>
                    result = new GeckoResult<>();

                if (!UBLOCK_ID.equals(extension.id) && !ADGUARD_ID.equals(extension.id) && !BACKGROUND_FIX_ID.equals(extension.id)) {
                    result.complete(
                        new WebExtension.PermissionPromptResponse(
                            false, false, false
                        )
                    );
                    return result;
                }

                new AlertDialog.Builder(MainActivity.this)
                    .setTitle(BACKGROUND_FIX_ID.equals(extension.id) ? "Install Background Play Fix?" : ADGUARD_ID.equals(extension.id) ? "Install AdGuard AdBlocker?" : "Install uBlock Origin?")
                    .setMessage(
                        "Permissions:\n"
                        + TextUtils.join(", ", permissions)
                        + "\n\nWebsite access:\n"
                        + TextUtils.join(", ", origins)
                    )
                    .setPositiveButton("Install", (d, w) ->
                        result.complete(
                            new WebExtension.PermissionPromptResponse(
                                true, false, false
                            )
                        )
                    )
                    .setNegativeButton("Cancel", (d, w) ->
                        result.complete(
                            new WebExtension.PermissionPromptResponse(
                                false, false, false
                            )
                        )
                    )
                    .setCancelable(false)
                    .show();

                return result;
            }
        });

        session.setMediaSessionDelegate(
    new org.mozilla.geckoview.MediaSession.Delegate() {

        @Override
        public void onPlay(
            GeckoSession s,
            org.mozilla.geckoview.MediaSession media
        ) {
            if (!getSharedPreferences("qify_setup", MODE_PRIVATE)
        .getBoolean("background_enabled", false)) {
    return;
}

backgroundPlaying = true;

            PlaybackService.currentMedia = media;

            try {
                startForegroundService(
                    new android.content.Intent(
                        MainActivity.this,
                        PlaybackService.class
                    )
                );
            } catch (RuntimeException e) {
                android.util.Log.w(
                    "QIFY", "Playback service unavailable", e
                );
            }
        }

        @Override
        public void onPause(
            GeckoSession s,
            org.mozilla.geckoview.MediaSession media
        ) {
            stopBackgroundPlayback();
        }

        @Override
        public void onStop(
            GeckoSession s,
            org.mozilla.geckoview.MediaSession media
        ) {
            stopBackgroundPlayback();
        }

        @Override
        public void onDeactivated(
            GeckoSession s,
            org.mozilla.geckoview.MediaSession media
        ) {
            stopBackgroundPlayback();
        }
    }
);

session.setMediaSessionDelegate(
    new org.mozilla.geckoview.MediaSession.Delegate() {

        @Override
        public void onPlay(
            GeckoSession s,
            org.mozilla.geckoview.MediaSession media
        ) {
            if (!getSharedPreferences("qify_setup", MODE_PRIVATE)
        .getBoolean("background_enabled", false)) {
    return;
}

backgroundPlaying = true;

            PlaybackService.currentMedia = media;

            try {
                startForegroundService(
                    new android.content.Intent(
                        MainActivity.this,
                        PlaybackService.class
                    )
                );
            } catch (RuntimeException e) {
                android.util.Log.w(
                    "QIFY", "Playback service unavailable", e
                );
            }
        }

        @Override
        public void onPause(
            GeckoSession s,
            org.mozilla.geckoview.MediaSession media
        ) {
            stopBackgroundPlayback();
        }

        @Override
        public void onStop(
            GeckoSession s,
            org.mozilla.geckoview.MediaSession media
        ) {
            stopBackgroundPlayback();
        }

        @Override
        public void onDeactivated(
            GeckoSession s,
            org.mozilla.geckoview.MediaSession media
        ) {
            stopBackgroundPlayback();
        }
    }
);

session.setProgressDelegate(
    new GeckoSession.ProgressDelegate() {

        @Override
        public void onPageStop(
            GeckoSession s, boolean success
        ) {
            if (success && !isFinishing()) {
                showFirstRunSetup();
            }
        }
    }
);

session.open(runtime);
        geckoView.setSession(session);
        session.loadUri(HOME);
    }

    private void installBlocker() {

        new AlertDialog.Builder(this)
            .setTitle("Choose Ad Blocker")
            .setItems(new String[]{
                "AdGuard AdBlocker",
                "uBlock Origin",
                "Disable ad blockers", "Install Background Play Fix"
            }, (dialog, which) -> {

                if (which == 0) {
                    selectBlocker(ADGUARD_ID, ADGUARD_URL);
                } else if (which == 1) {
                    selectBlocker(UBLOCK_ID, UBLOCK_URL);
                } else if (which == 2) {
                    disableBlockers();
                } else {
                    installBackgroundFix();
                }
            })
            .show();
    }

    private void selectBlocker(String id, String url) {

        if (installing) return;

        installing = true;

        extensions.list().<Void>then(list -> {

            for (WebExtension extension : list) {

                if (id.equals(extension.id)) {
                    activateBlocker(extension);
                    return null;
                }
            }

            toast("Downloading extension...");

            extensions.install(url).<Void>then(extension -> {

                activateBlocker(extension);
                return null;

            }, error -> {

                installing = false;
                toast("Installation failed: " + error.getMessage());
                return null;
            });

            return null;

        }, error -> {
            installing = false;
            toast("Could not check extensions");
            return null;
        });
    }

    private void activateBlocker(WebExtension selected) {

        extensions.list().<Void>then(list -> {

            for (WebExtension extension : list) {

                if (!selected.id.equals(extension.id)
                    && (UBLOCK_ID.equals(extension.id)
                    || ADGUARD_ID.equals(extension.id))) {

                    extensions.disable(
                        extension,
                        WebExtensionController.EnableSource.USER
                    ).<Void>then(disabled -> {

                        enableBlocker(selected);
                        return null;

                    }, error -> {

                        installing = false;
                        toast("Could not switch blockers");
                        return null;
                    });

                    return null;
                }
            }

            enableBlocker(selected);
            return null;

        }, error -> {

            installing = false;
            toast("Could not check installed blockers");
            return null;
        });
    }

    private void enableBlocker(WebExtension extension) {

        extensions.enable(
            extension,
            WebExtensionController.EnableSource.USER
        ).<Void>then(enabled -> {

            installing = false;

            toast(
                ADGUARD_ID.equals(extension.id)
                    ? "AdGuard enabled"
                    : "uBlock Origin enabled"
            );

            session.reload();
            return null;

        }, error -> {

            installing = false;
            toast("Could not enable extension");
            return null;
        });
    }

    private void disableBlockers() {

        if (installing) return;

        installing = true;

        extensions.list().<Void>then(list -> {

            disableNextBlocker(list, 0);
            return null;

        }, error -> {

            installing = false;
            toast("Could not disable blockers");
            return null;
        });
    }

    private void disableNextBlocker(
        java.util.List<WebExtension> list, int index) {

        if (index >= list.size()) {

            installing = false;
            toast("Ad blockers disabled");
            session.reload();
            return;
        }

        WebExtension extension = list.get(index);

        if (!ADGUARD_ID.equals(extension.id)
            && !UBLOCK_ID.equals(extension.id)) {

            disableNextBlocker(list, index + 1);
            return;
        }

        extensions.disable(
            extension,
            WebExtensionController.EnableSource.USER
        ).<Void>then(disabled -> {

            disableNextBlocker(list, index + 1);
            return null;

        }, error -> {

            installing = false;
            toast("Could not disable extension");
            return null;
        });
    }

    private void addButton(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        toolbar.addView(button);
    }

    private void toast(String message) {
        Toast.makeText(
            this, message, Toast.LENGTH_LONG
        ).show();
    }

    @Override
    public void onBackPressed() {
        if (fullscreen) {
            session.exitFullScreen();
        } else if (canGoBack) {
            session.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        stopBackgroundPlayback();
        stopBackgroundPlayback();
        if (geckoView != null) {
            geckoView.releaseSession();
        }

        if (session != null && session.isOpen()) {
            session.close();
        }

        super.onDestroy();
    }

    private void stopBackgroundPlayback() {
        backgroundPlaying = false;
        PlaybackService.currentMedia = null;

        stopService(new android.content.Intent(
            this, PlaybackService.class
        ));

        if (!activityVisible && session != null) {
            session.setActive(false);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        activityVisible = true;
    }

    @Override
    protected void onStop() {
        super.onStop();
        activityVisible = false;

        if (backgroundPlaying && session != null) {

            session.setActive(true);

            new android.os.Handler(
                android.os.Looper.getMainLooper()
            ).postDelayed(() -> {

                if (!activityVisible
                    && backgroundPlaying
                    && session != null
                    && session.isOpen()) {

                    session.setActive(true);
                }

            }, 200);
        }
    }




    private void installBackgroundFix() {

        if (installing) return;

        installing = true;

        extensions.list().<Void>then(list -> {

            for (WebExtension extension : list) {

                if (BACKGROUND_FIX_ID.equals(extension.id)) {
                    enableBackgroundFix(extension);
                    return null;
                }
            }

            toast("Downloading Background Play Fix...");

            extensions.install(BACKGROUND_FIX_URL)
                .<Void>then(extension -> {

                    enableBackgroundFix(extension);
                    return null;

                }, error -> {

                    installing = false;
                    toast("Installation failed: " + error.getMessage());
                    return null;
                });

            return null;

        }, error -> {

            installing = false;
            toast("Could not check extensions");
            return null;
        });
    }

    private void enableBackgroundFix(WebExtension extension) {

        extensions.enable(
            extension,
            WebExtensionController.EnableSource.USER
        ).<Void>then(enabled -> {

            installing = false;
            getSharedPreferences("qify_setup", MODE_PRIVATE)
    .edit()
    .putBoolean("background_enabled", true)
    .apply();

session.getSettings().setSuspendMediaWhenInactive(false);

toast("Background Play Fix enabled");
            session.reload();

            return null;

        }, error -> {

            installing = false;
            toast("Could not enable Background Play Fix");
            return null;
        });
    }

    private void showFirstRunSetup() {

        if (firstSetupShown) return;
        firstSetupShown = true;

        android.content.SharedPreferences setup =
            getSharedPreferences("qify_setup", MODE_PRIVATE);

        if (setup.getBoolean("setup_complete_v24", false)) {
            return;
        }

        new AlertDialog.Builder(this)
            .setTitle("Background playback")
            .setMessage(
                "Would you like audio to continue playing "
                + "when your screen is off or you return "
                + "to the Home screen?"
            )
            .setPositiveButton("Yes", (dialog, which) ->
                showAdBlockSetup(true)
            )
            .setNegativeButton("No", (dialog, which) ->
                showAdBlockSetup(false)
            )
            .setCancelable(false)
            .show();
    }

    private void showAdBlockSetup(boolean background) {

        new AlertDialog.Builder(this)
            .setTitle("Block advertisements")
            .setMessage(
                "Would you like to install AdGuard "
                + "to block advertisements on YouTube?"
            )
            .setPositiveButton("Yes", (dialog, which) ->
                finishFirstRunSetup(background, true)
            )
            .setNegativeButton("No", (dialog, which) ->
                finishFirstRunSetup(background, false)
            )
            .setCancelable(false)
            .show();
    }

    private void finishFirstRunSetup(
        boolean background,
        boolean blockAds
    ) {

        android.content.SharedPreferences prefs =
            getSharedPreferences("qify_setup", MODE_PRIVATE);

        prefs.edit()
            .putBoolean("background_enabled", background)
            .putBoolean("ad_blocking_enabled", blockAds)
            .apply();

        session.getSettings()
            .setSuspendMediaWhenInactive(!background);

        installing = true;

        new android.os.Handler(
            android.os.Looper.getMainLooper()
        ).postDelayed(() -> {

            applySetupExtension(
                UBLOCK_ID,
                UBLOCK_URL,
                false,
                ublockOk -> applySetupExtension(
                    ADGUARD_ID,
                    ADGUARD_URL,
                    blockAds,
                    adguardOk -> applySetupExtension(
                        BACKGROUND_FIX_ID,
                        BACKGROUND_FIX_URL,
                        background,
                        backgroundOk -> {

                            installing = false;

                            boolean success =
                                ublockOk
                                && adguardOk
                                && backgroundOk;

                            prefs.edit()
                                .putBoolean(
                                    "setup_complete_v24",
                                    success
                                )
                                .apply();

                            session.reload();

                            new AlertDialog.Builder(this)
                                .setTitle(
                                    success
                                    ? "Setup complete"
                                    : "Setup incomplete"
                                )
                                .setMessage(
                                    "AdGuard: "
                                    + (adguardOk
                                        ? (blockAds ? "Enabled" : "Disabled")
                                        : "Failed")
                                    + "\nBackground playback: "
                                    + (backgroundOk
                                        ? (background ? "Extension enabled" : "Disabled")
                                        : "Failed")
                                    + (success
                                        ? ""
                                        : "\n\nSetup will retry on the next app launch.")
                                )
                                .setPositiveButton("OK", null)
                                .show();
                        }
                    )
                )
            );

        }, 350);
    }

    private void applySetupExtension(
        String id,
        String url,
        boolean enabled,
        java.util.function.Consumer<Boolean> finished
    ) {

        String name = ADGUARD_ID.equals(id)
            ? "AdGuard"
            : BACKGROUND_FIX_ID.equals(id)
                ? "Background Play Fix"
                : "uBlock Origin";

        extensions.list().<Void>then(list -> {

            for (WebExtension extension : list) {

                if (id.equals(extension.id)) {

                    GeckoResult<WebExtension> operation =
                        enabled
                        ? extensions.enable(
                            extension,
                            WebExtensionController.EnableSource.USER
                        )
                        : extensions.disable(
                            extension,
                            WebExtensionController.EnableSource.USER
                        );

                    operation.<Void>then(result -> {

                        boolean correct =
                            result != null
                            && result.metaData.enabled == enabled;

                        finished.accept(correct);
                        return null;

                    }, error -> {

                        toast(name + ": " + error.getMessage());
                        finished.accept(false);
                        return null;
                    });

                    return null;
                }
            }

            if (!enabled) {
                finished.accept(true);
                return null;
            }

            toast("Downloading " + name + "...");

            extensions.install(url).<Void>then(extension -> {

                toast("Downloaded " + name);

                extensions.enable(
                    extension,
                    WebExtensionController.EnableSource.USER
                ).<Void>then(result -> {

                    boolean active =
                        result != null
                        && result.metaData.enabled;

                    if (active) {
                        toast(name + " enabled");
                    }

                    finished.accept(active);
                    return null;

                }, error -> {

                    toast(name + ": " + error.getMessage());
                    finished.accept(false);
                    return null;
                });

                return null;

            }, error -> {

                toast(name + " installation failed: "
                    + error.getMessage());

                finished.accept(false);
                return null;
            });

            return null;

        }, error -> {

            toast("Extension check failed: " + error.getMessage());

            finished.accept(false);
            return null;
        });
    }

    private void showPlaySettings() {

        String[] items = {
            "Ad blocker",
            "Background playback",
            "Check for updates",
            "Update repository",
            "Clear browsing data",
            "About QIFY Play"
        };

        new AlertDialog.Builder(this)
            .setTitle("QIFY Play - Settings")
            .setItems(items, (dialog, which) -> {

                switch (which) {

                    case 0:
                        installBlocker();
                        break;

                    case 1:
                        showBackgroundSettings();
                        break;

                    case 2:
                        GitHubUpdateChecker.check(this);
                        break;

                    case 3:
                        GitHubUpdateChecker.configure(this);
                        break;

                    case 4:
                        clearPlayBrowsingData();
                        break;

                    case 5:
                        showPlayAbout();
                        break;
                }
            })
            .setNegativeButton("Close", null)
            .show();
    }

    private void showBackgroundSettings() {

        new AlertDialog.Builder(this)
            .setTitle("Background playback")
            .setItems(new String[]{
                "Enable background playback",
                "Disable background playback"
            }, (dialog, which) -> {

                if (which == 0) {

                    installBackgroundFix();

                } else {

                    if (installing) {
                        toast("Please wait for the current installation");
                        return;
                    }

                    getSharedPreferences(
                        "qify_setup", MODE_PRIVATE
                    ).edit()
                        .putBoolean("background_enabled", false)
                        .apply();

                    session.getSettings()
                        .setSuspendMediaWhenInactive(true);

                    stopBackgroundPlayback();

                    extensions.list().<Void>then(list -> {

                        for (WebExtension extension : list) {

                            if (BACKGROUND_FIX_ID.equals(extension.id)) {

                                extensions.disable(
                                    extension,
                                    WebExtensionController.EnableSource.USER
                                ).<Void>then(disabled -> {

                                    toast("Background playback disabled");
                                    session.reload();
                                    return null;

                                }, error -> {

                                    toast("Extension disable failed");
                                    return null;
                                });

                                return null;
                            }
                        }

                        toast("Background playback disabled");
                        return null;

                    }, error -> {
                        toast("Could not check extensions");
                        return null;
                    });
                }
            })
            .show();
    }

    private void clearPlayBrowsingData() {

        new AlertDialog.Builder(this)
            .setTitle("Clear browsing data?")
            .setMessage(
                "This removes cookies, cache and website data. "
                + "You may be signed out of Google and YouTube."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear", (dialog, which) -> {

                long flags =
                    StorageController.ClearFlags.COOKIES
                    | StorageController.ClearFlags.ALL_CACHES
                    | StorageController.ClearFlags.AUTH_SESSIONS
                    | StorageController.ClearFlags.DOM_STORAGES;

                runtime.getStorageController()
                    .clearData(flags)
                    .<Void>then(result -> {

                        session.purgeHistory();
                        session.loadUri(HOME);

                        toast("Browsing data cleared");
                        return null;

                    }, error -> {

                        toast("Could not clear browsing data");
                        return null;
                    });
            })
            .show();
    }

    private void showPlayAbout() {

        String version = GitHubUpdateChecker.currentVersion(this);

        new AlertDialog.Builder(this)
            .setTitle("QIFY Play")
            .setMessage(
                "Version: " + version
                + "\n\nDeveloped by Deep Mistry"
                + "\nFounder of QIFY"
                + "\n\nPowered by Mozilla GeckoView"
                + "\n\nIndependent application. "
                + "Not affiliated with Google or YouTube."
            )
            .setPositiveButton("OK", null)
            .show();
    }
}
