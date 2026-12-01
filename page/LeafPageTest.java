package page;

import static org.junit.jupiter.api.Assertions.*;
import static testutil.TestKeys.padded;
import static testutil.TestKeys.utf8;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import testutil.TestKeys;

// スロット化ページの葉（キーは byte[]）
class LeafPageTest {

    static final int PAGE_SIZE = Pager.DEFAULT_PAGE_SIZE;

    @TempDir
    Path tempDir;

    // 整数 i を "k0000123" の形の8バイトのキーにする
    static byte[] k(int i) {
        return utf8(padded(i));
    }

    // 1件がページで使う量：スロット2 ＋ キーの長さ2 ＋ キー ＋ 値4
    static int entrySize(byte[] key) {
        return 2 + 2 + key.length + 4;
    }

    // 空のページに k(1), k(2), … を小さい順に入れていき、入らなくなるまでの件数
    static int countUntilFull() {
        LeafPage scratch = new LeafPage(PAGE_SIZE);
        int n = 0;
        while (scratch.insert(k(n + 1), (n + 1) * 10)) {
            n++;
        }
        return n;
    }

    LeafPage page;
    int full;
    int acceptedInsert;

    // どのテストも、k(1)〜k(full) を seed 固定の shuffle 順で入れた、ちょうど満杯のページから始める
    @BeforeEach
    void fillPage() {
        full = countUntilFull();
        page = new LeafPage(PAGE_SIZE);
        acceptedInsert = 0;
        for (int i : TestKeys.shuffled(full)) {
            if (page.insert(k(i), i * 10)) {
                acceptedInsert++;
            }
        }
    }

    // 1：新しいページのヘッダ：種類＝葉(1)、キーの数＝0、次の葉＝無し(-1)、セルの領域の始まり＝ページの終わり
    // 初期値の書き忘れと、位置の取り違えを見つける
    @Test
    void newPageHasLeafHeader() {
        LeafPage empty = new LeafPage(PAGE_SIZE);
        ByteBuffer bb = empty.getByteBuffer();
        assertEquals(PAGE_SIZE, bb.capacity(), "バッファの大きさ");
        assertEquals(1, bb.getInt(0));
        assertEquals(0, bb.getInt(4));
        assertEquals(-1, bb.getInt(8));
        assertEquals(PAGE_SIZE, bb.getShort(12));
        assertEquals(0, empty.getKeyCount());
        assertEquals(-1, empty.getNextLeafPageNum());
        assertEquals(PAGE_SIZE - 14, empty.getFreeSpace());
    }

    // 2：満杯の件数は、紙の計算と同じ。4082 ÷ 16 ＝ 255 件（余り 2）
    @Test
    void fullCountMatchesPaperCalculation() {
        assertEquals(255, TestKeys.entriesPerEmptyPage(PAGE_SIZE, 8));
        assertEquals(255, full);
        assertEquals(full, acceptedInsert);
        assertEquals(full, page.getKeyCount());
    }

    // 3：1件目のバイトの並び。セルはページの終わりに、スロット0はヘッダの直後（位置14）に書かれる
    // "cat" のセルは 2 + 3 + 4 = 9 バイトなので、位置 4096 − 9 から始まる
    @Test
    void firstInsertLayout() {
        LeafPage one = new LeafPage(PAGE_SIZE);
        assertTrue(one.insert(utf8("cat"), 30));
        ByteBuffer bb = one.getByteBuffer();
        int cell = PAGE_SIZE - 9;

        assertEquals(1, one.getKeyCount());
        assertEquals(cell, bb.getShort(14), "スロット0");
        assertEquals(cell, one.getCellStart(), "セルの領域の始まり");
        assertEquals(3, bb.getShort(cell), "キーの長さ");
        assertEquals('c', bb.get(cell + 2));
        assertEquals('a', bb.get(cell + 3));
        assertEquals('t', bb.get(cell + 4));
        assertEquals(30, bb.getInt(cell + 5), "値");
        assertEquals(-1, bb.getInt(8), "次の葉は書き換わらない");
        assertEquals(PAGE_SIZE - 14 - (9 + 2), one.getFreeSpace());
    }

