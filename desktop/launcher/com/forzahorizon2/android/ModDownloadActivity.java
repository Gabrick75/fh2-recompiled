package com.forzahorizon2.android;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** The mod's page in the player's browser: the file downloaded there is then chosen with "I have the file". */
public final class ModDownloadActivity extends android.app.Activity {
    static final String EXTRA_URL = "url", EXTRA_USER_AGENT = "user_agent", EXTRA_COOKIES = "cookies";
    static final String PAGE = "https://www.mediafire.com/file/ftm1ylxlzhwew1k/Forza+Horizon+XE+mod+v1.2+BETA.7z";

    static boolean networkBlocked(Context context) { return false; }

    @Override
    protected void onCreate(Bundle state) {
        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)));
        finish();
    }
}
