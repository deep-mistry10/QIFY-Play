package site.qify.video;

public final class UrlPolicyTest {
    private static int cases;
    private static void page(String url, boolean expected) {
        cases++;
        if (UrlPolicy.allowsPage(url) != expected)
            throw new AssertionError("Unexpected page result: " + url);
    }
    private static void resource(String url, boolean expected) {
        cases++;
        if (UrlPolicy.blocksResource(url) != expected)
            throw new AssertionError("Unexpected resource result: " + url);
    }

    public static void main(String[] args) {
        page("https://m.youtube.com/", true);
        page("https://www.youtube.com/watch?v=123", true);
        page("https://youtu.be/123", true);
        page("https://accounts.google.com/signin", true);
        page("https://consent.youtube.com/", true);
        page("https://YOUTUBE.COM:443/", true);
        page("https://example.com/", false);
        page("https://youtube.com.evil.example/", false);
        page("https://fake-youtube.com/", false);
        page("https://evil.example@youtube.com/", false);
        page("https://youtube.com@evil.example/", false);
        page("https://youtube.com:8443/", false);
        page("http://youtube.com/", false);
        page("file:///etc/passwd", false);
        page("javascript:alert(1)", false);
        page("intent://youtube.com", false);
        page("https://m.youtube.com./", false);
        page(null, false);
        resource("https://googleads.g.doubleclick.net/pagead", true);
        resource("https://pagead2.googlesyndication.com/pagead/js", true);
        resource("https://www.googleadservices.com/", true);
        resource("https://adservice.google.co.in/", true);
        resource("https://doubleclick.net.evil.example/", false);
        resource("https://redirector.googlevideo.com/", false);
        resource("https://i.ytimg.com/", false);
        resource("https://www.youtube.com/api/stats/", false);
        System.out.println(cases + " URL policy checks passed.");
    }
}
