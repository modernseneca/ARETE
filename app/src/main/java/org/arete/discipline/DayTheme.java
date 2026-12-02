package org.arete.discipline;

import java.time.ZonedDateTime;

/** Local-time palettes. No location permission or network service is required. */
enum DayTheme {
    MORNING("Morning","Good morning.",false,0xfff5efea,0xff282d3a,0xff555664,0xff654c76,0xff306853,
        0xfff8f2ee,0xffeadfee,0xd8ffffff,0x28654c76,0xffeae2ea,0xfff2eadf,0xffcbd8ce,
        0xb8f5d2af,0x9ba694ca,0x9ca3c7af),
    DAY("Daytime","Good afternoon.",false,0xffe9eff0,0xff222e3b,0xff4f5965,0xff365e70,0xff296151,
        0xfff0f3f2,0xffdce8ed,0xd8ffffff,0x28365e70,0xffdce9ee,0xffeef0e4,0xffb3cdd1,
        0xb8b9d3ea,0x91b7a9d4,0x9bb2cdb0),
    EVENING("Evening","Good evening.",false,0xffe9e1eb,0xff312b3d,0xff5b4e64,0xff69486d,0xff2e6757,
        0xfff1eaf0,0xffe6d9e8,0xcfffffff,0x2869486d,0xffe5dcef,0xffe7d4d7,0xffc3cadf,
        0xbfeab68f,0xaaa48bc4,0x9ab5afd9),
    NIGHT("Night","Good night.",true,0xff171a27,0xfff1eff7,0xffc0c5d7,0xffc1ceff,0xffa7dcc8,
        0xff262d43,0xff343951,0x5dc3c7e4,0x3eb3bef4,0xff151626,0xff232b3b,0xff17272f,
        0x927474b0,0x847a5078,0x7c427772);

    final String phase;
    final String greeting;
    final boolean dark;
    final int paper,ink,muted,accent,success,surface,surfaceAlt,glassStroke,ripple;
    final int skyTop,skyMiddle,skyBase,highGlow,sideGlow,lowGlow;

    DayTheme(String phase,String greeting,boolean dark,int paper,int ink,int muted,int accent,
             int success,int surface,int surfaceAlt,int glassStroke,int ripple,int skyTop,
             int skyMiddle,int skyBase,int highGlow,int sideGlow,int lowGlow) {
        this.phase=phase;
        this.greeting=greeting;
        this.dark=dark;
        this.paper=paper;
        this.ink=ink;
        this.muted=muted;
        this.accent=accent;
        this.success=success;
        this.surface=surface;
        this.surfaceAlt=surfaceAlt;
        this.glassStroke=glassStroke;
        this.ripple=ripple;
        this.skyTop=skyTop;
        this.skyMiddle=skyMiddle;
        this.skyBase=skyBase;
        this.highGlow=highGlow;
        this.sideGlow=sideGlow;
        this.lowGlow=lowGlow;
    }

    static DayTheme current() {
        return at(ZonedDateTime.now());
    }

    static DayTheme at(ZonedDateTime localTime) {
        int hour=localTime.getHour();
        if(hour<5||hour>=21)return NIGHT;
        if(hour<12)return MORNING;
        if(hour<17)return DAY;
        return EVENING;
    }

    int foreground(int color) {
        return switch(color) {
            case 0xff253b43 -> ink;
            case 0xff60757b -> muted;
            case 0xff426c7c,0xff235b75 -> accent;
            case 0xff336b62 -> success;
            default -> color;
        };
    }

    /** Tint the existing light surface fills while preserving their opacity and control accent colors. */
    int[] surfaceColors(int... colors) {
        int[] tinted=colors.clone();
        for(int i=0;i<tinted.length;i++) {
            int color=tinted[i];
            int r=color>>16&255,g=color>>8&255,b=color&255;
            if((color>>>24)==0||color==surface||color==surfaceAlt||color==paper||
                Math.min(Math.min(r,g),b)<145)continue;
            if(dark) {
                int red=(surface>>16&255)+(r-220)/5;
                int green=(surface>>8&255)+(g-220)/5;
                int blue=(surface&255)+(b-220)/5;
                tinted[i]=(color&0xff000000)|(red<<16)|(green<<8)|blue;
            } else {
                int red=(r*3+(surface>>16&255))/4;
                int green=(g*3+(surface>>8&255))/4;
                int blue=(b*3+(surface&255))/4;
                tinted[i]=(color&0xff000000)|(red<<16)|(green<<8)|blue;
            }
        }
        return tinted;
    }
}
