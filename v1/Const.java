package v1;

final class Const {
    private Const() {
    }

    // オフセット
    static final int TYPE_OFFSET = 0;
    static final int KEY_COUNT_OFFSET = 4;
    static final int NEXT_LEAF_OFSET = 8;
    static final int FIRST_CHILD_OFSET = 8;
    static final int KEY_VALUE_OFFSET = 4;

    // サイズ
    static final int LEAF_HEADER_SIZE = 12;
    static final int INTERNAL_HEADER_SIZE = 8;
    static final int RECORD_SIZE = 8;

    // code
    static final int NO_PAGE = -1;
    static final int TYPE_LEAF = 1;
    static final int TYPE_INTERNAL = 2;

    // BPlusTree
    static final int LEDGER_PAGE = 0;
    static final int ROOT_OFFSET = 0;

}
