package v1;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InternalPageTest {

    // 4096 バイトのページに入るキーの数。紙の計算：(4096 - 8 - 4) / 8 = 510
    static final int FULL = 510;

    // 例で使う子のページ番号
    static final int A = 100;
    static final int B = 200;
    static final int C = 300;
    static final int D = 400;

    @TempDir
    Path tempDir;

    // キー [30, 60]、子 [A, B, C] のページ
    static InternalPage makeExample() {
        InternalPage page = new InternalPage(Pager.DEFAULT_PAGE_SIZE, A);
        assertTrue(page.insert(30, B));
        assertTrue(page.insert(60, C));
        return page;
    }

    // キー 1〜FULL を seed 固定の shuffle 順で入れたページ。
    // 子0 は 0、キー k の右の子は k にする。
    // こうすると、1〜FULL のどのキー q でも、下りる子は q になる
    static InternalPage makeFullPage() {
        List<Integer> keys = new ArrayList<>();
        for (int k = 1; k <= FULL; k++) {
            keys.add(k);
        }
        Collections.shuffle(keys, new Random(10));
        InternalPage page = new InternalPage(Pager.DEFAULT_PAGE_SIZE, 0);
        for (int k : keys) {
            assertTrue(page.insert(k, k), "key " + k);
        }
        return page;
    }

    // makeFullPage() で作った中身になっているか
    static void assertFullPage(InternalPage page) {
        assertEquals(FULL, page.getKeyCount());
        for (int i = 0; i < FULL; i++) {
            assertEquals(i + 1, page.getKey(i), "key " + i);
        }
        for (int i = 0; i <= FULL; i++) {
            assertEquals(i, page.getChildPageNum(i), "child " + i);
        }
        assertEquals(0, page.findChildPageNum(0));
        for (int q = 1; q <= FULL; q++) {
            assertEquals(q, page.findChildPageNum(q), "findChild " + q);
        }
        assertEquals(FULL, page.findChildPageNum(FULL + 1));
    }

    // 1：新しいページのヘッダ：種類＝内部(2)、キーの数＝0、子0＝渡した番号
    // 初期値の書き忘れ、位置の取り違えを見つける
    @Test
    void newPageHasInternalHeader() {
        InternalPage page = new InternalPage(Pager.DEFAULT_PAGE_SIZE, A);
        assertEquals(2, page.bb.getInt(0));
        assertEquals(0, page.getKeyCount());
        assertEquals(0, page.bb.getInt(4));
        assertEquals(A, page.bb.getInt(8));
        assertEquals(A, page.getChildPageNum(0));
    }

    // 2：キー [30, 60]、子 [A, B, C] で、下りる子を選ぶ
    // セパレータと同じキーは右の子（< と <= の取り違え）、端の子の選び方
    @Test
    void findChildChoosesByCountingSeparatorsAtOrBelowKey() {
        InternalPage page = makeExample();
        assertEquals(A, page.findChildPageNum(10));
        assertEquals(B, page.findChildPageNum(30));
        assertEquals(B, page.findChildPageNum(45));
        assertEquals(C, page.findChildPageNum(60));
        assertEquals(C, page.findChildPageNum(99));
    }

    // 3：例の insert(45, D) で、子 [A, B, D, C]、キー [30, 45, 60] になる
    // ずらす番号の取り違え、子0 を動かしてしまう誤りを見つける
    @Test
    void insertInMiddleShiftsKeysAndRightChildren() {
        InternalPage page = makeExample();
        assertTrue(page.insert(45, D));

        assertEquals(3, page.getKeyCount());
        assertEquals(30, page.getKey(0));
        assertEquals(45, page.getKey(1));
        assertEquals(60, page.getKey(2));
        assertEquals(A, page.getChildPageNum(0));
        assertEquals(B, page.getChildPageNum(1));
        assertEquals(D, page.getChildPageNum(2));
        assertEquals(C, page.getChildPageNum(3));
    }

    // 4：上限の件数まで shuffle 順で入れても、キーは小さい順に並び、
    // どのキーでも正しい子へ下りる
    @Test
    void fillUntilFullKeepsOrder() {
        assertFullPage(makeFullPage());
    }

    // 5：満杯のあとは入らず、中身も変わらない
    // 上限の判定と、はみ出した子の位置（式の数え漏れがあると例外になる）
    @Test
    void insertFailsWhenFull() {
        InternalPage page = makeFullPage();
        assertFalse(page.insert(FULL + 1, FULL + 1));
        assertFullPage(page);
    }

    // 6：書いて閉じ、読み直して包んでも同じ。満杯の判定も効く
    // 読む側のコンストラクタで、上限の件数を計算し忘れる誤りを見つける
    @Test
    void pageSurvivesReopen() throws IOException {
        Path file = tempDir.resolve("test.db");
        Pager pager = new Pager(file);
        pager.write(0, makeFullPage().bb);
        pager.close();

        Pager reopened = new Pager(file);
        InternalPage page = new InternalPage(reopened.read(0));
        assertFullPage(page);
        assertFalse(page.insert(FULL + 1, FULL + 1));
        reopened.close();
    }
}
