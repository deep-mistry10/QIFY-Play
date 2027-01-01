package site.qify.video;

// QIFY_SELF_UPDATER_250
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.lang.ref.WeakReference;
import java.math.BigInteger;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class GitHubUpdateChecker extends Activity {
    private static final String DEFAULT_REPO = "deep-mistry10/QIFY-Play";
    private static final String API = "https://api.github.com/repos/" + DEFAULT_REPO + "/releases/latest";
    private static final String STATUS_ACTION = "site.qify.video.UPDATE_STATUS";
    private static final int INSTALL_PERMISSION = 249;
    private static final long MAX_APK = 800L * 1024 * 1024;
    private static WeakReference<GitHubUpdateChecker> active = new WeakReference<>(null);
    private static Intent pendingConfirmation;
    private static int pendingSession = -1;
    private static String deferredMessage;
    private TextView info, detail;
    private ProgressBar progress;
    private Button update, retry;
    private boolean busy, resumed;
    private Asset selected;
    private String latest;

    static String currentVersion(Activity activity) {
        try {
            return activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName;
        } catch (Exception e) { return "Unknown"; }
    }

    static void check(Activity activity) {
        activity.startActivity(new Intent(activity, GitHubUpdateChecker.class));
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        active = new WeakReference<>(this);
        setTitle("QIFY Play update");
        int dp = (int)(getResources().getDisplayMetrics().density * 20);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp, dp, dp, dp);
        TextView title = new TextView(this);
        title.setText("QIFY Play updates");
        title.setTextSize(24);
        layout.addView(title);
        info = new TextView(this);
        info.setTextSize(17);
        info.setPadding(0, dp, 0, dp);
        layout.addView(info);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        layout.addView(progress);
        detail = new TextView(this);
        detail.setPadding(0, dp, 0, dp);
        layout.addView(detail);
        update = new Button(this);
        update.setText("Update now");
        update.setEnabled(false);
        update.setOnClickListener(v -> requestInstall());
        layout.addView(update);
        retry = new Button(this);
        retry.setText("Check again");
        retry.setOnClickListener(v -> fetchRelease());
        layout.addView(retry);
        Button close = new Button(this);
        close.setText("Close");
        close.setOnClickListener(v -> onBackPressed());
        layout.addView(close);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(layout);
        setContentView(scroll);
        if (pendingConfirmation != null) {
            setBusy(true);
            info.setText("Confirm installation to continue.");
        } else {
            fetchRelease();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        active = new WeakReference<>(this);
        if (pendingConfirmation != null) launchConfirmation();
        if (deferredMessage != null) {
            String msg = deferredMessage;
            deferredMessage = null;
            reportStatus(msg);
        }
    }

    @Override protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (busy) {
            Toast.makeText(this, "Please wait for the update to finish.", Toast.LENGTH_SHORT).show();
        } else super.onBackPressed();
    }

    private void setBusy(boolean value) {
        busy = value;
        retry.setEnabled(!value);
        update.setEnabled(!value && selected != null);
        if (value) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void ui(Runnable r) {
        runOnUiThread(() -> { if (!isDestroyed() && !isFinishing()) r.run(); });
    }

    private void fetchRelease() {
        if (busy) return;
        selected = null;
        setBusy(true);
        progress.setIndeterminate(true);
        info.setText("Installed: " + currentVersion(this) + "\nChecking GitHub...");
        detail.setText("");
        new Thread(() -> {
            try {
                JSONObject release = new JSONObject(readRelease());
                String tag = release.getString("tag_name");
                String current = currentVersion(this);
                boolean available = compareVersions(tag, current) > 0;
                Asset asset = available ? chooseAsset(release.getJSONArray("assets")) : null;
                String notes = release.optString("body", "");
                if (notes.length() > 5000) notes = notes.substring(0,5000);
                final String description = notes;
                ui(() -> {
                    latest = tag;
                    selected = asset;
                    progress.setIndeterminate(false);
                    progress.setProgress(0);
                    info.setText("Installed: " + current + "\nLatest: " + tag +
                            (available ? "\nUpdate available" : "\nYou're up to date"));
                    detail.setText(available ? String.format(Locale.ROOT,
                            "Download: %.1f MB\n\n%s", asset.size / 1048576.0, description) : "");
                    setBusy(false);
                });
            } catch (Exception e) { showError(e); }
        }, "qify-release-check").start();
    }

    private static String readRelease() throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(API).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "QIFY-Play");
            c.setRequestProperty("Accept", "application/vnd.github+json");
            int status = c.getResponseCode();
            if (status != 200) throw new IOException("GitHub HTTP " + status + ". Check the published release.");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) != -1) {
                    if (out.size() + n > 2 * 1024 * 1024) throw new IOException("Release response too large");
                    out.write(b,0,n);
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally { c.disconnect(); }
    }

    private static final class Asset {
        final String url, digest;
        final long size;
        Asset(JSONObject obj) throws Exception {
            url = obj.getString("browser_download_url");
            size = obj.getLong("size");
            digest = obj.optString("digest", "");
            URL u = new URL(url);
            if (!trusted(u) || !"github.com".equalsIgnoreCase(u.getHost()) ||
                    !u.getPath().toLowerCase(Locale.ROOT).startsWith(("/" + DEFAULT_REPO + "/releases/download/").toLowerCase(Locale.ROOT)))
                throw new IOException("Invalid official asset URL");
            if (size <= 0 || size > MAX_APK) throw new IOException("Unexpected APK size");
        }
    }

    private static Asset chooseAsset(JSONArray assets) throws Exception {
        // Optional ABI-specific filenames take precedence over the existing single filename.
        for (String abi : Build.SUPPORTED_ABIS) {
            JSONObject x = findAsset(assets, "QIFY_PLAY-" + abi + ".apk");
            if (x != null) return new Asset(x);
        }
        JSONObject x = findAsset(assets, "QIFY_PLAY.apk");
        if (x == null) throw new IOException("QIFY_PLAY.apk not found in the latest release.");
        return new Asset(x);
    }

    private static JSONObject findAsset(JSONArray assets, String name) throws Exception {
        JSONObject found = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject x = assets.getJSONObject(i);
            if (name.equalsIgnoreCase(x.optString("name")) && "uploaded".equals(x.optString("state"))) {
                if (found != null) throw new IOException("Duplicate release asset: " + name);
                found = x;
            }
        }
        return found;
    }

    private void requestInstall() {
        if (busy || selected == null) return;
        if (!getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this).setTitle("Allow QIFY Play updates")
                    .setMessage("Android requires permission to install updates. Enable Allow from this source for QIFY Play, then return.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Open settings", (d,w) -> {
                        try {
                            startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())), INSTALL_PERMISSION);
                        } catch (Exception e) { showError(e); }
                    }).show();
        } else beginDownload();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (request == INSTALL_PERMISSION && selected != null) {
            if (getPackageManager().canRequestPackageInstalls()) beginDownload();
            else Toast.makeText(this, "Update permission not granted.", Toast.LENGTH_LONG).show();
        }
    }

    private static boolean trusted(URL url) {
        if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getUserInfo() != null ||
                (url.getPort() != -1 && url.getPort() != 443)) return false;
        String host = url.getHost().toLowerCase(Locale.ROOT);
        return host.equals("github.com") || host.equals("release-assets.githubusercontent.com")
                || host.equals("objects.githubusercontent.com") || host.equals("github-releases.githubusercontent.com");
    }

    private static HttpURLConnection connectAsset(String original) throws Exception {
        URL u = new URL(original);
        for (int i = 0; i < 8; i++) {
            if (!trusted(u)) throw new IOException("Untrusted download server");
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent","QIFY-Play");
            c.setRequestProperty("Accept-Encoding","identity");
            int status;
            try { status = c.getResponseCode(); }
            catch (Exception e) { c.disconnect(); throw e; }
            if (status == 200) return c;
            String next = c.getHeaderField("Location");
            c.disconnect();
            if (status < 300 || status >= 400 || next == null) throw new IOException("APK download HTTP " + status);
            u = new URL(u,next);
        }
        throw new IOException("Too many download redirects");
    }

    private void beginDownload() {
        if (busy || selected == null) return;
        final Asset asset = selected;
        final String tag = latest;
        setBusy(true);
        progress.setIndeterminate(false);
        progress.setProgress(0);
        detail.setText("Downloading update. Keep this screen open.");
        new Thread(() -> {
            File apk = null;
            try {
                apk = File.createTempFile("qify-update-", ".apk", getCacheDir());
                download(asset,apk);
                ui(() -> { progress.setIndeterminate(true); detail.setText("Verifying update..."); });
                verify(apk, tag);
                ui(() -> detail.setText("Installing update..."));
                install(apk);
            } catch (Exception e) { showError(e); }
            finally { if (apk != null) apk.delete(); }
        }, "qify-apk-update").start();
    }

    private void download(Asset asset, File apk) throws Exception {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        HttpURLConnection c = connectAsset(asset.url);
        long total = 0;
        int last = -1;
        try (InputStream in = new BufferedInputStream(c.getInputStream());
             FileOutputStream out = new FileOutputStream(apk)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) != -1) {
                total += n;
                if (total > asset.size || total > MAX_APK) throw new IOException("APK exceeds declared size");
                out.write(b,0,n);
                hash.update(b,0,n);
                int pct = (int)(100 * total / asset.size);
                if (pct != last) {
                    last = pct;
                    ui(() -> { progress.setProgress(pct); detail.setText("Downloading update: " + pct + "%"); });
                }
            }
            out.getFD().sync();
        } finally { c.disconnect(); }
        if (total != asset.size) throw new IOException("Incomplete APK download");
        if (asset.digest.startsWith("sha256:")) {
            StringBuilder hex = new StringBuilder();
            for (byte b : hash.digest()) hex.append(String.format(Locale.ROOT,"%02x", b & 255));
            if (!hex.toString().equalsIgnoreCase(asset.digest.substring(7)))
                throw new IOException("APK SHA-256 mismatch");
        }
    }

    @SuppressWarnings("deprecation")
    private void verify(File apk, String tag) throws Exception {
        PackageManager pm = getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo installed = pm.getPackageInfo(getPackageName(), flags);
        PackageInfo candidate = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        if (candidate == null || !getPackageName().equals(candidate.packageName))
            throw new IOException("APK is not QIFY Play");
        long oldCode = Build.VERSION.SDK_INT >= 28 ? installed.getLongVersionCode() : installed.versionCode;
        long newCode = Build.VERSION.SDK_INT >= 28 ? candidate.getLongVersionCode() : candidate.versionCode;
        if (newCode <= oldCode || compareVersions(candidate.versionName, installed.versionName) <= 0 ||
                compareVersions(candidate.versionName, tag) != 0)
            throw new IOException("APK version does not match a newer official release");
        Signature[] a = Build.VERSION.SDK_INT >= 28 ?
                (installed.signingInfo == null ? null : installed.signingInfo.getApkContentsSigners()) : installed.signatures;
        Signature[] b = Build.VERSION.SDK_INT >= 28 ?
                (candidate.signingInfo == null ? null : candidate.signingInfo.getApkContentsSigners()) : candidate.signatures;
        if (a == null || b == null || a.length == 0 || b.length == 0 ||
                !new HashSet<>(Arrays.asList(a)).equals(new HashSet<>(Arrays.asList(b))))
            throw new IOException("APK signing certificate differs. Use the original release keystore.");
        // Check that native GeckoView libraries match at least one supported CPU architecture.
        Set<String> nativeAbis = new HashSet<>();
        try (ZipFile zip = new ZipFile(apk)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (name.startsWith("lib/") && name.endsWith(".so")) {
                    String[] parts = name.split("/");
                    if (parts.length >= 3) nativeAbis.add(parts[1]);
                }
            }
        }
        if (Collections.disjoint(nativeAbis, Arrays.asList(Build.SUPPORTED_ABIS)))
            throw new IOException("APK CPU architecture is incompatible. Publish the correct ABI or a universal APK.");
        // Android PackageInstaller performs the authoritative package/signature validation.
    }

    private void install(File apk) throws Exception {
        PackageInstaller installer = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(getPackageName());
        params.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= 31)
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("base.apk",0,apk.length())) {
                byte[] b = new byte[65536]; int n;
                while ((n = in.read(b)) != -1) out.write(b,0,n);
                session.fsync(out);
            }
            Intent callback = new Intent(this, InstallReceiver.class).setAction(STATUS_ACTION);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(this,id,callback,flags);
            session.commit(pi.getIntentSender());
            committed = true;
        } finally {
            if (!committed) try { installer.abandonSession(id); } catch (Exception ignored) {}
        }
    }

    public static final class InstallReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (!STATUS_ACTION.equals(intent.getAction())) return;
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
            GitHubUpdateChecker screen = active.get();
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirmation != null) {
                    pendingConfirmation = confirmation;
                    pendingSession = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-1);
                    if (screen != null && screen.resumed && !screen.isFinishing()) screen.launchConfirmation();
                    else Toast.makeText(context, "Return to QIFY Play to confirm the update.", Toast.LENGTH_LONG).show();
                    return;
                }
            }
            pendingConfirmation = null;
            pendingSession = -1;
            String message = status == PackageInstaller.STATUS_SUCCESS ? "Update installed. Reopen QIFY Play." :
                    "Update not installed: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            if (screen != null && !screen.isFinishing() && !screen.isDestroyed()) screen.reportStatus(message);
            else deferredMessage = message;
        }
    }

    private void launchConfirmation() {
        Intent confirmation = pendingConfirmation;
        int sessionId = pendingSession;
        pendingConfirmation = null;
        pendingSession = -1;
        if (confirmation == null) return;
        setBusy(true);
        detail.setText("Confirm the Android installation dialog.");
        try { startActivity(confirmation); }
        catch (Exception e) {
            if (sessionId >= 0) try { getPackageManager().getPackageInstaller().abandonSession(sessionId); } catch (Exception ignored) {}
            showError(e);
        }
    }

    private void reportStatus(String message) {
        progress.setIndeterminate(false);
        progress.setProgress(0);
        detail.setText(message);
        setBusy(false);
    }

    private void showError(Exception e) {
        final String message = e.getMessage() == null ? e.toString() : e.getMessage();
        ui(() -> reportStatus("Update failed: " + message));
    }

    private static int compareVersions(String a, String b) {
        a = a.replaceFirst("^[vV]","");
        b = b.replaceFirst("^[vV]","");
        if (!a.matches("\\d+(\\.\\d+){0,2}") || !b.matches("\\d+(\\.\\d+){0,2}"))
            throw new IllegalArgumentException("Use release tags such as v2.5.0");
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            BigInteger p = i < x.length ? new BigInteger(x[i]) : BigInteger.ZERO;
            BigInteger q = i < y.length ? new BigInteger(y[i]) : BigInteger.ZERO;
            int result = p.compareTo(q);
            if (result != 0) return result;
        }
        return 0;
    }
}