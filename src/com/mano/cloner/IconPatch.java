package com.mano.cloner;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Best-effort icon restyle: gives every clone its own colour identity without touching the app's code.
 * Everything is wrapped so a failure just leaves the original icon in place.
 */
public final class IconPatch {

    private IconPatch() { }

    public static Map<String, byte[]> restyle(File apk, byte[] manifest, byte[] arsc, int color, int number,
                                              IconPaint paint, CloneEngine.Log log) {
        Map<String, byte[]> rep = new HashMap<>();
        if (arsc == null || paint == null) return rep;
        Set<String> seen = new LinkedHashSet<>();
        List<Integer> ids = new ArrayList<>();
        try {
            ids.addAll(Axml.iconRefs(manifest));
        } catch (Throwable t) {
            return rep;
        }
        for (int id : ids) {
            List<Arsc.Hit> hits;
            try {
                hits = Arsc.resolve(arsc, id);
            } catch (Throwable t) {
                continue;
            }
            for (Arsc.Hit h : hits) {
                if (h.path == null || !seen.add(h.path)) continue;
                try {
                    if (h.path.endsWith(".png")) {
                        byte[] png = ZipRewrite.readEntry(apk, h.path);
                        if (png != null) rep.put(h.path, paint.apply(png, color, number));
                    } else if (h.path.endsWith(".xml")) {
                        byte[] xml = ZipRewrite.readEntry(apk, h.path);
                        byte[] patched = xml == null ? null : adaptive(xml, apk, arsc, color, paint, rep);
                        if (patched != null) rep.put(h.path, patched);
                    }
                } catch (Throwable t) {
                    if (log != null) log.log("• الأيقونة: " + h.path + " اتخطّت (" + t.getClass().getSimpleName() + ")");
                }
            }
        }
        if (log != null) {
            if (rep.isEmpty()) log.log("• الأيقونة: التطبيق ده مش مسموح بتغيير أيقونته، هيفضل زي ما هو.");
            else log.log("• الأيقونة اتغيّرت (" + rep.size() + " ملف).");
        }
        return rep;
    }

    /** Recolours an adaptive icon's background; returns patched XML bytes or null when nothing changed. */
    private static byte[] adaptive(byte[] xml, File apk, byte[] arsc, int color, IconPaint paint,
                                   Map<String, byte[]> rep) throws Exception {
        List<Axml.E> els = Axml.elements(xml);
        boolean isAdaptive = false;
        for (Axml.E e : els) if ("adaptive-icon".equals(e.name)) isAdaptive = true;
        if (!isAdaptive) return null;

        boolean touched = false;
        for (Axml.E e : els) {
            if (!"background".equals(e.name)) continue;
            for (Axml.A a : e.attrs) {
                if (!Axml.ANDROID_NS.equals(a.ns) || a.name == null) continue;
                if (!a.name.equals("drawable") && !a.name.equals("color")) continue;
                int ref = a.data;
                Integer asColor = null;
                String asFile = null;
                if (a.dataType == 0x01) {
                    for (Arsc.Hit h : Arsc.resolve(arsc, ref)) {
                        if (h.color != null) asColor = h.color;
                        if (h.path != null) asFile = h.path;
                    }
                } else if (a.dataType == 0x1c) {
                    asColor = ref;
                }
                if (asFile != null && asFile.endsWith(".png")) {
                    byte[] png = ZipRewrite.readEntry(apk, asFile);
                    if (png != null) {
                        rep.put(asFile, paint.fill(png, color));
                        touched = true;
                    }
                } else if (asColor != null || a.dataType == 0x01) {
                    Axml.setValue(xml, a, 0x1c, color);
                    touched = true;
                }
            }
        }
        return touched ? xml : null;
    }
}
