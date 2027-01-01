package org.arete.discipline;

import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.animation.PathInterpolator;

/** First-run styling applied directly to the welcome content. */
final class LaunchWave {
    private static final PathInterpolator EASE = new PathInterpolator(.2f,.45f,.24f,1f);

    private LaunchWave() {}

    static void welcome(View body, View logo, boolean dark, boolean animate, View... text) {
        // Soft, stationary light follows the measured mark across insets and font sizes.
        int light = dark ? 0x668078c4 : 0xd9ffffff;
        GradientDrawable glow = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{light,light & 0x00ffffff});
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        body.setBackground(glow);
        body.addOnLayoutChangeListener((v,l,t,r,b,oldL,oldT,oldR,oldB) -> {
            if (r <= l || b <= t) return;
            glow.setGradientCenter((logo.getLeft()+logo.getRight())*.5f/(r-l),
                (logo.getTop()+logo.getBottom())*.5f/(b-t));
            glow.setGradientRadius(logo.getWidth()*1.14f);
        });

        if (!animate) return;
        float dp = body.getResources().getDisplayMetrics().density;
        logo.setAlpha(.74f);
        logo.setTranslationY(2f*dp);
        logo.animate().alpha(1f).translationY(0f).setDuration(210).setInterpolator(EASE).start();
        for (View line : text) {
            line.setAlpha(.68f);
            line.setTranslationY(6f*dp);
            line.animate().alpha(1f).translationY(0f).setDuration(255).setInterpolator(EASE).start();
        }
    }
}
