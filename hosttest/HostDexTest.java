import com.mano.cloner.DexPatch;
import com.mano.cloner.ZipRewrite;

import java.io.File;

public class HostDexTest {
    public static void main(String[] a) throws Exception {
        File apk = new File(a[0]);
        File out = new File(a[1]);
        byte[] dex = ZipRewrite.readEntry(apk, "classes.dex");
        System.out.println("dex in: " + dex.length);
        byte[] patched = DexPatch.patch(dex, 34);
        if (patched == null) {
            System.out.println("NO HOOKS FOUND");
            return;
        }
        System.out.println("dex out: " + patched.length + "  hits=" + DexPatch.hits);
        try (java.io.FileOutputStream fo = new java.io.FileOutputStream(out)) { fo.write(patched); }
        System.out.println("written " + out);
    }
}
