package embedded.bedrock;

/** Bedrock addresses do not use Java Edition SRV discovery or port 25565. */
public record Endpoint(String host, int port) {
    public static Endpoint parse(String input) {
        if (input == null) throw new IllegalArgumentException("请输入服务器地址");
        String value = input.trim();
        if (value.regionMatches(true, 0, "bedrock://", 0, 10)) value = value.substring(10);
        if (value.isEmpty() || value.chars().anyMatch(Character::isWhitespace)
                || value.indexOf('/') >= 0 || value.indexOf('@') >= 0 || value.indexOf('?') >= 0)
            throw new IllegalArgumentException("地址格式：服务器域名:19132");
        String host;
        int port = 19132;
        if (value.startsWith("[")) {
            int end = value.indexOf(']');
            if (end < 2) throw new IllegalArgumentException("IPv6 地址需要方括号");
            host = value.substring(1, end);
            String tail = value.substring(end + 1);
            if (!tail.isEmpty()) {
                if (!tail.startsWith(":")) throw new IllegalArgumentException("端口格式错误");
                port = parsePort(tail.substring(1));
            }
        } else {
            int colon = value.indexOf(':');
            if (colon >= 0 && colon != value.lastIndexOf(':'))
                throw new IllegalArgumentException("IPv6 地址请使用 [地址]:19132");
            host = colon < 0 ? value : value.substring(0, colon);
            if (colon >= 0) port = parsePort(value.substring(colon + 1));
            if (host.contains("[") || host.contains("]")) throw new IllegalArgumentException("地址格式错误");
        }
        if (host.isBlank()) throw new IllegalArgumentException("服务器地址不能为空");
        return new Endpoint(host, port);
    }

    private static int parsePort(String value) {
        try {
            if (value.isEmpty() || !value.chars().allMatch(Character::isDigit)) throw new NumberFormatException();
            int port = Integer.parseInt(value);
            if (port < 1 || port > 65535) throw new NumberFormatException();
            return port;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("端口必须为 1–65535");
        }
    }
}
