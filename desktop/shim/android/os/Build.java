package android.os;

public class Build {
    public static final String MANUFACTURER = "PC", BRAND = "PC", DEVICE = "pc", HARDWARE = "pc", BOARD = "pc";
    public static final String MODEL = System.getProperty("os.name") + " " + System.getProperty("os.arch");
    public static final String SOC_MODEL = "", SOC_MANUFACTURER = "";
    public static final String[] SUPPORTED_ABIS = {"x86_64"};

    public static class VERSION {
        public static final int SDK_INT = Integer.parseInt("33");
        public static final String RELEASE = System.getProperty("os.version");
    }

    public static class VERSION_CODES {
        public static final int P = 28, Q = 29, R = 30, S = 31, TIRAMISU = 33;
    }
}
