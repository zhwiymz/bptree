package page;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// Pager だけを確かめる。ページの中身は LeafPage を使わず、ByteBuffer に直接 int を並べて作る
// （ページの形が変わっても、このテストは変えずに済む）
class PagerTest {

    // テストごとに空の一時フォルダが入る。テストが終わると消える
    @TempDir
    Path tempDir;

    Path file;

    @BeforeEach
    void setUp() {
        file = tempDir.resolve("test.db");
    }

    // 大きさ size のページの、4バイトごとの位置 i 番目に base + i を入れる（ページ全体を埋める）
    static ByteBuffer makePage(int size, int base) {
        ByteBuffer bb = ByteBuffer.allocate(size);
        for (int i = 0; i < size / 4; i++) {
            bb.putInt(i * 4, base + i);
        }
        return bb;
    }

    // makePage(size, base) で作った中身と、1バイトも違わないか
    static void assertPage(ByteBuffer bb, int size, int base) {
        assertEquals(size, bb.capacity());
        for (int i = 0; i < size / 4; i++) {
            assertEquals(base + i, bb.getInt(i * 4), "位置 " + (i * 4));
        }
    }

    // ページ 0・1・2 に、base が 1000・2000・3000 のページを書く
    static void writeThreePages(Pager pager) throws IOException {
        int size = pager.getPageSize();
        pager.write(0, makePage(size, 1000));
        pager.write(1, makePage(size, 2000));
        pager.write(2, makePage(size, 3000));
    }

    // 1：書いて閉じ、開き直して読むと、書いたとおりの中身
    @Test
    void pageSurvivesReopen() throws IOException {
        Pager pager = new Pager(file);
        pager.write(0, makePage(Pager.DEFAULT_PAGE_SIZE, 1000));
        pager.close();

        Pager reopened = new Pager(file);
        assertPage(reopened.read(0), Pager.DEFAULT_PAGE_SIZE, 1000);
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
        assertPage(reopened.read(0), Pager.DEFAULT_PAGE_SIZE, 1000);
        assertPage(reopened.read(1), Pager.DEFAULT_PAGE_SIZE, 2000);
        assertPage(reopened.read(2), Pager.DEFAULT_PAGE_SIZE, 3000);
        reopened.close();
    }

    // 3：末尾より先のページには書けず、ファイルも伸びない
    @Test
    void writeBeyondEndThrows() throws IOException {
        Pager pager = new Pager(file);
        writeThreePages(pager);

        assertThrows(IllegalArgumentException.class,
                () -> pager.write(5, makePage(Pager.DEFAULT_PAGE_SIZE, 0)));
        assertEquals(3, pager.pageCount());
        pager.close();
    }

    // 4：無いページは読めない
    @Test
    void readBeyondEndThrows() throws IOException {
        Pager pager = new Pager(file);
        writeThreePages(pager);

        assertThrows(IllegalArgumentException.class, () -> pager.read(3));
        assertThrows(IllegalArgumentException.class, () -> pager.read(-1));
        pager.close();
    }

    // 5：同じ ByteBuffer を2回書くと、2回目の中身が残る（rewind を忘れると1回目のまま）
    @Test
    void writingSameBufferTwiceStoresSecondContent() throws IOException {
        int size = Pager.DEFAULT_PAGE_SIZE;
        Pager pager = new Pager(file);
        ByteBuffer bb = makePage(size, 1000);
        pager.write(0, bb);
        for (int i = 0; i < size / 4; i++) {
            bb.putInt(i * 4, 5000 + i);
        }
        pager.write(0, bb);
        pager.close();

        Pager reopened = new Pager(file);
        assertEquals(1, reopened.pageCount());
        assertPage(reopened.read(0), size, 5000);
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
        pager.write(0, makePage(size, 100));
        pager.write(1, makePage(size, 200));
        pager.close();

        Pager reopened = new Pager(file, size);
        assertEquals(2, reopened.pageCount());
        assertPage(reopened.read(0), size, 100);
        assertPage(reopened.read(1), size, 200);
        reopened.close();
    }

    // 8：新しいページの番号は、空のファイルなら 0、3枚書いたあとなら 3。聞くだけではファイルは伸びない
    @Test
    void allocatePageNumReturnsNextNumber() throws IOException {
        Pager pager = new Pager(file);
        assertEquals(0, pager.allocatePageNum());
        assertEquals(0, pager.pageCount());

        writeThreePages(pager);
        assertEquals(3, pager.allocatePageNum());
        assertEquals(3, pager.allocatePageNum());
        assertEquals(3, pager.pageCount());
        pager.close();
    }
}
