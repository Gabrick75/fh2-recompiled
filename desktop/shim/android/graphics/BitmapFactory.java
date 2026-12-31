package android.graphics;

public class BitmapFactory {
    public static Bitmap decodeFile(String path) {
        try {
            java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.File(path));
            return image == null ? null : new Bitmap(image);
        } catch (java.io.IOException e) {
            return null;
        }
    }
}
