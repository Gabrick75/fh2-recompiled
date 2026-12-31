package com.forzahorizon2.android;

import android.app.Activity;
import android.widget.LinearLayout;

/**
 * What this launcher runs on. The computer's one (desktop/) is built from these same sources with a Platform of its
 * own, where PHONE is false: what only makes sense on a phone is left out there, and the rows below exist.
 */
final class Platform {
    static final boolean PHONE = true;

    /** The game's folder inside internal storage; the saves exported and backed up go beside it. */
    static final String GAME_FOLDER = "jogos/ForzaHorizon2";

    private Platform() {
    }

    /** The window and the monitor, a computer's; null on a phone. */
    static LinearLayout windowRows(Activity activity, Menu ui) { return null; }

    /** Which GPU draws, a computer's; null on a phone. */
    static LinearLayout gpuRows(Activity activity, Menu ui) { return null; }
}
