package com.forzahorizon2.android;

/** A phone's root access: never here. */
final class RootDiagnostics {
    private RootDiagnostics() {
    }

    static boolean available() { return false; }
}
