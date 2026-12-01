// import static org.junit.jupiter.api.Assertions.*;

// import java.nio.ByteBuffer;
// import java.nio.charset.StandardCharsets;
// import java.util.ArrayList;
// import java.util.Arrays;
// import java.util.Collections;
// import java.util.List;
// import java.util.Random;

// import org.junit.jupiter.api.BeforeEach;
// import org.junit.jupiter.api.Test;

// // 背骨6：スロット化ページの葉（キーは byte[]）
// class LeafPageTest {

// static final int PAGE_SIZE = Pager.DEFAULT_PAGE_SIZE;

// // 文字列を UTF-8 のバイト列にする
// static byte[] key(String s) {
// return s.getBytes(StandardCharsets.UTF_8);
// }

// // 整数 i を、ゼロで埋めた8バイトのキーにする（例：123 → "k0000123"）
// // 文字列の順と整数の順が一致するので、正しい答えが手で分かる
// static byte[] k(int i) {
// return key(String.format("k%07d", i));
// }

// // 1件がページで使う量：スロット2 ＋ キーの長さ2 ＋ キー ＋ 値4
// static int entrySize(byte[] key) {
// return 2 + 2 + key.length + 4;
// }

// // 空のページに k(1), k(2), … を小さい順に入れていき、入らなくなるまでの件数
// // 満杯の件数を、テストの中で紙の計算の代わりに数える
// static int countUntilFull() {
// LeafPage scratch = new LeafPage(PAGE_SIZE);
// int n = 0;
// while (scratch.insert(k(n + 1), (n + 1) * 10)) {
// n++;
// }
// return n;
// }

// LeafPage page;
// int full;
// int acceptedInsert;

// // どのテストも、k(1)〜k(full) を seed 固定の shuffle 順で入れた、ちょうど満杯のページから始める
// @BeforeEach
// void fillPage() {
// full = countUntilFull();
// List<Integer> cases = new ArrayList<>();
// for (int i = 1; i <= full; i++) {
// cases.add(i);
// }
// Collections.shuffle(cases, new Random(10));
// page = new LeafPage(PAGE_SIZE);
// acceptedInsert = 0;
// for (int i : cases) {
// if (page.insert(k(i), i * 10)) {
// acceptedInsert++;
// }
// }
// }

// // 1：新しいページのヘッダ：種類＝葉(1)、キーの数＝0、次の葉＝無し(-1)、セルの領域の始まり＝ページの終わり
// // 初期値の書き忘れ（0 のまま）と、位置の取り違えを見つける
// @Test
// void newPageHasLeafHeader() {
// LeafPage empty = new LeafPage(PAGE_SIZE);
// ByteBuffer bb = empty.getByteBuffer();
// assertEquals(1, bb.getInt(0));
// assertEquals(0, bb.getInt(4));
// assertEquals(-1, bb.getInt(8));
// assertEquals(PAGE_SIZE, bb.getShort(12));
// assertEquals(0, empty.getKeyCount());
// assertEquals(-1, empty.getNextLeafPageNum());
// assertEquals(PAGE_SIZE, empty.getCellStart());
// }

// // 2：空のページの空きは、ページの大きさ − ヘッダ14（紙で出した C）
// @Test
// void emptyPageFreeSpaceIsPageMinusHeader() {
// LeafPage empty = new LeafPage(PAGE_SIZE);
// assertEquals(PAGE_SIZE - 14, empty.getFreeSpace());
// }

// // 3：1件目のバイトの並び。セルはページの終わりに、スロット0はヘッダの直後（位置14）に書かれる
// // "cat" のセルは 2 + 3 + 4 = 9 バイトなので、位置 4096 − 9 から始まる
// // スロットやキーの長さを4バイトで書く誤り、セルを前から書く誤りを見つける
// @Test
// void firstInsertLayout() {
// LeafPage one = new LeafPage(PAGE_SIZE);
// assertTrue(one.insert(key("cat"), 30));
// ByteBuffer bb = one.getByteBuffer();
// int cell = PAGE_SIZE - 9;

// assertEquals(1, one.getKeyCount());
// assertEquals(cell, bb.getShort(14), "スロット0");
// assertEquals(cell, one.getCellStart(), "セルの領域の始まり");
// assertEquals(3, bb.getShort(cell), "キーの長さ");
// assertEquals('c', bb.get(cell + 2));
// assertEquals('a', bb.get(cell + 3));
// assertEquals('t', bb.get(cell + 4));
// assertEquals(30, bb.getInt(cell + 5), "値");
// assertEquals(-1, bb.getInt(8), "次の葉は書き換わらない");
// assertEquals(PAGE_SIZE - 14 - (9 + 2), one.getFreeSpace());
// }

