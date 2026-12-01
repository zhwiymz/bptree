package page;

import java.nio.ByteBuffer;
import java.util.Arrays;

import common.Const;

public class LeafPage extends SlottedPage {

    public LeafPage(ByteBuffer bb) {
        super(bb);
    }

    public LeafPage(int pageSize) {
        super(pageSize, Const.PAGE_LEAF_TYPE);
        // ヘッダ位置8設定
        setNextLeafPageNum(Const.NOPAGE_PAGENUM);

    }

    // sibling
    public int getNextLeafPageNum() {
        return bb.getInt(Const.HEADER_NEXT_LEAF_OFFSET);
    }

    public void setNextLeafPageNum(int nextLeafPageNum) {
        bb.putInt(Const.HEADER_NEXT_LEAF_OFFSET, nextLeafPageNum);
    }

    // value
    public int getValue(int i) {
        return getCellValue(i);
    }

    /**
     * 与えられたキーqでレコードを引く
     * 
     * @param q
     * @return
     */
    public Integer search(byte[] q) {
        int i = lowerBound(q);
        if (keyEquals(q, i)) {
            return getCellValue(i);
        }

        return null;

    }

    /**
     * 葉への挿入
     * 同じキーがあれば値を上書きする。
     * 
     * @param key
     * @param value
     * @return
     */
    public boolean insert(byte[] key, int value) {

        int i = lowerBound(key);
        // 重複キーの調査
        if (keyEquals(key, i)) {
            setCellValue(i, value);
            return true;
        }

        return insertCellAt(i, key, value);

    }

}
