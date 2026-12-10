import com.mano.cloner.CloneEngine;
import com.mano.cloner.ZipRewrite;

import java.io.File;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** End-to-end host test of CloneEngine with the injected identity. No Android APIs. */
public class HostClone {
    public static void main(String[] a) throws Exception {
        File apk = new File(a[0]);
        byte[] rtDex = ZipRewrite.readAll(new java.io.FileInputStream(a[1]));
        Map<String, String> id = new HashMap<>();
        id.put("@@id_serial@@", "SIM9F3A2C117");
        id.put("@@id_mac@@", "02:5A:11:7C:3B:9E");
        id.put("@@id_android_id@@", "9f3a2c1177b04e51");
        id.put("@@id_country@@", "EG");
        id.put("@@id_manufacturer@@", "samsung");
        id.put("@@id_brand@@", "samsung");
        id.put("@@id_model@@", "SM-A546E");
        id.put("@@id_device@@", "a54x");
        id.put("@@id_product@@", "a54x");
        id.put("@@id_hardware@@", "exynos1380");
        id.put("@@id_board@@", "exynos1380");

        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (java.io.InputStream in = new java.io.FileInputStream(System.getProperty("user.home") + "/factory/challenge.jks")) {
            ks.load(in, "challenge24".toCharArray());
        }
        List<File> inputs = new ArrayList<>();
        inputs.add(apk);
        File work = new File("/tmp/hostwork");
        work.mkdirs();
        List<CloneEngine.Cloned> out = CloneEngine.clone(inputs, "com.example.devid.cln1", "تجربة ①",
                work, ks, "challenge24".toCharArray(), 0, 1, null, id, rtDex, line -> System.out.println(line));
        for (CloneEngine.Cloned c : out) System.out.println("OUT " + c.file + " " + c.originalPackage + " -> " + c.newPackage);
    }
}
