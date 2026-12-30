package site.qify.video;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.*;
import java.io.ByteArrayInputStream;

public final class MainActivity extends Activity {
    private static final int INK = Color.rgb(19,24,32);
    private static final int MINT = Color.rgb(69,201,167);
    private static final int WHITE = Color.rgb(245,247,250);
    private FrameLayout root, browserFrame;
    private LinearLayout shell;
    private WebView web;
    private ProgressBar progress;
    private TextView message;
    private LinearLayout errorPanel;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    private SharedPreferences prefs;
    private volatile boolean filter;
    private boolean recovering;

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("video", MODE_PRIVATE);
        filter = prefs.getBoolean("filter", true);
        root = new FrameLayout(this);
        root.setBackgroundColor(INK);
        shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        root.addView(shell, new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12),0,dp(4),0);
        bar.setBackgroundColor(INK);
        shell.addView(bar, new LinearLayout.LayoutParams(-1,dp(56)));
        ImageView logo = new ImageView(this);
        logo.setImageResource(site.qify.video.R.drawable.ic_logo);
        logo.setContentDescription("QIFY Video");
        bar.addView(logo, new LinearLayout.LayoutParams(dp(34),dp(34)));
        TextView title = new TextView(this);
        title.setText("QIFY Video");
        title.setTextColor(WHITE);
        title.setTextSize(19);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(dp(8),0,0,0);
        bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        addButton(bar, "⌂", "YouTube home", () -> openHome());
        addButton(bar, "↻", "Reload page", () -> { hideError(); web.reload(); });
        addButton(bar, "⋮", "Options", () -> showOptions());

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        shell.addView(progress,new LinearLayout.LayoutParams(-1,dp(3)));
        browserFrame = new FrameLayout(this);
        shell.addView(browserFrame,new LinearLayout.LayoutParams(-1,0,1));
        setupWebView();
        makeErrorPanel();
        if (state == null || web.restoreState(state) == null) openHome();
    }

    private void addButton(LinearLayout bar, String text, String description, Runnable action) {
        TextView button = new TextView(this);
        button.setText(text);
        button.setTextColor(WHITE);
        button.setTextSize(26);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(description);
        button.setFocusable(true);
        android.util.TypedValue value = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless,value,true);
        if (value.resourceId != 0) button.setBackgroundResource(value.resourceId);
        button.setOnClickListener(v -> action.run());
        bar.addView(button,new LinearLayout.LayoutParams(dp(48),dp(48)));
    }

    private void setupWebView() {
        web = new WebView(this);
        browserFrame.addView(web,0,new FrameLayout.LayoutParams(-1,-1));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        if (android.os.Build.VERSION.SDK_INT >= 26) settings.setSafeBrowsingEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setDownloadListener((url, ua, cd, mime, len) -> toast("Downloads are not available in QIFY Video."));
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                return request.isForMainFrame() && rejectNavigation(request.getUrl().toString());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return rejectNavigation(url);
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (request.isForMainFrame() && !UrlPolicy.allowsPage(url)) {
                    return emptyResponse();
                }
                if (!request.isForMainFrame() && filter && UrlPolicy.blocksResource(url)) return emptyResponse();
                return null;
            }
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                if (!UrlPolicy.allowsPage(url)) {
                    v.stopLoading();
                    if (!recovering) {
                        recovering = true;
                        toast("External navigation blocked.");
                        v.loadUrl(UrlPolicy.HOME);
                    }
                } else {
                    recovering = false;
                    hideError();
                }
            }
            @Override public void onPageFinished(WebView v, String url) {
                CookieManager.getInstance().flush();
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) showError("Couldn't load YouTube. Check your internet connection and try again.");
            }
            @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse response) {
                if (r.isForMainFrame() && response.getStatusCode() >= 500)
                    showError("YouTube is temporarily unavailable.");
            }
            @Override public void onReceivedSslError(WebView v, SslErrorHandler handler, android.net.http.SslError error) {
                handler.cancel();
                showError("A secure connection could not be established.");
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int percent) {
                progress.setProgress(percent);
                progress.setVisibility(percent >= 100 ? View.GONE : View.VISIBLE);
            }
            @Override public void onPermissionRequest(PermissionRequest request) { request.deny(); }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<android.net.Uri[]> callback, FileChooserParams params) {
                callback.onReceiveValue(null);
                return true;
            }
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) { callback.onCustomViewHidden(); return; }
                customView = view;
                customCallback = callback;
                shell.setVisibility(View.GONE);
                root.addView(view, new FrameLayout.LayoutParams(-1,-1));
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            }
            @Override public void onHideCustomView() { leaveFullscreen(); }
        });
    }

    private static WebResourceResponse emptyResponse() {
        return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
    }

    private boolean rejectNavigation(String url) {
        if (UrlPolicy.allowsPage(url)) return false;
        toast("Only YouTube and required sign-in pages are allowed.");
        return true;
    }

    private void makeErrorPanel() {
        errorPanel = new LinearLayout(this);
        errorPanel.setOrientation(LinearLayout.VERTICAL);
        errorPanel.setGravity(Gravity.CENTER);
        errorPanel.setPadding(dp(28),dp(20),dp(28),dp(20));
        errorPanel.setBackgroundColor(INK);
        message = new TextView(this);
        message.setTextColor(WHITE);
        message.setTextSize(17);
        message.setGravity(Gravity.CENTER);
        errorPanel.addView(message,new LinearLayout.LayoutParams(-1,-2));
        Button retry = new Button(this);
        retry.setText("Retry");
        retry.setTextColor(INK);
        retry.setBackgroundTintList(android.content.res.ColorStateList.valueOf(MINT));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2,-2);
        params.topMargin = dp(16);
        errorPanel.addView(retry,params);
        retry.setOnClickListener(v -> { hideError(); if (UrlPolicy.allowsPage(web.getUrl())) web.reload(); else openHome(); });
        browserFrame.addView(errorPanel,new FrameLayout.LayoutParams(-1,-1));
        hideError();
    }

    private void showError(String text) {
        if (errorPanel == null) return;
        message.setText(text);
        errorPanel.setVisibility(View.VISIBLE);
        progress.setVisibility(View.GONE);
    }
    private void hideError() { if (errorPanel != null) errorPanel.setVisibility(View.GONE); }
    private void openHome() { hideError(); web.loadUrl(UrlPolicy.HOME); }
    private void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }

    private void showOptions() {
        String[] choices = {
            filter ? "Ad host filter: on (tap to turn off)" : "Ad host filter: off (tap to turn on)",
            "Go back", "Clear browsing data", "About QIFY Video"
        };
        new AlertDialog.Builder(this).setTitle("QIFY Video").setItems(choices,(dialog, choice) -> {
            if (choice == 0) {
                filter = !filter;
                prefs.edit().putBoolean("filter",filter).apply();
                web.clearCache(true);
                web.reload();
                toast(filter ? "Best-effort ad host filtering enabled." : "Ad host filtering disabled.");
            } else if (choice == 1) {
                if (web.canGoBack()) web.goBack(); else openHome();
            } else if (choice == 2) {
                new AlertDialog.Builder(this).setTitle("Clear browsing data?")
                    .setMessage("This removes cookies, site storage and history, and may sign you out.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w) -> {
                        web.stopLoading();
                        CookieManager.getInstance().removeAllCookies(removed -> {
                            CookieManager.getInstance().flush();
                            WebStorage.getInstance().deleteAllData();
                            web.clearCache(true);
                            web.clearFormData();
                            web.clearHistory();
                            openHome();
                        });
                    }).show();
            } else {
                new AlertDialog.Builder(this).setTitle("QIFY Video 1.0.0")
                    .setMessage("Independent browser for YouTube. Not affiliated with YouTube or Google. The optional host filter cannot guarantee ad-free playback. Google sign-in may be unavailable in embedded browsers.")
                    .setPositiveButton("OK",null).show();
            }
        }).show();
    }

    private void leaveFullscreen() {
        if (customView == null) return;
        root.removeView(customView);
        customView = null;
        shell.setVisibility(View.VISIBLE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(0);
        WebChromeClient.CustomViewCallback callback = customCallback;
        customCallback = null;
        if (callback != null) callback.onCustomViewHidden();
    }

    @Override public void onBackPressed() {
        if (customView != null) leaveFullscreen();
        else if (web.canGoBack()) { hideError(); web.goBack(); }
        else super.onBackPressed();
    }
    @Override protected void onSaveInstanceState(Bundle out) { web.saveState(out); super.onSaveInstanceState(out); }
    @Override protected void onPause() { super.onPause(); web.onPause(); CookieManager.getInstance().flush(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }
    @Override protected void onDestroy() {
        leaveFullscreen();
        if (web != null) {
            web.stopLoading();
            if (web.getParent() instanceof ViewGroup) ((ViewGroup)web.getParent()).removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }
}
