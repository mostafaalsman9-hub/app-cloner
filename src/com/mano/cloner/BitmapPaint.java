package com.mano.cloner;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.io.ByteArrayOutputStream;

/** Draws the clone's icon on Android: colour frame + original glyph + a numbered chip. */
public class BitmapPaint implements IconPaint {

    @Override
    public byte[] apply(byte[] png, int color, int number) throws Exception {
        Bitmap src = BitmapFactory.decodeByteArray(png, 0, png.length);
        if (src == null) return png;
        int size = Math.max(src.getWidth(), src.getHeight());
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, size, size, color, Theme.darker(color), Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(0, 0, size, size), size * 0.22f, size * 0.22f, bg);

        float inset = size * 0.09f;
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, null, new RectF(inset, inset, size - inset, size - inset), fp);

        float chip = size * 0.36f;
        float m = size * 0.03f;
        float cx = size - chip / 2f - m;
        float cy = size - chip / 2f - m;
        Paint cp = new Paint(Paint.ANTI_ALIAS_FLAG);
        cp.setColor(color);
        c.drawCircle(cx, cy, chip / 2f, cp);

        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.WHITE);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTextSize(chip * 0.62f);
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        Paint.FontMetrics fm = tp.getFontMetrics();
        c.drawText(String.valueOf(number), cx, cy - (fm.ascent + fm.descent) / 2f, tp);

        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        out.compress(Bitmap.CompressFormat.PNG, 100, bo);
        src.recycle();
        out.recycle();
        return bo.toByteArray();
    }

    @Override
    public byte[] fill(byte[] png, int color) throws Exception {
        Bitmap src = BitmapFactory.decodeByteArray(png, 0, png.length);
        if (src == null) return png;
        int w = src.getWidth();
        int h = src.getHeight();
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, w, h, color, Theme.darker(color), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        out.compress(Bitmap.CompressFormat.PNG, 100, bo);
        src.recycle();
        out.recycle();
        return bo.toByteArray();
    }
}
