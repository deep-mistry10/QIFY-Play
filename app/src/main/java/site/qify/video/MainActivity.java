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

    // QIFY_EXTENSION_PROGRESS_250
    private AlertDialog extensionProgress;
    private TextView extensionProgressText;
    private String extensionProgressTitle;
    // QIFY_SETUP_BEFORE_HOME_250
    private boolean setupPending;
    private FrameLayout appRoot;
    private LinearLayout browserLayout;
    private ScrollView setupView;
    private Button setupContinue;
    private boolean activityVisible = true;
    // QIFY_BACKGROUND_AUTOPLAY_251
    private boolean backgroundPlaying = false;
    private boolean backgroundTransition = false;
    private boolean backgroundStoppedByUser = false;
    private static final long TRACK_GAP_MS = 25000L;
    private final android.os.Handler playbackHandler =
        new android.os.Handler(android.os.Looper.getMainLooper());
    private android.os.PowerManager.WakeLock trackGapWakeLock;

    private final Runnable endTrackGap = () -> {
        if (backgroundTransition) {
            android.util.Log.d("QIFYPlayback", "Track gap expired");
            stopBackgroundPlayback();
        }
    };

    private final Runnable keepBackgroundActive = () -> {
        if (!activityVisible && (backgroundPlaying || backgroundTransition)
            && backgroundPlaybackEnabled() && session != null && session.isOpen()) {
            session.setActive(true);
        }
    };

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        PlaybackService.attachActivity(this);

        setupPending = !getSharedPreferences("qify_setup", MODE_PRIVATE)
            .getBoolean("setup_complete_v24", false);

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

        browserLayout = layout;
        appRoot = new FrameLayout(this);
        appRoot.setBackgroundColor(Color.parseColor("#131820"));
        appRoot.addView(browserLayout, new FrameLayout.LayoutParams(-1, -1));
        browserLayout.setVisibility(setupPending ? View.GONE : View.VISIBLE);
        setContentView(appRoot);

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

                if (setupPending && !"about:blank".equals(request.uri)) {
                    return GeckoResult.deny();
                }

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

                // Keep the permission screen above the progress popup.
                pauseExtensionProgress();

                new AlertDialog.Builder(MainActivity.this)
                    .setTitle(BACKGROUND_FIX_ID.equals(extension.id) ? "Install Background Play Fix?" : ADGUARD_ID.equals(extension.id) ? "Install AdGuard AdBlocker?" : "Install uBlock Origin?")
                    .setMessage(
                        "Permissions:\n"
                        + TextUtils.join(", ", permissions)
                        + "\n\nWebsite access:\n"
                        + TextUtils.join(", ", origins)
                    )
                    .setPositiveButton("Install", (d, w) -> {
                        updateExtensionProgress(
                            "Installing " + extensionName(extension.id) + "..."
                        );
                        result.complete(
                            new WebExtension.PermissionPromptResponse(
                                true, false, false
                            )
                        );
                    })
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
                public void onPlay(GeckoSession s, org.mozilla.geckoview.MediaSession media) {
                    handleMediaPlay(media);
                }

                @Override
                public void onPause(GeckoSession s, org.mozilla.geckoview.MediaSession media) {
                    handleTrackGap(media);
                }

                @Override
                public void onStop(GeckoSession s, org.mozilla.geckoview.MediaSession media) {
                    handleTrackGap(media);
                }

                @Override
                public void onDeactivated(GeckoSession s, org.mozilla.geckoview.MediaSession media) {
                    handleTrackGap(media);
                }
            }
        );

        session.open(runtime);
        geckoView.setSession(session);

        if (setupPending) {
            // Never load YouTube before first-time setup is complete.
            showFirstRunSetup();
        } else {
            session.loadUri(HOME);
        }
    }

    private String extensionName(String id) {
        if (ADGUARD_ID.equals(id)) return "AdGuard";
        if (UBLOCK_ID.equals(id)) return "uBlock Origin";
        return "Background Play Fix";
    }

    private boolean extensionUiAvailable() {
        return !isFinishing() && !isDestroyed();
    }

    private int extensionDp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void beginExtensionProgress(String title, String message) {
        pauseExtensionProgress();
        extensionProgressTitle = title;
        updateExtensionProgress(message);
    }

    private void updateExtensionProgress(String message) {
        if (!extensionUiAvailable() || extensionProgressTitle == null) return;

        if (extensionProgress != null && extensionProgress.isShowing()) {
            extensionProgressText.setText(message);
            return;
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(extensionDp(24), extensionDp(16),
            extensionDp(24), extensionDp(24));

        ProgressBar spinner = new ProgressBar(this);
        spinner.setIndeterminate(true);
        row.addView(spinner, new LinearLayout.LayoutParams(
            extensionDp(40), extensionDp(40)));

        extensionProgressText = new TextView(this);
        extensionProgressText.setTextSize(16);
        extensionProgressText.setText(message);
        LinearLayout.LayoutParams textParams =
            new LinearLayout.LayoutParams(0, -2, 1);
        textParams.leftMargin = extensionDp(16);
        row.addView(extensionProgressText, textParams);

        extensionProgress = new AlertDialog.Builder(this)
            .setTitle(extensionProgressTitle)
            .setView(row)
            .setCancelable(false)
            .create();
        extensionProgress.setCanceledOnTouchOutside(false);
        extensionProgress.show();
    }

    private void pauseExtensionProgress() {
        if (extensionProgress != null) {
            extensionProgress.dismiss();
            extensionProgress = null;
        }
        extensionProgressText = null;
    }

    private void closeExtensionProgress() {
        pauseExtensionProgress();
        extensionProgressTitle = null;
    }

    private void finishExtensionInstall(
        boolean success, String message, Runnable retry
    ) {
        installing = false;
        closeExtensionProgress();
        if (!extensionUiAvailable()) return;

        AlertDialog.Builder result = new AlertDialog.Builder(this)
            .setTitle(success ? "Installation complete" : "Installation incomplete")
            .setMessage(message);

        if (success || retry == null) {
            result.setPositiveButton("OK", null);
        } else {
            result.setPositiveButton("Retry", (d, w) -> retry.run());
            result.setNegativeButton("Close", null);
        }

        result.show();
    }

    private void retryBlocker(String id) {
        if (ADGUARD_ID.equals(id)) {
            selectBlocker(ADGUARD_ID, ADGUARD_URL);
        } else {
            selectBlocker(UBLOCK_ID, UBLOCK_URL);
        }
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
        if (installing) {
            toast("Please wait for the current installation");
            return;
        }

        installing = true;
        String name = extensionName(id);
        Runnable retry = () -> selectBlocker(id, url);
        beginExtensionProgress("Installing " + name,
            "Checking installed extensions...");

        extensions.list().<Void>then(list -> {
            for (WebExtension extension : list) {
                if (id.equals(extension.id)) {
                    updateExtensionProgress("Enabling " + name + "...");
                    activateBlocker(extension);
                    return null;
                }
            }

            updateExtensionProgress("Downloading " + name
                + "...\nPlease keep QIFY Play open.");

            extensions.install(url).<Void>then(extension -> {
                updateExtensionProgress("Configuring " + name + "...");
                activateBlocker(extension);
                return null;
            }, error -> {
                finishExtensionInstall(false,
                    name + " installation failed or was cancelled.\n"
                        + error.getMessage(), retry);
                return null;
            });
            return null;
        }, error -> {
            finishExtensionInstall(false,
                "Could not check installed extensions.\n"
                    + error.getMessage(), retry);
            return null;
        });
    }

    private void activateBlocker(WebExtension selected) {
        Runnable retry = () -> retryBlocker(selected.id);
        updateExtensionProgress("Checking other ad blockers...");

        extensions.list().<Void>then(list -> {
            for (WebExtension extension : list) {
                if (!selected.id.equals(extension.id)
                    && (UBLOCK_ID.equals(extension.id)
                    || ADGUARD_ID.equals(extension.id))) {

                    updateExtensionProgress("Switching ad blockers...");
                    extensions.disable(
                        extension,
                        WebExtensionController.EnableSource.USER
                    ).<Void>then(disabled -> {
                        enableBlocker(selected);
                        return null;
                    }, error -> {
                        finishExtensionInstall(false,
                            "Could not switch ad blockers.\n"
                                + error.getMessage(), retry);
                        return null;
                    });
                    return null;
                }
            }

            enableBlocker(selected);
            return null;
        }, error -> {
            finishExtensionInstall(false,
                "Could not check installed blockers.\n"
                    + error.getMessage(), retry);
            return null;
        });
    }

    private void enableBlocker(WebExtension extension) {
        String name = extensionName(extension.id);
        Runnable retry = () -> retryBlocker(extension.id);
        updateExtensionProgress("Enabling " + name + "...");

        extensions.enable(
            extension,
            WebExtensionController.EnableSource.USER
        ).<Void>then(enabled -> {
            if (enabled == null || !enabled.metaData.enabled) {
                finishExtensionInstall(false,
                    name + " is not enabled. Please retry.", retry);
                return null;
            }

            finishExtensionInstall(true, name + " is now enabled.", null);
            if (extensionUiAvailable() && session != null && session.isOpen()) {
                session.reload();
            }
            return null;
        }, error -> {
            finishExtensionInstall(false,
                "Could not enable " + name + ".\n"
                    + error.getMessage(), retry);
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
        if (setupPending) {
            if (installing) {
                toast("Please wait while setup finishes");
            } else {
                super.onBackPressed();
            }
            return;
        }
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
        closeExtensionProgress();
        stopBackgroundPlayback();
        PlaybackService.detachActivity(this);
        playbackHandler.removeCallbacks(keepBackgroundActive);
        if (geckoView != null) {
            geckoView.releaseSession();
        }

        if (session != null && session.isOpen()) {
            session.close();
        }

        super.onDestroy();
    }

    private boolean backgroundPlaybackEnabled() {
        return getSharedPreferences("qify_setup", MODE_PRIVATE)
            .getBoolean("background_enabled", false);
    }

    private void releaseTrackGapLock() {
        if (trackGapWakeLock != null && trackGapWakeLock.isHeld()) {
            try { trackGapWakeLock.release(); }
            catch (RuntimeException e) {
                android.util.Log.w("QIFYPlayback", "Wake lock release", e);
            }
        }
    }

    private void keepCpuDuringTrackGap() {
        try {
            if (trackGapWakeLock == null) {
                android.os.PowerManager power =
                    (android.os.PowerManager) getSystemService(POWER_SERVICE);
                if (power == null) return;
                trackGapWakeLock = power.newWakeLock(
                    android.os.PowerManager.PARTIAL_WAKE_LOCK, "QIFYPlay:TrackGap");
                trackGapWakeLock.setReferenceCounted(false);
            }
            // Bounded CPU wake lock; does not turn the screen on.
            if (!trackGapWakeLock.isHeld()) trackGapWakeLock.acquire(TRACK_GAP_MS + 5000L);
        } catch (RuntimeException e) {
            android.util.Log.w("QIFYPlayback", "Could not acquire track gap wake lock", e);
        }
    }

    private void cancelTrackGap() {
        playbackHandler.removeCallbacks(endTrackGap);
        backgroundTransition = false;
        releaseTrackGapLock();
    }

    private void handleMediaPlay(org.mozilla.geckoview.MediaSession media) {
        if (isFinishing() || isDestroyed() || !backgroundPlaybackEnabled()) return;
        if (!activityVisible && backgroundStoppedByUser) {
            // A notification Stop should not be undone by automatic playback.
            if (media != null && media.isActive()) media.pause();
            return;
        }

        if (activityVisible) backgroundStoppedByUser = false;
        cancelTrackGap();
        backgroundPlaying = true;
        android.util.Log.d("QIFYPlayback", "Playback started or resumed");
        PlaybackService.currentMedia = media;

        if (!activityVisible && session != null && session.isOpen()) {
            session.setActive(true);
        }

        // Reuse the existing foreground service across tracks.
        if (!PlaybackService.markPlaying()) {
            try {
                startForegroundService(new android.content.Intent(this, PlaybackService.class));
            } catch (RuntimeException e) {
                android.util.Log.w("QIFYPlayback", "Playback service unavailable", e);
            }
        }
    }

    private void handleTrackGap(org.mozilla.geckoview.MediaSession media) {
        if (isFinishing() || isDestroyed()) return;
        if (!backgroundPlaybackEnabled()) {
            stopBackgroundPlayback();
            return;
        }

        // Ignore old callbacks after a different media session has started.
        if (PlaybackService.currentMedia == null ||
            PlaybackService.currentMedia != media) return;

        if (backgroundStoppedByUser || (!backgroundPlaying && !backgroundTransition)) return;

        // Multiple pause/stop/deactivated callbacks must not extend the same gap.
        if (backgroundTransition) return;

        backgroundPlaying = false;
        backgroundTransition = true;
        android.util.Log.d("QIFYPlayback", "Waiting up to 25 seconds for next track");

        if (!activityVisible && session != null && session.isOpen()) {
            session.setActive(true);
        }

        // Keep the current foreground service and session alive during the gap.
        keepCpuDuringTrackGap();
        playbackHandler.postDelayed(endTrackGap, TRACK_GAP_MS);
        PlaybackService.markTransition();
    }

    // Called by PlaybackService for an explicit notification/lock-screen Stop.
    void onPlaybackStoppedByUser() {
        backgroundStoppedByUser = true;
        backgroundPlaying = false;
        cancelTrackGap();
        playbackHandler.removeCallbacks(keepBackgroundActive);
        if (!activityVisible && session != null && session.isOpen()) {
            session.setActive(false);
        }
    }

    private void stopBackgroundPlayback() {
        backgroundPlaying = false;
        cancelTrackGap();
        playbackHandler.removeCallbacks(keepBackgroundActive);
        PlaybackService.clearMedia();

        stopService(new android.content.Intent(this, PlaybackService.class));

        if (!activityVisible && session != null && session.isOpen()) {
            session.setActive(false);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        activityVisible = true;
        backgroundStoppedByUser = false;
        playbackHandler.removeCallbacks(keepBackgroundActive);
    }

    @Override
    protected void onStop() {
        super.onStop();
        activityVisible = false;

        if (backgroundPlaybackEnabled() && (backgroundPlaying || backgroundTransition)) {
            keepBackgroundActive.run();
            playbackHandler.removeCallbacks(keepBackgroundActive);
            playbackHandler.postDelayed(keepBackgroundActive, 200L);
        }
    }




    private void installBackgroundFix() {
        if (installing) {
            toast("Please wait for the current installation");
            return;
        }

        installing = true;
        beginExtensionProgress("Enabling background playback",
            "Checking installed extensions...");

        extensions.list().<Void>then(list -> {
            for (WebExtension extension : list) {
                if (BACKGROUND_FIX_ID.equals(extension.id)) {
                    enableBackgroundFix(extension);
                    return null;
                }
            }

            updateExtensionProgress("Downloading Background Play Fix..."
                + "\nPlease keep QIFY Play open.");

            extensions.install(BACKGROUND_FIX_URL).<Void>then(extension -> {
                enableBackgroundFix(extension);
                return null;
            }, error -> {
                finishExtensionInstall(false,
                    "Background Play Fix installation failed or was cancelled.\n"
                        + error.getMessage(), this::installBackgroundFix);
                return null;
            });

            return null;
        }, error -> {
            finishExtensionInstall(false,
                "Could not check installed extensions.\n"
                    + error.getMessage(), this::installBackgroundFix);
            return null;
        });
    }

    private void enableBackgroundFix(WebExtension extension) {
        updateExtensionProgress("Enabling background playback...");

        extensions.enable(
            extension,
            WebExtensionController.EnableSource.USER
        ).<Void>then(enabled -> {
            if (enabled == null || !enabled.metaData.enabled) {
                finishExtensionInstall(false,
                    "Background Play Fix is not enabled. Please retry.",
                    this::installBackgroundFix);
                return null;
            }

            getSharedPreferences("qify_setup", MODE_PRIVATE)
                .edit().putBoolean("background_enabled", true).apply();

            if (extensionUiAvailable() && session != null && session.isOpen()) {
                session.getSettings().setSuspendMediaWhenInactive(false);
                session.reload();
            }

            finishExtensionInstall(true,
                "Background Play Fix is now enabled. You can try playback "
                    + "with the screen off or from the Home screen.", null);
            return null;
        }, error -> {
            finishExtensionInstall(false,
                "Could not enable Background Play Fix.\n"
                    + error.getMessage(), this::installBackgroundFix);
            return null;
        });
    }

    private TextView setupText(String text, int size, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private void setupGap(LinearLayout parent, int size) {
        View gap = new View(this);
        parent.addView(gap, new LinearLayout.LayoutParams(-1, extensionDp(size)));
    }

    private RadioGroup setupChoice(
        LinearLayout parent, String question, String description
    ) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(extensionDp(16), extensionDp(16),
            extensionDp(16), extensionDp(12));
        android.graphics.drawable.GradientDrawable bg =
            new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.parseColor("#212A35"));
        bg.setCornerRadius(extensionDp(14));
        card.setBackground(bg);

        TextView title = setupText(question, 18, Color.WHITE);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(title);
        setupGap(card, 6);
        card.addView(setupText(description, 14, Color.parseColor("#BAC6D3")));

        RadioGroup choices = new RadioGroup(this);
        choices.setOrientation(RadioGroup.HORIZONTAL);
        for (String label : new String[]{"Yes", "No"}) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(label);
            option.setTag("Yes".equals(label));
            option.setTextColor(Color.WHITE);
            option.setTextSize(16);
            option.setButtonTintList(new android.content.res.ColorStateList(
                new int[][] {
                    new int[] { android.R.attr.state_checked },
                    new int[] {}
                },
                new int[] {
                    Color.parseColor("#21CDA1"),
                    Color.parseColor("#99ABBD")
                }
            ));
            choices.addView(option, new RadioGroup.LayoutParams(0, -2, 1f));
        }

        // Do not preselect either option: the user makes both choices.
        card.addView(choices);
        parent.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return choices;
    }

    private boolean setupSaysYes(RadioGroup choices) {
        View selected = choices.findViewById(choices.getCheckedRadioButtonId());
        return selected != null && Boolean.TRUE.equals(selected.getTag());
    }

    private void showFirstRunSetup() {
        if (!setupPending || setupView != null || !extensionUiAvailable()) return;

        setupView = new ScrollView(this);
        setupView.setFillViewport(true);
        setupView.setBackgroundColor(Color.parseColor("#131820"));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(extensionDp(24), extensionDp(36),
            extensionDp(24), extensionDp(24));

        int logoId = getResources().getIdentifier(
            "qify_play_logo", "drawable", getPackageName());
        if (logoId != 0) {
            ImageView logo = new ImageView(this);
            logo.setImageResource(logoId);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setContentDescription("QIFY Play");
            panel.addView(logo, new LinearLayout.LayoutParams(
                extensionDp(76), extensionDp(76)));
            setupGap(panel, 16);
        }

        TextView title = setupText("Welcome to QIFY Play", 26, Color.WHITE);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, new LinearLayout.LayoutParams(-1, -2));

        setupGap(panel, 8);
        TextView subtitle = setupText(
            "Choose how you want to use QIFY Play before opening YouTube.",
            15, Color.parseColor("#BAC6D3"));
        subtitle.setGravity(Gravity.CENTER);
        panel.addView(subtitle, new LinearLayout.LayoutParams(-1, -2));

        setupGap(panel, 28);
        RadioGroup background = setupChoice(panel,
            "Play YouTube in the background?",
            "Allow audio playback while your screen is off or you use another app.");

        setupGap(panel, 12);
        RadioGroup ads = setupChoice(panel,
            "Block advertisements?",
            "Install AdGuard to help block advertisements while browsing.");

        setupGap(panel, 24);
        setupContinue = new Button(this);
        setupContinue.setAllCaps(false);
        setupContinue.setText("Continue");
        setupContinue.setTextSize(17);
        setupContinue.setEnabled(false);
        setupContinue.setBackgroundTintList(new android.content.res.ColorStateList(
            new int[][] {
                new int[] { -android.R.attr.state_enabled },
                new int[] {}
            },
            new int[] {
                Color.parseColor("#46515E"),
                Color.parseColor("#0BA889")
            }
        ));
        setupContinue.setTextColor(Color.WHITE);
        panel.addView(setupContinue, new LinearLayout.LayoutParams(-1, -2));

        RadioGroup.OnCheckedChangeListener listener = (group, checkedId) ->
            setupContinue.setEnabled(!installing
                && background.getCheckedRadioButtonId() != -1
                && ads.getCheckedRadioButtonId() != -1);
        background.setOnCheckedChangeListener(listener);
        ads.setOnCheckedChangeListener(listener);

        setupContinue.setOnClickListener(view -> {
            if (background.getCheckedRadioButtonId() == -1
                || ads.getCheckedRadioButtonId() == -1) return;
            finishFirstRunSetup(setupSaysYes(background), setupSaysYes(ads));
        });

        setupView.addView(panel, new ScrollView.LayoutParams(-1, -2));
        appRoot.addView(setupView, new FrameLayout.LayoutParams(-1, -1));
    }

    private void finishFirstRunSetup(
        boolean background, boolean blockAds
    ) {
        if (!setupPending || installing || !extensionUiAvailable()) return;

        installing = true;
        if (setupContinue != null) setupContinue.setEnabled(false);

        beginExtensionProgress("Setting up QIFY Play",
            "Preparing your selected features...");

        // Start after the progress dialog is on screen.
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            if (!extensionUiAvailable()) {
                installing = false;
                closeExtensionProgress();
                return;
            }

            applySetupExtension(
                UBLOCK_ID, UBLOCK_URL, false,
                ublockOk -> applySetupExtension(
                    ADGUARD_ID, ADGUARD_URL, blockAds,
                    adguardOk -> applySetupExtension(
                        BACKGROUND_FIX_ID, BACKGROUND_FIX_URL, background,
                        backgroundOk -> {
                            installing = false;
                            closeExtensionProgress();
                            if (!extensionUiAvailable()) return;

                            boolean success = ublockOk && adguardOk && backgroundOk;
                            if (!success) {
                                if (setupContinue != null) setupContinue.setEnabled(true);

                                new AlertDialog.Builder(this)
                                    .setTitle("Setup incomplete")
                                    .setMessage("AdGuard: "
                                        + (adguardOk
                                            ? (blockAds ? "Enabled" : "Disabled")
                                            : "Failed")
                                        + "\nOther ad blockers: "
                                        + (ublockOk ? "Disabled" : "Could not disable")
                                        + "\nBackground playback: "
                                        + (backgroundOk
                                            ? (background ? "Extension enabled" : "Disabled")
                                            : "Failed")
                                        + "\n\nRetry or change your choices before opening YouTube.")
                                    .setPositiveButton("Retry", (d, w) ->
                                        finishFirstRunSetup(background, blockAds))
                                    .setNegativeButton("Change choices", null)
                                    .show();
                                return;
                            }

                            getSharedPreferences("qify_setup", MODE_PRIVATE)
                                .edit()
                                .putBoolean("background_enabled", background)
                                .putBoolean("ad_blocking_enabled", blockAds)
                                .putBoolean("setup_complete_v24", true)
                                .apply();

                            session.getSettings().setSuspendMediaWhenInactive(!background);
                            setupPending = false;
                            if (setupView != null) {
                                appRoot.removeView(setupView);
                                setupView = null;
                            }
                            browserLayout.setVisibility(View.VISIBLE);
                            setupContinue = null;
                            toast("Setup complete");
                            if (session != null && session.isOpen()) session.loadUri(HOME);
                        }
                    )
                )
            );
        });
    }

    private void applySetupExtension(
        String id,
        String url,
        boolean enabled,
        java.util.function.Consumer<Boolean> finished
    ) {
        String name = extensionName(id);

        if (!extensionUiAvailable()) {
            finished.accept(false);
            return;
        }

        updateExtensionProgress("Checking " + name + "...");

        extensions.list().<Void>then(list -> {
            if (!extensionUiAvailable()) {
                finished.accept(false);
                return null;
            }

            for (WebExtension extension : list) {
                if (id.equals(extension.id)) {
                    updateExtensionProgress(
                        (enabled ? "Enabling " : "Disabling ") + name + "..."
                    );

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
                        boolean correct = result != null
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

            updateExtensionProgress("Downloading " + name
                + "...\nPlease keep QIFY Play open.");

            extensions.install(url).<Void>then(extension -> {
                updateExtensionProgress("Enabling " + name + "...");
                extensions.enable(
                    extension,
                    WebExtensionController.EnableSource.USER
                ).<Void>then(result -> {
                    boolean active = result != null
                        && result.metaData.enabled;
                    finished.accept(active);
                    return null;
                }, error -> {
                    toast(name + ": " + error.getMessage());
                    finished.accept(false);
                    return null;
                });
                return null;
            }, error -> {
                toast(name + " installation failed or was cancelled: "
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
                        clearPlayBrowsingData();
                        break;

                    case 4:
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