// // 4：doc/slotted-page.md 3.6 の例を、今のヘッダ（14バイト）で。64バイトのページに "cat"・"a"・"bird"
// // の順に入れる
// // セル：cat は 64−9=55、a は 55−7=48、bird は 48−10=38。スロットはキーの順に [48, 38, 55]
// // スロットをずらす向き・範囲の誤りを見つける
// @Test
// void smallPageExampleLayout() {
// LeafPage small = new LeafPage(64);
// assertTrue(small.insert(key("cat"), 30));
// assertTrue(small.insert(key("a"), 10));
// assertTrue(small.insert(key("bird"), 20));
// ByteBuffer bb = small.getByteBuffer();

// assertEquals(3, small.getKeyCount());
// assertEquals(48, bb.getShort(14), "スロット0");
// assertEquals(38, bb.getShort(16), "スロット1");
// assertEquals(55, bb.getShort(18), "スロット2");
// assertEquals(38, small.getCellStart());
// assertEquals(38 - (14 + 2 * 3), small.getFreeSpace());

// assertArrayEquals(key("a"), small.getKey(0));
// assertArrayEquals(key("bird"), small.getKey(1));
// assertArrayEquals(key("cat"), small.getKey(2));
// assertEquals(10, small.getCellValue(0));
// assertEquals(20, small.getCellValue(1));
// assertEquals(30, small.getCellValue(2));
// }

// // 5：shuffle 順で入れても、満杯の件数まで全部入る
// @Test
// void allKeysAreInsertedUntilFull() {
// assertTrue(full > 0);
// assertEquals(full, acceptedInsert);
// assertEquals(full, page.getKeyCount());
// }

// // 6：満杯のページでは、1件分の空きが残っていない。空き ＋ 全件の大きさ ＝ ページ − ヘッダ
// // 満杯の判定で、スロットの2バイトを数え忘れる誤り（空きが負になる、セルとスロットが重なる）を見つける
// @Test
// void fullPageAccountsForEveryByte() {
// int entry = entrySize(k(1));
// assertTrue(page.getFreeSpace() >= 0);
// assertTrue(page.getFreeSpace() < entry, "まだ1件入る空きがある");
// assertEquals(PAGE_SIZE - 14, full * entry + page.getFreeSpace());
// }

// // 7：入れたキーが全部見つかる
// @Test
// void searchFindsEveryInsertedKey() {
// for (int i = 1; i <= full; i++) {
// assertEquals(i * 10, page.search(k(i)), "key " + i);
// }
// }

// // 8：無いキーは null。範囲のすぐ外、先頭部分だけ同じ短いキー、後ろに1文字足した長いキー
// // 配列を == で比べる誤り、長さの違うキーを同じとみなす誤りを見つける
// @Test
// void searchReturnsNullForMissingKeys() {
// assertNull(page.search(k(0)));
// assertNull(page.search(k(full + 1)));
// assertNull(page.search(key("k000000")));
// assertNull(page.search(key("k00000010")));
// assertNull(page.search(key("")));
// }

// // 9：キーはスロットの順に、小さい順に並ぶ
// @Test
// void keysAreSorted() {
// for (int i = 0; i < page.getKeyCount() - 1; i++) {
// assertTrue(Arrays.compareUnsigned(page.getKey(i), page.getKey(i + 1)) < 0,
// "位置 " + i);
// }
// }

// // 10：満杯のページに新しいキーは入らない。入らなかったとき、ページは何も変わらない
// @Test
// void insertFailsWhenFull() {
// int freeBefore = page.getFreeSpace();
// int cellStartBefore = page.getCellStart();

// assertFalse(page.insert(k(full + 1), (full + 1) * 10));

// assertEquals(full, page.getKeyCount());
// assertEquals(freeBefore, page.getFreeSpace());
// assertEquals(cellStartBefore, page.getCellStart());
// for (int i = 1; i <= full; i++) {
// assertEquals(i * 10, page.search(k(i)), "key " + i);
// }
// }

// // 11：満杯でも、同じキーの上書きはできる。新しいセルは作らない（空きもセルの領域の始まりも変わらない）
// // 上書きのあと return し忘れて、同じキーをもう1件入れる誤りを見つける
// @Test
// void overwriteSucceedsWhenFull() {
// int freeBefore = page.getFreeSpace();
// int cellStartBefore = page.getCellStart();

// assertTrue(page.insert(k(100), 999));

// assertEquals(999, page.search(k(100)));
// assertEquals(full, page.getKeyCount());
// assertEquals(freeBefore, page.getFreeSpace());
// assertEquals(cellStartBefore, page.getCellStart());
// assertEquals(990, page.search(k(99)), "隣のキーの値は変わらない");
// assertEquals(1010, page.search(k(101)), "隣のキーの値は変わらない");
// }

// // 12：空のページを探すと null
// @Test
// void searchOnEmptyPageReturnsNull() {
// LeafPage empty = new LeafPage(PAGE_SIZE);
// assertNull(empty.search(k(1)));
// }

