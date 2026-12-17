package net.stoppedwumm.blocktime;

import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.*;
import net.minecraft.util.Identifier;
import static org.lwjgl.glfw.GLFW.*;

public final class Phone implements ClientModInitializer {
    public static boolean camera, selfie, capture;
    private Perspective previous;
    private final KeyBinding[] keys = new KeyBinding[6];
    private long retry;
    private boolean visible;
    private String page = "Home", last = "offline";
    private int index;
    private Link link;
    private final Contacts contacts = new Contacts(() -> {
        var connection = MinecraftClient.getInstance().getNetworkHandler();
        return connection == null ? List.of() : connection.getListedPlayerListEntries().stream()
            .map(entry -> entry.getProfile().name()).toList();
    });

    public void onInitializeClient() {
        var category = KeyBinding.Category.create(Identifier.of("blocktime", "phone"));
        String[] names = {"toggle", "up", "down", "left", "right", "confirm"};
        int[] codes = {GLFW_KEY_B, GLFW_KEY_UP, GLFW_KEY_DOWN, GLFW_KEY_LEFT, GLFW_KEY_RIGHT, GLFW_KEY_LEFT_ALT};
        for (int i = 0; i < keys.length; i++)
            keys[i] = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.blocktime." + names[i], codes[i], category));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudElementRegistry.addLast(Identifier.of("blocktime", "display"), (ctx, delta) -> {
            if (link == null || MinecraftClient.getInstance().player == null || MinecraftClient.getInstance().currentScreen != null) return;
            String[] s = link.state;
            if (visible) {
                Display display = new Display(ctx);
                String confirm = keys[5].getBoundKeyLocalizedText().getString();
                if (page.equals("Contacts")) contacts.draw(display,link,confirm);
                else display.draw(page, rows(s), index, s, link, confirm);
            } else if (busy(s)) new Display(ctx).alert(s, link.muted, keys[0].getBoundKeyLocalizedText().getString());
        });
    }

    private boolean busy(String[] s) { return !Set.of("offline","idle").contains(s[0]); }

    private void tick(MinecraftClient mc) {
        boolean playing = mc.world != null && mc.player != null;
        if (!playing) {
            hide(mc);
            if (link != null) link.close();
            link = null;
        } else if (link == null || (link.closed && System.currentTimeMillis() > retry)) {
            link = new Link();
            retry = System.currentTimeMillis() + 10000;
            link.connect(FabricLoader.getInstance().getConfigDir().resolve("blocktime.properties"),
                         mc.getSession().getUsername());
        }
        if (playing) {
            String[] s = link.state;
            if (!last.equals(s[0])) {
                if (busy(s) || page.equals("Call")) {
                    exitCamera(mc);
                    open(busy(s) ? "Call" : "Home");
                }
                last = s[0];
            }
            if (camera && mc.options.getPerspective() != Perspective.FIRST_PERSON) exitCamera(mc);
        }
        for (int i = 0; i < keys.length; i++) while (keys[i].wasPressed()) {
            if (!playing || mc.currentScreen != null) continue;
            if (i == 0) {
                if (visible) hide(mc);
                else { visible = true; open(busy(link.state) ? "Call" : "Home"); }
            } else if (visible) navigate(mc, i);
        }
    }

    private void hide(MinecraftClient mc) { visible = false; exitCamera(mc); }
    private void exitCamera(MinecraftClient mc) {
        if (camera) {
            camera = capture = false;
            mc.options.setPerspective(previous);
            open("Home");
        }
    }
    private void open(String p) { page = p; index = 0; }

    private String[] rows(String[] s) {
        return switch (page) {
            case "Calls" -> s[2].isEmpty() ? new String[]{"No contacts"} : s[2].split(",");
            case "Groups" -> s[3].isEmpty() ? new String[]{"Offline"} : s[3].split(",");
            case "Camera" -> new String[]{"Take photo", "Flip lens", "Home"};
            case "Call" -> switch (s[0]) {
                case "incoming" -> new String[]{"Answer", "Decline"};
                case "outgoing" -> new String[]{"Cancel"};
                default -> new String[]{link.muted ? "Unmute" : "Mute", "Hang up"};
            };
            default -> new String[]{"Calls","Groups","Camera","Selfie","Friends","Requests"};
        };
    }

    private void navigate(MinecraftClient mc, int key) {
        String[] s = link.state;
        if (busy(s) != page.equals("Call") || !last.equals(s[0])) return;
        if (page.equals("Contacts")) {
            if (contacts.press(key,link)) open("Home");
            return;
        }
        String[] items = rows(s);
        index = Math.min(index, items.length - 1);
        if (key != 5) {
            if (page.equals("Home")) index = key <= 2 ? Math.floorMod(index + (key == 1 ? -2 : 2), 6) : index ^ 1;
            else if (key == 3 && !busy(s)) { exitCamera(mc); open("Home"); }
            else index = Math.floorMod(index + (key == 1 || key == 3 ? -1 : 1), items.length);
            return;
        }
        String choice = items[index];
        switch (page) {
            case "Home" -> {
                if (index >= 4) {
                    link.notice = "";
                    contacts.open(choice);
                    open("Contacts");
                } else if (index >= 2) {
                    previous = mc.options.getPerspective();
                    mc.options.setPerspective(Perspective.FIRST_PERSON);
                    selfie = index == 3;
                    camera = true;
                    open("Camera");
                } else open(choice);
            }
            case "Camera" -> {
                if (index == 0) capture = true;
                else if (index == 1) selfie = !selfie;
                else exitCamera(mc);
            }
            case "Calls" -> { if (!s[2].isEmpty()) link.command("call " + choice); }
            case "Groups" -> { if (!s[3].isEmpty()) link.command("join " + choice.split(":")[0]); }
            case "Call" -> {
                switch (choice) {
                    case "Answer" -> link.command("accept " + s[1]);
                    case "Mute", "Unmute" -> link.muted = !link.muted;
                    default -> link.command("leave");
                }
            }
        }
    }
}
