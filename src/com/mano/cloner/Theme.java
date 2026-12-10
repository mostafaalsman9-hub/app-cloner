package com.mano.cloner;

/** Per-clone colour identity and a designed default name. */
public final class Theme {

    public static final int[] COLORS = {
            0xFF3D7BFF, 0xFF00B894, 0xFFE17055, 0xFF9B59B6, 0xFFE84393,
            0xFF00CEC9, 0xFFF39C12, 0xFF6C5CE7, 0xFF00A8FF, 0xFFD63031
    };

    private static final String CIRCLED = "①②③④⑤⑥⑦⑧⑨⑩⑪⑫⑬⑭⑮⑯⑰⑱⑲⑳";

    private Theme() { }

    public static int colorFor(int n) { return COLORS[Math.abs(n - 1) % COLORS.length]; }

    /** "واتساب ②" — a designed default, editable before the clone is built. */
    public static String suggest(String label, int n) {
        if (n >= 1 && n <= CIRCLED.length()) return label + " " + CIRCLED.charAt(n - 1);
        return label + " (" + n + ")";
    }

    public static int darker(int color) {
        int a = (color >>> 24) & 0xff;
        int r = (int) (((color >> 16) & 0xff) * 0.72f);
        int g = (int) (((color >> 8) & 0xff) * 0.72f);
        int b = (int) ((color & 0xff) * 0.72f);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
