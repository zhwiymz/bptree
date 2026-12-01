
/*
- 各ノードにキーと値を持つ木
- 値は、紐づけられたキーのレコードの場所を意味する


*/
public class BTreeNode {
    int[] keys;
    // ポインタの並び, 1つ下の階層
    BTreeNode[] children;
    // このノードがリーフかどうか
    boolean leaf;
    // 次数(2*t-1まで各ノードはキーを持てる)
    // eg) 各ノードが最大3つまでキーを持てるなら次数t=2
    // この場合、子供の最大数は2*t -1 + 1 = 2*tとなる
    int t;
    // ノードに実際に入っているキーの個数
    // 毎回0でないものを数えるより情報として持っておいたほうが楽
    int keyCount;

    public BTreeNode(int t, boolean leaf) {
        this.keys = new int[2 * t - 1];
        this.t = t;
        this.children = new BTreeNode[2 * t];
        this.leaf = leaf;
        this.keyCount = 0;
    }

    // 子からキーkを持つノードを探す
    // kを持つノードを返却する
    BTreeNode search(int k) {
        int i = 0;
        // k <= keys[i] となる最初のiを見つける
        // ずっと k > keys[i]なら i = n。一番右のchildが指せる。
        while (i < keyCount && k > keys[i]) {
            i++;
        }
        if (i < keyCount && k == keys[i]) {
            return this;
        }
        if (leaf) {
            return null;
        }

        // k < keys[i]
        return children[i].search(k);

    }

    // ノード以下の中身確認用メソッド
    void traverse() {
        for (int i = 0; i < keyCount; i++) {
            if (!leaf) {
                children[i].traverse();
            }
            System.out.print(" " + keys[i]);
        }
        if (!leaf) {
            children[keyCount].traverse();
        }

    }

    // Fullではないノードまたは子にキーkを追加する。
    void insertNotFull(int k) {

        int i = keyCount - 1;
        if (leaf) {
            while (0 <= i && k < keys[i]) {
                keys[i + 1] = keys[i];
                i--;
            }
            keys[i + 1] = k;
            keyCount++;
        }
        if (!leaf) {
            while (0 <= i && k < keys[i]) {
                i--;
            }
            // [10,20,30,40,50] k=35だとするとi= 2で...
            // child[3]=child[i+1]に入れたい。(child[i]はkeys[i-1] ~ keys[i]のキーの範囲)
            // この時点でiは、新しくキーを挿入したい子のインデックス
            // 子がfullの場合splitする。
            if (children[i + 1].keyCount == 2 * t - 1) {
                splitChild(i + 1, children[i + 1]);
                // splitされた結果、子の真ん中のキーが親に昇格している。
                // keys[i+1]が昇格されたキー。
                // splitされた左右二つのどちらの子に要素を入れるか決める
                if (keys[i + 1] < k) {
                    ++i;
                }
            }
            children[i + 1].insertNotFull(k);
        }

    }

    // fullの子ノードを2つに分け、真ん中のキーを親にあげる
    // i : 分割する対象のNode index、child：分割対象の子
    void splitChild(int i, BTreeNode child) {
        BTreeNode newBTreeNode = new BTreeNode(child.t, child.leaf);
        /**
         * childは満杯なのでkeyCount=2*t -1 。真ん中の要素で分割するので、
         * t-1 真ん中 t-1
         * t-1個がkeyCountになる
         * eg)1,2,3←4 : 1 | 2 | 3 ←4 (t=2, max=2*t-1=3, t-1=1)
         */
        newBTreeNode.keyCount = t - 1;
        for (int j = 0; j < t - 1; j++) {
            newBTreeNode.keys[j] = child.keys[t + j];
        }
        if (!child.leaf) {
            for (int j = 0; j < t; j++) {
                newBTreeNode.children[j] = child.children[j + t];
            }
        }
        child.keyCount = t - 1;

        for (int j = keyCount; j > i; j--) {
            children[j + 1] = children[j];
        }
        // 今回作った新しいノードが、分割対象の子供の次の子供になる
        children[i + 1] = newBTreeNode;
        for (int j = keyCount - 1; j >= i; j--) {
            keys[j + 1] = keys[j];
        }
        keys[i] = child.keys[t - 1];
        keyCount++;

    }

}

class BTree {
    BTreeNode root;
    int t;

    public BTree(int t) {
        this.root = null;
        this.t = t;
    }

    void traverse() {
        if (root != null) {
            root.traverse();
        }
    }

    BTreeNode search(int k) {
        return root == null ? null : root.search(k);
    }

    void insert(int k) {
        if (root == null) {
            root = new BTreeNode(t, true);
            root.keys[0] = k;
            root.keyCount = 1;
        } else {
            if (root.keyCount == 2 * t - 1) {
                BTreeNode s = new BTreeNode(t, false);
                s.children[0] = root;
                s.splitChild(0, root);
                int i = 0;
                if (s.keys[0] < k) {
                    i++;
                }
                s.children[i].insertNotFull(k);
                root = s;
            } else {
                root.insertNotFull(k);
            }
        }
    }
}

class Main {
    public static void main(String[] args) {
        // BTreeNode root = new BTreeNode(2, false);
        // root.keys[0] = 30;
        // root.keys[1] = 60;
        // root.keyCount = 2;
        // BTreeNode leaf1 = new BTreeNode(2, true);
        // leaf1.keys[0] = 10;
        // leaf1.keys[1] = 20;
        // leaf1.keyCount = 2;
        // BTreeNode leaf2 = new BTreeNode(2, true);
        // leaf2.keys[0] = 40;
        // leaf2.keys[1] = 50;
        // leaf2.keyCount = 2;
        // BTreeNode leaf3 = new BTreeNode(2, true);
        // leaf3.keys[0] = 70;
        // leaf3.keyCount = 1;

        // root.children[0] = leaf1;
        // root.children[1] = leaf2;
        // root.children[2] = leaf3;

        // System.out.println(root.search(60).keys[0]);
        // root.traverse();
        // root.insertNotFull(35);
        // root.traverse();
        // root.insertNotFull(45);
        // root.traverse();

        BTree tree = new BTree(2);
        tree.insert(10);
        tree.insert(20);
        tree.insert(40);
        tree.insert(70);
        tree.insert(15);
        tree.traverse();

    }
}
