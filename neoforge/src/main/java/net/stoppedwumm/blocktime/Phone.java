package net.stoppedwumm.blocktime;

import java.util.*;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import static org.lwjgl.glfw.GLFW.*;

@Mod(value = "blocktime", dist = Dist.CLIENT)
public final class Phone {
    public static boolean camera, selfie, capture;
    private CameraType previous;
    private final KeyMapping[] keys = new KeyMapping[6];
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
        var connection = Minecraft.getInstance().getConnection();
        return connection == null ? List.of() : connection.getListedOnlinePlayers().stream()
            .map(entry -> entry.getProfile().name()).toList();
    }

    private void connectMessages(Minecraft mc) {
        var connection=mc.getConnection();
        if (connection==null || connection==messageConnection) return;
        messageConnection=connection;
        var local=mc.getSingleplayerServer();
        String scope=local!=null ? "world:"+local.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize()
            : "server:"+(mc.getCurrentServer()==null ? connection.getConnection().getRemoteAddress().toString() : mc.getCurrentServer().ip.toLowerCase(Locale.ROOT));
        messages.connect(mc.gameDirectory.toPath(),mc.player.getUUID(),scope);
    }

    public static void whisper(String peer,boolean mine,String text) {
        var mc=Minecraft.getInstance();
        if (instance==null || mc.player==null || mc.getConnection()==null) return;
        instance.connectMessages(mc);
        instance.messages.receive(peer,mine,text);
    }

    public Phone(IEventBus modBus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new ConfigScreen(parent));
        instance = this;
        modBus.addListener(RegisterPayloadHandlersEvent.class,event ->
            event.registrar("1").optional().playBidirectional(PhoneSignal.ID,PhoneSignal.CODEC,
                (packet,ctx)->{},(packet,ctx)->Presence.receive(packet.entity(),packet.activity())));
        modBus.addListener(this::registerKeys);
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    static void applyConfig(boolean reconnect, int mic, int playback) {
        var phone=instance;
        if (phone==null || phone.link==null) return;
        phone.link.mic=mic;
        phone.link.playbackGain=playback;
        if (reconnect || phone.link.closed) {
            phone.link.close();
            phone.retry=0;
        }
    }

    private void registerKeys(RegisterKeyMappingsEvent event) {
        var category = new KeyMapping.Category(Identifier.fromNamespaceAndPath("blocktime", "phone"));
        event.registerCategory(category);
        String[] names = {"toggle", "up", "down", "left", "right", "confirm"};
        int[] codes = {GLFW_KEY_B, GLFW_KEY_UP, GLFW_KEY_DOWN, GLFW_KEY_LEFT, GLFW_KEY_RIGHT, GLFW_KEY_LEFT_ALT};
        for (int i = 0; i < keys.length; i++) {
            keys[i] = new KeyMapping("key.blocktime." + names[i], codes[i], category);
            event.register(keys[i]);
        }
    }

    private void onTick(ClientTickEvent.Post event) {
        if (keys[0] != null) tick(Minecraft.getInstance());
    }

    private static Phone instance;
    public static boolean held() {
        return instance != null && instance.visible && instance.link != null;
    }

    static void paint(Handset display) {
        var p = instance;
        String confirm = p.keys[5].getTranslatedKeyMessage().getString();
        if (Minecraft.getInstance().screen instanceof PhoneTextBox box) box.draw(display,p.link);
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

    private Activity activity(Minecraft mc) {
        if (!visible) return Activity.HIDDEN;
        if (mc.screen instanceof PhoneTextBox)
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

    private void tick(Minecraft mc) {
        boolean playing = mc.level != null && mc.player != null;
        String address = mc.getCurrentServer()==null?"":mc.getCurrentServer().ip;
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
            link.connect(FMLPaths.CONFIGDIR.get().resolve("blocktime.properties"),
                         mc.getUser().getName(),address);
        }
        if (playing) {
            connectMessages(mc);
            calls.tick(link,mc.gameDirectory.toPath().resolve("config"),mc.player.getUUID());
            if (visible && isMedia()) media.tick(uri -> net.minecraft.util.Util.getPlatform().openUri(uri));
            if (visible && page.equals("Arcade") && mc.screen == null) arcade.tick();
            String[] s = link.state;
            if (!visible && busy(s) && mc.player.tickCount % 20 == 0) {
                String status = switch (s[0]) {
                    case "incoming" -> "Incoming call";
                    case "outgoing" -> "Ringing";
                    default -> link.muted ? "Muted" : "Mic live";
                };
                mc.gui.setOverlayMessage(net.minecraft.network.chat.Component.literal(
                    keys[0].getTranslatedKeyMessage().getString()+"  "+s[1]+" / "+status),false);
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
            if (camera && !selfie && mc.options.getCameraType() != CameraType.FIRST_PERSON) exitCamera(mc);
        }
        for (int i = 0; i < keys.length; i++) while (keys[i].consumeClick()) {
            if (!playing || mc.screen != null) continue;
            if (i == 0) {
                raisedForCall=false;
                calls.silence();
                if (visible) hide(mc);
                else { visible = true; open(busy(link.state) ? "Call" : "Home"); }
            } else if (visible) navigate(mc, i);
        }
        boolean supported=playing && mc.getConnection()!=null && NetworkRegistry.hasChannel(mc.getConnection(),PhoneSignal.ID.id());
        Presence.update(mc.level,supported,activity(mc),
            code -> ClientPacketDistributor.sendToServer(new PhoneSignal(0,code)));
    }

    private void hide(Minecraft mc) { visible = false; exitCamera(mc); open("Home"); }
    private void exitCamera(Minecraft mc) {
        if (camera) {
            camera = capture = false;
            mc.options.setCameraType(previous);
            open("Home");
        }
    }
    private void open(String p) {
        var mc=Minecraft.getInstance();
        if (mc.screen instanceof PhoneTextBox) mc.setScreen(null);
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

    private void navigate(Minecraft mc, int key) {
        String[] s = link.state;
        if (busy(s) != page.equals("Call") || !last.equals(s[0])) return;
        if (page.equals("Calls")) {
            if (calls.press(key,link)) open("Home");
            return;
        }
        if (page.equals("Messages")) {
            if (messages.press(key,command -> {
                if (mc.getConnection()!=null && mc.getConnection()==messageConnection)
                    mc.getConnection().sendCommand(command);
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
                    else if (index>=9) media.open(index==10,mc.gameDirectory.toPath().resolve("config"));
                    if (index==6) gallery.open(mc.gameDirectory.toPath().resolve("screenshots"));
                    if (index==7) recipes.open(RecipeIndex.read(mc));
                    open(choice);
                } else if (index==5 || index==1) { link.notice=""; open(choice); }
                else if (index==4) {
                    link.notice = "";
                    contacts.open(choice);
                    open("Contacts");
                } else if (index >= 2) {
                    previous = mc.options.getCameraType();
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    selfie = index == 3;
                    camera = true;
                    open("Camera");
                } else open(choice);
            }
            case "Camera" -> {
                if (index == 0) capture = true;
                else if (index == 1) {
                    selfie = !selfie;
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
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
