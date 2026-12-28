package io.github.dsjohnny.oskv;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Test the real Rust JNI symbols without a phone, live mic or Android framework.
 * Arguments: absolute model directory, profile, phrases separated by '|', PCM files.
 * Input must be mono signed 16-bit little-endian PCM at 16 kHz.
 */
public final class RoomKitProbe {
    public static void main(String[] args) throws Exception {
        if (args.length < 4) throw new IllegalArgumentException("Expected dir, profile, phrases and audio");
        System.loadLibrary("oskv_wake");
        var api = new NativeWake();
        var dir = Path.of(args[0]).toRealPath().toString();
        var scratch = Files.createTempDirectory("oskv-jni-test-");
        try {
            long session = api.open(dir, scratch.toString(), args[2].replace('|', '\n'), args[1]);
            if (session <= 0) throw new IllegalStateException("Could not initialize RoomKit");
            short[] frame = new short[1600];
            if (api.feed(session, frame, 1601) != -1 || api.feed(session, frame, -1) != -1)
                throw new AssertionError("Invalid input accepted");
            for (int i = 3; i < args.length; i++) {
                if (!api.clear(session, false)) throw new IllegalStateException("Reset failed");
                byte[] audio = Files.readAllBytes(Path.of(args[i]));
                if (audio.length == 0 || audio.length % 2 != 0) throw new IllegalArgumentException("Bad PCM");
                var samples = ByteBuffer.wrap(audio).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                int hits = 0;
                int first = -1;
                // Include a full block of trailing silence for the streaming decoder.
                for (int step = 0, tail = 0; samples.hasRemaining() || tail < 16; step++) {
                    int length = Math.min(samples.remaining(), frame.length);
                    if (length > 0) samples.get(frame, 0, length);
                    else {
                        Arrays.fill(frame, (short) 0);
                        length = frame.length;
                        tail++;
                    }
                    int hit = api.feed(session, frame, length);
                    if (hit < 0) throw new AssertionError("Frame failed");
                    if (hit == 1) {
                        if (hits == 0) first = (step + 1) * 100;
                        hits++;
                    }
                }
                System.out.printf("sample=%d hits=%d first_ms=%d%n", i - 2, hits, first);
            }
            if (!api.clear(session, true) || api.feed(session, frame, frame.length) != -1)
                throw new AssertionError("Closed session accepted audio");
        } finally {
            Files.delete(scratch);
        }
    }
}

// This class only exists in the standalone host probe. It is never packaged in the app.
final class NativeWake {
    native long open(String directory, String scratch, String phrases, String sensitivity);
    native int feed(long session, short[] samples, int length);
    native boolean clear(long session, boolean close);
}
