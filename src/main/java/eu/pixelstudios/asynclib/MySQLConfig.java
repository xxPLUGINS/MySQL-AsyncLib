package eu.pixelstudios.asynclib;

/**
 * Plain data holder for MySQL credentials.
 */
public record MySQLConfig(String host, int port, String username, String password) {

    /**
     * Builds a config from a "host:port" string, e.g. "127.0.0.1:3306".
     * If no port is given, 3306 is used as the default.
     */
    public static MySQLConfig fromHostString(String hostAndPort, String username, String password) {
        String[] parts = hostAndPort.split(":");
        String host = parts[0];
        int port = parts.length > 1 ? Integer.parseInt(parts[1]) : 3306;
        return new MySQLConfig(host, port, username, password);
    }

    String jdbcUrl(String database) {
        return "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?useSSL=false&autoReconnect=true&characterEncoding=utf8";
    }
}
