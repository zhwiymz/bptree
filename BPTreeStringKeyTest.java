import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import common.Const;
import key.KeyCodec;
import page.LeafPage;
import page.Pager;
import page.SlottedPage;
import testutil.TestKeys;

// 文字列のキー（KeyCodec.STRING）
// テストのキーは ASCII（英小文字と数字）なので、UTF-8 のバイトの順と String の自然な順（Collections.sort）が一致する
class BPTreeStringKeyTest {

    static final int SMALL_PAGE_SIZE = 64;
    static final int BIG_PAGE_SIZE = 4096;

    @TempDir
    Path tempDir;

    static String randomLetters(Random rnd, int len) {
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append((char) ('a' + rnd.nextInt(26)));
        }
        return sb.toString();
    }

    // keys を順に入れて（値は位置）閉じ、開き直した木で、全部見つかるか・scan で全部が順に並ぶかを確かめる
    void insertReopenAndCheck(String name, int pageSize, List<String> keys) throws IOException {
        Path file = tempDir.resolve(name + ".db");
        Pager pager = new Pager(file, pageSize);
        BPTree<String> tree = new BPTree<>(pager, KeyCodec.STRING);
        for (int i = 0; i < keys.size(); i++) {
            tree.insert(keys.get(i), i);
        }
        pager.close();

        Pager reopened = new Pager(file, pageSize);
        BPTree<String> again = new BPTree<>(reopened, KeyCodec.STRING);
        for (int i = 0; i < keys.size(); i++) {
            assertEquals(i, again.search(keys.get(i)), name + "：" + keys.get(i));
        }

        List<String> sorted = new ArrayList<>(keys);
        Collections.sort(sorted);
        List<BPTree.Entry<String>> all = again.scan(sorted.get(0), sorted.get(sorted.size() - 1));
        assertEquals(keys.size(), all.size(), name + "：scan の件数");
        for (int i = 0; i < sorted.size(); i++) {
            assertEquals(sorted.get(i), all.get(i).key(), name + "：scan の " + i + " 件目");
            assertEquals(keys.indexOf(sorted.get(i)), all.get(i).value());
        }
        reopened.close();
    }

    // 1：整数 i を "k0000123" の形にした文字列のキーで、int のキーと同じ答えになる
    @Test
    void paddedNumbersBehaveLikeIntegers() throws IOException {
        List<String> keys = new ArrayList<>();
        for (int k : TestKeys.shuffled(3000)) {
            keys.add(TestKeys.padded(k));
        }
        insertReopenAndCheck("padded-small", SMALL_PAGE_SIZE, keys);
        insertReopenAndCheck("padded-big", BIG_PAGE_SIZE, keys);
    }

    // 2：長さがばらばらのキー（1 バイト〜上限）を混ぜて入れる
    // セルの位置の計算、満杯の判定、バイト数で割る位置
    @Test
    void mixedLengthKeys() throws IOException {
        for (int pageSize : new int[] { SMALL_PAGE_SIZE, BIG_PAGE_SIZE }) {
            int max = SlottedPage.maxKeyLength(pageSize);
            Random rnd = new Random(10);
            Set<String> set = new LinkedHashSet<>();
            int n = (pageSize == SMALL_PAGE_SIZE) ? 3000 : 1500;
            while (set.size() < n) {
                set.add(randomLetters(rnd, 1 + rnd.nextInt(max)));
            }
            insertReopenAndCheck("mixed-" + pageSize, pageSize, new ArrayList<>(set));
        }
    }

    // 3：ゼロで埋めない数字の文字列。文字列の順なので "10" が "9" より前
    @Test
    void unpaddedNumbersAreInStringOrder() throws IOException {
        Path file = tempDir.resolve("unpadded.db");
        Pager pager = new Pager(file, SMALL_PAGE_SIZE);
        BPTree<String> tree = new BPTree<>(pager, KeyCodec.STRING);
        for (int k : TestKeys.shuffled(100)) {
            tree.insert(String.valueOf(k), k);
        }

        List<String> keys = tree.scan("0", "99").stream().map(BPTree.Entry::key).toList();
        assertEquals(100, keys.size());
        assertEquals(List.of("1", "10", "100", "11", "12"), keys.subList(0, 5));
        assertTrue(keys.indexOf("10") < keys.indexOf("9"));
        assertEquals("99", keys.get(keys.size() - 1));

        List<String> range = tree.scan("8", "9").stream().map(BPTree.Entry::key).toList();
        assertEquals(List.of("8", "80", "81", "82", "83", "84", "85", "86", "87", "88", "89", "9"), range);
        pager.close();
    }

    // 4：上限ちょうどの長さのキーをたくさん入れる。分割を繰り返しても全部入り、全部見つかる
    // 上限の考え漏れ（割ったあとの片側に入らない）と、割る位置の選び方
    @Test
    void maxLengthKeysSplitRepeatedly() throws IOException {
        for (int pageSize : new int[] { SMALL_PAGE_SIZE, BIG_PAGE_SIZE }) {
            int max = SlottedPage.maxKeyLength(pageSize);
            List<String> keys = new ArrayList<>();
            int n = (pageSize == SMALL_PAGE_SIZE) ? 2000 : 300;
            for (int k : TestKeys.shuffled(n)) {
                String head = String.format("%06d", k);
                keys.add(head + "a".repeat(max - head.length()));
            }
            assertEquals(max, keys.get(0).length());
            insertReopenAndCheck("max-" + pageSize, pageSize, keys);
        }
    }

    // 5：上限＋1 の長さのキーは IllegalArgumentException。木は変わらない。上限ちょうどは入る
    @Test
    void keyLongerThanMaxIsRejected() throws IOException {
        Path file = tempDir.resolve("too-long.db");
        Pager pager = new Pager(file);
        BPTree<String> tree = new BPTree<>(pager, KeyCodec.STRING);
        assertEquals(2033, tree.getMaxKeyLength());
        tree.insert("a", 1);
        int pagesBefore = pager.pageCount();

        String tooLong = "x".repeat(tree.getMaxKeyLength() + 1);
        assertThrows(IllegalArgumentException.class, () -> tree.insert(tooLong, 2));
        assertEquals(pagesBefore, pager.pageCount());
        assertNull(tree.search(tooLong));
        assertEquals(1, tree.search("a"));

        String justMax = "x".repeat(tree.getMaxKeyLength());
        tree.insert(justMax, 3);
        assertEquals(3, tree.search(justMax));
        pager.close();
    }

    // 6：上限はバイト数で数える。日本語は1文字3バイトなので、文字の数ではなく UTF-8 のバイト数で判定する
    // 64 バイトのページの上限は 17 バイト。"日本語日本語" は 6 文字・18 バイト
    @Test
    void maxLengthIsCountedInUtf8Bytes() throws IOException {
        Path file = tempDir.resolve("utf8-length.db");
        Pager pager = new Pager(file, SMALL_PAGE_SIZE);
        BPTree<String> tree = new BPTree<>(pager, KeyCodec.STRING);
        assertEquals(17, tree.getMaxKeyLength());

        String sixKanji = "日本語日本語";
        assertEquals(18, sixKanji.getBytes(StandardCharsets.UTF_8).length);
        assertThrows(IllegalArgumentException.class, () -> tree.insert(sixKanji, 1));

        String fiveKanji = "日本語日本"; // 15 バイト
        tree.insert(fiveKanji, 2);
        assertEquals(2, tree.search(fiveKanji));
        pager.close();
    }

    // 7：1ページに入る件数を、短いキーと長いキーで比べる。固定長の枠（上限の長さ）とも比べる
    // 紙の計算：8 バイトのキーは 4082 ÷ 16 ＝ 255 件、100 バイトのキーは 4082 ÷ 108 ＝ 37 件、
    // 上限の枠（2033 ＋ 4）なら 4082 ÷ 2037 ＝ 2 件
    @Test
    void shortKeysFitMoreThanLongKeys() {
        int pageSize = BIG_PAGE_SIZE;
        int shortCount = fillCount(pageSize, 8);
        int longCount = fillCount(pageSize, 100);
        int fixedFrameCount = (pageSize - Const.HEADER_SIZE) / (SlottedPage.maxKeyLength(pageSize) + 4);

        assertEquals(255, shortCount);
        assertEquals(37, longCount);
        assertEquals(2, fixedFrameCount);
        assertEquals(TestKeys.entriesPerEmptyPage(pageSize, 8), shortCount);
        assertEquals(TestKeys.entriesPerEmptyPage(pageSize, 100), longCount);
    }

    // 空の葉に、長さ keyLength のキーを入らなくなるまで入れた件数
    static int fillCount(int pageSize, int keyLength) {
        LeafPage leaf = new LeafPage(pageSize);
        int n = 0;
        while (true) {
            String head = String.format("%06d", n);
            String key = head + "a".repeat(Math.max(0, keyLength - head.length()));
            if (!leaf.insert(key.getBytes(StandardCharsets.UTF_8), n)) {
                return n;
            }
            n++;
        }
    }

    // 8：UTF-8 のバイトの順：空 < a(61) < z(7A) < é(C3 A9) < ｡(EF BD A1) < 😀(F0 9F 98 80)
    @Test
    void nonAsciiKeysAreInUtf8ByteOrder() throws IOException {
        Path file = tempDir.resolve("non-ascii.db");
        Pager pager = new Pager(file);
        BPTree<String> tree = new BPTree<>(pager, KeyCodec.STRING);
        List<String> expected = List.of("", "a", "z", "é", "｡", "😀");
        List<String> order = new ArrayList<>(expected);
        Collections.shuffle(order, new Random(10));
        for (String s : order) {
            tree.insert(s, expected.indexOf(s));
        }
        List<String> keys = tree.scan("", "😀").stream().map(BPTree.Entry::key).toList();
        assertEquals(expected, keys);
        pager.close();
    }

    // 9：String で作ったファイルを int の木として開くと IllegalStateException
    // （BPTree のコンストラクタの TODO を実装するまでは失敗する）
    @Test
    void openingWithAnotherKeyTypeFails() throws IOException {
        Path file = tempDir.resolve("type.db");
        Pager pager = new Pager(file);
        new BPTree<>(pager, KeyCodec.STRING).insert("a", 1);
        pager.close();

        Pager reopened = new Pager(file);
        assertThrows(IllegalStateException.class, () -> new BPTree<>(reopened, KeyCodec.INT));
        reopened.close();
    }
}
