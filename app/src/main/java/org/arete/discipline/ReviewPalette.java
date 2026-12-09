package org.arete.discipline;

import android.content.Context;

import java.time.ZonedDateTime;

/** The planner's light and dark colors for the spoken review and its dialogs. */
enum ReviewPalette {
    DAY(0xff1b1d35,0xff4c536e,0xff4b3a91,0xfffcfcff,0xffced4eb,0xffecedf9,
        0xff42347f,0xfffbf9ff,0xcaffffff,0xfff8f9ff,0x304b3a91),
    NIGHT(0xfff4f3ff,0xffbec1db,0xffcdc4ff,0xff1a203b,0xff3b456b,0xff262b4b,
        0xffddd3ff,0xff27203f,0xda1a203b,0xff11162c,0x38cdc4ff);

    final int ink, muted, accent, surface, edge, soft, primary, onPrimary, glass, background, ripple;

    ReviewPalette(int ink,int muted,int accent,int surface,int edge,int soft,int primary,int onPrimary,
                  int glass,int background,int ripple) {
        this.ink=ink;
        this.muted=muted;
        this.accent=accent;
        this.surface=surface;
        this.edge=edge;
        this.soft=soft;
        this.primary=primary;
        this.onPrimary=onPrimary;
        this.glass=glass;
        this.background=background;
        this.ripple=ripple;
    }

    static ReviewPalette current(Context context,ZonedDateTime now) {
        int mode=context.getSharedPreferences("arete_appearance",Context.MODE_PRIVATE).getInt("mode",0);
        return mode==2||mode==0&&DayTheme.at(now).dark?NIGHT:DAY;
    }

    boolean dark() {return this==NIGHT;}
}
