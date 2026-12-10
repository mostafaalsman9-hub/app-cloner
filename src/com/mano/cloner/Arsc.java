package com.mano.cloner;

import java.util.ArrayList;
import java.util.List;

/** Minimal resources.arsc resolver: resource id -> file path(s) / color, across every configuration. */
public final class Arsc {

    private static int u8(byte[] b, int o) { return b[o] & 0xff; }
    private static int u16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8); }
    private static int u32(byte[] b, int o) {
        return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | ((b[o + 3] & 0xff) << 24);
    }

    public static final class Hit {
        public String path;
        public Integer color;
    }

    /** All values (file paths and/or colors) declared for one resource id. */
    public static List<Hit> resolve(byte[] d, int resId) {
        List<Hit> out = new ArrayList<>();
        if (d == null || d.length < 12 || u16(d, 0) != 0x0002) return out;
        int typeId = (resId >>> 16) & 0xff;
        int entryIdx = resId & 0xffff;
        int p = u16(d, 2);
        String[] global = null;
        int end = Math.min(d.length, u32(d, 4));
        while (p + 8 <= end) {
            int type = u16(d, p);
            int size = u32(d, p + 4);
            if (size < 8 || p + size > end) break;
            if (type == 0x0001 && global == null) {
                try { global = Axml.readStrings(d, p); } catch (Axml.Bad ignored) { }
            } else if (type == 0x0200) {
                int pkgId = u32(d, p + 8);
                if (pkgId == 0x7f) collectPackage(d, p, size, typeId, entryIdx, global, out);
            }
            p += size;
        }
        return out;
    }

    private static void collectPackage(byte[] d, int pkgOff, int pkgSize, int typeId, int entryIdx,
                                       String[] global, List<Hit> out) {
        int headerSize = u16(d, pkgOff + 2);
        int p = pkgOff + headerSize;
        int end = Math.min(d.length, pkgOff + pkgSize);
        while (p + 8 <= end) {
            int type = u16(d, p);
            int size = u32(d, p + 4);
            if (size < 8 || p + size > end) break;
            if (type == 0x0201) {
                int id = u8(d, p + 8);
                if (id == typeId) {
                    int entryCount = u32(d, p + 12);
                    int entriesStart = u32(d, p + 16);
                    int configSize = u32(d, p + 20);
                    int offsets = p + 20 + configSize;
                    if (entryIdx < entryCount) {
                        int eo = u32(d, offsets + 4 * entryIdx);
                        if (eo != -1 && eo != 0xFFFFFFFF) {
                            int e = p + entriesStart + eo;
                            int eSize = u16(d, e);
                            int eFlags = u16(d, e + 2);
                            if ((eFlags & 0x0008) == 0 && eSize >= 8) {
                                int v = e + eSize;
                                int dType = u8(d, v + 3);
                                int data = u32(d, v + 4);
                                Hit h = new Hit();
                                if (dType == 0x03 && global != null && data >= 0 && data < global.length) {
                                    h.path = global[data];
                                } else if (dType == 0x1c || dType == 0x1d) {
                                    h.color = data;
                                }
                                if (h.path != null || h.color != null) out.add(h);
                            }
                        }
                    }
                }
            }
            p += size;
        }
    }
}
