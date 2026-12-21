package ai.portal.heymuse;

/** Each flat card surface has its own tinted detail and body text. */
final class CardColors {
    static final int BORDER = 0x32ffffff;
    static final int BADGE = 0x40ffffff;
    static final int ACCENT = 0xff96ccff;
    static final int MUTED = 0x90ffffff;
    static final int CONTROL = 0x20ffffff;

    final int surface, detail, text;

    private CardColors(int surface, int detail, int text) {
        this.surface = surface;
        this.detail = detail;
        this.text = text;
    }

    private static final CardColors REMINDERS = new CardColors(0xff822454, 0xffffdbeb, 0xfffff5fa);
    private static final CardColors TODOS = new CardColors(0xff005650, 0xffb5faeb, 0xffeffffb);
    private static final CardColors CALENDAR = new CardColors(0xff52328c, 0xffe9daff, 0xfffaf6ff);
    private static final CardColors EMAILS = new CardColors(0xff303d92, 0xffd9e0ff, 0xfff5f7ff);
    private static final CardColors WEATHER = new CardColors(0xff005080, 0xffcbf0ff, 0xfff2fbff);
    static final CardColors DEFAULT = new CardColors(0xff163f71, 0xffc3e2ff, 0xfff4faff);

    static CardColors forType(String type) {
        switch (type) {
            case "reminders": return REMINDERS;
            case "todos": return TODOS;
            case "calendar": return CALENDAR;
            case "emails": return EMAILS;
            case "weather": return WEATHER;
            default: return DEFAULT;
        }
    }
}
