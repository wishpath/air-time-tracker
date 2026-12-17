package lt.simas;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class Configuration {

    //This configuration tells Liftoff to send flight timestamps to your Java app through UDP port 9001.
    public static void configureLiftoffTelemetry() throws IOException {
        Path configPath = Path.of(
                System.getProperty("user.home"),
                "AppData", "LocalLow", "LuGus Studios",
                "Liftoff", "TelemetryConfiguration.json"
        );
        System.out.println("Enabling Liftoff telemetry: configPath: " + configPath);

        String json = """
            {
              "EndPoint": "127.0.0.1:9001",
              "StreamFormat": ["Timestamp", "Input"]
            }
            """;

        Files.createDirectories(configPath.getParent());
        Files.writeString(configPath, json);
    }
}
