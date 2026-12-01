package page;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import key.KeyCodec;
import testutil.TestKeys;

// 内部ページ。キーは int を KeyCodec.INT で byte[] にしたもの（4バイト）
class InternalPageTest {

    static final int PAGE_SIZE = Pager.DEFAULT_PAGE_SIZE;
    // 4096 バイトのページに入るキーの数（4バイトのキー、1件 12 バイト）：4082 ÷ 12 ＝ 340
    static final int FULL = TestKeys.entriesPerEmptyPage(PAGE_SIZE, 4);

    // 子のページ番号（何でもよい。区別できればよい）
    static final int A = 100;
    static final int B = 200;
    static final int C = 300;
    static final int D = 400;

    @TempDir
    Path tempDir;

    static byte[] key(int k) {
        return KeyCodec.INT.encode(k);
    }

    static int keyOf(InternalPage page, int i) {
        return KeyCodec.INT.decode(page.getKey(i));
    }

    // キー [30, 60]、子 [A, B, C]
    static InternalPage makeExample() {
        InternalPage page = new InternalPage(PAGE_SIZE, A);
        assertTrue(page.insert(key(30), B));
        assertTrue(page.insert(key(60), C));
        return page;
    }

    // キー 1〜FULL を shuffle 順で入れる。子0 は 0、キー k の右の子は k
    // こうすると、1〜FULL のどのキー q でも、下りる子は q になる
    static InternalPage makeFullPage() {
        InternalPage page = new InternalPage(PAGE_SIZE, 0);
        for (int k : TestKeys.shuffled(FULL)) {
            assertTrue(page.insert(key(k), k), "key " + k);
        }
        return page;
    }

    static void assertFullPage(InternalPage page) {
        assertEquals(FULL, page.getKeyCount());
        for (int i = 0; i < FULL; i++) {
            assertEquals(i + 1, keyOf(page, i), "key " + i);
        }
        for (int i = 0; i <= FULL; i++) {
            assertEquals(i, page.getChildPageNum(i), "child " + i);
        }
        assertEquals(0, page.findChildPageNum(key(0)));
        for (int q = 1; q <= FULL; q++) {
            assertEquals(q, page.findChildPageNum(key(q)), "findChild " + q);
        }
        assertEquals(FULL, page.findChildPageNum(key(FULL + 1)));
    }

    // 1：新しいページのヘッダ：種類＝内部(2)、キーの数＝0、子0＝渡した番号、セルの領域の始まり＝ページの終わり
    @Test
    void newPageHasInternalHeader() {
        InternalPage page = new InternalPage(PAGE_SIZE, A);
        assertEquals(PAGE_SIZE, page.getByteBuffer().capacity());
        assertEquals(2, page.getByteBuffer().getInt(0));
        assertEquals(0, page.getByteBuffer().getInt(4));
        assertEquals(A, page.getByteBuffer().getInt(8));
        assertEquals(PAGE_SIZE, page.getByteBuffer().getShort(12));
        assertEquals(A, page.getChildPageNum(0));
    }

    // 2：キーが1つも無いとき、どのキーでも子0 へ下りる
    @Test
    void emptyPageAlwaysGoesToFirstChild() {
        InternalPage page = new InternalPage(PAGE_SIZE, A);
        assertEquals(A, page.findChildPageNum(key(Integer.MIN_VALUE)));
        assertEquals(A, page.findChildPageNum(key(0)));
        assertEquals(A, page.findChildPageNum(key(Integer.MAX_VALUE)));
    }

    // 3：キー [30, 60]、子 [A, B, C] で下りる子を選ぶ。セパレータと同じキーは右の子
    @Test
    void findChildChoosesByCountingSeparatorsAtOrBelowKey() {
        InternalPage page = makeExample();
        assertEquals(A, page.findChildPageNum(key(10)));
        assertEquals(A, page.findChildPageNum(key(29)));
        assertEquals(B, page.findChildPageNum(key(30)));
        assertEquals(B, page.findChildPageNum(key(45)));
        assertEquals(B, page.findChildPageNum(key(59)));
        assertEquals(C, page.findChildPageNum(key(60)));
        assertEquals(C, page.findChildPageNum(key(99)));
    }

    // 4：insert(45, D) で、キー [30, 45, 60]、子 [A, B, D, C]。子0 は動かない
    // 「i 件目のセルの int は、キー i の右の子」がずれていないかを見る
    @Test
    void insertInMiddleShiftsKeysAndRightChildren() {
        InternalPage page = makeExample();
        assertTrue(page.insert(key(45), D));
        assertEquals(List.of(30, 45, 60), List.of(keyOf(page, 0), keyOf(page, 1), keyOf(page, 2)));
        assertEquals(A, page.getChildPageNum(0));
        assertEquals(B, page.getChildPageNum(1));
        assertEquals(D, page.getChildPageNum(2));
        assertEquals(C, page.getChildPageNum(3));
    }

    // 5：負のキーも、int の大小の順に並ぶ（KeyCodec.INT の符号のビットの反転）
    @Test
    void negativeKeysKeepIntOrder() {
        InternalPage page = new InternalPage(PAGE_SIZE, A);
        assertTrue(page.insert(key(5), B));
        assertTrue(page.insert(key(-5), C));
        assertEquals(-5, keyOf(page, 0));
        assertEquals(5, keyOf(page, 1));
        assertEquals(A, page.findChildPageNum(key(-100)));
        assertEquals(C, page.findChildPageNum(key(0)));
        assertEquals(B, page.findChildPageNum(key(100)));
    }

    // 6：満杯まで shuffle 順で入れても、キーは小さい順に並び、どのキーでも正しい子へ下りる
    @Test
    void fillUntilFullKeepsOrder() {
        assertEquals(340, FULL);
        assertFullPage(makeFullPage());
    }

    // 7：満杯のあとは入らず、中身も1バイトも変わらない
    @Test
    void insertFailsWhenFull() {
        InternalPage page = makeFullPage();
        byte[] before = page.getByteBuffer().array().clone();
        assertFalse(page.insert(key(FULL + 1), FULL + 1));
        assertArrayEquals(before, page.getByteBuffer().array());
        assertFullPage(page);
    }

    // 8：書いて閉じ、読み直して包んでも同じ
    @Test
    void pageSurvivesReopen() throws IOException {
        Path file = tempDir.resolve("internal.db");
        Pager pager = new Pager(file);
        pager.write(0, makeFullPage().getByteBuffer());
        pager.close();

        Pager reopened = new Pager(file);
        InternalPage page = new InternalPage(reopened.read(0));
        assertFullPage(page);
        assertFalse(page.insert(key(FULL + 1), FULL + 1));
        reopened.close();
    }
}
