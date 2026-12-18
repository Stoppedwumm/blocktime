package net.stoppedwumm.blocktime;

import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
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
    private boolean visible, raisedForCall;
    private final Calls calls=new Calls();
    private String page = "Home", last = "offline";
    private int index;
    private Link link;
    private final Rooms rooms=new Rooms();
    private final Messages messages=new Messages();
    private Object messageConnection;
    private final Media media=new Media();
    private final Gallery gallery = new Gallery();
    private final Recipes recipes = new Recipes();
    private final Calculator calc = new Calculator();
    private final Arcade arcade=new Arcade();
    private final Contacts contacts = new Contacts(this::roster);
    private List<String> roster() {
        var connection = MinecraftClient.getInstance().getNetworkHandler();
        return connection == null ? List.of() : connection.getListedPlayerListEntries().stream()
            .map(entry -> entry.getProfile().name()).toList();
    }

    private void connectMessages(MinecraftClient mc) {
        var connection=mc.getNetworkHandler();
        if (connection==null || connection==messageConnection) return;
        messageConnection=connection;
        var local=mc.getServer();
        String scope=local!=null ? "world:"+local.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toAbsolutePath().normalize()
            : "server:"+(mc.getCurrentServerEntry()==null ? connection.getConnection().getAddress().toString() : mc.getCurrentServerEntry().address.toLowerCase(Locale.ROOT));
        messages.connect(mc.runDirectory.toPath(),mc.player.getUuid(),scope);
    }

    public static void whisper(String peer,boolean mine,String text) {
        var mc=MinecraftClient.getInstance();
        if (instance==null || mc.player==null || mc.getNetworkHandler()==null) return;
        instance.connectMessages(mc);
        instance.messages.receive(peer,mine,text);
    }

    public void onInitializeClient() {
        instance = this;
        PayloadTypeRegistry.playC2S().register(PhoneSignal.ID,PhoneSignal.CODEC);
        PayloadTypeRegistry.playS2C().register(PhoneSignal.ID,PhoneSignal.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(PhoneSignal.ID,(packet,ctx)->Presence.receive(packet.entity(),packet.activity()));
        var category = KeyBinding.Category.create(Identifier.of("blocktime", "phone"));
        String[] names = {"toggle", "up", "down", "left", "right", "confirm"};
        int[] codes = {GLFW_KEY_B, GLFW_KEY_UP, GLFW_KEY_DOWN, GLFW_KEY_LEFT, GLFW_KEY_RIGHT, GLFW_KEY_LEFT_ALT};
        for (int i = 0; i < keys.length; i++)
            keys[i] = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.blocktime." + names[i], codes[i], category));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static Phone instance;
    public static boolean held() {
        return instance != null && instance.visible && instance.link != null;
    }

    static void paint(Handset display) {
        var p = instance;
        String confirm = p.keys[5].getBoundKeyLocalizedText().getString();
        if (MinecraftClient.getInstance().currentScreen instanceof PhoneTextBox box) box.draw(display,p.link);
        else if (p.page.equals("Calls")) p.calls.draw(display,p.link,confirm);
        else if (p.page.equals("Call") && !p.live()) p.calls.ringing(display,p.link,p.link.state,p.index,confirm);
        else if (p.page.equals("Messages")) p.messages.draw(display,p.link,confirm);
        else if (p.isMedia()) p.media.draw(display,p.link,confirm);
        else if (p.page.equals("Gallery")) p.gallery.draw(display,p.link,confirm);
        else if (p.page.equals("Recipes")) p.recipes.draw(display,p.link,confirm);
        else if (p.page.equals("Calc")) p.calc.draw(display,p.link,confirm);
        else if (p.page.equals("Arcade")) p.arcade.draw(display,p.link,confirm);
        else if (p.page.equals("Groups") || p.live()) p.rooms.draw(display,p.link,confirm);
        else if (p.page.equals("Contacts")) p.contacts.draw(display,p.link,confirm);
        else {
            var state = p.link.state;
            display.draw(p.page,p.rows(state),p.index,state,p.link,confirm);
            if (p.page.equals("Home") && p.messages.unread()>0) display.unread(p.messages.unread());
        }
    }

    public static Activity remote(int id) { return Presence.activity(id); }

    private Activity activity(MinecraftClient mc) {
        if (!visible) return Activity.HIDDEN;
        if (mc.currentScreen instanceof PhoneTextBox)
            return page.equals("Recipes") || isMedia() ? Activity.SEARCH : Activity.TYPING;
        if (camera) return selfie ? Activity.SELFIE : Activity.CAMERA;
        return switch(page) {
            case "Call" -> live() ? Activity.CALL : Activity.RING;
            case "Calls" -> Activity.CALLS;
            case "Groups" -> Activity.GROUPS;
            case "Contacts" -> Activity.CONTACTS;
            case "Arcade" -> arcade.activity();
            case "Gallery" -> Activity.GALLERY;
            case "Recipes" -> Activity.RECIPES;
            case "Calc" -> Activity.CALC;
            case "YouTube" -> Activity.VIDEO;
            case "Music" -> Activity.MUSIC;
            case "Messages" -> Activity.MESSAGES;
            default -> Activity.HOME;
        };
    }

    private boolean isMedia() { return page.equals("YouTube") || page.equals("Music"); }
    private boolean live() {
        return page.equals("Call") && (last.equals("room") || last.equals("direct"));
    }

    private boolean busy(String[] s) { return !Set.of("offline","idle").contains(s[0]); }

    private void tick(MinecraftClient mc) {
        boolean playing = mc.world != null && mc.player != null;
        String address = mc.getCurrentServerEntry()==null?"":mc.getCurrentServerEntry().address;
        if (link!=null && !Objects.equals(address,link.currentAddress)) {
            link.close();
            link=null;
        }
        if (!playing) {
            calls.close();
            raisedForCall=false;
            messageConnection=null;
            media.close();
            hide(mc);
            if (link != null) link.close();
            link = null;
        } else if (link == null || (link.closed && System.currentTimeMillis() > retry)) {
            link = new Link();
            retry = System.currentTimeMillis() + 10000;
            link.connect(FabricLoader.getInstance().getConfigDir().resolve("blocktime.properties"),
                         mc.getSession().getUsername(),address);
        }
        if (playing) {
            connectMessages(mc);
            calls.tick(link,mc.runDirectory.toPath().resolve("config"),mc.player.getUuid());
            if (visible && isMedia()) media.tick(uri -> net.minecraft.util.Util.getOperatingSystem().open(uri));
            if (visible && page.equals("Arcade") && mc.currentScreen == null) arcade.tick();
            String[] s = link.state;
            if (!visible && busy(s) && mc.player.age % 20 == 0) {
                String status = switch (s[0]) {
                    case "incoming" -> "Incoming call";
                    case "outgoing" -> "Ringing";
                    default -> link.muted ? "Muted" : "Mic live";
                };
                mc.inGameHud.setOverlayMessage(net.minecraft.text.Text.literal(
                    keys[0].getBoundKeyLocalizedText().getString()+"  "+s[1]+" / "+status),false);
            }
            if (!last.equals(s[0])) {
                if (s[0].equals("incoming") && !visible) {
                    visible=true;
                    raisedForCall=true;
                } else if (!busy(s) && raisedForCall) {
                    visible=false;
                    raisedForCall=false;
                }
                if (busy(s) || page.equals("Call")) {
                    exitCamera(mc);
                    open(busy(s) ? "Call" : "Home");
                }
                last = s[0];
            }
            if (camera && !selfie && mc.options.getPerspective() != Perspective.FIRST_PERSON) exitCamera(mc);
        }
        for (int i = 0; i < keys.length; i++) while (keys[i].wasPressed()) {
            if (!playing || mc.currentScreen != null) continue;
            if (i == 0) {
                raisedForCall=false;
                calls.silence();
                if (visible) hide(mc);
                else { visible = true; open(busy(link.state) ? "Call" : "Home"); }
            } else if (visible) navigate(mc, i);
        }
        boolean supported=playing && mc.getNetworkHandler()!=null && ClientPlayNetworking.canSend(PhoneSignal.ID);
        Presence.update(mc.world,supported,activity(mc),
            code -> ClientPlayNetworking.send(new PhoneSignal(0,code)));
    }

    private void hide(MinecraftClient mc) { visible = false; exitCamera(mc); open("Home"); }
    private void exitCamera(MinecraftClient mc) {
        if (camera) {
            camera = capture = false;
            mc.options.setPerspective(previous);
            open("Home");
        }
    }
    private void open(String p) {
        var mc=MinecraftClient.getInstance();
        if (mc.currentScreen instanceof PhoneTextBox) mc.setScreen(null);
        if (page.equals("Messages")) messages.hide();
        if (isMedia()) media.hide();
        if (page.equals("Gallery")) gallery.close();
        if (page.equals("Recipes")) recipes.close();
        page=p;
        index=0;
        if (p.equals("Calls")) calls.open();
        if (p.equals("Groups")) rooms.open("Rooms");
        if (p.equals("Call")) rooms.open("Live");
        if (p.equals("Arcade")) arcade.menu();
    }

    private String[] rows(String[] s) {
        return switch (page) {
            case "Camera" -> new String[]{"Take photo", "Flip lens", "Home"};
            case "Call" -> switch (s[0]) {
                case "incoming" -> new String[]{"Answer", "Decline"};
                case "outgoing","waiting" -> new String[]{"Cancel"};
                case "confirming" -> new String[]{"Confirm","Cancel"};
                default -> new String[]{link.muted ? "Unmute" : "Mute", "Hang up"};
            };
            default -> new String[]{"Calls","Groups","Camera","Selfie","Friends","Arcade","Gallery","Recipes","Calc","YouTube","Music","Messages"};
        };
    }

    private void navigate(MinecraftClient mc, int key) {
        String[] s = link.state;
        if (busy(s) != page.equals("Call") || !last.equals(s[0])) return;
        if (page.equals("Calls")) {
            if (calls.press(key,link)) open("Home");
            return;
        }
        if (page.equals("Messages")) {
            if (messages.press(key,command -> {
                if (mc.getNetworkHandler()!=null && mc.getNetworkHandler()==messageConnection)
                    mc.getNetworkHandler().sendChatCommand(command);
            })) open("Home");
            return;
        }
        if (isMedia()) {
            if (media.press(key)) open("Home");
            return;
        }
        if (page.equals("Gallery") || page.equals("Recipes") || page.equals("Calc")) {
            boolean done = switch (page) {
                case "Gallery" -> gallery.press(key);
                case "Recipes" -> recipes.press(key);
                default -> calc.press(key);
            };
            if (done) open("Home");
            return;
        }
        if (page.equals("Arcade")) {
            if (arcade.press(key)) open("Home");
            return;
        }
        if (page.equals("Groups") || live()) {
            if (rooms.press(key,link)) open("Home");
            return;
        }
        if (page.equals("Contacts")) {
            if (contacts.press(key,link)) open("Home");
            return;
        }
        String[] items = rows(s);
        index = Math.min(index, items.length - 1);
        if (key != 5) {
            if (page.equals("Home")) {
                int row=index/3, col=index%3;
                if (key<=2) row=Math.floorMod(row+(key==1 ? -1 : 1),4);
                else col=Math.floorMod(col+(key==3 ? -1 : 1),3);
                index=Math.min(row*3+col,items.length-1);
            }
            else if (key == 3 && !busy(s)) { exitCamera(mc); open("Home"); }
            else index = Math.floorMod(index + (key == 1 || key == 3 ? -1 : 1), items.length);
            return;
        }
        String choice = items[index];
        switch (page) {
            case "Home" -> {
                if (index>=6) {
                    if (index==11) messages.open(roster(),mc.player.getGameProfile().name());
                    else if (index>=9) media.open(index==10,mc.runDirectory.toPath().resolve("config"));
                    if (index==6) gallery.open(mc.runDirectory.toPath().resolve("screenshots"));
                    if (index==7) recipes.open(RecipeIndex.read(mc));
                    open(choice);
                } else if (index==5 || index==1) { link.notice=""; open(choice); }
                else if (index==4) {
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
                else if (index == 1) {
                    selfie = !selfie;
                    mc.options.setPerspective(Perspective.FIRST_PERSON);
                }
                else exitCamera(mc);
            }
            case "Call" -> {
                if (!calls.ready()) return;
                calls.silence();
                switch (choice) {
                    case "Answer" -> link.command("accept");
                    case "Decline" -> link.command("decline");
                    case "Confirm" -> link.command("confirm");
                    case "Mute", "Unmute" -> link.muted = !link.muted;
                    default -> link.command("leave");
                }
            }
        }
    }
}
