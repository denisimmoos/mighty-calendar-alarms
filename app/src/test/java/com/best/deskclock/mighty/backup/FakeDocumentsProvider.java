// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.backup;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * A backup folder for tests: a flat folder of documents on a temporary directory, speaking the
 * {@link DocumentsContract} protocol so {@code DocumentFile.fromTreeUri} works as with a folder
 * the user picked. A plain {@link ContentProvider}, since Robolectric queries providers with the
 * old query format that {@code DocumentsProvider} refuses. File dates are reported as 0 when
 * {@link #sNoDates} is set, as some folders do (issue #25).
 */
public class FakeDocumentsProvider extends ContentProvider {

    static final String AUTHORITY = "com.best.deskclock.test.documents";
    static final String ROOT = "root";

    // Hidden constants of DocumentsContract.
    private static final String METHOD_CREATE = "android:createDocument";
    private static final String METHOD_RENAME = "android:renameDocument";
    private static final String METHOD_DELETE = "android:deleteDocument";
    private static final String EXTRA_URI = "uri";

    static File sDir;
    static boolean sWritable = true;
    static boolean sCanRename = true;
    static boolean sNoDates;

    private static final String[] COLUMNS = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS, Document.COLUMN_SIZE};

    @Override
    public boolean onCreate() {
        return true;
    }

    private static File file(String documentId) {
        return ROOT.equals(documentId) ? sDir : new File(sDir, documentId);
    }

    private static Uri uri(String documentId) {
        return DocumentsContract.buildDocumentUriUsingTree(
            DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT), documentId);
    }

    private static void addRow(MatrixCursor cursor, String[] projection, String documentId) {
        final File f = file(documentId);
        final boolean dir = ROOT.equals(documentId);
        int flags = 0;
        if (sWritable) {
            flags = dir ? Document.FLAG_DIR_SUPPORTS_CREATE
                : Document.FLAG_SUPPORTS_WRITE | Document.FLAG_SUPPORTS_DELETE | Document.FLAG_SUPPORTS_RENAME;
        }
        final Object[] row = new Object[projection.length];
        for (int i = 0; i < projection.length; i++) {
            switch (projection[i]) {
                case Document.COLUMN_DOCUMENT_ID: row[i] = documentId; break;
                case Document.COLUMN_DISPLAY_NAME: row[i] = dir ? "Backups" : f.getName(); break;
                case Document.COLUMN_MIME_TYPE: row[i] = dir ? Document.MIME_TYPE_DIR : "application/zip"; break;
                case Document.COLUMN_LAST_MODIFIED: row[i] = sNoDates ? 0L : f.lastModified(); break;
                case Document.COLUMN_FLAGS: row[i] = flags; break;
                case Document.COLUMN_SIZE: row[i] = f.length(); break;
                default: row[i] = null;
            }
        }
        cursor.addRow(row);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sortOrder) {
        final String[] columns = projection != null ? projection : COLUMNS;
        final MatrixCursor c = new MatrixCursor(columns);
        if (uri.getPath().endsWith("/children")) {
            final String[] names = sDir.list();
            if (names != null) {
                for (String name : names) {
                    addRow(c, columns, name);
                }
            }
        } else {
            final String id = DocumentsContract.getDocumentId(uri);
            if (file(id).exists()) {
                addRow(c, columns, id);
            }
        }
        return c;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        final Uri target = androidx.core.os.BundleCompat.getParcelable(extras, EXTRA_URI, Uri.class);
        final String id = DocumentsContract.getDocumentId(target);
        final Bundle out = new Bundle();
        switch (method) {
            case METHOD_CREATE: {
                if (!sWritable) {
                    throw new IllegalStateException("read only");
                }
                final String name = extras.getString(Document.COLUMN_DISPLAY_NAME);
                try {
                    new File(sDir, name).createNewFile();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
                out.putParcelable(EXTRA_URI, uri(name));
                return out;
            }
            case METHOD_RENAME: {
                final String name = extras.getString(Document.COLUMN_DISPLAY_NAME);
                // A missing URI would mean "name unchanged": a folder that can't rename throws.
                if (!sCanRename || !file(id).renameTo(new File(sDir, name))) {
                    throw new UnsupportedOperationException("rename");
                }
                out.putParcelable(EXTRA_URI, uri(name));
                return out;
            }
            case METHOD_DELETE:
                file(id).delete();
                return out;
            default:
                throw new UnsupportedOperationException(method);
        }
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(DocumentsContract.getDocumentId(uri)),
            ParcelFileDescriptor.parseMode(mode));
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
