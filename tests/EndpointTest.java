import embedded.bedrock.Endpoint;

public final class EndpointTest {
    private static void valid(String value, String host, int port) {
        Endpoint e = Endpoint.parse(value);
        if (!e.host().equals(host) || e.port() != port) throw new AssertionError(value);
    }
    private static void invalid(String value) {
        try { Endpoint.parse(value); throw new AssertionError("Accepted invalid endpoint: " + value); }
        catch (IllegalArgumentException expected) {}
    }
    public static void main(String[] args) {
        valid(" example.org ", "example.org", 19132);
        valid("bedrock://example.org:19133", "example.org", 19133);
        valid("127.0.0.1:65535", "127.0.0.1", 65535);
        valid("[::1]", "::1", 19132);
        valid("[2001:db8::1]:19133", "2001:db8::1", 19133);
        for (String value : new String[]{"", "x:0", "x:65536", "x:-1", "x:", "x:+1", "x:abc", ":19132", "https://x", "x/y", "x y", "user@x", "::1", "[::1", "[::1]garbage"}) invalid(value);
        invalid(null);
        System.out.println("PASS: endpoint parsing and rejection");
    }
}