    // 4：64 バイトのページに "cat"・"a"・"bird" の順に入れる
    // セル：cat は 64−9=55、a は 55−7=48、bird は 48−10=38。スロットはキーの順に [48, 38, 55]
    // スロットをずらす向き・範囲の誤りを見つける
    @Test
    void smallPageExampleLayout() {
        LeafPage small = new LeafPage(64);
        assertTrue(small.insert(utf8("cat"), 30));
        assertTrue(small.insert(utf8("a"), 10));
        assertTrue(small.insert(utf8("bird"), 20));
        ByteBuffer bb = small.getByteBuffer();

        assertEquals(3, small.getKeyCount());
        assertEquals(48, bb.getShort(14), "スロット0");
        assertEquals(38, bb.getShort(16), "スロット1");
        assertEquals(55, bb.getShort(18), "スロット2");
        assertEquals(38, small.getCellStart());
        assertEquals(38 - (14 + 2 * 3), small.getFreeSpace());

        assertArrayEquals(utf8("a"), small.getKey(0));
        assertArrayEquals(utf8("bird"), small.getKey(1));
        assertArrayEquals(utf8("cat"), small.getKey(2));
        assertEquals(10, small.getValue(0));
        assertEquals(20, small.getValue(1));
        assertEquals(30, small.getValue(2));
    }

    // 5：満杯のページでは、空き ＋ 全件の大きさ ＝ ページ − ヘッダ。残りの空きは1件分より少ない
    // 満杯の判定で、スロットの2バイトを数え忘れる誤りを見つける
    @Test
    void fullPageAccountsForEveryByte() {
        int entry = entrySize(k(1));
        assertTrue(page.getFreeSpace() >= 0);
        assertTrue(page.getFreeSpace() < entry, "まだ1件入る空きがある");
        assertEquals(PAGE_SIZE - 14, full * entry + page.getFreeSpace());
    }

    // 6：入れたキーが全部見つかる
    @Test
    void searchFindsEveryInsertedKey() {
        for (int i = 1; i <= full; i++) {
            assertEquals(i * 10, page.search(k(i)), "key " + i);
        }
    }

    // 7：無いキーは null。範囲のすぐ外、先頭部分だけ同じ短いキー、後ろに1文字足した長いキー、空のキー
    // 長さの違うキーを同じとみなす誤りを見つける
    @Test
    void searchReturnsNullForMissingKeys() {
        assertNull(page.search(k(0)));
        assertNull(page.search(k(full + 1)));
        assertNull(page.search(utf8("k000000")));
        assertNull(page.search(utf8("k00000010")));
        assertNull(page.search(utf8("")));
    }

    // 8：空のページを探すと null
    @Test
    void searchOnEmptyPageReturnsNull() {
        assertNull(new LeafPage(PAGE_SIZE).search(k(1)));
    }

    // 9：キーはスロットの順に、小さい順に並ぶ
    @Test
    void keysAreSorted() {
        for (int i = 0; i < page.getKeyCount() - 1; i++) {
            assertTrue(Arrays.compareUnsigned(page.getKey(i), page.getKey(i + 1)) < 0, "位置 " + i);
        }
    }

    // 10：満杯のページに新しいキーは入らない。入らなかったとき、ページは1バイトも変わらない
    @Test
    void insertFailsWhenFull() {
        byte[] before = page.getByteBuffer().array().clone();
        assertFalse(page.insert(k(full + 1), (full + 1) * 10));
        assertArrayEquals(before, page.getByteBuffer().array());
    }

    // 11：満杯でも、同じキーの上書きはできる。新しいセルは作らない（空きもセルの領域の始まりも変わらない）
    // 上書きのあと return し忘れて、同じキーをもう1件入れる誤りを見つける
    @Test
    void overwriteSucceedsWhenFull() {
        int freeBefore = page.getFreeSpace();
        int cellStartBefore = page.getCellStart();

        assertTrue(page.insert(k(100), 999));

        assertEquals(999, page.search(k(100)));
        assertEquals(full, page.getKeyCount());
        assertEquals(freeBefore, page.getFreeSpace());
        assertEquals(cellStartBefore, page.getCellStart());
        assertEquals(990, page.search(k(99)), "隣のキーの値は変わらない");
        assertEquals(1010, page.search(k(101)), "隣のキーの値は変わらない");
    }

    // 12：長さがばらばらのキー（1〜40バイト）を shuffle 順で入れても、全部見つかり、順に並ぶ
    // 空き ＋ 全件の大きさ ＝ ページ − ヘッダ も成り立つ（セルの位置の計算の誤りを見つける）
    @Test
    void variableLengthKeys() {
        List<String> keys = new ArrayList<>();
        for (int len = 1; len <= 40; len++) {
            keys.add("x".repeat(len - 1) + (char) ('a' + len % 26));
        }
        Collections.shuffle(keys, new Random(10));

        LeafPage mixed = new LeafPage(PAGE_SIZE);
        int used = 0;
        for (int i = 0; i < keys.size(); i++) {
            byte[] kb = utf8(keys.get(i));
            assertTrue(mixed.insert(kb, i), keys.get(i));
            used += entrySize(kb);
        }

        assertEquals(keys.size(), mixed.getKeyCount());
        for (int i = 0; i < keys.size(); i++) {
            assertEquals(i, mixed.search(utf8(keys.get(i))), keys.get(i));
        }
        for (int i = 0; i < mixed.getKeyCount() - 1; i++) {
            assertTrue(Arrays.compareUnsigned(mixed.getKey(i), mixed.getKey(i + 1)) < 0, "位置 " + i);
        }
        assertEquals(PAGE_SIZE - 14, used + mixed.getFreeSpace());
    }

