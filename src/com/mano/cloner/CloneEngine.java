package com.mano.cloner;

import com.android.apksig.ApkSigner;

import java.io.File;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Patch a package name + label out of one or more APKs and re-sign them. No Android APIs, so it is testable on a desktop JVM. */
public final class CloneEngine {

    public interface Log { void log(String line); }

    public static final class Cloned {
        public File file;
        public String originalPackage;
        public String newPackage;
    }

    public static String clonePackage(String pkg, int n) { return pkg + ".cln" + n; }

    public static boolean isSignatureFile(String name) {
        if (!name.startsWith("META-INF/")) return false;
        return name.equals("META-INF/MANIFEST.MF") || name.endsWith(".SF") || name.endsWith(".RSA")
                || name.endsWith(".DSA") || name.endsWith(".EC");
    }

    /**
     * @param inputs   base APK first, then its split APKs
     * @param newPkg   new package name for every APK
     * @param newLabel label for the base APK, or null to keep it
     */
    public static List<Cloned> clone(List<File> inputs, String newPkg, String newLabel,
                                     File workDir, KeyStore ks, char[] pass, Log log) throws Exception {
        return clone(inputs, newPkg, newLabel, workDir, ks, pass, 0, 0, null, log);
    }

    public static List<Cloned> clone(List<File> inputs, String newPkg, String newLabel,
                                     File workDir, KeyStore ks, char[] pass,
                                     int color, int number, IconPaint paint, Log log) throws Exception {
        if (ks == null) throw new IllegalArgumentException("keystore");
        String alias = ks.aliases().nextElement();
        PrivateKey key = (PrivateKey) ks.getKey(alias, pass);
        X509Certificate cert = (X509Certificate) ks.getCertificate(alias);
        List<X509Certificate> chain = Collections.singletonList(cert);
        ApkSigner.SignerConfig cfg = new ApkSigner.SignerConfig.Builder("clone", key, chain).build();

        List<Cloned> out = new ArrayList<>();
        int i = 0;
        for (File in : inputs) {
            i++;
            if (log != null) log.log("• نسخ ملف " + in.getName() + " (" + (in.length() / 1048576) + " م.ب)");
            byte[] man = ZipRewrite.readEntry(in, "AndroidManifest.xml");
            if (man == null) throw new Axml.Bad("مفيش ملف AndroidManifest.xml في " + in.getName());
            String oldPkg = Axml.packageOf(man);
            if (oldPkg == null) throw new Axml.Bad("مش لاقي اسم الباكدج في " + in.getName());
            byte[] newMan = Axml.patch(man, newPkg, i == 1 ? newLabel : null);
            Map<String, byte[]> rep = new HashMap<>();
            rep.put("AndroidManifest.xml", newMan);
            if (i == 1 && paint != null && color != 0) {
                try {
                    byte[] arsc = ZipRewrite.readEntry(in, "resources.arsc");
                    rep.putAll(IconPatch.restyle(in, man, arsc, color, number, paint, log));
                } catch (Throwable t) {
                    if (log != null) log.log("• الأيقونة اتخطّت: " + t);
                }
            }
            File rewritten = new File(workDir, "rewrite" + i + ".apk");
            ZipRewrite.rewrite(in, rewritten, rep, CloneEngine::isSignatureFile);
            File signed = new File(workDir, "clone" + i + ".apk");
            new ApkSigner.Builder(Collections.singletonList(cfg))
                    .setInputApk(rewritten)
                    .setOutputApk(signed)
                    .setV1SigningEnabled(true)
                    .setV2SigningEnabled(true)
                    .setV3SigningEnabled(true)
                    .build()
                    .sign();
            rewritten.delete();
            Cloned c = new Cloned();
            c.file = signed;
            c.originalPackage = oldPkg;
            c.newPackage = newPkg;
            out.add(c);
        }
        return out;
    }
}
