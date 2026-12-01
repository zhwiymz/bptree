package v1;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PagerTest {

    // テストごとに空の一時フォルダが入る。テストが終わると消える
    @TempDir
    Path tempDir;

    Path file;

    @BeforeEach
    void setUp() {
        file = tempDir.resolve("test.db");
    }

    // キー start〜start+n-1 を seed 固定の shuffle 順で入れたページを作る。値はキー×10
    static LeafPage makePage(int start, int n) {
        List<Integer> keys = new ArrayList<>();
        for (int k = start; k < start + n; k++) {
            keys.add(k);
        }
        Collections.shuffle(keys, new Random(10));
        LeafPage page = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        for (int k : keys) {
            assertTrue(page.insert(k, k * 10));
        }
        return page;
    }

    // ページにキー start〜start+n-1 がちょうど入っていて、値がキー×10 か
    static void assertPageHas(LeafPage page, int start, int n) {
        assertEquals(n, page.getKeyCount());
        for (int k = start; k < start + n; k++) {
            assertEquals(k * 10, page.search(k), "key " + k);
        }
    }

    // ページ 0・1・2 に、キー 1〜、1001〜、2001〜 のページを書く
    static void writeThreePages(Pager pager) throws IOException {
        pager.write(0, makePage(1, LeafPageTest.FULL).getByteBuffer());
        pager.write(1, makePage(1001, LeafPageTest.FULL).getByteBuffer());
        pager.write(2, makePage(2001, LeafPageTest.FULL).getByteBuffer());
    }

    // 1：書いて閉じ、開き直して読むと、全部見つかる
    @Test
    void pageSurvivesReopen() throws IOException {
        Pager pager = new Pager(file);
        pager.write(0, makePage(1, LeafPageTest.FULL).getByteBuffer());
        pager.close();

        Pager reopened = new Pager(file);
        assertPageHas(new LeafPage(reopened.read(0)), 1, LeafPageTest.FULL);
        reopened.close();
    }

    // 2：3枚書くと、それぞれの位置に書いたとおり入っている
    @Test
    void threePagesAreStoredAtTheirOwnPositions() throws IOException {
        Pager pager = new Pager(file);
        writeThreePages(pager);
        pager.close();

        Pager reopened = new Pager(file);
        assertEquals(3, reopened.pageCount());
        assertPageHas(new LeafPage(reopened.read(0)), 1, LeafPageTest.FULL);
        assertPageHas(new LeafPage(reopened.read(1)), 1001, LeafPageTest.FULL);
        assertPageHas(new LeafPage(reopened.read(2)), 2001, LeafPageTest.FULL);
        reopened.close();
    }

    // 3：末尾より先のページには書けず、ファイルも伸びない
    @Test
    void writeBeyondEndThrows() throws IOException {
        Pager pager = new Pager(file);
        writeThreePages(pager);

        assertThrows(IllegalArgumentException.class,
                () -> pager.write(5, new LeafPage(Pager.DEFAULT_PAGE_SIZE).getByteBuffer()));
        assertEquals(3, pager.pageCount());
        pager.close();
    }

    // 4：無いページは読めない
    @Test
    void readBeyondEndThrows() throws IOException {
        Pager pager = new Pager(file);
        writeThreePages(pager);

        assertThrows(IllegalArgumentException.class, () -> pager.read(3));
        pager.close();
    }

    // 5：同じ ByteBuffer を2回書くと、2回目の中身が残る（rewind を忘れると1回目のまま）
    @Test
    void writingSameBufferTwiceStoresSecondContent() throws IOException {
        Pager pager = new Pager(file);
        LeafPage page = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        page.insert(1, 10);
        pager.write(0, page.getByteBuffer());
        page.insert(2, 20);
        pager.write(0, page.getByteBuffer());
        pager.close();

        Pager reopened = new Pager(file);
        LeafPage read = new LeafPage(reopened.read(0));
        assertEquals(2, read.getKeyCount());
        assertEquals(10, read.search(1));
        assertEquals(20, read.search(2));
        reopened.close();
    }

    // 6：ページの大きさと違う ByteBuffer は書けず、ファイルも伸びない
    @Test
    void writeWrongSizeBufferThrows() throws IOException {
        Pager pager = new Pager(file);

        assertThrows(IllegalArgumentException.class,
                () -> pager.write(0, ByteBuffer.allocate(100)));
        assertEquals(0, pager.pageCount());
        pager.close();
    }

    // 7：小さいページ（64 バイト）でも、書いて開き直すとそれぞれのページから読める
    // ページ 1 まで書くのは、位置の計算（ページ番号×大きさ）が 64 で行われているかを見るため
    @Test
    void smallPagesSurviveReopen() throws IOException {
        int size = 64;
        Pager pager = new Pager(file, size);
        pager.write(0, smallPage(size, 100));
        pager.write(1, smallPage(size, 200));
        pager.close();

        Pager reopened = new Pager(file, size);
        assertEquals(2, reopened.pageCount());
        assertSmallPage(reopened.read(0), size, 100);
        assertSmallPage(reopened.read(1), size, 200);
        reopened.close();
    }

    // 大きさ size のページに、位置 0・4・最後の4バイトへ base, base+1, base+2 を置く
    static ByteBuffer smallPage(int size, int base) {
        ByteBuffer bb = ByteBuffer.allocate(size);
        bb.putInt(0, base);
        bb.putInt(4, base + 1);
        bb.putInt(size - 4, base + 2);
        return bb;
    }

    // smallPage(size, base) で作った中身になっているか
    static void assertSmallPage(ByteBuffer bb, int size, int base) {
        assertEquals(size, bb.capacity());
        assertEquals(base, bb.getInt(0));
        assertEquals(base + 1, bb.getInt(4));
        assertEquals(base + 2, bb.getInt(size - 4));
    }
}
