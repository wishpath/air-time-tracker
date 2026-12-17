package lt.simas;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

public class AirTimeTracker {
    private static final int PACKET_CAPACITY_BYTES = 1024;
    private static final String RED = "\u001B[31m";
    private static final String RESET = "\u001B[0m";
    private static final int TELEMETRY_PACKET_BYTES = 20;
    private static final float INPUT_CHANGE_THRESHOLD = 0.03f;
    private static final float INACTIVITY_TIMEOUT_SECONDS = 5;

    private static final Path OUTPUT_FILE = resolveOutputFile();

    public static void main(String[] args) throws Exception {
        Configuration.configureLiftoffTelemetry();

        double totalSeconds = loadAllTimeTotalSeconds();
        double lastSavedSeconds = totalSeconds;
        Float previousTimestampSeconds = null;
        float[] previousInputs = null;
        float lastActivitySeconds = Float.NEGATIVE_INFINITY;

        // Listens for data sent by Liftoff on port 9001.
        try (DatagramSocket socket = new DatagramSocket(9001)) {
            System.out.println(RED + "Tracking Liftoff flight time..." + RESET);

            while (true) {
                DatagramPacket liftoffPacket = new DatagramPacket(new byte[PACKET_CAPACITY_BYTES], PACKET_CAPACITY_BYTES);
                socket.receive(liftoffPacket);




                if (liftoffPacket.getLength() != TELEMETRY_PACKET_BYTES) continue;

                // read packet from Liftoff
                ByteBuffer buffer = ByteBuffer.wrap(liftoffPacket.getData(), liftoffPacket.getOffset(), TELEMETRY_PACKET_BYTES).order(ByteOrder.LITTLE_ENDIAN);
                float timestampSeconds = buffer.getFloat();
                float[] inputs = new float[4];
                for (int i = 0; i < inputs.length; i++) inputs[i] = buffer.getFloat();


                if (wasPlayerActive(previousInputs, inputs)) {
                    lastActivitySeconds = timestampSeconds;
                    previousInputs = inputs;
                }
                if (previousInputs == null) previousInputs = inputs;

                if (previousTimestampSeconds != null) {
                    float deltaSeconds = timestampSeconds - previousTimestampSeconds;

                    if (deltaSeconds <= 0) {
                        lastActivitySeconds = Float.NEGATIVE_INFINITY; // Drone reset.
                        previousInputs = inputs;
                    } else if (deltaSeconds < 1 && timestampSeconds - lastActivitySeconds <= INACTIVITY_TIMEOUT_SECONDS) {
                        totalSeconds += deltaSeconds;
                    }
                }
                previousTimestampSeconds = timestampSeconds;

                if (totalSeconds - lastSavedSeconds >= 1) {
                    saveTotalSeconds(totalSeconds);
                    lastSavedSeconds = totalSeconds;
                }

                printTime(totalSeconds);
            }
        }
    }

    private static void printTime(double totalSeconds) {
        long centiseconds = (long) (totalSeconds * 100);
        long hours = centiseconds / 360000;
        long minutes = (centiseconds / 6000) % 60;
        long seconds = (centiseconds / 100) % 60;

        System.out.printf("\rTotal flight time: %04d:%02d:%02d,%02d",
                hours, minutes, seconds, centiseconds % 100);
    }

    private static boolean wasPlayerActive(float[] previousInputs, float[] inputs) {
        boolean active = false;
        if (previousInputs != null) {
            for (int i = 0; i < inputs.length; i++) {
                if (Math.abs(inputs[i] - previousInputs[i]) >= INPUT_CHANGE_THRESHOLD) {
                    active = true;
                    break;
                }
            }
        }
        return active;
    }

    private static Path resolveOutputFile() {
        try {
            Path location = Path.of(AirTimeTracker.class.getProtectionDomain().getCodeSource().getLocation().toURI());

            // Packaged application: save beside the JAR.
            if (location.toString().endsWith(".jar")) {
                return location.getParent().resolve("air-time.txt");
            }

            // IntelliJ: save in the working directory.
            return Path.of("air-time.txt").toAbsolutePath();

        } catch (Exception e) {
            throw new IllegalStateException("Cannot determine output location", e);
        }
    }

    private static double loadAllTimeTotalSeconds() throws IOException {
        if (!Files.exists(OUTPUT_FILE)) return 0;
        String content = Files.readString(OUTPUT_FILE).trim();
        double seconds = Double.parseDouble(content);
        if (!Double.isFinite(seconds) || seconds < 0) throw new IOException("Invalid saved flight time");
        return seconds;
    }

    private static void saveTotalSeconds(double seconds) throws IOException {
        Path temporaryFile = Files.createTempFile(OUTPUT_FILE.getParent(), "air-time-", ".tmp");

        try {
            byte[] data = Double.toString(seconds).getBytes(StandardCharsets.UTF_8);
            try (FileChannel channel = FileChannel.open(temporaryFile, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.wrap(data);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            Files.move(temporaryFile, OUTPUT_FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
    }
}