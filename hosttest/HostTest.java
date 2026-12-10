import com.mano.cloner.Axml;
import com.mano.cloner.CloneEngine;
import com.mano.cloner.ZipRewrite;

import java.io.File;
import java.io.FileInputStream;
import java.security.KeyStore;
import java.util.Collections;
import java.util.List;

public class HostTest {
    public static void main(String[] a) throws Exception {
        File apk = new File(a[0]);
        File work = new File(a[1]);
        File ksFile = new File(a[2]);
        work.mkdirs();
        KeyStore ks = KeyStore.getInstance("PKCS12");
        char[] pass = a[3].toCharArray();
        try (FileInputStream in = new FileInputStream(ksFile)) { ks.load(in, pass); }

        byte[] man = ZipRewrite.readEntry(apk, "AndroidManifest.xml");
        System.out.println("old package: " + Axml.packageOf(man));
        System.out.println("old label:   " + Axml.labelOf(man));

        String newPkg = Axml.packageOf(man) + ".cln1";
        List<CloneEngine.Cloned> out = CloneEngine.clone(Collections.singletonList(apk), newPkg,
                "نسخة ٢", work, ks, pass, System.out::println);
        for (CloneEngine.Cloned c : out) {
            System.out.println("signed: " + c.file + "  " + c.file.length() + " bytes  pkg=" + c.newPackage);
            byte[] m2 = ZipRewrite.readEntry(c.file, "AndroidManifest.xml");
            System.out.println("patched package: " + Axml.packageOf(m2));
            System.out.println("patched label:   " + Axml.labelOf(m2));
        }
    }
}
