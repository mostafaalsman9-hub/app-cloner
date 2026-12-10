package com.mano.cloner;

/** Turns icon PNGs into the clone's own version. Implemented with Bitmap on Android, ImageIO in tests. */
public interface IconPaint {
    /** Full launcher icon: clone colour frame + the original glyph + a number chip. */
    byte[] apply(byte[] png, int color, int number) throws Exception;

    /** A flat colour image with the same size (used to recolour an adaptive icon's background layer). */
    byte[] fill(byte[] png, int color) throws Exception;
}
