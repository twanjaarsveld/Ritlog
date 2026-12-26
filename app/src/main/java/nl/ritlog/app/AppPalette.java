package nl.ritlog.app;

/** App-specific semantic colors. The platform theme handles native widgets and dialogs. */
final class AppPalette {
    final int ink, muted, accent, bg, surface, field, line, warning, primary, onPrimary;
    final int hero, heroTitle, heroText, heroBadge, heroBadgeText, instrumentTop, instrumentBottom;
    private AppPalette(int ink,int muted,int accent,int bg,int surface,int field,int line,int warning,
                       int primary,int onPrimary,int hero,int heroTitle,int heroText,int heroBadge,int heroBadgeText,int instrumentTop,int instrumentBottom){
        this.ink=ink;this.muted=muted;this.accent=accent;this.bg=bg;this.surface=surface;this.field=field;this.line=line;this.warning=warning;
        this.primary=primary;this.onPrimary=onPrimary;this.hero=hero;this.heroTitle=heroTitle;this.heroText=heroText;this.heroBadge=heroBadge;this.heroBadgeText=heroBadgeText;this.instrumentTop=instrumentTop;this.instrumentBottom=instrumentBottom;
    }
    static AppPalette of(boolean dark){
        if(dark)return new AppPalette(
            0xffF1F3F4,0xffB2BAC2,0xffA6C6DE,0xff141619,0xff202428,0xff24282C,0xff373D43,0xffE6B473,
            0xffE2E6EA,0xff20252A,0xff202428,0xffF1F3F4,0xffB2BAC2,0xff30363C,0xffE0E5EA,0xff303840,0xff1D2125);
        return new AppPalette(
            0xff22282E,0xff626C76,0xff345F87,0xffF6F7F8,0xffFFFFFF,0xffFFFFFF,0xffDDE1E5,0xff885716,
            0xff282F35,0xffFFFFFF,0xffFFFFFF,0xff22282E,0xff626C76,0xffE8EBEE,0xff414B55,0xffFFFFFF,0xffE7EDF2);
    }
}
