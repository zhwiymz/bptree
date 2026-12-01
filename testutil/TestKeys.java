package testutil;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import common.Const;
import page.SlottedPage;

// テストで使うキーの作り方（テストどうしで共通）
public final class TestKeys {
    private TestKeys() {
    }

    // 文字列を UTF-8 のバイト列にする
    public static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    // 整数 i を、ゼロで埋めた8バイトの文字列にする（例：123 → "k0000123"）
    // 文字列の順と整数の順が一致するので、正しい答えが手で分かる
    public static String padded(int i) {
        return String.format("k%07d", i);
    }

    // 1〜n を小さい順に並べたもの
    public static List<Integer> ascending(int n) {
        List<Integer> keys = new ArrayList<>();
        for (int k = 1; k <= n; k++) {
            keys.add(k);
        }
        return keys;
    }

    // 1〜n を大きい順に並べたもの
    public static List<Integer> descending(int n) {
        List<Integer> keys = ascending(n);
        Collections.reverse(keys);
        return keys;
    }

    // 1〜n を seed 固定で shuffle した並び
    public static List<Integer> shuffled(int n) {
        List<Integer> keys = ascending(n);
        Collections.shuffle(keys, new Random(10));
        return keys;
    }

    // 空のページに、長さ keyLength のキーが何件入るか（1件 ＝ スロット2 ＋ キーの長さ2 ＋ キー ＋ int4）
    public static int entriesPerEmptyPage(int pageSize, int keyLength) {
        return (pageSize - Const.HEADER_SIZE) / SlottedPage.entrySizeOf(keyLength);
    }
}
