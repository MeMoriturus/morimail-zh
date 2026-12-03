package io.github.memoriturus.morimail;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;

/** 把下载到缓存里的附件递给别的 App 打开（代替 FileProvider 的小自研版）。 */
public class AttachmentProvider extends ContentProvider {
    public static final String AUTHORITY = "io.github.memoriturus.morimail.files";

    public static Uri uriFor(File f) {
        return Uri.parse("content://" + AUTHORITY + "/" + Uri.encode(f.getName()));
    }

    private File resolve(Uri uri) {
        if (!AUTHORITY.equals(uri.getAuthority())) {
            throw new IllegalArgumentException("bad authority");
        }
        String name = Uri.decode(uri.getLastPathSegment());
        // 只允许缓存附件目录里的文件，名字不许带路径
        name = new File(name).getName();
        return new File(new File(getContext().getCacheDir(), "attachments"), name);
    }

    @Override
    public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !mode.equals("r") && !mode.equals("rb") && !mode.equals("rt")) {
            throw new IllegalArgumentException("read-only");
        }
        File f = resolve(uri);
        if (!f.exists()) throw new FileNotFoundException(uri.toString());
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        String name = resolve(uri).getName();
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            String ext = name.substring(dot + 1).toLowerCase();
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (mime != null) return mime;
        }
        return "application/octet-stream";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selArgs, String sort) {
        File f = resolve(uri);
        MatrixCursor cur = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        cur.addRow(new Object[]{f.getName(), f.exists() ? f.length() : 0});
        return cur;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
