package com.mano.cloner;

import com.android.apksig.ApkSigner;

import org.jf.dexlib2.iface.ClassDef;

import java.io.File;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Patch a package name + label out of one or more APKs and re-sign them. No Android APIs, so it is testable on a desktop JVM. */
public final class CloneEngine {

    public interface Log { void log(String line); }

    /** Bigger dex files are skipped: rewriting one costs time and memory on the phone. */
    private static final int MAX_DEX = 16 * 1024 * 1024;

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
        return clone(inputs, newPkg, newLabel, workDir, ks, pass, 0, 0, null, null, null, log);
    }

    public static List<Cloned> clone(List<File> inputs, String newPkg, String newLabel,
                                     File workDir, KeyStore ks, char[] pass,
                                     int color, int number, IconPaint paint, Log log) throws Exception {
        return clone(inputs, newPkg, newLabel, workDir, ks, pass, color, number, paint, null, null, log);
    }

    /**
     * @param identity placeholder -> value map for the injected identity helper, or null to skip it
     * @param rtDex    the identity helper's dex, as shipped inside مُستنسِخ
     */
    public static List<Cloned> clone(List<File> inputs, String newPkg, String newLabel,
                                     File workDir, KeyStore ks, char[] pass,
                                     int color, int number, IconPaint paint,
                                     Map<String, String> identity, byte[] rtDex, Log log) throws Exception {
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
            Map<String, byte[]> add = new HashMap<>();
            if (i == 1 && identity != null && !identity.isEmpty() && rtDex != null) {
                patchIdentity(in, rep, add, identity, rtDex, log);
            }
            File rewritten = new File(workDir, "rewrite" + i + ".apk");
            ZipRewrite.rewrite(in, rewritten, rep, CloneEngine::isSignatureFile, add);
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

    /**
     * Points the app's own device-identity calls at the injected helper, and puts the helper's dex in
     * the APK. Nothing else in the app changes.
     */
    private static void patchIdentity(File in, Map<String, byte[]> rep, Map<String, byte[]> add,
                                      Map<String, String> identity, byte[] rtDex, Log log) {
        byte[] bakedRt;
        try {
            bakedRt = DexPatch.bake(rtDex, identity);
        } catch (Throwable t) {
            if (log != null) log.log("• تجهيز الهوية فشل: " + t);
            return;
        }
        List<String> dexNames;
        try {
            dexNames = ZipRewrite.entryNames(in, "classes", ".dex");
        } catch (Throwable t) {
            if (log != null) log.log("• مش قادر أقرأ ملفات الكود: " + t);
            return;
        }
        boolean single = dexNames.size() == 1;
        boolean patched = false;
        boolean merged = false;
        for (String dn : dexNames) {
            byte[] d;
            try {
                d = rep.containsKey(dn) ? rep.get(dn) : ZipRewrite.readEntry(in, dn);
            } catch (Throwable t) {
                if (log != null) log.log("• " + dn + " ما اتقراش: " + t);
                continue;
            }
            if (d == null || d.length == 0) continue;
            if (d.length > MAX_DEX) {
                if (log != null) log.log("• " + dn + " كبير (" + (d.length / 1048576) + " م.ب) — اتخطّى");
                continue;
            }
            byte[] p = null;
            if (single && !merged) {
                try {
                    p = DexPatch.patch(d, 21, DexPatch.classesOf(bakedRt));
                    if (p != null) merged = true;
                } catch (Throwable t) {
                    if (log != null) log.log("• دمج الهوية في " + dn + " مش ممكن: " + t);
                    p = null;
                }
            }
            if (p == null) {
                try {
                    p = DexPatch.patch(d, 21, null);
                } catch (Throwable t) {
                    if (log != null) log.log("• " + dn + " ما اتعدلش: " + t);
                    p = null;
                }
            }
            if (p != null) {
                rep.put(dn, p);
                patched = true;
            }
        }
        if (!patched) {
            if (log != null) log.log("• التطبيق ده مش بيقرأ القيم اللي بنحاكيها، فهيشتغل بالقيم الحقيقية.");
            return;
        }
        if (!merged) {
            Set<String> have = new HashSet<>(dexNames);
            for (int n = 2; n < 100; n++) {
                String nm = "classes" + n + ".dex";
                if (!have.contains(nm)) {
                    add.put(nm, bakedRt);
                    break;
                }
            }
        }
        if (log != null) log.log("• هوية وهمية جوه التطبيق: " + DexPatch.hits + " قراءة اتعدّلت.");
    }
}