    // 13：0x80 以上のバイトは、符号なしとして比べる。"é"（UTF-8 で C3 A9）は "z"（7A）より後ろ
    @Test
    void bytesAreComparedUnsigned() {
        LeafPage p = new LeafPage(PAGE_SIZE);
        assertTrue(p.insert(utf8("é"), 3));
        assertTrue(p.insert(utf8("z"), 2));
        assertTrue(p.insert(utf8("a"), 1));

        assertArrayEquals(utf8("a"), p.getKey(0));
        assertArrayEquals(utf8("z"), p.getKey(1));
        assertArrayEquals(utf8("é"), p.getKey(2));
        assertEquals(3, p.search(utf8("é")));
    }

    // 14：先頭部分が同じキーは、短いほうが前。"ab" < "abc" < "abd"
    @Test
    void shorterPrefixComesFirst() {
        LeafPage p = new LeafPage(PAGE_SIZE);
        assertTrue(p.insert(utf8("abd"), 3));
        assertTrue(p.insert(utf8("ab"), 1));
        assertTrue(p.insert(utf8("abc"), 2));

        assertArrayEquals(utf8("ab"), p.getKey(0));
        assertArrayEquals(utf8("abc"), p.getKey(1));
        assertArrayEquals(utf8("abd"), p.getKey(2));
    }

    // 15：空のキー（長さ0）も1件のキーとして入り、見つかる。ヘッダは壊れない
    // まだ無いスロットを読んで「同じキーがある」と取り違え、ヘッダに値を書く誤りを見つける
    @Test
    void emptyKeyIsAnOrdinaryKey() {
        LeafPage p = new LeafPage(PAGE_SIZE);
        assertTrue(p.insert(utf8(""), 7));

        assertEquals(1, p.getByteBuffer().getInt(0), "種類が壊れていない");
        assertEquals(1, p.getKeyCount());
        assertEquals(7, p.search(utf8("")));

        assertTrue(p.insert(utf8("a"), 8));
        assertArrayEquals(utf8(""), p.getKey(0), "空のキーはいちばん前");
        assertEquals(8, p.search(utf8("a")));
    }

    // 16：ByteBuffer だけから作り直しても、同じように読める（ページの状態が全部バッファの中にある）
    @Test
    void pageRebuiltFromBufferReadsTheSame() {
        LeafPage rebuilt = new LeafPage(ByteBuffer.wrap(page.getByteBuffer().array().clone()));

        assertEquals(full, rebuilt.getKeyCount());
        assertEquals(page.getCellStart(), rebuilt.getCellStart());
        for (int i = 1; i <= full; i++) {
            assertEquals(i * 10, rebuilt.search(k(i)), "key " + i);
        }
        assertFalse(rebuilt.insert(k(full + 1), 0), "作り直したページも満杯");
    }

    // 17：Pager で書いて閉じ、開き直して読んでも同じ
    @Test
    void pageSurvivesReopen() throws IOException {
        Path file = tempDir.resolve("leaf.db");
        Pager pager = new Pager(file);
        page.setNextLeafPageNum(7);
        pager.write(0, page.getByteBuffer());
        pager.close();

        Pager reopened = new Pager(file);
        LeafPage read = new LeafPage(reopened.read(0));
        assertEquals(full, read.getKeyCount());
        assertEquals(7, read.getNextLeafPageNum());
        for (int i = 1; i <= full; i++) {
            assertEquals(i * 10, read.search(k(i)), "key " + i);
        }
        reopened.close();
    }

    // 18：次の葉は読み書きでき、キーを入れても書き換わらない
    @Test
    void nextLeafPageNumIsKept() {
        LeafPage p = new LeafPage(PAGE_SIZE);
        p.setNextLeafPageNum(42);
        assertTrue(p.insert(utf8("a"), 1));
        assertTrue(p.insert(utf8("b"), 2));
        assertEquals(42, p.getNextLeafPageNum());
    }
}
