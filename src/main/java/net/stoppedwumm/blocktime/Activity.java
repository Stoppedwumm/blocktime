package net.stoppedwumm.blocktime;

/** Wire order for presence_v1. Only coarse public actions belong here. */
public enum Activity {
    HIDDEN(""), HOME("Home"), CALLS("Calls"), GROUPS("Groups"), CAMERA("Camera"),
    SELFIE("Selfie"), CONTACTS("Friends"), ARCADE("Arcade"), GALLERY("Gallery"),
    RECIPES("Recipes"), CALC("Calculator"), VIDEO("YouTube"), MUSIC("Music"),
    MESSAGES("Messages"), TYPING("Typing"), CALL("In a call"), SEARCH("Searching"),
    ORCHARD("Orchard"), DRIVE("Night Drive"), PAIRS("Pairs"), RING("Ringing");

    private static final Activity[] ALL=values();
    final String label;
    Activity(String label) { this.label=label; }
    public static boolean valid(int value) { return value>=0 && value<ALL.length; }
    static Activity from(int code) { return valid(code) ? ALL[code] : HIDDEN; }
}
