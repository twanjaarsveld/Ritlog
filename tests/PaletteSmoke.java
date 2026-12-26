package nl.ritlog.app;
public class PaletteSmoke {
    static double channel(int n){double c=n/255.0;return c<=.04045?c/12.92:Math.pow((c+.055)/1.055,2.4);}
    static double luma(int n){return .2126*channel((n>>>16)&255)+.7152*channel((n>>>8)&255)+.0722*channel(n&255);}
    static void readable(String label,int a,int b){double la=luma(a),lb=luma(b),ratio=(Math.max(la,lb)+.05)/(Math.min(la,lb)+.05);if(ratio<4.5)throw new AssertionError(label+" "+ratio);System.out.println(label+" "+String.format("%.2f",ratio));}
    public static void main(String[] args) {
        AppPalette d=AppPalette.of(true),l=AppPalette.of(false);
        readable("Dark main text",d.ink,d.surface);readable("Dark secondary text",d.muted,d.surface);
        readable("Dark label",d.muted,d.bg);readable("Dark field text",d.ink,d.field);
        readable("Dark field hint",d.muted,d.field);readable("Dark accent",d.accent,d.surface);
        readable("Dark warning",d.warning,d.bg);readable("Dark primary button",d.onPrimary,d.primary);
        readable("Dark hero headline",d.heroTitle,d.hero);readable("Dark hero body",d.heroText,d.hero);
        readable("Dark badge",d.heroBadgeText,d.heroBadge);readable("Light primary button",l.onPrimary,l.primary);
        for(AppPalette p:new AppPalette[]{d,l}){
            readable("Instrument main gradient top",p.ink,p.instrumentTop);readable("Instrument main gradient bottom",p.ink,p.instrumentBottom);
            readable("Instrument label gradient top",p.muted,p.instrumentTop);readable("Instrument label gradient bottom",p.muted,p.instrumentBottom);
            readable("Trip address",p.ink,p.surface);readable("Trip origin",p.muted,p.surface);
            readable("Review",p.warning,p.surface);readable("Live distance",p.accent,p.heroBadge);
        }
        System.out.println("All palette text pairs meet 4.5:1 contrast.");
    }
}
