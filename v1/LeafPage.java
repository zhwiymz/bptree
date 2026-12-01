package v1;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class LeafPage {

    // max cnt of keys
    private final int maxKeys;
    ByteBuffer bb;

    /**
     * ヘッダ構成
     * 
     * 位置:
     * 0+++|4++|8++|+12
     * +------+------+------+------
     * | 0 | 0 | 0 | 0 ...
     * +------+------+------+------
     * 種類 キー数 次の葉
     * 
     * @param pageSize
     *                 新規ページを作成するコンストラクタ
     */
    public LeafPage(int pageSize) {
        this(ByteBuffer.allocate(pageSize));
        // type
        bb.putInt(Const.TYPE_OFFSET, Const.TYPE_LEAF);
        // next leaf
        bb.putInt(Const.NEXT_LEAF_OFSET, Const.NO_PAGE);
    }

    // ページ指定で読む用のコンストラクタ
    public LeafPage(ByteBuffer bb) {
        this.bb = bb;
        this.maxKeys = (bb.capacity() - Const.LEAF_HEADER_SIZE) / Const.RECORD_SIZE;
    }

    public ByteBuffer getByteBuffer() {
        return bb;
    }

    public int getKeyCount() {
        return bb.getInt(Const.KEY_COUNT_OFFSET);
    }

    public void setKeyCount(int n) {
        bb.putInt(Const.KEY_COUNT_OFFSET, n);
    }

    // sibling
    public int getNextLeafPageNum() {
        return bb.getInt(Const.NEXT_LEAF_OFSET);
    }

    public void setNextLeafPageNum(int nextLeafPageNum) {
        bb.putInt(Const.NEXT_LEAF_OFSET, nextLeafPageNum);
    }

    public void traverse(int n) {

        for (int i = 0; i < n; i++) {
            if (i % 4 == 0) {
                System.out.print("| ");
                System.out.print(bb.get(i) + " ");
            } else {
                System.out.print(bb.get(i) + " ");
            }
        }
        System.out.println("\n");

    }

    // i番目のレコードが何バイト目から始まるか
    // 4 (header) + (8 data) ....
    public int offsetOf(int i) {
        return Const.LEAF_HEADER_SIZE + i * Const.RECORD_SIZE;
    }

    // i件目のキーを読む
    public int getKey(int i) {
        return bb.getInt(offsetOf(i));
    }

    //
    public int getValue(int i) {
        return bb.getInt(offsetOf(i) + Const.KEY_VALUE_OFFSET);
    }

    // i番目にキーと値を書く
    public void setRecord(int i, int key, int value) {
        bb.putInt(offsetOf(i), key);
        bb.putInt(offsetOf(i) + Const.KEY_VALUE_OFFSET, value);
    }

    public boolean insert(int key, int value) {

        // 重複キーの調査
        for (int i = 0; i < getKeyCount(); ++i) {
            int k = getKey(i);
            if (k == key) {
                setRecord(i, key, value);
                return true;
            }
        }
        // キー一致なしの場合にはinsertするためには満杯でないことが条件
        if (getKeyCount() == maxKeys) {
            return false;
        }

        // 入れる
        int j = getKeyCount();

        for (int i = getKeyCount() - 1; i >= 0 && key < getKey(i); i--) {
            setRecord(i + 1, getKey(i), getValue(i));
            j = i;
        }

        setRecord(j, key, value);
        setKeyCount(getKeyCount() + 1);
        return true;

    }

    /**
     * v <= keyとなる最大のvのindexを返す
     * 
     * @param key
     * @return
     */
    public int lowerBound(int key) {
        int l = 0;
        int r = getKeyCount();

        while (l < r) {
            int c = (l + r) / 2;
            if (getKey(c) < key) {
                l = c + 1;
            } else {
                r = c;
            }
        }

        return l;
    }

    // 与えられたキーqでレコードを引く
    public Integer search(int q) {
        int keyCnt = getKeyCount();
        int l = 0;
        int r = keyCnt;
        while (l < r) {
            int c = (l + r) / 2;
            if (getKey(c) == q) {
                return getValue(c);
            } else {
                if (q < getKey(c)) {
                    r = c;
                } else {
                    l = c + 1;
                }
            }
        }

        return null;

    }

}

class Main {
    public static void main(String[] args) {
        // LeafPage leafPage = new LeafPage();

    }
}
