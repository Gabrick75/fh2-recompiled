package android.os;

public class Process {
    public static int myPid() { return (int) ProcessHandle.current().pid(); }

    /** Only ever this process: the game's notice closes it. */
    public static void killProcess(int pid) { System.exit(0); }
}
