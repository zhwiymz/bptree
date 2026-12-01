package page;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public class Pager {

    static final int DEFAULT_PAGE_SIZE = 4096;
    private final int pageSize;
    private final FileChannel fc;

    public Pager(Path path) throws IOException {
        this(path, DEFAULT_PAGE_SIZE);
    }

    public Pager(Path path, int pageSize) throws IOException {
        this.fc = FileChannel.open(path, StandardOpenOption.READ, StandardOpenOption.WRITE,
                StandardOpenOption.CREATE);
        this.pageSize = pageSize;

    }

    // ファイルに何ページあるか
    public int pageCount() throws IOException {
        return (int) (fc.size() / pageSize);
    }

    public int getPageSize() {
        return this.pageSize;
    }

    // ファイルを閉じる
    public void close() throws IOException {
        fc.close();
    }

    // 新しい番号ください用
    public int allocatePageNum() throws IOException {
        return this.pageCount();
    }

    // public int appendPage(ByteBuffer srcBb) throws IOException {
    // int pageNum = allocatePageNum();
    // write(pageNum, srcBb);
    // return pageNum;
    // }

    public ByteBuffer read(int pageNum) throws IOException {
        if (pageNum < 0 || pageCount() <= pageNum) {
            throw new IllegalArgumentException("pageNum不正");
        }
        ByteBuffer bb = ByteBuffer.allocate(pageSize);
        int size = fc.read(bb, pageSize * (long) pageNum);
        if (size != pageSize) {
            throw new IOException("PAGE_SIZEのバイト読み込みエラー");
        }
        return bb;
    }

    // pageNum*SIZEの位置に受け取ったpageSizeバイトを書き込む
    public void write(int pageNum, ByteBuffer srcBb) throws IOException {
        if (pageNum < 0 || pageCount() < pageNum) {
            throw new IllegalArgumentException("パラメータ不正");
        }
        if (srcBb.capacity() != pageSize) {
            throw new IllegalArgumentException("srcBbの長さ不正");
        }

        srcBb.rewind();
        int written = fc.write(srcBb, pageSize * (long) pageNum);

        if (written != pageSize) {
            throw new IOException("書かれたバイト数が不正");
        }

    }

}
