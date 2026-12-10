package com.mano.cloner;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Copies an APK zip entry by entry, swapping some entries and dropping the old signature files. */
public final class ZipRewrite {

    public interface Drop { boolean drop(String name); }

    private static final class Counting extends FilterOutputStream {
        long count;
        Counting(OutputStream out) { super(out); }
        @Override public void write(int b) throws IOException { out.write(b); count++; }
        @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); count += len; }
    }

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(Math.max(1024, in.available()));
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }

    public static void rewrite(File src, File dst, Map<String, byte[]> replace, Drop drop) throws IOException {
        rewrite(src, dst, replace, drop, null);
    }

    /** @param add entries to append that the source APK does not have (null for none) */
    public static void rewrite(File src, File dst, Map<String, byte[]> replace, Drop drop,
                               Map<String, byte[]> add) throws IOException {
        ZipFile zf = new ZipFile(src);
        Counting cos = new Counting(new BufferedOutputStream(new FileOutputStream(dst), 1 << 16));
        ZipOutputStream zos = new ZipOutputStream(cos);
        try {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                if (drop != null && drop.drop(name)) continue;
                byte[] data = replace == null ? null : replace.get(name);
                if (data == null) {
                    InputStream in = zf.getInputStream(e);
                    try { data = readAll(in); } finally { in.close(); }
                }
                ZipEntry ne = new ZipEntry(name);
                if (e.getTime() > 0) ne.setTime(e.getTime());
                if (e.getMethod() == ZipEntry.STORED) {
                    ne.setMethod(ZipEntry.STORED);
                    ne.setSize(data.length);
                    ne.setCompressedSize(data.length);
                    CRC32 c = new CRC32();
                    c.update(data);
                    ne.setCrc(c.getValue());
                    int align = name.endsWith(".so") ? 4096 : 4;
                    long off = cos.count + 30L + name.getBytes(StandardCharsets.UTF_8).length;
                    int pad = (int) ((align - (off % align)) % align);
                    if (pad > 0 && pad < 4) pad += align;
                    if (pad > 0) ne.setExtra(new byte[pad]);
                } else {
                    ne.setMethod(ZipEntry.DEFLATED);
                }
                zos.putNextEntry(ne);
                zos.write(data);
                zos.closeEntry();
            }
            if (add != null) {
                for (Map.Entry<String, byte[]> e : add.entrySet()) {
                    ZipEntry ne = new ZipEntry(e.getKey());
                    ne.setMethod(ZipEntry.DEFLATED);
                    zos.putNextEntry(ne);
                    zos.write(e.getValue());
                    zos.closeEntry();
                }
            }
        } finally {
            try { zos.close(); } finally { zf.close(); }
        }
    }

    /** Names of the entries that look like classes.dex / classes2.dex / ..., in the APK's own order. */
    public static java.util.List<String> entryNames(File apk, String prefix, String suffix) throws IOException {
        java.util.List<String> out = new java.util.ArrayList<>();
        ZipFile zf = new ZipFile(apk);
        try {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                String n = en.nextElement().getName();
                if (n.startsWith(prefix) && n.endsWith(suffix) && n.indexOf('/') < 0) out.add(n);
            }
        } finally {
            zf.close();
        }
        return out;
    }

    public static byte[] readEntry(File apk, String entryName) throws IOException {
        ZipFile zf = new ZipFile(apk);
        try {
            ZipEntry e = zf.getEntry(entryName);
            if (e == null) return null;
            InputStream in = zf.getInputStream(e);
            try { return readAll(in); } finally { in.close(); }
        } finally { zf.close(); }
    }
}
