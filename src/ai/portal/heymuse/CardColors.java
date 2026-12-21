package ai.portal.heymuse;

/** Shared by Home cards and native charts. */
final class CardColors {
    private CardColors() {}
    static final int SURFACE = 0xff143258;
    static final int BORDER = 0xff325984;
    static final int BADGE = 0xff205794;
    static final int ACCENT = 0xff96ccff;
    static final int MUTED = 0x8cdeecff;
    static final int CONTROL = 0x23ffffff;
    static final int DETAIL = 0xffc5e2ff;
    static final int TEXT = 0xfff6faff;

    static int surface(String type, String graphic) {
        switch (type) {
            case "reminders": return 0xff49304e;
            case "todos": return 0xff124346;
            case "calendar": return 0xff303563;
            case "emails": return 0xff2d405a;
            case "weather": return 0xff144269;
            default: return "progress".equals(graphic) ? 0xff1b3e50 : SURFACE;
        }
    }
}
