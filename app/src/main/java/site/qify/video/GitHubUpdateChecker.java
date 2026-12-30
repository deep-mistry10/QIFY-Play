package site.qify.video;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.EditText;
import android.widget.Toast;

import org.json.JSONObject;

import java.net.URL;
import java.net.HttpURLConnection;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.math.BigInteger;

public final class GitHubUpdateChecker {

    private static final String DEFAULT_REPO =
        "deep-mistry10/QIFY-Play";

    private static final String PREFS = "qify_updates";

    static String currentVersion(Activity activity) {

        try {
            return activity.getPackageManager()
                .getPackageInfo(activity.getPackageName(), 0)
                .versionName;

        } catch (Exception e) {
            return "Unknown";
        }
    }

    private static String repository(Activity activity) {

        return activity.getSharedPreferences(
            PREFS, Activity.MODE_PRIVATE
        ).getString("repository", DEFAULT_REPO);
    }

    static void configure(Activity activity) {

        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setText(repository(activity));
        input.setHint("username/repository");

        AlertDialog dialog = new AlertDialog.Builder(activity)
            .setTitle("GitHub update repository")
            .setMessage("Enter your public GitHub repository.")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create();

        dialog.setOnShowListener(event -> {

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {

                    String repo = input.getText()
                        .toString().trim();

                    repo = repo.replaceFirst(
                        "^https://github\\.com/", ""
                    ).replaceFirst("/$", "");

                    if (!repo.matches(
                        "[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_.-]{1,100}"
                    ) || repo.endsWith("/.")
                      || repo.endsWith("/..")) {

                        input.setError("Enter username/repository");
                        return;
                    }

                    activity.getSharedPreferences(
                        PREFS, Activity.MODE_PRIVATE
                    ).edit()
                        .putString("repository", repo)
                        .apply();

                    dialog.dismiss();

                    Toast.makeText(
                        activity,
                        "Update repository saved",
                        Toast.LENGTH_SHORT
                    ).show();
                });
        });

        dialog.show();
    }

    static void check(Activity activity) {

        String repo = repository(activity);

        if (!repo.matches(
            "[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_.-]{1,100}"
        ) || repo.endsWith("/.") || repo.endsWith("/..")) {

            configure(activity);
            return;
        }

        Toast.makeText(
            activity,
            "Checking for updates...",
            Toast.LENGTH_SHORT
        ).show();

        new Thread(() -> {

            HttpURLConnection connection = null;

            try {

                URL url = new URL(
                    "https://api.github.com/repos/"
                    + repo
                    + "/releases/latest"
                );

                connection = (HttpURLConnection)
                    url.openConnection();

                connection.setConnectTimeout(10000);
                connection.setReadTimeout(12000);
                connection.setInstanceFollowRedirects(false);

                connection.setRequestProperty(
                    "Accept", "application/vnd.github+json"
                );

                connection.setRequestProperty(
                    "User-Agent", "QIFY-Play"
                );

                int status = connection.getResponseCode();

                if (status == 404) {
                    throw new Exception(
                        "No public release found. "
                        + "Check the repository name and publish a release."
                    );
                }

                if (status != 200) {
                    throw new Exception("GitHub HTTP " + status);
                }

                StringBuilder json = new StringBuilder();

                try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                        connection.getInputStream(),
                        java.nio.charset.StandardCharsets.UTF_8
                    )
                )) {

                    char[] buffer = new char[4096];
                    int count;

                    while ((count = reader.read(buffer)) != -1) {

                        json.append(buffer, 0, count);

                        if (json.length() > 524288) {
                            throw new Exception("Release response too large");
                        }
                    }
                }

                JSONObject release = new JSONObject(json.toString());

                String latest = release.getString("tag_name");
                String current = currentVersion(activity);

                boolean updateAvailable =
                    compareVersions(latest, current) > 0;

                activity.runOnUiThread(() -> {

                    if (activity.isFinishing()
                        || activity.isDestroyed()) return;

                    AlertDialog.Builder dialog =
                        new AlertDialog.Builder(activity)
                        .setTitle(
                            updateAvailable
                                ? "Update available"
                                : "You're up to date"
                        )
                        .setMessage(
                            "Installed: " + current
                            + "\nLatest: " + latest
                        )
                        .setNegativeButton("Close", null);

                    if (updateAvailable) {

                        dialog.setPositiveButton(
                            "View release",
                            (d, w) -> {

                                Intent intent = new Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(
                                        "https://github.com/"
                                        + repo
                                        + "/releases/latest"
                                    )
                                );

                                try {
                                    activity.startActivity(intent);
                                } catch (Exception e) {
                                    Toast.makeText(
                                        activity,
                                        "No browser available",
                                        Toast.LENGTH_LONG
                                    ).show();
                                }
                            }
                        );
                    }

                    dialog.show();
                });

            } catch (Exception e) {

                final String error = e.getMessage();

                activity.runOnUiThread(() -> {

                    if (activity.isFinishing()
                        || activity.isDestroyed()) return;

                    new AlertDialog.Builder(activity)
                        .setTitle("Update check failed")
                        .setMessage(error)
                        .setPositiveButton("OK", null)
                        .show();
                });

            } finally {

                if (connection != null) {
                    connection.disconnect();
                }
            }

        }).start();
    }

    private static int compareVersions(
        String first, String second
    ) {

        String a = first.replaceFirst("^[vV]", "");
        String b = second.replaceFirst("^[vV]", "");

        if (!a.matches("\\d+(\\.\\d+){0,2}")
            || !b.matches("\\d+(\\.\\d+){0,2}")) {

            throw new IllegalArgumentException(
                "Release versions must use tags such as v2.5.0"
            );
        }

        String[] partsA = a.split("\\.");
        String[] partsB = b.split("\\.");

        for (int i = 0; i < 3; i++) {

            BigInteger x = i < partsA.length
                ? new BigInteger(partsA[i])
                : BigInteger.ZERO;

            BigInteger y = i < partsB.length
                ? new BigInteger(partsB[i])
                : BigInteger.ZERO;

            int result = x.compareTo(y);

            if (result != 0) return result;
        }

        return 0;
    }
}