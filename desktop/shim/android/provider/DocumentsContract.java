package android.provider;

import android.net.Uri;

/** There are no document providers here: every caller answers file:// addresses first. */
public class DocumentsContract {
    public static Uri buildDocumentUriUsingTree(Uri tree, String id) { return tree; }

    public static String getDocumentId(Uri uri) {
        throw new IllegalArgumentException("not a document: " + uri);
    }

    public static String getTreeDocumentId(Uri uri) { return uri.getPath(); }
}
