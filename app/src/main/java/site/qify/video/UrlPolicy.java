package site.qify.video;

import java.net.URI;
import java.util.Locale;

final class UrlPolicy {
    static final String HOME = "https://m.youtube.com/";
    private static final String[] PAGES = {
        "youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be",
        "accounts.google.com", "accounts.youtube.com", "www.google.com", "myaccount.google.com", "consent.youtube.com", "consent.google.com"
    };
    private static final String[] AD_HOSTS = {
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "adservice.google.co.in", "2mdn.net"
    };

    private static String host(String value) {
        if (value == null) return "";
        try {
            URI url = URI.create(value);
            if (!"https".equalsIgnoreCase(url.getScheme()) ||
                url.getUserInfo() != null || (url.getPort() != -1 && url.getPort() != 443) ||
                url.getHost() == null) return "";
            return url.getHost().toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) { return ""; }
    }

    static boolean allowsPage(String value) {
        String host = host(value);

        if (host.equals("google.com")
                || host.endsWith(".google.com")
                || host.equals("google.co.in")
                || host.endsWith(".google.co.in")
                || host.equals("accounts.youtube.com")) {
            return true;
        }
        for (String page : PAGES) if (page.equals(host)) return true;
        return false;
    }

    static boolean blocksResource(String value) {
        String host = host(value);
        for (String domain : AD_HOSTS)
            if (host.equals(domain) || host.endsWith("." + domain)) return true;
        return false;
    }
}
