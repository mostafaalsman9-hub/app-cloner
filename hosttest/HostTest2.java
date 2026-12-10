import com.mano.cloner.*;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.security.KeyStore;
import java.util.Collections;
import java.util.List;

public class HostTest2 {

    static class Paint implements IconPaint {
        public byte[] apply(byte[] png, int color, int number) throws Exception {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(png));
            int size = Math.max(src.getWidth(), src.getHeight());
            BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setPaint(new GradientPaint(0, 0, new Color(color, true), size, size, new Color(Theme.darker(color), true)));
            g.fill(new RoundRectangle2D.Float(0, 0, size, size, size * 0.22f, size * 0.22f));
            float inset = size * 0.09f;
            g.drawImage(src, (int) inset, (int) inset, (int) (size - 2 * inset), (int) (size - 2 * inset), null);
            int chip = Math.round(size * 0.36f);
            int m = Math.round(size * 0.03f);
            g.setColor(new Color(color, true));
            g.fill(new Ellipse2D.Float(size - chip - m, size - chip - m, chip, chip));
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, Math.round(chip * 0.62f)));
            String t = String.valueOf(number);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(t, size - chip - m + (chip - fm.stringWidth(t)) / 2f, size - chip - m + (chip + fm.getAscent() - fm.getDescent()) / 2f);
            g.dispose();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bo);
            return bo.toByteArray();
        }

        public byte[] fill(byte[] png, int color) throws Exception {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(png));
            BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.setPaint(new GradientPaint(0, 0, new Color(color, true), src.getWidth(), src.getHeight(), new Color(Theme.darker(color), true)));
            g.fillRect(0, 0, src.getWidth(), src.getHeight());
            g.dispose();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bo);
            return bo.toByteArray();
        }
    }

    public static void main(String[] a) throws Exception {
        File apk = new File(a[0]);
        File work = new File(a[1]);
        work.mkdirs();
        KeyStore ks = KeyStore.getInstance("PKCS12");
        char[] pass = a[3].toCharArray();
        try (FileInputStream in = new FileInputStream(new File(a[2]))) { ks.load(in, pass); }

        byte[] man = ZipRewrite.readEntry(apk, "AndroidManifest.xml");
        byte[] arsc = ZipRewrite.readEntry(apk, "resources.arsc");
        StringBuilder ids = new StringBuilder();
        for (int id : Axml.iconRefs(man)) {
            ids.append(String.format("0x%08x ", id));
            for (Arsc.Hit h : Arsc.resolve(arsc, id)) System.out.println("  " + String.format("0x%08x", id) + " -> " + (h.path != null ? h.path : "color " + Integer.toHexString(h.color)));
        }
        System.out.println("icon refs: " + ids);
        String newPkg = Axml.packageOf(man) + ".cln1";
        List<CloneEngine.Cloned> out = CloneEngine.clone(Collections.singletonList(apk), newPkg, "نسخة ②",
                work, ks, pass, Theme.colorFor(1), 1, new Paint(), System.out::println);
        for (CloneEngine.Cloned c : out) System.out.println("signed: " + c.file + " " + c.file.length());
    }
}
