package ai.portal.heymuse;

/** Shared by Home cards and native charts. */
final class CardColors {
    private CardColors() {}
    static final int SURFACE = 0xff433d37;
    static final int BORDER = 0x32fff5e5;
    static final int BADGE = 0x40fff5e5;
    static final int ACCENT = 0xff96ccff;
    static final int MUTED = 0x90fff5e5;
    static final int CONTROL = 0x23fff5e5;
    static final int DETAIL = 0xfff3e2cc;
    static final int TEXT = 0xfffffbf6;
    static final int COMPLETED = 0xffccc1b6;

    static int surface(String type) {
        switch (type) {
            case "reminders": return 0xff544237;
            case "todos": return 0xff49463c;
            case "calendar": return 0xff503f3b;
            case "emails": return 0xff403c39;
            case "weather": return 0xff474440;
            default: return SURFACE;
        }
    }
}
