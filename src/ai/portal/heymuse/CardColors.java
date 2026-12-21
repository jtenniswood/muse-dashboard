package ai.portal.heymuse;

/** Shared by the selected tab, all dashboard cards and their graphics. */
final class CardColors {
    private CardColors() {}

    static final int SURFACE = 0xffbad5f0;
    static final int TEXT = 0xff101d2b;
    static final int DETAIL = 0xff102f51;
    static final int ACCENT = 0xff215b9b;
    static final int COMPLETED = 0xff294967;
    static final int MUTED = 0xff455e7a;
    // Translucent controls pick up the blue of the card beneath them.
    static final int CONTROL = 0x30215b9b;
    static final int BORDER = 0x38214f80;
    static final int RIPPLE = 0x30215b9b;

    // Keep a card's colour stable when Muse changes its title or priority.
    static int surfaceFor(String type, boolean image, boolean graphic) {
        switch (type) {
            case "reminders": return 0xff98bef4;
            case "calendar": return 0xffdceeff;
            case "weather": return 0xff9fdaf5;
            case "todos": return SURFACE;
            case "emails": return 0xffb4c7ff;
            default:
                if (image) return 0xffc3ebfc;
                if (graphic) return 0xffa3caef;
                return 0xffc8d8fa;
        }
    }
}
