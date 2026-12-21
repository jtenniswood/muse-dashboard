package ai.portal.heymuse;

/** Shared by Home cards and native charts. */
final class CardColors {
    private CardColors() {}
    static final int SURFACE = 0xff143258;
    static final int BORDER = 0xff325984;
    static final int BADGE = 0xff205794;
    static final int ACCENT = 0xff96ccff;
    static final int PEACH = 0xffffbd93;
    static final int MINT = 0xff91e5cf;
    static final int LAVENDER = 0xffcfbaff;
    static final int MUTED = 0xff7696b9;
    static final int DETAIL = 0xffc5e2ff;
    static final int TEXT = 0xfff6faff;

    static int accent(String type, String graphic) {
        switch (type) {
            case "reminders": return PEACH;
            case "todos": return MINT;
            case "calendar":
            case "emails": return LAVENDER;
            default: return "progress".equals(graphic) ? MINT : ACCENT;
        }
    }
}