// // 13：長さがばらばらのキー（1〜40バイト）を shuffle 順で入れても、全部見つかり、順に並ぶ
// // 空き ＋ 全件の大きさ ＝ ページ − ヘッダ も成り立つ
// // セルの位置の計算（キーの長さを足す所）の誤りを見つける
// @Test
// void variableLengthKeys() {
// List<String> keys = new ArrayList<>();
// for (int len = 1; len <= 40; len++) {
// keys.add("x".repeat(len - 1) + (char) ('a' + len % 26));
// }
// Collections.shuffle(keys, new Random(10));

// LeafPage mixed = new LeafPage(PAGE_SIZE);
// int used = 0;
// for (int i = 0; i < keys.size(); i++) {
// byte[] kb = key(keys.get(i));
// assertTrue(mixed.insert(kb, i), keys.get(i));
// used += entrySize(kb);
// }

// assertEquals(keys.size(), mixed.getKeyCount());
// for (int i = 0; i < keys.size(); i++) {
// assertEquals(i, mixed.search(key(keys.get(i))), keys.get(i));
// }
// for (int i = 0; i < mixed.getKeyCount() - 1; i++) {
// assertTrue(Arrays.compareUnsigned(mixed.getKey(i), mixed.getKey(i + 1)) < 0,
// "位置 " + i);
// }
// assertEquals(PAGE_SIZE - 14, used + mixed.getFreeSpace());
// }

// // 14：0x80 以上のバイトは、符号なしとして比べる。"é"（UTF-8 で C3 A9）は "z"（7A）より後ろ
// // byte を符号付きのまま比べる誤り（"é" が先頭に来る）を見つける
// @Test
// void bytesAreComparedUnsigned() {
// LeafPage p = new LeafPage(PAGE_SIZE);
// assertTrue(p.insert(key("é"), 3));
// assertTrue(p.insert(key("z"), 2));
// assertTrue(p.insert(key("a"), 1));

// assertArrayEquals(key("a"), p.getKey(0));
// assertArrayEquals(key("z"), p.getKey(1));
// assertArrayEquals(key("é"), p.getKey(2));
// assertEquals(3, p.search(key("é")));
// }

// // 15：先頭部分が同じキーは、短いほうが前。"ab" < "abc" < "abd"
// @Test
// void shorterPrefixComesFirst() {
// LeafPage p = new LeafPage(PAGE_SIZE);
// assertTrue(p.insert(key("abd"), 3));
// assertTrue(p.insert(key("ab"), 1));
// assertTrue(p.insert(key("abc"), 2));

// assertArrayEquals(key("ab"), p.getKey(0));
// assertArrayEquals(key("abc"), p.getKey(1));
// assertArrayEquals(key("abd"), p.getKey(2));
// }

// // 16：空のキー（長さ0）も1件のキーとして入り、見つかる。ヘッダは壊れない
// // まだ無いスロット（空きの0）を読んで「同じキーがある」と取り違え、ヘッダの位置2〜5に値を書く誤りを見つける
// @Test
// void emptyKeyIsAnOrdinaryKey() {
// LeafPage p = new LeafPage(PAGE_SIZE);
// assertTrue(p.insert(key(""), 7));

// assertEquals(1, p.getByteBuffer().getInt(0), "種類が壊れていない");
// assertEquals(1, p.getKeyCount());
// assertEquals(7, p.search(key("")));

// assertTrue(p.insert(key("a"), 8));
// assertArrayEquals(key(""), p.getKey(0), "空のキーはいちばん前");
// assertEquals(8, p.search(key("a")));
// }

// // 17：ByteBuffer だけから作り直しても、同じように読める（ページの状態が全部バッファの中にある）
// // セルの領域の始まりなどを、ヘッダではなくフィールドに持ってしまう誤りを見つける
// @Test
// void pageRebuiltFromBufferReadsTheSame() {
// ByteBuffer copy = ByteBuffer.wrap(page.getByteBuffer().array().clone());
// LeafPage rebuilt = new LeafPage(copy);

// assertEquals(full, rebuilt.getKeyCount());
// assertEquals(page.getCellStart(), rebuilt.getCellStart());
// for (int i = 1; i <= full; i++) {
// assertEquals(i * 10, rebuilt.search(k(i)), "key " + i);
// }
// assertFalse(rebuilt.insert(k(full + 1), 0), "作り直したページも満杯");
// }

// // 18：次の葉は読み書きでき、キーを入れても書き換わらない
// @Test
// void nextLeafPageNumIsKept() {
// LeafPage p = new LeafPage(PAGE_SIZE);
// p.setNextLeafPageNum(42);
// assertTrue(p.insert(key("a"), 1));
// assertTrue(p.insert(key("b"), 2));
// assertEquals(42, p.getNextLeafPageNum());
// }
// }
