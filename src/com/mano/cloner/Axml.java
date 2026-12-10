package com.mano.cloner;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Minimal binary AndroidManifest.xml (AXML) reader/patcher: renames the package and the app label. */
public final class Axml {
    public static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

    public static final class Bad extends Exception {
        public Bad(String m) { super(m); }
    }

    private static int u8(byte[] b, int o) { return b[o] & 0xff; }
    private static int u16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8); }
    private static int u32(byte[] b, int o) {
        return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | ((b[o + 3] & 0xff) << 24);
    }
    private static void w32(byte[] b, int o, int v) {
        b[o] = (byte) v; b[o + 1] = (byte) (v >> 8); b[o + 2] = (byte) (v >> 16); b[o + 3] = (byte) (v >> 24);
    }

    private static final class Chunk { int type, off, size; }
    private static final class Attr { int off, ns, name, raw, type, data; }

    private static List<Chunk> chunks(byte[] d) {
        List<Chunk> l = new ArrayList<>();
        int p = u16(d, 2);
        while (p + 8 <= d.length) {
            Chunk c = new Chunk();
            c.type = u16(d, p);
            c.off = p;
            c.size = u32(d, p + 4);
            if (c.size < 8 || p + c.size > d.length) break;
            l.add(c);
            p += c.size;
        }
        return l;
    }

    static String[] readStrings(byte[] d, int poolOff) throws Bad {
        if (u16(d, poolOff) != 0x0001) throw new Bad("no string pool");
        int count = u32(d, poolOff + 8);
        int flags = u32(d, poolOff + 16);
        int stringsStart = u32(d, poolOff + 20);
        boolean utf8 = (flags & (1 << 8)) != 0;
        String[] out = new String[count];
        for (int i = 0; i < count; i++) {
            int off = poolOff + stringsStart + u32(d, poolOff + 28 + 4 * i);
            out[i] = utf8 ? readUtf8(d, off) : readUtf16(d, off);
        }
        return out;
    }

    /** AOSP string-pool length prefix for UTF-8 pools (1-4 bytes, 0x80 continuation, 7 bits each). */
    private static int decodeLen(byte[] d, int[] p) {
        int v = d[p[0]++] & 0xff;
        if ((v & 0x80) != 0) {
            v = ((v & 0x7f) << 8) | (d[p[0]++] & 0xff);
            if ((v & 0x8000) != 0) {
                v = ((v & 0x7fff) << 8) | (d[p[0]++] & 0xff);
                if ((v & 0x800000) != 0) {
                    v = ((v & 0x7fffff) << 8) | (d[p[0]++] & 0xff);
                }
            }
        }
        return v;
    }

    private static void writeLen(ByteArrayOutputStream o, int len) {
        if (len > 0x7f) {
            if (len > 0x7fff) {
                if (len > 0x7fffff) {
                    o.write(0x80 | (len >>> 24));
                    o.write((len >>> 16) & 0xff);
                    o.write((len >>> 8) & 0xff);
                    o.write(len & 0xff);
                } else {
                    o.write(0x80 | (len >>> 16));
                    o.write((len >>> 8) & 0xff);
                    o.write(len & 0xff);
                }
            } else {
                o.write(0x80 | (len >>> 8));
                o.write(len & 0xff);
            }
        } else {
            o.write(len);
        }
    }

    private static String readUtf8(byte[] d, int off) {
        int[] p = { off };
        decodeLen(d, p);
        int byteLen = decodeLen(d, p);
        if (byteLen < 0 || byteLen > d.length - p[0]) return "";
        return new String(d, p[0], byteLen, StandardCharsets.UTF_8);
    }

    private static String readUtf16(byte[] d, int off) {
        int len = u16(d, off);
        int start = off + 2;
        if ((len & 0x8000) != 0) {
            int lo = u16(d, off + 2);
            start = off + 4;
            len = ((len & 0x7fff) << 16) | lo;
        }
        char[] c = new char[len];
        for (int i = 0; i < len; i++) c[i] = (char) u16(d, start + 2 * i);
        return new String(c);
    }

    private static void writeUleb(ByteArrayOutputStream o, int v) {
        while (true) {
            int b = v & 0x7f;
            v >>>= 7;
            if (v != 0) { o.write(b | 0x80); } else { o.write(b); break; }
        }
    }

    private static byte[] buildPool(String[] s) {
        int n = s.length;
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] offs = new int[n];
        for (int i = 0; i < n; i++) {
            offs[i] = data.size();
            byte[] b = s[i].getBytes(StandardCharsets.UTF_8);
            writeLen(data, s[i].length());
            writeLen(data, b.length);
            data.write(b, 0, b.length);
            data.write(0);
        }
        while (data.size() % 4 != 0) data.write(0);
        int stringsStart = 28 + 4 * n;
        int total = stringsStart + data.size();
        byte[] out = new byte[total];
        w32(out, 0, 0x0001 | (28 << 16));
        w32(out, 4, total);
        w32(out, 8, n);
        w32(out, 12, 0);
        w32(out, 16, 1 << 8);
        w32(out, 20, stringsStart);
        w32(out, 24, 0);
        for (int i = 0; i < n; i++) w32(out, 28 + 4 * i, offs[i]);
        byte[] dd = data.toByteArray();
        System.arraycopy(dd, 0, out, stringsStart, dd.length);
        return out;
    }

    private static List<Attr> attrs(byte[] d, Chunk el) {
        List<Attr> l = new ArrayList<>();
        int hs = u16(d, el.off + 2);
        int base = el.off + hs;
        int attrStart = u16(d, base + 8);
        int attrCount = u16(d, base + 12);
        int p = el.off + hs + attrStart;
        for (int i = 0; i < attrCount && p + 20 <= d.length; i++) {
            Attr a = new Attr();
            a.off = p;
            a.ns = u32(d, p);
            a.name = u32(d, p + 4);
            a.raw = u32(d, p + 8);
            a.type = u8(d, p + 15);
            a.data = u32(d, p + 16);
            l.add(a);
            p += 20;
        }
        return l;
    }

    private static String at(List<String> s, int idx) {
        return (idx >= 0 && idx < s.size()) ? s.get(idx) : null;
    }

    private static String valueOf(Attr a, List<String> s) {
        if (a.type == 0x03) return at(s, a.data);
        if (a.raw != 0xffffffff && a.raw != -1) return at(s, a.raw);
        return null;
    }

    /** package attribute of the root element, or null. */
    public static String packageOf(byte[] d) throws Bad {
        if (d.length < 8 || u16(d, 0) != 0x0003) throw new Bad("not axml");
        List<Chunk> ch = chunks(d);
        Chunk pool = null;
        for (Chunk c : ch) if (c.type == 0x0001) { pool = c; break; }
        if (pool == null) throw new Bad("no string pool");
        List<String> s = new ArrayList<>();
        for (String x : readStrings(d, pool.off)) s.add(x);
        for (Chunk c : ch) {
            if (c.type != 0x0102) continue;
            int hs = u16(d, c.off + 2);
            for (Attr a : attrs(d, c)) {
                if (a.ns == 0xffffffff && "package".equals(at(s, a.name))) return valueOf(a, s);
            }
            break;
        }
        return null;
    }

    /** label attribute of &lt;application&gt;, or null when it is a resource reference. */
    public static String labelOf(byte[] d) throws Bad {
        if (d.length < 8 || u16(d, 0) != 0x0003) throw new Bad("not axml");
        List<Chunk> ch = chunks(d);
        Chunk pool = null;
        for (Chunk c : ch) if (c.type == 0x0001) { pool = c; break; }
        if (pool == null) throw new Bad("no string pool");
        List<String> s = new ArrayList<>();
        for (String x : readStrings(d, pool.off)) s.add(x);
        int andNs = -1;
        for (Chunk c : ch) if (c.type == 0x0100) {
            int hs = u16(d, c.off + 2);
            String uri = at(s, u32(d, c.off + hs + 4));
            if (ANDROID_NS.equals(uri)) andNs = u32(d, c.off + hs + 4);
        }
        for (Chunk c : ch) {
            if (c.type != 0x0102) continue;
            int hs = u16(d, c.off + 2);
            String el = at(s, u32(d, c.off + hs + 4));
            if (!"application".equals(el)) continue;
            for (Attr a : attrs(d, c)) {
                if (a.ns == andNs && "label".equals(at(s, a.name))) return valueOf(a, s);
            }
        }
        return null;
    }

    /** Returns a new manifest with the package renamed (and the label replaced when newLabel != null). */
    public static byte[] patch(byte[] d, String newPkg, String newLabel) throws Bad {
        if (d.length < 8 || u16(d, 0) != 0x0003) throw new Bad("not axml");
        List<Chunk> ch = chunks(d);
        Chunk pool = null;
        for (Chunk c : ch) if (c.type == 0x0001) { pool = c; break; }
        if (pool == null) throw new Bad("no string pool");
        List<String> s = new ArrayList<>();
        for (String x : readStrings(d, pool.off)) s.add(x);

        int andNs = -1;
        for (Chunk c : ch) if (c.type == 0x0100) {
            int hs = u16(d, c.off + 2);
            String uri = at(s, u32(d, c.off + hs + 4));
            if (ANDROID_NS.equals(uri)) andNs = u32(d, c.off + hs + 4);
        }

        String oldPkg = null;
        for (Chunk c : ch) {
            if (c.type != 0x0102) continue;
            for (Attr a : attrs(d, c)) {
                if (a.ns == 0xffffffff && "package".equals(at(s, a.name))) oldPkg = valueOf(a, s);
            }
            break;
        }
        if (oldPkg == null || oldPkg.isEmpty()) throw new Bad("no package");

        for (int i = 0; i < s.size(); i++) {
            if (oldPkg.equals(s.get(i))) s.set(i, newPkg);
        }

        for (Chunk c : ch) {
            if (c.type != 0x0102) continue;
            int hs = u16(d, c.off + 2);
            String el = at(s, u32(d, c.off + hs + 4));
            boolean isApp = "application".equals(el);
            // An app that declares its own permissions (AndroidX adds <appId>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION)
            // would collide with the original app unless those names move with the package.
            boolean isPermElement = "permission".equals(el) || "permission-group".equals(el)
                    || "permission-tree".equals(el) || "uses-permission".equals(el)
                    || "uses-permission-sdk-23".equals(el);
            for (Attr a : attrs(d, c)) {
                if (a.ns != andNs) continue;
                String an = at(s, a.name);
                if (an == null) continue;
                boolean ownPermission = ("name".equals(an) && isPermElement) || "permission".equals(an);
                if (ownPermission) {
                    String pv = valueOf(a, s);
                    if (pv != null && (pv.equals(oldPkg) || pv.startsWith(oldPkg + "."))) {
                        int idx = s.size();
                        s.add(newPkg + pv.substring(oldPkg.length()));
                        w32(d, a.off + 8, idx);
                        w32(d, a.off + 16, idx);
                        d[a.off + 15] = (byte) 0x03;
                    }
                }
                // sharedUserId value already got the package rename above, so it stays consistent
                if ("authorities".equals(an) || "taskAffinity".equals(an)) {
                    String v = valueOf(a, s);
                    if (v != null && v.contains(oldPkg)) {
                        int idx = s.size();
                        s.add(v.replace(oldPkg, newPkg));
                        w32(d, a.off + 8, idx);
                        w32(d, a.off + 16, idx);
                        d[a.off + 15] = (byte) 0x03;
                    }
                }
                if (isApp && newLabel != null && "label".equals(an)) {
                    int idx = s.size();
                    s.add(newLabel);
                    w32(d, a.off + 8, idx);
                    w32(d, a.off + 16, idx);
                    d[a.off + 15] = (byte) 0x03;
                }
            }
        }

        byte[] newPool = buildPool(s.toArray(new String[0]));
        int headerSize = u16(d, 2);
        ByteArrayOutputStream out = new ByteArrayOutputStream(d.length + 2048);
        out.write(d, 0, headerSize);
        out.write(newPool, 0, newPool.length);
        for (Chunk c : ch) {
            if (c.type == 0x0001) continue;
            out.write(d, c.off, c.size);
        }
        byte[] res = out.toByteArray();
        w32(res, 4, res.length);
        return res;
    }

    // ---------- generic element API (used for adaptive-icon XML too) ----------

    public static final class E {
        public int off;
        public String name;
        public java.util.List<A> attrs = new ArrayList<>();
    }

    public static final class A {
        public int off;
        public String ns;
        public String name;
        public int dataType;
        public int data;
    }

    public static java.util.List<E> elements(byte[] d) throws Bad {
        if (d.length < 8 || u16(d, 0) != 0x0003) throw new Bad("not axml");
        List<Chunk> ch = chunks(d);
        Chunk pool = null;
        for (Chunk c : ch) if (c.type == 0x0001) { pool = c; break; }
        if (pool == null) throw new Bad("no string pool");
        List<String> s = new ArrayList<>();
        for (String x : readStrings(d, pool.off)) s.add(x);
        java.util.List<E> out = new ArrayList<>();
        for (Chunk c : ch) {
            if (c.type != 0x0102) continue;
            int hs = u16(d, c.off + 2);
            E e = new E();
            e.off = c.off;
            e.name = at(s, u32(d, c.off + hs + 4));
            for (Attr a : attrs(d, c)) {
                A x = new A();
                x.off = a.off;
                x.ns = a.ns == 0xffffffff ? null : at(s, a.ns);
                x.name = at(s, a.name);
                x.dataType = a.type;
                x.data = a.data;
                e.attrs.add(x);
            }
            out.add(e);
        }
        return out;
    }

    /** Rewrite one attribute value in place (same byte length). */
    public static void setValue(byte[] d, A a, int dataType, int data) {
        w32(d, a.off + 8, data);
        d[a.off + 15] = (byte) dataType;
        w32(d, a.off + 16, data);
    }

    /** Resource ids referenced by android:icon and android:roundIcon on &lt;application&gt;. */
    public static java.util.List<Integer> iconRefs(byte[] d) throws Bad {
        java.util.List<Integer> ids = new ArrayList<>();
        for (E e : elements(d)) {
            if (!"application".equals(e.name)) continue;
            for (A a : e.attrs) {
                if (!ANDROID_NS.equals(a.ns) || a.name == null) continue;
                if (a.name.equals("icon") || a.name.equals("roundIcon")) {
                    if (a.dataType == 0x01 && a.data != 0) ids.add(a.data);
                }
            }
        }
        return ids;
    }
}
