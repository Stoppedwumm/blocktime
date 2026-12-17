package net.stoppedwumm.blocktime;

import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.fml.loading.FMLPaths;

final class ConfigScreen extends Screen {
    private final Screen parent;
    private final Path file = FMLPaths.CONFIGDIR.get().resolve("blocktime.properties");
    private Properties props;
    private String address, secret, error = "";
    private int mic, output, x, y, w;

    ConfigScreen(Screen parent) {
        super(Component.literal("Blocktime"));
        this.parent=parent;
        try { props=Link.load(file); }
        catch (Exception e) { error="Cannot read blocktime.properties"; return; }
        address=props.getProperty("url", "").trim();
        if (address.isEmpty()) address=Link.DEFAULT_URL;
        secret=props.getProperty("token","");
        mic=Link.gain(props,"mic");
        output=Link.gain(props,"playback");
    }

    private Button button(String text,int left,int top,int size,Runnable click) {
        return addRenderableWidget(Button.builder(Component.literal(text), b->click.run())
            .bounds(left,top,size,20).build());
    }

    @Override protected void init() {
        w=Math.min(320,width-24);
        x=(width-w)/2;
        y=(height-212)/2;
        button("Cancel",x+w/2+3,y+189,w/2-3,this::onClose);
        if (props==null) return;
        var url=addRenderableWidget(new EditBox(font,x,y+34,w,20,Component.literal("Relay URL")));
        url.setMaxLength(512);
        url.setValue(address);
        url.setResponder(value -> address=value);
        var token=addRenderableWidget(new EditBox(font,x,y+74,w,20,Component.literal("Token")) {
            @Override protected MutableComponent createNarrationMessage() { return Component.literal("Private token"); }
        });
        token.setMaxLength(128);
        token.addFormatter((value,offset)->Component.literal("*".repeat(value.length())).getVisualOrderText());
        token.setValue(secret);
        token.setResponder(value -> secret=value);
        button("-",x,y+104,30,()->mic=Math.max(0,mic-10));
        button("+",x+w-30,y+104,30,()->mic=Math.min(200,mic+10));
        button("-",x,y+130,30,()->output=Math.max(0,output-10));
        button("+",x+w-30,y+130,30,()->output=Math.min(200,output+10));
        button("Save",x,y+189,w/2-3,this::save);
    }

    private void save() {
        try {
            var uri=Link.endpoint(address);
            if (!secret.isBlank() && !secret.matches("[A-Za-z0-9_-]{24,128}")) {
                error="Invalid token. Leave blank for public nodes."; return;
            }
            if (!secret.isEmpty() && secret.equals(props.getProperty("token"))
                    && !address.trim().equals(props.getProperty("url"))) {
                String old=props.getProperty("url","");
                if (old.isBlank()) { error="Clear the old token before switching nodes."; return; }
                if (!uri.equals(Link.endpoint(old))) {
                    error="Clear the old token before switching nodes."; return;
                }
            }
            var next=new Properties();
            next.putAll(props);
            next.setProperty("url",address.trim());
            next.setProperty("token",secret.trim());
            next.setProperty("mic",""+mic);
            next.setProperty("playback",""+output);
            Link.save(file,next);
            Phone.applyConfig(!next.getProperty("url").equals(props.getProperty("url"))
                || !next.getProperty("token").equals(props.getProperty("token","")),mic,output);
            onClose();
        } catch (IllegalArgumentException ex) { error="Use wss:// or ws://localhost"; }
        catch (Exception ex) { error="Could not save blocktime.properties"; }
    }

    @Override public void onClose() { minecraft.setScreen(parent); }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        super.render(g,mx,my,delta);
        int mid=width/2;
        g.drawCenteredString(font,title,mid,y+4,0xffffffff);
        g.drawString(font,"BLOVOIP relay URL",x,y+21,0xffdddddd);
        g.drawString(font,"Token (blank for public nodes)",x,y+61,0xffdddddd);
        g.drawCenteredString(font,"Microphone   "+mic+"%",mid,y+110,0xffffffff);
        g.drawCenteredString(font,"Playback   "+output+"%",mid,y+136,0xffffffff);
        g.drawCenteredString(font,"Changing nodes ends the current call.",mid,y+157,0xffaaaaaa);
        g.drawCenteredString(font,error,mid,y+173,0xffff8866);
    }
}
