package org.arete.discipline;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.icu.lang.UCharacter;
import android.icu.lang.UProperty;
import android.icu.text.UnicodeSet;
import android.os.Build;

/** A single emoji from the user's keyboard, rendered with the phone's emoji font. */
final class ItemEmoji {
    private static final char VS16 = '\ufe0f', ZWJ = '\u200d';

    private ItemEmoji() {}

    private static boolean keyBase(int cp) {
        return cp == '#' || cp == '*' || (cp >= '0' && cp <= '9');
    }

    private static boolean regional(int cp) { return cp >= 0x1f1e6 && cp <= 0x1f1ff; }
    private static boolean modifier(int cp) { return cp >= 0x1f3fb && cp <= 0x1f3ff; }
    private static boolean hair(int cp) { return cp >= 0x1f9b0 && cp <= 0x1f9b3; }

    static boolean valid(String glyph) {
        if (glyph == null || glyph.isEmpty() || glyph.length() > 24) return false;
        int first = glyph.codePointAt(0);
        if (keyBase(first)) {
            return glyph.endsWith("\u20e3") &&
                    (glyph.length() == 2 || glyph.length() == 3 && glyph.charAt(1) == VS16);
        }
        if (first < 0xa9 || modifier(first) || hair(first)) return false;
        if (Build.VERSION.SDK_INT >= 34) {
            // ICU checks the entire string, including flag, modifier, tag and ZWJ sequences.
            return UCharacter.hasBinaryProperty(glyph,UProperty.RGI_EMOJI);
        }
        return Legacy.valid(glyph);
    }

    // Android 8 includes the ICU Emoji properties, but doesn't expose the UProperty
    // constants yet. A grapheme boundary alone would also admit stray combining marks.
    private static final class Legacy {
        static final UnicodeSet EMOJI = new UnicodeSet("[:Emoji:]").freeze();
        static final UnicodeSet PRESENTATION = new UnicodeSet("[:Emoji_Presentation:]").freeze();
        static final UnicodeSet BASE = new UnicodeSet("[:Emoji_Modifier_Base:]").freeze();

        static boolean valid(String text) {
            int first = text.codePointAt(0);
            if (regional(first))
                return text.length() == 4 && regional(text.codePointAt(2)) && new Paint().hasGlyph(text);
            if (first == 0x1f3f4 && text.length() == 14 && text.codePointAt(12) == 0xe007f) {
                // Country subdivisions use five tag letters and a cancel tag.
                for (int i = 2; i < 12; i += 2) {
                    int tag = text.codePointAt(i);
                    if (tag < 0xe0061 || tag > 0xe007a) return false;
                }
                return new Paint().hasGlyph(text);
            }
            int pos = 0;
            while (pos < text.length()) {
                int cp = text.codePointAt(pos);
                if (keyBase(cp) || modifier(cp) || regional(cp) || !EMOJI.contains(cp)) return false;
                pos += Character.charCount(cp);
                boolean variant = pos < text.length() && text.charAt(pos) == VS16;
                if (variant) pos++;
                if (pos < text.length() && modifier(text.codePointAt(pos))) {
                    if (!BASE.contains(cp)) return false;
                    pos += 2;
                } else if (!variant && !PRESENTATION.contains(cp)) return false;
                if (pos == text.length()) break;
                if (text.charAt(pos++) != ZWJ || pos == text.length()) return false;
            }
            // Reject unrelated symbols joined artificially, or unsupported sequences
            // which older fonts would split into several visible icons.
            return new Paint().hasGlyph(text);
        }
    }

    static Drawable drawable(Context c, String glyph, int sizeDp) {
        int side = Math.max(1, Visuals.dp(c,sizeDp));
        // A keycap without an explicit variation selector is also valid keyboard input.
        String display = glyph.length() == 2 && glyph.charAt(1) == '\u20e3'
                ? glyph.substring(0,1) + VS16 + "\u20e3" : glyph;
        return new Glyph(display,side);
    }

    private static final class Glyph extends Drawable {
        private final String text;
        private final int size;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final Rect ink = new Rect();

        Glyph(String text, int size) {
            this.text = text;
            this.size = size;
            paint.setTextSize(size);
            paint.getTextBounds(text,0,text.length(),ink);
            if (ink.isEmpty()) ink.set(0,(int)paint.ascent(),Math.round(paint.measureText(text)),(int)paint.descent());
            setBounds(0,0,size,size);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public int getAlpha() { return paint.getAlpha(); }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }

        @Override public void draw(Canvas canvas) {
            Rect box = getBounds();
            if (box.isEmpty() || ink.isEmpty()) return;
            float scale = .96f * Math.min((float)box.width()/ink.width(),(float)box.height()/ink.height());
            int saved = canvas.save();
            canvas.clipRect(box);
            canvas.translate(box.exactCenterX(),box.exactCenterY());
            canvas.scale(scale,scale);
            canvas.drawText(text,-ink.exactCenterX(),-ink.exactCenterY(),paint);
            canvas.restoreToCount(saved);
        }
    }
}
