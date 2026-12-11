package company.evo.dawg;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

// decodeValue() moved from commons-codec to java.util.Base64 - it must decode every payload exactly as before
@Execution(ExecutionMode.CONCURRENT)
public class PayloadsDAWGTest {

    @Test
    public void test_decodeValue_sameAsCommonsCodec() {
        final Random random = new Random(42);
        final byte[][] tails = {{}, {'\n'}, {'\r', '\n'}};
        for (int length = 0; length <= 40; length++) {
            for (int k = 0; k < 200; k++) {
                final byte[] payload = new byte[length];
                random.nextBytes(payload);
                final byte[] encoded = Base64.getEncoder().encode(payload);
                for (byte[] tail : tails) {
                    final byte[] value = new byte[encoded.length + tail.length];
                    System.arraycopy(encoded, 0, value, 0, encoded.length);
                    System.arraycopy(tail, 0, value, encoded.length, tail.length);

                    assertArrayEquals(org.apache.commons.codec.binary.Base64.decodeBase64(value), PayloadsDAWG.decodeValue(value),
                            "length " + length + ", tail " + tail.length);
                }
            }
        }
    }

    @Test
    public void test_decodeValue_realPayloadEndsWithNewLine() {
        // the payload of 'куртка' in the ru words.dawg, as the Completer returns it: base64 text, then '\n'
        final byte[] value = "AAgAAA==\n".getBytes(StandardCharsets.US_ASCII);

        assertArrayEquals(new byte[]{0x00, 0x08, 0x00, 0x00}, PayloadsDAWG.decodeValue(value));
        assertArrayEquals(org.apache.commons.codec.binary.Base64.decodeBase64(value), PayloadsDAWG.decodeValue(value));
    }
}
