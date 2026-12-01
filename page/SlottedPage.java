package page;

import java.nio.ByteBuffer;
import java.util.Arrays;

import common.Const;

/**
 * スロット化ページ
 * 位置
 * 0+++++++14+++++++++16++++++++++18++++++++[cellstart]++++++++++++++[pageSize]
 * | ヘッダ | スロット0 | スロット1 | … → 空き ← … | 可変長セル | 可変長セル |
 * 
 * ヘッダ：
 * 種類(4) | キーの数(4) | 位置8(4) | セル領域始まり位置(cellstart)
 * 位置8：葉ノードは次の葉、内部ノードは左の子(2)
 * スロット i：
 * i件目のセルの位置（2バイト）。キーの順に並べる。
 * セル：
 * キーの長さ(2) | キー(可変) | int(4)
 * 葉は値、内部は右の子のページ番号
 */
public abstract class SlottedPage {
    protected ByteBuffer bb;

    protected SlottedPage(ByteBuffer bb) {
        this.bb = bb;
    }

    // 位置8は子クラスで設定
    protected SlottedPage(int pageSize, int pageType) {
        this(ByteBuffer.allocate(pageSize));
        bb.putInt(Const.HEADER_TYPE_OFFSET, pageType);
        bb.putInt(Const.HEADER_KEY_COUNT_OFFSET, 0);
        // 初期化直後はpageSizeがセル開始位置
        setCellStart(pageSize);
    }

    public ByteBuffer getByteBuffer() {
        return bb;
    }

    /* --判定-- */
    public static boolean isLeaf(ByteBuffer bb) {
        return bb.getInt(Const.HEADER_TYPE_OFFSET) == Const.PAGE_LEAF_TYPE;
    }

    public static int compareKeys(byte[] a, byte[] b) {
        return Arrays.compareUnsigned(a, b);
    }

    /* --サイズ-- */

    // セル：|キーの長さの箱|キーの箱|値の箱|
    public static int cellSizeOf(int keyLen) {
        return Const.CELL_KEY_LENGTH_SIZE + keyLen + Const.CELL_VALUE_SIZE;
    }

    // 1エントリー：スロット+セル
    public static int entrySizeOf(int keyLen) {
        return Const.SLOT_SIZE + cellSizeOf(keyLen);
    }

    // キーの長さの上限
    public static int maxKeyLength(int pageSize) {
        int cap = pageSize - Const.HEADER_SIZE;
        return cap / 2 - entrySizeOf(0);
    }

    /* ---- セル ---- */

    public int getKeyCount() {
        return bb.getInt(Const.HEADER_KEY_COUNT_OFFSET);
    }

    private void setKeyCount(int n) {
        bb.putInt(Const.HEADER_KEY_COUNT_OFFSET, n);
    }

    /* ---- セル領域 ---- */

    public int getCellStart() {
        return bb.getShort(Const.HEADER_CELL_START_OFFSET);
    }

    /**
     * セルの後ろからのスタート位置
     * 
     * @param cellStart
     */
    private void setCellStart(int cellStart) {
        bb.putShort(Const.HEADER_CELL_START_OFFSET, (short) cellStart);
    }

    public int getFreeSpace() {
        int cellStart = getCellStart();
        int slotEnd = Const.HEADER_SIZE + Const.SLOT_SIZE * getKeyCount();
        return cellStart - slotEnd;
    }

    /* ---- スロット操作 ---- */

    // スロットjの位置（HEADER_SIZE + SLOT_SIZE * j）
    public int slotOffsetOf(int j) {
        return Const.HEADER_SIZE + Const.SLOT_SIZE * j;
    }

    // スロットjに書いてある値（セルの位置）を getShort で読む
    public short getSlot(int j) {
        return bb.getShort(slotOffsetOf(j));
    }

    /**
     * スロット j に、セルの位置を putShort で書く
     * 
     * @param j
     * @param cellPos
     */
    private void setSlot(int j, short cellPos) {
        bb.putShort(slotOffsetOf(j), cellPos);
    }

    /**
     * ---- セル操作 ----
     * 
     * i番目の構成(leaf)
     * |key_len(2)|key(var)|value(4)|
     * ↑スロットiで指定されている番号
     * i番目の構成(internal node)
     * |key_len(2)|key(var)|child(4)|
     * childは右の子を指す。最初の子はヘッダ8の部分にありここでは扱わない。
     * 
     */
    public int cellOffsetOf(int i) {
        return getSlot(i);
    }

    public int getIthKeyLength(int i) {
        return bb.getShort(cellOffsetOf(i));
    }

    public int getKeyOffset(int i) {
        return cellOffsetOf(i) + Const.CELL_KEY_LENGTH_SIZE;
    }

    // i件目のキーを読む
    public byte[] getKey(int i) {
        byte[] key = new byte[getIthKeyLength(i)];
        bb.get(cellOffsetOf(i) + Const.CELL_KEY_LENGTH_SIZE, key);
        return key;
    }

    public int getCellValueOffset(int i) {
        return cellOffsetOf(i) + Const.CELL_KEY_LENGTH_SIZE + getIthKeyLength(i);
    }

    public int getCellValue(int i) {
        return bb.getInt(getCellValueOffset(i));
    }

    protected void setCellValue(int i, int value) {
        bb.putInt(getCellValueOffset(i), value);
    }

    /**
     * q <= vとなる最小のvのindexを返す
     * 
     * @param q
     * @return
     */
    public int lowerBound(byte[] q) {
        int l = 0;
        int r = getKeyCount();

        while (l < r) {
            int c = (l + r) / 2;
            // 各1バイトの辞書順に比較
            if (Arrays.compareUnsigned(getKey(c), q) < 0) {
                l = c + 1;
            } else {
                r = c;
            }
        }

        return l;
    }

    /**
     * i番目のキーと与えられたキーを比較する
     * 
     * @param key
     * @param i
     * @return
     */
    public boolean keyEquals(byte[] key, int i) {
        return i < getKeyCount() && Arrays.equals(getKey(i), key);
    }

    /**
     * 位置iに新しいセルを入れる。
     * セルとセルの間に入れる場合、セルのスロットを
     * 
     * @param i         スロットの番号
     * @param key
     * @param cellValue
     * @return
     */
    protected boolean insertCellAt(int i, byte[] key, int cellValue) {
        // キー一致なしの場合にはinsertするためには満杯でないことが条件
        int cellSize = Const.CELL_KEY_LENGTH_SIZE + key.length + Const.CELL_VALUE_SIZE;
        if (getFreeSpace() < Const.SLOT_SIZE + cellSize) {
            return false;
        }

        // セルにkeyの長さ、キー、値を入れる
        int cellOffset = getCellStart() - cellSize;
        bb.putShort(cellOffset, (short) key.length);
        bb.put(cellOffset + Const.CELL_KEY_LENGTH_SIZE, key);
        bb.putInt(cellOffset + Const.CELL_KEY_LENGTH_SIZE + key.length, cellValue);
        setCellStart(cellOffset);

        // 作成したセルをポインタするスロットを作成
        // 適切な位置に配置するため他スロットをシフトする
        int n = getKeyCount();
        for (int j = n - 1; j >= i; j--) {
            setSlot(j + 1, getSlot(j));
        }
        setSlot(i, (short) cellOffset);

        setKeyCount(n + 1);
        return true;
    }

}
