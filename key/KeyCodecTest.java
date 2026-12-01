package key;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

import org.junit.jupiter.api.Test;

import common.Const;

// IntKeyCodec・StringKeyCodec：キーとバイト列の行き来。順序を保つか、元に戻るか
class KeyCodecTest {

    // 1：int を小さい順に並べると、バイト列を符号なしで比べた順も小さい順（負の数・端の値を含む）
    @Test
    void intEncodingKeepsOrder() {
        int[] sorted = { Integer.MIN_VALUE, Integer.MIN_VALUE + 1, -1000, -1, 0, 1, 1000,
                Integer.MAX_VALUE - 1, Integer.MAX_VALUE };
        for (int i = 0; i < sorted.length - 1; i++) {
            byte[] a = KeyCodec.INT.encode(sorted[i]);
            byte[] b = KeyCodec.INT.encode(sorted[i + 1]);
            assertTrue(Arrays.compareUnsigned(a, b) < 0, sorted[i] + " < " + sorted[i + 1]);
        }
    }

    // 2：乱数の組でも、int の大小とバイト列の大小が一致する
    @Test
    void intEncodingKeepsOrderForRandomPairs() {
        Random rnd = new Random(10);
        for (int t = 0; t < 10000; t++) {
            int x = rnd.nextInt();
            int y = rnd.nextInt();
            int expected = Integer.signum(Integer.compare(x, y));
            int actual = Integer.signum(
                    Arrays.compareUnsigned(KeyCodec.INT.encode(x), KeyCodec.INT.encode(y)));
            assertEquals(expected, actual, x + " と " + y);
        }
    }

    // 3：符号のビットの反転。MIN_VALUE → 00 00 00 00、−1 → 7F FF FF FF、0 → 80 00 00 00、MAX_VALUE → FF FF FF FF
    // （IntKeyCodec のコメントに書いてある値そのもの）
    @Test
    void intEncodingBytes() {
        assertArrayEquals(new byte[] { 0x00, 0x00, 0x00, 0x00 }, KeyCodec.INT.encode(Integer.MIN_VALUE));
        assertArrayEquals(new byte[] { 0x7F, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF }, KeyCodec.INT.encode(-1));
        assertArrayEquals(new byte[] { (byte) 0x80, 0x00, 0x00, 0x00 }, KeyCodec.INT.encode(0));
        assertArrayEquals(new byte[] { (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF },
                KeyCodec.INT.encode(Integer.MAX_VALUE));
    }

    // 4：int は 4 バイトになり、元に戻る
    @Test
    void intRoundTrip() {
        for (int x : new int[] { Integer.MIN_VALUE, -1, 0, 1, 123456789, Integer.MAX_VALUE }) {
            byte[] b = KeyCodec.INT.encode(x);
            assertEquals(4, b.length);
            assertEquals(x, KeyCodec.INT.decode(b));
        }
    }

    // 5：String は UTF-8 のバイト列になり、元に戻る（空・日本語・絵文字を含む）
    @Test
    void stringRoundTrip() {
        for (String s : new String[] { "", "a", "k0000123", "é", "日本語", "😀" }) {
            byte[] b = KeyCodec.STRING.encode(s);
            assertArrayEquals(s.getBytes(StandardCharsets.UTF_8), b, s);
            assertEquals(s, KeyCodec.STRING.decode(b));
        }
    }

    // 6：String の順は UTF-8 のバイトの順。compareTo（UTF-16 の単位の順）とは違う所がある
    // "｡"（U+FF61）と "😀"（U+1F600）：バイトの順では "｡" が前、compareTo では "😀" が前
    @Test
    void stringOrderIsUtf8ByteOrder() {
        byte[] halfwidthStop = KeyCodec.STRING.encode("｡");
        byte[] emoji = KeyCodec.STRING.encode("😀");
        assertTrue(Arrays.compareUnsigned(halfwidthStop, emoji) < 0);
        assertTrue("😀".compareTo("｡") < 0, "compareTo とは順が逆になる例");
    }

    // 7：キーの型の番号は Const の値で、型ごとに違う
    @Test
    void keyTypes() {
        assertEquals(Const.KEY_INT_TYPE, KeyCodec.INT.keyType());
        assertEquals(Const.KEY_STRING_TYPE, KeyCodec.STRING.keyType());
        assertNotEquals(KeyCodec.INT.keyType(), KeyCodec.STRING.keyType());
    }
}
